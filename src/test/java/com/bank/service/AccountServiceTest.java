package com.bank.service;

import com.bank.exception.AccountClosedException;
import com.bank.exception.DuplicateAccountException;
import com.bank.exception.InvalidTransferException;
import com.bank.model.BankAccount;
import com.bank.model.enums.AccountStatus;
import com.bank.model.enums.AccountType;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.repository.MetadataRepository;
import com.bank.util.AccountLockManager;
import com.bank.util.IdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("AccountService Tests")
class AccountServiceTest {

    @TempDir
    Path tempDir;

    private AccountService  accountService;
    private CustomerService customerService;

    @BeforeEach
    void setUp() throws Exception {
        Path custFile = tempDir.resolve("customers.json");
        Path accFile  = tempDir.resolve("accounts.json");
        Path metaFile = tempDir.resolve("metadata.json");

        Files.writeString(custFile, "[]");
        Files.writeString(accFile,  "[]");
        Files.writeString(metaFile, "{}");

        CustomerRepository customerRepo = new CustomerRepository(custFile);
        AccountRepository  accountRepo  = new AccountRepository(accFile);
        MetadataRepository metaRepo     = new MetadataRepository(metaFile);

        customerRepo.load();
        accountRepo.load();
        metaRepo.load();

        IdGenerator        idGen   = new IdGenerator(metaRepo.getMetadata());
        AccountLockManager locks   = new AccountLockManager();

        customerService = new CustomerService(customerRepo, accountRepo);
        accountService  = new AccountService(accountRepo, customerRepo, metaRepo, idGen, locks);

        // Register a test customer
        customerService.addCustomer("CUS001", "Test User",
                "test@example.com", "9876543210");
    }

    @Test
    @DisplayName("Should open a SAVINGS account for an existing customer")
    void openAccount_ValidCustomer_Savings_Succeeds() {
        BankAccount account = accountService.openAccount("CUS001", AccountType.SAVINGS);

        assertNotNull(account);
        assertEquals(AccountType.SAVINGS, account.getAccountType());
        assertEquals(AccountStatus.ACTIVE, account.getAccountStatus());
        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
        assertTrue(account.getAccountNumber().startsWith("SAV"));
    }

    @Test
    @DisplayName("Should open a CURRENT account for an existing customer")
    void openAccount_ValidCustomer_Current_Succeeds() {
        BankAccount account = accountService.openAccount("CUS001", AccountType.CURRENT);

        assertNotNull(account);
        assertEquals(AccountType.CURRENT, account.getAccountType());
        assertTrue(account.getAccountNumber().startsWith("CUR"));
    }

    @Test
    @DisplayName("Account numbers should be unique across multiple openings")
    void openAccount_MultipleAccounts_UniqueNumbers() {
        BankAccount a1 = accountService.openAccount("CUS001", AccountType.SAVINGS);
        BankAccount a2 = accountService.openAccount("CUS001", AccountType.SAVINGS);
        BankAccount a3 = accountService.openAccount("CUS001", AccountType.CURRENT);

        assertNotEquals(a1.getAccountNumber(), a2.getAccountNumber());
        assertNotEquals(a1.getAccountNumber(), a3.getAccountNumber());
        assertNotEquals(a2.getAccountNumber(), a3.getAccountNumber());
    }

    @Test
    @DisplayName("Should reject account opening for non-existent customer")
    void openAccount_NonExistentCustomer_ThrowsCustomerNotFoundException() {
        assertThrows(com.bank.exception.CustomerNotFoundException.class, () ->
                accountService.openAccount("CUS999", AccountType.SAVINGS));
    }

    @Test
    @DisplayName("Should close an account with zero balance")
    void closeAccount_ZeroBalance_Succeeds() {
        BankAccount account = accountService.openAccount("CUS001", AccountType.SAVINGS);
        String accountNumber = account.getAccountNumber();

        accountService.closeAccount(accountNumber);

        BankAccount closed = accountService.findByAccountNumber(accountNumber);
        assertEquals(AccountStatus.CLOSED, closed.getAccountStatus());
    }

    @Test
    @DisplayName("Should reject closing account with non-zero balance")
    void closeAccount_NonZeroBalance_ThrowsInvalidTransferException() throws Exception {
        BankAccount account = accountService.openAccount("CUS001", AccountType.SAVINGS);

        // Manually credit balance to simulate a deposit
        account.credit(new BigDecimal("100.00"));

        assertThrows(InvalidTransferException.class, () ->
                accountService.closeAccount(account.getAccountNumber()));
    }

    @Test
    @DisplayName("Should reject closing an already-closed account")
    void closeAccount_AlreadyClosed_ThrowsAccountClosedException() {
        BankAccount account = accountService.openAccount("CUS001", AccountType.SAVINGS);
        accountService.closeAccount(account.getAccountNumber());

        assertThrows(AccountClosedException.class, () ->
                accountService.closeAccount(account.getAccountNumber()));
    }
}
