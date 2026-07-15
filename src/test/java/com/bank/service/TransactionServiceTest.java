package com.bank.service;

import com.bank.model.BankAccount;
import com.bank.model.Transaction;
import com.bank.model.TransactionRequest;
import com.bank.model.enums.AccountType;
import com.bank.model.enums.TransactionStatus;
import com.bank.model.enums.TransactionType;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.repository.MetadataRepository;
import com.bank.repository.TransactionRepository;
import com.bank.util.AccountLockManager;
import com.bank.util.IdGenerator;
import com.bank.util.PersistenceCoordinator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("TransactionService Tests")
class TransactionServiceTest {

    @TempDir
    Path tempDir;

    private TransactionService transactionService;
    private AccountService     accountService;
    private CustomerService    customerService;

    private String accountA;
    private String accountB;

    @BeforeEach
    void setUp() throws Exception {
        Path custFile = tempDir.resolve("customers.json");
        Path accFile  = tempDir.resolve("accounts.json");
        Path txFile   = tempDir.resolve("transactions.json");
        Path metaFile = tempDir.resolve("metadata.json");

        Files.writeString(custFile, "[]");
        Files.writeString(accFile,  "[]");
        Files.writeString(txFile,   "[]");
        Files.writeString(metaFile, "{}");

        CustomerRepository    customerRepo = new CustomerRepository(custFile);
        AccountRepository     accountRepo  = new AccountRepository(accFile);
        TransactionRepository txRepo       = new TransactionRepository(txFile);
        MetadataRepository    metaRepo     = new MetadataRepository(metaFile);

        customerRepo.load();
        accountRepo.load();
        txRepo.load();
        metaRepo.load();

        IdGenerator        idGen  = new IdGenerator(metaRepo.getMetadata());
        AccountLockManager locks  = new AccountLockManager();

        PersistenceCoordinator coordinator =
                new PersistenceCoordinator(accountRepo, txRepo, metaRepo);

        customerService    = new CustomerService(customerRepo, accountRepo);
        accountService     = new AccountService(accountRepo, customerRepo, metaRepo, idGen, locks);
        transactionService = new TransactionService(accountRepo, txRepo, metaRepo, locks, coordinator);

        // Seed customer and accounts
        customerService.addCustomer("CUS001", "Test User A", "a@test.com", "9876543210");
        customerService.addCustomer("CUS002", "Test User B", "b@test.com", "9876543211");

        accountA = accountService.openAccount("CUS001", AccountType.SAVINGS).getAccountNumber();
        accountB = accountService.openAccount("CUS002", AccountType.SAVINGS).getAccountNumber();
    }

    // ── DEPOSIT ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Deposit: valid amount should succeed and increase balance")
    void deposit_ValidAmount_Succeeds() {
        Transaction tx = transactionService.deposit(accountA, new BigDecimal("500.00"), null);

        assertEquals(TransactionStatus.SUCCESS, tx.transactionStatus());
        BankAccount account = accountService.findByAccountNumber(accountA);
        assertEquals(0, account.getBalance().compareTo(new BigDecimal("500.00")));
    }

    @Test
    @DisplayName("Deposit: zero amount should produce a failed transaction")
    void deposit_ZeroAmount_ThrowsInvalidTransactionAmountException() {
        assertThrows(com.bank.exception.InvalidTransactionAmountException.class, () ->
                transactionService.deposit(accountA, BigDecimal.ZERO, null));
    }

    @Test
    @DisplayName("Deposit: negative amount should throw InvalidTransactionAmountException")
    void deposit_NegativeAmount_ThrowsException() {
        assertThrows(com.bank.exception.InvalidTransactionAmountException.class, () ->
                transactionService.deposit(accountA, new BigDecimal("-100.00"), null));
    }

    @Test
    @DisplayName("Deposit: into closed account should return FAILED transaction")
    void deposit_ClosedAccount_ReturnsFailed() {
        // Close account (balance is zero)
        accountService.closeAccount(accountA);

        Transaction tx = transactionService.deposit(accountA, new BigDecimal("100.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
        assertNotNull(tx.failureReason());
        assertTrue(tx.failureReason().toLowerCase().contains("closed"));
    }

    // ── WITHDRAWAL ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Withdrawal: valid amount with sufficient balance should succeed")
    void withdraw_ValidAmount_Succeeds() {
        transactionService.deposit(accountA, new BigDecimal("1000.00"), null);

        Transaction tx = transactionService.withdraw(accountA, new BigDecimal("300.00"), null);

        assertEquals(TransactionStatus.SUCCESS, tx.transactionStatus());
        BankAccount account = accountService.findByAccountNumber(accountA);
        assertEquals(0, account.getBalance().compareTo(new BigDecimal("700.00")));
    }

    @Test
    @DisplayName("Withdrawal: insufficient balance should return FAILED transaction")
    void withdraw_InsufficientBalance_ReturnsFailed() {
        transactionService.deposit(accountA, new BigDecimal("50.00"), null);

        Transaction tx = transactionService.withdraw(accountA, new BigDecimal("200.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
        // Balance must NOT go negative
        BankAccount account = accountService.findByAccountNumber(accountA);
        assertTrue(account.getBalance().compareTo(BigDecimal.ZERO) >= 0);
    }

    @Test
    @DisplayName("Withdrawal: from closed account should return FAILED transaction")
    void withdraw_ClosedAccount_ReturnsFailed() {
        accountService.closeAccount(accountA);

        Transaction tx = transactionService.withdraw(accountA, new BigDecimal("100.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
    }

    // ── TRANSFER ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Transfer: valid transfer between active accounts should succeed")
    void transfer_Valid_Succeeds() {
        transactionService.deposit(accountA, new BigDecimal("1000.00"), null);

        Transaction tx = transactionService.transfer(accountA, accountB,
                new BigDecimal("400.00"), null);

        assertEquals(TransactionStatus.SUCCESS, tx.transactionStatus());

        BankAccount a = accountService.findByAccountNumber(accountA);
        BankAccount b = accountService.findByAccountNumber(accountB);
        assertEquals(0, a.getBalance().compareTo(new BigDecimal("600.00")));
        assertEquals(0, b.getBalance().compareTo(new BigDecimal("400.00")));
    }

    @Test
    @DisplayName("Transfer: to same account should return FAILED transaction")
    void transfer_SameAccount_ReturnsFailed() {
        transactionService.deposit(accountA, new BigDecimal("500.00"), null);

        Transaction tx = transactionService.transfer(accountA, accountA,
                new BigDecimal("100.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
    }

    @Test
    @DisplayName("Transfer: insufficient sender balance should return FAILED transaction")
    void transfer_InsufficientBalance_ReturnsFailed() {
        transactionService.deposit(accountA, new BigDecimal("50.00"), null);

        Transaction tx = transactionService.transfer(accountA, accountB,
                new BigDecimal("200.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
        // Neither account should be harmed
        BankAccount a = accountService.findByAccountNumber(accountA);
        BankAccount b = accountService.findByAccountNumber(accountB);
        assertEquals(0, a.getBalance().compareTo(new BigDecimal("50.00")));
        assertEquals(0, b.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    @DisplayName("Transfer: from closed account should return FAILED transaction")
    void transfer_ClosedSender_ReturnsFailed() {
        accountService.closeAccount(accountA);

        Transaction tx = transactionService.transfer(accountA, accountB,
                new BigDecimal("100.00"), null);

        assertEquals(TransactionStatus.FAILED, tx.transactionStatus());
    }

    // ── CONCURRENCY ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Concurrent withdrawals should not produce negative balance")
    void concurrentWithdrawals_NoNegativeBalance() throws Exception {
        // Seed £500 to account A
        transactionService.deposit(accountA, new BigDecimal("500.00"), null);

        // 10 concurrent withdrawals of £100 each — only 5 can succeed
        int concurrency = 10;
        List<CompletableFuture<Transaction>> futures = new ArrayList<>();
        for (int i = 0; i < concurrency; i++) {
            TransactionRequest req = new TransactionRequest(
                    TransactionType.WITHDRAWAL, accountA, null, new BigDecimal("100.00"));
            futures.add(transactionService.submitAsync(req));
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        // Balance must never be negative
        BankAccount a = accountService.findByAccountNumber(accountA);
        assertTrue(a.getBalance().compareTo(BigDecimal.ZERO) >= 0,
                "Balance must not be negative after concurrent withdrawals. Was: " + a.getBalance());

        // Exactly 5 should succeed and 5 should fail
        long successes = futures.stream()
                .map(CompletableFuture::join)
                .filter(Transaction::isSuccessful)
                .count();
        assertEquals(5, successes,
                "Exactly 5 of 10 concurrent £100 withdrawals from £500 should succeed");

        transactionService.shutdown();
    }

    @Test
    @DisplayName("Opposite-direction concurrent transfers (A→B and B→A) should not deadlock")
    void concurrentOppositeTransfers_NoDeadlock() throws Exception {
        // Seed both accounts
        transactionService.deposit(accountA, new BigDecimal("1000.00"), null);
        transactionService.deposit(accountB, new BigDecimal("1000.00"), null);

        // A→B and B→A simultaneously
        TransactionRequest aToB = new TransactionRequest(
                TransactionType.TRANSFER, accountA, accountB, new BigDecimal("200.00"));
        TransactionRequest bToA = new TransactionRequest(
                TransactionType.TRANSFER, accountB, accountA, new BigDecimal("200.00"));

        CompletableFuture<Transaction> f1 = transactionService.submitAsync(aToB);
        CompletableFuture<Transaction> f2 = transactionService.submitAsync(bToA);

        // Both must complete without hanging (no deadlock)
        Transaction t1 = f1.join();
        Transaction t2 = f2.join();

        assertNotNull(t1);
        assertNotNull(t2);

        // Combined balance must be conserved: 2000 total
        BankAccount a = accountService.findByAccountNumber(accountA);
        BankAccount b = accountService.findByAccountNumber(accountB);
        BigDecimal totalBalance = a.getBalance().add(b.getBalance());
        assertEquals(0, totalBalance.compareTo(new BigDecimal("2000.00")),
                "Total balance must be conserved. Was: " + totalBalance);

        transactionService.shutdown();
    }

    // ── IDEMPOTENCY ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Duplicate request ID should return original transaction, not apply twice")
    void deposit_DuplicateRequestId_Idempotent() {
        String requestId = java.util.UUID.randomUUID().toString();
        transactionService.deposit(accountA, new BigDecimal("500.00"), null);

        // First deposit with this request ID
        Transaction first = transactionService.deposit(accountA,
                new BigDecimal("100.00"), requestId);
        assertEquals(TransactionStatus.SUCCESS, first.transactionStatus());

        BigDecimal balanceAfterFirst = accountService.findByAccountNumber(accountA).getBalance();

        // Second call with the SAME request ID — should be idempotent
        Transaction second = transactionService.deposit(accountA,
                new BigDecimal("100.00"), requestId);

        assertEquals(first.transactionId(), second.transactionId(),
                "Idempotent call must return the same transaction ID");

        BigDecimal balanceAfterSecond = accountService.findByAccountNumber(accountA).getBalance();
        assertEquals(0, balanceAfterFirst.compareTo(balanceAfterSecond),
                "Balance must not change on duplicate request");
    }

    // ── PERSISTENCE RELOAD ───────────────────────────────────────────────────

    @Test
    @DisplayName("Data should survive persistence reload — balances and transaction history intact")
    void persistenceReload_DataSurvivesRestart() throws Exception {
        transactionService.deposit(accountA, new BigDecimal("750.00"), null);
        transactionService.transfer(accountA, accountB, new BigDecimal("250.00"), null);

        // Simulate application restart by creating new repositories from same files
        Path accFile  = tempDir.resolve("accounts.json");
        Path txFile   = tempDir.resolve("transactions.json");
        Path custFile = tempDir.resolve("customers.json");
        Path metaFile = tempDir.resolve("metadata.json");

        AccountRepository     reloadedAccountRepo = new AccountRepository(accFile);
        TransactionRepository reloadedTxRepo      = new TransactionRepository(txFile);
        reloadedAccountRepo.load();
        reloadedTxRepo.load();

        // Verify account balances survived reload
        BankAccount reloadedA = reloadedAccountRepo.findById(accountA).orElseThrow();
        BankAccount reloadedB = reloadedAccountRepo.findById(accountB).orElseThrow();
        assertEquals(0, reloadedA.getBalance().compareTo(new BigDecimal("500.00")),
                "Account A balance should be 500.00 after reload");
        assertEquals(0, reloadedB.getBalance().compareTo(new BigDecimal("250.00")),
                "Account B balance should be 250.00 after reload");

        // Verify transaction count survived reload
        assertEquals(2, reloadedTxRepo.count(),
                "Two successful transactions should be persisted");
    }
}
