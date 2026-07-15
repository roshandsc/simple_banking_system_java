package com.bank;

import com.bank.exception.BankingException;
import com.bank.exception.PersistenceException;
import com.bank.model.BankAccount;
import com.bank.model.Customer;
import com.bank.model.Transaction;
import com.bank.model.TransactionRequest;
import com.bank.model.enums.AccountType;
import com.bank.model.enums.TransactionStatus;
import com.bank.model.enums.TransactionType;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.repository.MetadataRepository;
import com.bank.repository.TransactionRepository;
import com.bank.service.AccountService;
import com.bank.service.CustomerService;
import com.bank.service.ReportService;
import com.bank.service.TransactionQueryService;
import com.bank.service.TransactionService;
import com.bank.util.AccountLockManager;
import com.bank.util.ConsoleInput;
import com.bank.util.IdGenerator;
import com.bank.util.PersistenceCoordinator;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;

/**
 * Application entry point and console menu driver.
 *
 * <p>This class is responsible for:
 * <ul>
 *   <li>Bootstrapping all repositories, services, and utilities.</li>
 *   <li>Presenting the interactive console menu.</li>
 *   <li>Reading user input and dispatching to appropriate services.</li>
 *   <li>Displaying results and handling user-facing exceptions.</li>
 * </ul>
 * </p>
 *
 * <p><strong>Design rule:</strong> No banking business logic lives here.
 * Main.java is the I/O shell; all decisions belong in the service layer.</p>
 */
public class Main {

    // ── DB directory and file paths ─────────────────────────────────────────
    private static final String DB_DIR             = "db";
    private static final String CUSTOMERS_FILE     = "customers.json";
    private static final String ACCOUNTS_FILE      = "accounts.json";
    private static final String TRANSACTIONS_FILE  = "transactions.json";
    private static final String METADATA_FILE      = "metadata.json";

    // ── Shared application state ────────────────────────────────────────────
    private final CustomerRepository    customerRepository;
    private final AccountRepository     accountRepository;
    private final TransactionRepository transactionRepository;
    private final MetadataRepository    metadataRepository;
    private final AccountLockManager    lockManager;
    private final IdGenerator           idGenerator;
    private final CustomerService       customerService;
    private final AccountService        accountService;
    private final TransactionService    transactionService;
    private final TransactionQueryService queryService;
    private final ReportService         reportService;
    private final PersistenceCoordinator persistence;
    private final Scanner               scanner;

    private Main(Path dbDir) {
        Path customersPath    = dbDir.resolve(CUSTOMERS_FILE);
        Path accountsPath     = dbDir.resolve(ACCOUNTS_FILE);
        Path transactionsPath = dbDir.resolve(TRANSACTIONS_FILE);
        Path metadataPath     = dbDir.resolve(METADATA_FILE);

        // Repositories
        this.customerRepository    = new CustomerRepository(customersPath);
        this.accountRepository     = new AccountRepository(accountsPath);
        this.transactionRepository = new TransactionRepository(transactionsPath);
        this.metadataRepository    = new MetadataRepository(metadataPath);

        // Load from disk
        customerRepository.load();
        accountRepository.load();
        transactionRepository.load();
        metadataRepository.load();

        // Utilities
        this.idGenerator = new IdGenerator(metadataRepository.getMetadata());
        this.lockManager = new AccountLockManager();
        lockManager.initializeFor(
                accountRepository.findAll().stream()
                        .map(BankAccount::getAccountNumber)
                        .toList());

        // Persistence coordinator
        this.persistence = new PersistenceCoordinator(
                accountRepository, transactionRepository, metadataRepository);

        // Services
        this.customerService    = new CustomerService(customerRepository, accountRepository);
        this.accountService     = new AccountService(accountRepository, customerRepository,
                metadataRepository, idGenerator, lockManager);
        this.transactionService = new TransactionService(accountRepository, transactionRepository,
                metadataRepository, lockManager, persistence);
        this.queryService       = new TransactionQueryService(transactionRepository);
        this.reportService      = new ReportService(customerRepository, accountRepository,
                transactionRepository, queryService);

        this.scanner = new Scanner(System.in);
    }

    // ═══════════════════════════════════════════════════════════════════════
    // BOOTSTRAP
    // ═══════════════════════════════════════════════════════════════════════

    public static void main(String[] args) {
        Path dbDir = Paths.get(DB_DIR);
        try {
            // Create db directory and required JSON files if missing
            Files.createDirectories(dbDir);
            initFileIfMissing(dbDir.resolve(CUSTOMERS_FILE));
            initFileIfMissing(dbDir.resolve(ACCOUNTS_FILE));
            initFileIfMissing(dbDir.resolve(TRANSACTIONS_FILE));
            initFileIfMissing(dbDir.resolve(METADATA_FILE));
        } catch (Exception e) {
            System.err.println("FATAL: Could not initialize db directory: " + e.getMessage());
            System.exit(1);
        }

        Main app = new Main(dbDir);

        printBanner();
        app.runMenuLoop();
    }

    private static void initFileIfMissing(Path path) throws Exception {
        if (!Files.exists(path)) {
            // Determine correct empty content based on file type
            String emptyContent = path.getFileName().toString().equals(METADATA_FILE)
                    ? "{}" : "[]";
            Files.writeString(path, emptyContent);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // MAIN MENU LOOP
    // ═══════════════════════════════════════════════════════════════════════

    private void runMenuLoop() {
        boolean running = true;
        while (running) {
            printMenu();
            int choice = ConsoleInput.readInt("  Enter choice: ", 1, 19, scanner);

            // Switch expression — returns whether to continue
            running = switch (choice) {
                case 1  -> { handleAddCustomer();               yield true; }
                case 2  -> { handleViewCustomers();             yield true; }
                case 3  -> { handleSearchCustomer();            yield true; }
                case 4  -> { handleViewCustomerAccounts();      yield true; }
                case 5  -> { handleOpenAccount();               yield true; }
                case 6  -> { handleViewAccount();               yield true; }
                case 7  -> { handleViewBalance();               yield true; }
                case 8  -> { handleCloseAccount();              yield true; }
                case 9  -> { handleDeposit();                   yield true; }
                case 10 -> { handleWithdraw();                  yield true; }
                case 11 -> { handleTransfer();                  yield true; }
                case 12 -> { handleViewAllTransactions();       yield true; }
                case 13 -> { handleViewAccountTransactions();   yield true; }
                case 14 -> { handleSearchTransaction();         yield true; }
                case 15 -> { handleFilterTransactions();        yield true; }
                case 16 -> { handleGenerateReport();            yield true; }
                case 17 -> { handleConcurrentDemo();            yield true; }
                case 18 -> { handleSaveData();                  yield true; }
                case 19 -> { handleExit();                      yield false; }
                default -> true; // unreachable but required by compiler
            };

            if (running) {
                ConsoleInput.pressEnterToContinue(scanner);
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // MENU HANDLERS
    // ═══════════════════════════════════════════════════════════════════════

    private void handleAddCustomer() {
        printSectionHeader("ADD CUSTOMER");
        try {
            String id    = ConsoleInput.readRequiredString("  Customer ID (e.g. CUS001) : ", scanner).toUpperCase();
            String name  = ConsoleInput.readRequiredString("  Full name                 : ", scanner);
            String email = ConsoleInput.readRequiredString("  Email address             : ", scanner);
            String phone = ConsoleInput.readRequiredString("  Phone number              : ", scanner);

            Customer customer = customerService.addCustomer(id, name, email, phone);
            System.out.println("\n  ✓ Customer registered successfully:");
            printCustomer(customer);
        } catch (BankingException | IllegalArgumentException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleViewCustomers() {
        printSectionHeader("ALL CUSTOMERS");
        List<Customer> customers = customerService.getAllCustomers();
        if (customers.isEmpty()) {
            System.out.println("  (No customers registered)");
            return;
        }
        customers.forEach(this::printCustomer);
        System.out.printf("%n  Total: %d customer(s)%n", customers.size());
    }

    private void handleSearchCustomer() {
        printSectionHeader("SEARCH CUSTOMER");
        String query = ConsoleInput.readRequiredString("  Enter name or ID to search: ", scanner);

        // Try by ID first
        Optional<Customer> byId = customerService.findOptionalById(query.toUpperCase());
        if (byId.isPresent()) {
            printCustomer(byId.get());
            return;
        }

        // Fall back to name search
        List<Customer> byName = customerService.findByName(query);
        if (byName.isEmpty()) {
            System.out.println("  No customers found matching: " + query);
        } else {
            byName.forEach(this::printCustomer);
        }
    }

    private void handleViewCustomerAccounts() {
        printSectionHeader("CUSTOMER ACCOUNTS");
        String customerId = ConsoleInput.readRequiredString("  Customer ID: ", scanner).toUpperCase();
        try {
            List<BankAccount> accounts = customerService.getCustomerAccounts(customerId);
            if (accounts.isEmpty()) {
                System.out.println("  (No accounts found for " + customerId + ")");
            } else {
                accounts.forEach(this::printAccount);
            }
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleOpenAccount() {
        printSectionHeader("OPEN ACCOUNT");
        try {
            String customerId = ConsoleInput.readRequiredString("  Customer ID       : ", scanner).toUpperCase();
            System.out.println("  Account type: 1 = SAVINGS  2 = CURRENT");
            int typeChoice = ConsoleInput.readInt("  Select type       : ", 1, 2, scanner);
            AccountType type = typeChoice == 1 ? AccountType.SAVINGS : AccountType.CURRENT;

            BankAccount account = accountService.openAccount(customerId, type);
            System.out.println("\n  ✓ Account opened successfully:");
            printAccount(account);
        } catch (BankingException | IllegalArgumentException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleViewAccount() {
        printSectionHeader("VIEW ACCOUNT");
        String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
        try {
            BankAccount account = accountService.findByAccountNumber(accountNumber);
            printAccount(account);
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleViewBalance() {
        printSectionHeader("VIEW BALANCE");
        String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
        try {
            BankAccount account = accountService.findByAccountNumber(accountNumber);
            System.out.printf("%n  Account : %s  (%s)%n", account.getAccountNumber(), account.getAccountType());
            System.out.printf("  Status  : %s%n", account.getAccountStatus());
            System.out.printf("  Balance : ₹ %,.2f%n%n", account.getBalance());
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleCloseAccount() {
        printSectionHeader("CLOSE ACCOUNT");
        String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
        try {
            accountService.closeAccount(accountNumber);
            System.out.println("\n  ✓ Account " + accountNumber + " has been closed.");
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleDeposit() {
        printSectionHeader("DEPOSIT MONEY");
        try {
            String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
            BigDecimal amount    = ConsoleInput.readMoney("  Amount        : ₹ ", scanner);

            Transaction tx = transactionService.deposit(accountNumber, amount, null);
            printTransactionResult(tx);
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleWithdraw() {
        printSectionHeader("WITHDRAW MONEY");
        try {
            String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
            BigDecimal amount    = ConsoleInput.readMoney("  Amount        : ₹ ", scanner);

            Transaction tx = transactionService.withdraw(accountNumber, amount, null);
            printTransactionResult(tx);
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleTransfer() {
        printSectionHeader("TRANSFER MONEY");
        try {
            String sourceAccount = ConsoleInput.readRequiredString("  From account  : ", scanner).toUpperCase();
            String destAccount   = ConsoleInput.readRequiredString("  To account    : ", scanner).toUpperCase();
            BigDecimal amount    = ConsoleInput.readMoney("  Amount        : ₹ ", scanner);

            Transaction tx = transactionService.transfer(sourceAccount, destAccount, amount, null);
            printTransactionResult(tx);
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleViewAllTransactions() {
        printSectionHeader("ALL TRANSACTIONS");
        List<Transaction> transactions = queryService.sortedByDateDesc();
        if (transactions.isEmpty()) {
            System.out.println("  (No transactions recorded)");
            return;
        }
        transactions.forEach(this::printTransaction);
        System.out.printf("%n  Total: %d transaction(s)%n", transactions.size());
    }

    private void handleViewAccountTransactions() {
        printSectionHeader("ACCOUNT TRANSACTIONS");
        String accountNumber = ConsoleInput.readRequiredString("  Account number: ", scanner).toUpperCase();
        try {
            accountService.findByAccountNumber(accountNumber); // validate existence
            List<Transaction> transactions = transactionService.getAccountTransactions(accountNumber);
            if (transactions.isEmpty()) {
                System.out.println("  (No transactions for account " + accountNumber + ")");
            } else {
                transactions.forEach(this::printTransaction);
            }
        } catch (BankingException e) {
            System.out.println("\n  ✗ " + e.getMessage());
        }
    }

    private void handleSearchTransaction() {
        printSectionHeader("SEARCH TRANSACTION");
        String txId = ConsoleInput.readRequiredString("  Transaction ID (or partial): ", scanner);
        List<Transaction> all = transactionService.getAllTransactions();
        List<Transaction> found = all.stream()
                .filter(tx -> tx.transactionId().toLowerCase().contains(txId.toLowerCase()))
                .toList();
        if (found.isEmpty()) {
            System.out.println("  No transactions found matching: " + txId);
        } else {
            found.forEach(this::printTransaction);
        }
    }

    private void handleFilterTransactions() {
        printSectionHeader("FILTER TRANSACTIONS");
        System.out.println("""
                  Filter options:
                    1. By status  (SUCCESS / FAILED)
                    2. By type    (DEPOSIT / WITHDRAWAL / TRANSFER)
                    3. Amount above threshold
                    4. Sort by amount descending
                    5. Sort by date descending
                    6. Top 5 largest successful transactions
                    7. Transactions per day
                """);
        int choice = ConsoleInput.readInt("  Select filter: ", 1, 7, scanner);
        List<Transaction> result = new ArrayList<>();

        switch (choice) {
            case 1 -> {
                System.out.println("  1. SUCCESS   2. FAILED");
                int s = ConsoleInput.readInt("  Select: ", 1, 2, scanner);
                result = s == 1 ? queryService.getSuccessful() : queryService.getFailed();
            }
            case 2 -> {
                System.out.println("  1. DEPOSIT  2. WITHDRAWAL  3. TRANSFER");
                int t = ConsoleInput.readInt("  Select: ", 1, 3, scanner);
                result = switch (t) {
                    case 1 -> queryService.getDeposits();
                    case 2 -> queryService.getWithdrawals();
                    default -> queryService.getTransfers();
                };
            }
            case 3 -> {
                BigDecimal threshold = ConsoleInput.readMoney("  Minimum amount: ₹ ", scanner);
                result = queryService.getAboveAmount(threshold);
            }
            case 4 -> result = queryService.sortedByAmountDesc();
            case 5 -> result = queryService.sortedByDateDesc();
            case 6 -> result = queryService.topFiveLargestSuccessful();
            case 7 -> {
                Map<LocalDate, Long> perDay = queryService.transactionsPerDay();
                if (perDay.isEmpty()) {
                    System.out.println("\n  (No transactions recorded)");
                } else {
                    System.out.println();
                    perDay.entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .forEach(e -> System.out.printf("  %s : %d transaction(s)%n",
                                    e.getKey(), e.getValue()));
                }
                return;
            }
        }

        if (result.isEmpty()) {
            System.out.println("\n  (No transactions match the selected filter)");
        } else {
            result.forEach(this::printTransaction);
            System.out.printf("%n  Found: %d transaction(s)%n", result.size());
        }
    }

    private void handleGenerateReport() {
        printSectionHeader("BANKING REPORT");
        System.out.println(reportService.generateReport());
    }

    private void handleConcurrentDemo() {
        printSectionHeader("CONCURRENT TRANSACTION DEMO");

        List<BankAccount> accounts = accountService.getAllAccounts().stream()
                .filter(BankAccount::isActive)
                .toList();

        if (accounts.size() < 2) {
            System.out.println("  ✗ At least 2 active accounts are required for the concurrent demo.");
            System.out.println("    Please create customers and accounts first.");
            return;
        }

        String acc1 = accounts.get(0).getAccountNumber();
        String acc2 = accounts.get(1).getAccountNumber();

        System.out.printf("%n  Accounts selected for demo:%n");
        System.out.printf("    Account A: %s  (balance: ₹ %,.2f)%n",
                acc1, accounts.get(0).getBalance());
        System.out.printf("    Account B: %s  (balance: ₹ %,.2f)%n",
                acc2, accounts.get(1).getBalance());
        System.out.println();
        System.out.println("  Submitting 6 concurrent transactions:");
        System.out.println("    1. Deposit  ₹1000 → A");
        System.out.println("    2. Deposit  ₹2000 → B");
        System.out.println("    3. Transfer ₹500  A → B");
        System.out.println("    4. Transfer ₹300  B → A");
        System.out.println("    5. Withdraw ₹200  from A");
        System.out.println("    6. Withdraw ₹400  from B");
        System.out.println();

        List<TransactionRequest> requests = List.of(
                new TransactionRequest(TransactionType.DEPOSIT,  null, acc1, new BigDecimal("1000.00")),
                new TransactionRequest(TransactionType.DEPOSIT,  null, acc2, new BigDecimal("2000.00")),
                new TransactionRequest(TransactionType.TRANSFER, acc1, acc2, new BigDecimal("500.00")),
                new TransactionRequest(TransactionType.TRANSFER, acc2, acc1, new BigDecimal("300.00")),
                new TransactionRequest(TransactionType.WITHDRAWAL, acc1, null, new BigDecimal("200.00")),
                new TransactionRequest(TransactionType.WITHDRAWAL, acc2, null, new BigDecimal("400.00"))
        );

        // Submit all concurrently and wait for all to complete
        List<CompletableFuture<Transaction>> futures = requests.stream()
                .map(transactionService::submitAsync)
                .toList();

        CompletableFuture<Void> all = CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0]));

        try {
            all.join(); // blocks until all 6 complete
        } catch (Exception e) {
            System.out.println("  ✗ Concurrent processing error: " + e.getMessage());
        }

        System.out.println("  Results:");
        for (int i = 0; i < futures.size(); i++) {
            Transaction tx = futures.get(i).join();
            String statusMark = tx.isSuccessful() ? "✓" : "✗";
            System.out.printf("    %s [%d] %s %s — Status: %s%n",
                    statusMark, i + 1,
                    tx.transactionType(),
                    tx.amount().toPlainString(),
                    tx.transactionStatus());
            if (tx.isFailed()) {
                System.out.println("        Reason: " + tx.failureReason());
            }
        }

        System.out.println("\n  Post-demo balances:");
        accounts.stream()
                .filter(a -> a.getAccountNumber().equals(acc1)
                          || a.getAccountNumber().equals(acc2))
                .forEach(a -> {
                    // Reload current balance from repository (in-memory is current)
                    BankAccount current = accountService.findByAccountNumber(a.getAccountNumber());
                    System.out.printf("    %s: ₹ %,.2f%n",
                            current.getAccountNumber(), current.getBalance());
                });
    }

    private void handleSaveData() {
        printSectionHeader("SAVE DATA");
        try {
            persistence.flushAll();
            System.out.println("  ✓ All data flushed to storage successfully.");
            System.out.println("    Note: Successful transactions persist automatically.");
            System.out.println("    This option is an explicit manual backup flush.");
        } catch (PersistenceException e) {
            System.out.println("  ✗ Save failed: " + e.getMessage());
        }
    }

    private void handleExit() {
        printSectionHeader("SHUTDOWN");
        System.out.println("  Stopping transaction processing...");
        transactionService.shutdown();

        System.out.println("  Flushing data to storage...");
        try {
            persistence.flushAll();
            System.out.println("  ✓ Data saved.");
        } catch (PersistenceException e) {
            System.err.println("  ✗ Final save failed: " + e.getMessage());
        }

        System.out.println("""

                  ╔══════════════════════════════════════════╗
                  ║  Thank you for using the Banking System  ║
                  ║  Goodbye!                                ║
                  ╚══════════════════════════════════════════╝
                """);
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DISPLAY HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    private static void printBanner() {
        System.out.println("""
                ╔══════════════════════════════════════════════════════════╗
                ║       Simple Banking Transaction Management System       ║
                ║              Core Java 17  |  File-Backed JSON           ║
                ╚══════════════════════════════════════════════════════════╝
                """);
    }

    private static void printMenu() {
        System.out.println("""

                ┌─────────────────────────────────────────────────────────┐
                │                        MAIN MENU                        │
                ├──────────────────────────┬──────────────────────────────┤
                │  CUSTOMER                │  TRANSACTIONS                │
                │   1. Add Customer        │   9. Deposit Money           │
                │   2. View Customers      │  10. Withdraw Money          │
                │   3. Search Customer     │  11. Transfer Money          │
                │   4. Customer Accounts   │  12. View All Transactions   │
                │                          │  13. Account Transactions    │
                │  ACCOUNTS                │  14. Search Transaction      │
                │   5. Open Account        │  15. Filter Transactions     │
                │   6. View Account        │                              │
                │   7. View Balance        │  REPORTS & TOOLS             │
                │   8. Close Account       │  16. Banking Reports         │
                │                          │  17. Concurrent Demo         │
                │                          │  18. Save Data               │
                │                          │  19. Exit                    │
                └──────────────────────────┴──────────────────────────────┘""");
    }

    private static void printSectionHeader(String title) {
        System.out.printf("%n  ── %s %s%n%n", title,
                "─".repeat(Math.max(0, 52 - title.length())));
    }

    private void printCustomer(Customer c) {
        System.out.printf("  [%s] %s | %s | %s%n",
                c.customerId(), c.name(), c.email(), c.phoneNumber());
    }

    private void printAccount(BankAccount a) {
        System.out.printf("  [%s] %s | Customer: %s | Balance: ₹ %,.2f | Status: %s | Created: %s%n",
                a.getAccountNumber(), a.getAccountType(), a.getCustomerId(),
                a.getBalance(), a.getAccountStatus(),
                a.getCreatedDate().toLocalDate());
    }

    private void printTransaction(Transaction tx) {
        String src  = tx.sourceAccountNumber()      != null ? tx.sourceAccountNumber()      : "—";
        String dest = tx.destinationAccountNumber() != null ? tx.destinationAccountNumber() : "—";
        String mark = tx.isSuccessful() ? "✓" : "✗";
        System.out.printf("  %s [%s...] %s ₹%,.2f  %s → %s  %s%n",
                mark, tx.transactionId().substring(0, 8),
                String.format("%-11s", tx.transactionType()),
                tx.amount(), src, dest,
                tx.transactionDateTime().toString().replace("T", " ").substring(0, 19));
        if (tx.isFailed() && tx.failureReason() != null) {
            System.out.println("    └─ Reason: " + tx.failureReason());
        }
    }

    private void printTransactionResult(Transaction tx) {
        if (tx.isSuccessful()) {
            System.out.println("\n  ✓ Transaction SUCCESSFUL");
        } else {
            System.out.println("\n  ✗ Transaction FAILED: " + tx.failureReason());
        }
        System.out.println("  Transaction ID : " + tx.transactionId());
        System.out.printf("  Amount         : ₹ %,.2f%n", tx.amount());
        System.out.println("  Time           : " + tx.transactionDateTime()
                .toString().replace("T", " ").substring(0, 19));
    }
}
