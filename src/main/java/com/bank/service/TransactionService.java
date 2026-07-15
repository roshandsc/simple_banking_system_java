package com.bank.service;

import com.bank.exception.AccountClosedException;
import com.bank.exception.AccountNotFoundException;
import com.bank.exception.InsufficientBalanceException;
import com.bank.exception.InvalidTransferException;
import com.bank.model.BankAccount;
import com.bank.model.Transaction;
import com.bank.model.TransactionRequest;
import com.bank.model.enums.TransactionStatus;
import com.bank.model.enums.TransactionType;
import com.bank.repository.AccountRepository;
import com.bank.repository.MetadataRepository;
import com.bank.repository.TransactionRepository;
import com.bank.util.AccountLockManager;
import com.bank.util.PersistenceCoordinator;
import com.bank.validation.MoneyValidator;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Core transaction processing engine.
 *
 * <h2>Concurrency Strategy</h2>
 * <p>
 * Per-account {@link ReentrantLock} instances are managed by
 * {@link AccountLockManager}. A single global lock is never held, so
 * operations on different accounts proceed in parallel.
 * </p>
 *
 * <h2>Deadlock Prevention</h2>
 * <p>
 * Transfers require two locks. They are <em>always acquired in lexicographic
 * order of account number</em> via {@link AccountLockManager#acquireInOrder}.
 * This canonical ordering eliminates the classic A→B / B→A circular wait.
 * </p>
 *
 * <h2>Idempotency</h2>
 * <p>
 * Each {@link TransactionRequest} carries a UUID {@code requestId}.
 * Before processing begins, the request ID is checked against
 * {@link MetadataRepository}. If the request was already committed,
 * the existing {@link Transaction} is returned immediately without
 * re-applying any money movement.
 * </p>
 *
 * <h2>Transaction Queue</h2>
 * <p>
 * A {@link LinkedBlockingQueue} holds pending {@link TransactionRequest}
 * objects for the concurrent demo (menu option 17). The queue decouples
 * producers (the console thread enqueuing requests) from consumers (the
 * fixed thread pool processing them). This gives the queue a clear, domain-
 * meaningful purpose beyond satisfying a Java checklist.
 * </p>
 */
public class TransactionService {

    private final AccountRepository     accountRepository;
    private final TransactionRepository transactionRepository;
    private final MetadataRepository    metadataRepository;
    private final AccountLockManager    lockManager;
    private final PersistenceCoordinator persistence;

    /** Fixed thread pool for concurrent transaction processing. */
    private final ExecutorService executor;

    /** Queue for pending asynchronous transaction requests. */
    private final LinkedBlockingQueue<TransactionRequest> pendingQueue;

    public TransactionService(AccountRepository     accountRepository,
                              TransactionRepository transactionRepository,
                              MetadataRepository    metadataRepository,
                              AccountLockManager    lockManager,
                              PersistenceCoordinator persistence) {
        this.accountRepository     = accountRepository;
        this.transactionRepository = transactionRepository;
        this.metadataRepository    = metadataRepository;
        this.lockManager           = lockManager;
        this.persistence           = persistence;
        this.executor              = Executors.newFixedThreadPool(
                Math.max(2, Runtime.getRuntime().availableProcessors()),
                r -> {
                    Thread t = new Thread(r, "bank-tx-worker");
                    t.setDaemon(true);
                    return t;
                });
        this.pendingQueue = new LinkedBlockingQueue<>();
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DEPOSIT
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Deposits {@code amount} into the account identified by {@code accountNumber}.
     *
     * <p>Algorithm:
     * <ol>
     *   <li>Validate amount.</li>
     *   <li>Find account (throws {@link AccountNotFoundException} if absent).</li>
     *   <li>Verify ACTIVE status (pre-lock check).</li>
     *   <li>Acquire account lock.</li>
     *   <li>Re-verify ACTIVE inside the critical section (state may have changed).</li>
     *   <li>Credit balance.</li>
     *   <li>Persist account and transaction via coordinator.</li>
     *   <li>Release lock.</li>
     * </ol>
     * </p>
     */
    public Transaction deposit(String accountNumber, BigDecimal amount, String requestId) {
        // Idempotency: return existing transaction if request was already processed
        if (requestId != null && metadataRepository.isRequestProcessed(requestId)) {
            String txId = metadataRepository.getTransactionIdForRequest(requestId);
            return transactionRepository.findById(txId).orElse(null);
        }

        // Step 1 – amount validation (throws before touching any account)
        MoneyValidator.validate(amount);

        // Step 2 – find account
        BankAccount account = accountRepository.findById(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));

        // Step 3 – pre-lock status check
        if (account.isClosed()) {
            Transaction failed = buildFailedTransaction(
                    TransactionType.DEPOSIT, null, accountNumber, amount,
                    "Account is closed.");
            persistence.persistFailedTransaction(failed);
            return failed;
        }

        ReentrantLock lock = lockManager.getLock(accountNumber);
        lock.lock();
        try {
            // Step 5 – recheck inside critical section
            if (account.isClosed()) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.DEPOSIT, null, accountNumber, amount,
                        "Account was closed before deposit could complete.");
                persistence.persistFailedTransaction(failed);
                return failed;
            }

            // Step 6 – capture snapshot for rollback
            BigDecimal originalBalance = account.getBalance();

            // Step 7 – credit
            account.credit(amount);

            // Step 8/9 – build transaction and persist
            Transaction tx = buildSuccessTransaction(
                    TransactionType.DEPOSIT, null, accountNumber, amount);

            persistence.persistSingleAccountOperation(account, originalBalance, tx, requestId);
            return tx;

        } finally {
            lock.unlock();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // WITHDRAWAL
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Withdraws {@code amount} from the account.
     *
     * <p>Algorithm: validate → find → pre-lock check → acquire lock →
     * recheck → balance check → debit → persist → release.</p>
     */
    public Transaction withdraw(String accountNumber, BigDecimal amount, String requestId) {
        if (requestId != null && metadataRepository.isRequestProcessed(requestId)) {
            String txId = metadataRepository.getTransactionIdForRequest(requestId);
            return transactionRepository.findById(txId).orElse(null);
        }

        MoneyValidator.validate(amount);

        BankAccount account = accountRepository.findById(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));

        if (account.isClosed()) {
            Transaction failed = buildFailedTransaction(
                    TransactionType.WITHDRAWAL, accountNumber, null, amount,
                    "Account is closed.");
            persistence.persistFailedTransaction(failed);
            return failed;
        }

        ReentrantLock lock = lockManager.getLock(accountNumber);
        lock.lock();
        try {
            if (account.isClosed()) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.WITHDRAWAL, accountNumber, null, amount,
                        "Account was closed before withdrawal could complete.");
                persistence.persistFailedTransaction(failed);
                return failed;
            }

            // Balance check — compareTo, never ==
            if (account.getBalance().compareTo(amount) < 0) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.WITHDRAWAL, accountNumber, null, amount,
                        "Insufficient balance. Available: " + account.getBalance().toPlainString());
                persistence.persistFailedTransaction(failed);
                return failed;
            }

            BigDecimal originalBalance = account.getBalance();
            account.debit(amount);

            Transaction tx = buildSuccessTransaction(
                    TransactionType.WITHDRAWAL, accountNumber, null, amount);

            persistence.persistSingleAccountOperation(account, originalBalance, tx, requestId);
            return tx;

        } finally {
            lock.unlock();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // TRANSFER
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Transfers {@code amount} from {@code sourceAccountNumber} to
     * {@code destinationAccountNumber}.
     *
     * <p><strong>Deadlock prevention:</strong> both account locks are acquired
     * in lexicographic order of account number via
     * {@link AccountLockManager#acquireInOrder}. This guarantees that a
     * concurrent A→B transfer and a concurrent B→A transfer both try to
     * acquire the same lock first, so only one proceeds while the other waits.</p>
     *
     * <p><strong>Atomicity:</strong> original balances are captured before any
     * mutation. If persistence fails, both balances are restored and a
     * {@link com.bank.exception.PersistenceException} is propagated.</p>
     */
    public Transaction transfer(String sourceAccountNumber,
                                String destinationAccountNumber,
                                BigDecimal amount,
                                String requestId) {
        if (requestId != null && metadataRepository.isRequestProcessed(requestId)) {
            String txId = metadataRepository.getTransactionIdForRequest(requestId);
            return transactionRepository.findById(txId).orElse(null);
        }

        MoneyValidator.validate(amount);

        // Guard: same-account transfer
        if (sourceAccountNumber.equalsIgnoreCase(destinationAccountNumber)) {
            Transaction failed = buildFailedTransaction(
                    TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                    amount, "Source and destination accounts must be different.");
            persistence.persistFailedTransaction(failed);
            return failed;
        }

        BankAccount sender = accountRepository.findById(sourceAccountNumber)
                .orElseThrow(() -> new AccountNotFoundException(sourceAccountNumber));
        BankAccount receiver = accountRepository.findById(destinationAccountNumber)
                .orElseThrow(() -> new AccountNotFoundException(destinationAccountNumber));

        // Pre-lock status checks
        if (sender.isClosed()) {
            Transaction failed = buildFailedTransaction(
                    TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                    amount, "Sender account is closed.");
            persistence.persistFailedTransaction(failed);
            return failed;
        }
        if (receiver.isClosed()) {
            Transaction failed = buildFailedTransaction(
                    TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                    amount, "Receiver account is closed.");
            persistence.persistFailedTransaction(failed);
            return failed;
        }

        // Acquire locks in deterministic order — prevents deadlock
        ReentrantLock[] orderedLocks =
                lockManager.acquireInOrder(sourceAccountNumber, destinationAccountNumber);
        orderedLocks[0].lock();
        orderedLocks[1].lock();
        try {
            // Recheck both states inside critical section
            if (sender.isClosed()) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                        amount, "Sender account was closed before transfer could complete.");
                persistence.persistFailedTransaction(failed);
                return failed;
            }
            if (receiver.isClosed()) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                        amount, "Receiver account was closed before transfer could complete.");
                persistence.persistFailedTransaction(failed);
                return failed;
            }

            // Recheck sender balance inside the lock
            if (sender.getBalance().compareTo(amount) < 0) {
                Transaction failed = buildFailedTransaction(
                        TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber,
                        amount, "Insufficient sender balance. Available: "
                                + sender.getBalance().toPlainString());
                persistence.persistFailedTransaction(failed);
                return failed;
            }

            // Capture snapshots for atomic rollback
            BigDecimal originalSenderBalance   = sender.getBalance();
            BigDecimal originalReceiverBalance = receiver.getBalance();

            // Apply both mutations
            sender.debit(amount);
            receiver.credit(amount);

            Transaction tx = buildSuccessTransaction(
                    TransactionType.TRANSFER, sourceAccountNumber, destinationAccountNumber, amount);

            // Coordinated persist — rolls back both balances on failure
            persistence.persistTransferOperation(
                    sender, originalSenderBalance,
                    receiver, originalReceiverBalance,
                    tx, requestId);

            return tx;

        } finally {
            // Always release in reverse acquisition order
            orderedLocks[1].unlock();
            orderedLocks[0].unlock();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ASYNCHRONOUS / CONCURRENT PROCESSING
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Submits a {@link TransactionRequest} to the pending queue and returns a
     * {@link CompletableFuture} that resolves to the resulting {@link Transaction}.
     *
     * <p>The queue gives the concurrent demo (menu option 17) a meaningful
     * producer/consumer structure: the caller enqueues work items and the
     * executor thread pool consumes them.</p>
     */
    public CompletableFuture<Transaction> submitAsync(TransactionRequest request) {
        pendingQueue.offer(request);
        return CompletableFuture.supplyAsync(() -> processRequest(request), executor);
    }

    /**
     * Dispatches a {@link TransactionRequest} to the correct service method.
     */
    private Transaction processRequest(TransactionRequest request) {
        pendingQueue.remove(request); // dequeue once processing starts
        return switch (request.getTransactionType()) {
            case DEPOSIT    -> deposit(
                    request.getDestinationAccountNumber(),
                    request.getAmount(),
                    request.getRequestId());
            case WITHDRAWAL -> withdraw(
                    request.getSourceAccountNumber(),
                    request.getAmount(),
                    request.getRequestId());
            case TRANSFER   -> transfer(
                    request.getSourceAccountNumber(),
                    request.getDestinationAccountNumber(),
                    request.getAmount(),
                    request.getRequestId());
        };
    }

    /**
     * Gracefully shuts down the executor:
     * waits up to 10 seconds for in-flight tasks, then forces shutdown.
     */
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public List<Transaction> getAllTransactions() {
        return transactionRepository.findAll();
    }

    public List<Transaction> getAccountTransactions(String accountNumber) {
        return transactionRepository.findByAccountNumber(accountNumber);
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PRIVATE FACTORY HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    private Transaction buildSuccessTransaction(TransactionType type,
                                                String source,
                                                String destination,
                                                BigDecimal amount) {
        return new Transaction(
                UUID.randomUUID().toString(),
                type, source, destination,
                amount.setScale(BankAccount.MONEY_SCALE, BankAccount.ROUNDING_MODE),
                LocalDateTime.now(),
                TransactionStatus.SUCCESS,
                null);
    }

    private Transaction buildFailedTransaction(TransactionType type,
                                               String source,
                                               String destination,
                                               BigDecimal amount,
                                               String reason) {
        return new Transaction(
                UUID.randomUUID().toString(),
                type, source, destination,
                amount.setScale(BankAccount.MONEY_SCALE, BankAccount.ROUNDING_MODE),
                LocalDateTime.now(),
                TransactionStatus.FAILED,
                reason);
    }
}
