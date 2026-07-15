package com.bank.util;

import com.bank.exception.PersistenceException;
import com.bank.model.BankAccount;
import com.bank.model.Transaction;
import com.bank.repository.AccountRepository;
import com.bank.repository.MetadataRepository;
import com.bank.repository.TransactionRepository;

import java.math.BigDecimal;
import java.util.List;

/**
 * Coordinates multi-file persistence for critical banking operations.
 *
 * <p>
 * <strong>Technical Debt Acknowledgement:</strong><br>
 * JSON files are not a transactional database. There is no WAL (write-ahead log),
 * no two-phase commit, and no atomic multi-file update. This coordinator
 * implements the strongest consistency mechanism possible within a single-JVM,
 * file-based constraint:
 * <ol>
 *   <li>In-memory state is mutated inside the account-level lock.</li>
 *   <li>Persistence is attempted immediately after the mutation.</li>
 *   <li>If persistence fails, the in-memory state is rolled back to its
 *       pre-mutation snapshot.</li>
 * </ol>
 * A partial write (accounts.json written, transactions.json not yet) is still
 * possible if the JVM crashes between the two writes. A production system would
 * use a database or a proper WAL file to handle this. This limitation is
 * explicitly documented in the README.
 * </p>
 */
public final class PersistenceCoordinator {

    private final AccountRepository     accountRepository;
    private final TransactionRepository transactionRepository;
    private final MetadataRepository    metadataRepository;

    public PersistenceCoordinator(
            AccountRepository     accountRepository,
            TransactionRepository transactionRepository,
            MetadataRepository    metadataRepository
    ) {
        this.accountRepository     = accountRepository;
        this.transactionRepository = transactionRepository;
        this.metadataRepository    = metadataRepository;
    }

    /**
     * Persists a single account update and its associated transaction atomically
     * from the application's perspective.
     *
     * <p>If account persistence succeeds but transaction persistence fails,
     * the in-memory balance is rolled back to {@code originalBalance} and a
     * {@link PersistenceException} is thrown. The account JSON may be inconsistent
     * with the transaction JSON until the next successful operation — this is the
     * known limitation.</p>
     *
     * @param account         the account whose balance was modified
     * @param originalBalance the balance before mutation (for rollback)
     * @param transaction     the transaction record to persist
     * @param requestId       idempotency request key; may be null if not applicable
     */
    public void persistSingleAccountOperation(
            BankAccount account,
            BigDecimal  originalBalance,
            Transaction transaction,
            String      requestId
    ) {
        try {
            accountRepository.update(account);
        } catch (Exception e) {
            // Rollback in-memory state — account has not been persisted yet
            account.restoreBalance(originalBalance);
            throw new PersistenceException("Failed to persist account update for "
                    + account.getAccountNumber(), e);
        }

        try {
            transactionRepository.save(transaction);
        } catch (Exception e) {
            // Account file is written; transaction file is not.
            // Rollback in-memory balance and attempt to re-persist account.
            account.restoreBalance(originalBalance);
            try {
                accountRepository.update(account);
            } catch (Exception rollbackEx) {
                // Both persist and rollback failed — log for diagnostics
                System.err.println("[CRITICAL] Rollback persistence failed for "
                        + account.getAccountNumber() + ": " + rollbackEx.getMessage());
            }
            throw new PersistenceException("Failed to persist transaction record.", e);
        }

        // Record idempotency key after successful commit
        if (requestId != null) {
            metadataRepository.recordProcessedRequest(requestId, transaction.transactionId());
        }
    }

    /**
     * Persists a transfer operation that mutates two accounts atomically
     * from the application's perspective.
     *
     * <p>Rollback restores both {@code sender} and {@code receiver} to their
     * original balances if any persistence step fails.</p>
     */
    public void persistTransferOperation(
            BankAccount sender,
            BigDecimal  originalSenderBalance,
            BankAccount receiver,
            BigDecimal  originalReceiverBalance,
            Transaction transaction,
            String      requestId
    ) {
        try {
            accountRepository.update(sender);
            accountRepository.update(receiver);
        } catch (Exception e) {
            // Rollback both in-memory balances
            sender.restoreBalance(originalSenderBalance);
            receiver.restoreBalance(originalReceiverBalance);
            try {
                accountRepository.update(sender);
                accountRepository.update(receiver);
            } catch (Exception rollbackEx) {
                System.err.println("[CRITICAL] Transfer rollback persistence failed: "
                        + rollbackEx.getMessage());
            }
            throw new PersistenceException("Failed to persist transfer account updates.", e);
        }

        try {
            transactionRepository.save(transaction);
        } catch (Exception e) {
            // Rollback both balances
            sender.restoreBalance(originalSenderBalance);
            receiver.restoreBalance(originalReceiverBalance);
            try {
                accountRepository.update(sender);
                accountRepository.update(receiver);
            } catch (Exception rollbackEx) {
                System.err.println("[CRITICAL] Transfer rollback persistence failed after tx save: "
                        + rollbackEx.getMessage());
            }
            throw new PersistenceException("Failed to persist transfer transaction record.", e);
        }

        if (requestId != null) {
            metadataRepository.recordProcessedRequest(requestId, transaction.transactionId());
        }
    }

    /**
     * Persists only a failed transaction record (no account balance change).
     * Failures in this path are logged but not re-thrown — losing a failure
     * record is less harmful than corrupting an account balance.
     */
    public void persistFailedTransaction(Transaction failedTransaction) {
        try {
            transactionRepository.save(failedTransaction);
        } catch (Exception e) {
            System.err.println("[WARN] Could not persist failed transaction record "
                    + failedTransaction.transactionId() + ": " + e.getMessage());
        }
    }

    /** Full flush of all repositories — used by the manual Save Data menu option. */
    public void flushAll() {
        accountRepository.persist();
        transactionRepository.persist();
        metadataRepository.persist();
    }
}
