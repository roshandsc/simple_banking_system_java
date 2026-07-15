package com.bank.service;

import com.bank.exception.DuplicateCustomerException;
import com.bank.model.Customer;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link CustomerService}.
 * Uses {@link org.junit.jupiter.api.io.TempDir} so test files are written to
 * a temporary directory — the production db/ directory is never touched.
 */
@DisplayName("CustomerService Tests")
class CustomerServiceTest {

    @TempDir
    Path tempDir;

    private CustomerService customerService;

    @BeforeEach
    void setUp() {
        Path customersFile = tempDir.resolve("customers.json");
        Path accountsFile  = tempDir.resolve("accounts.json");

        // Write empty JSON arrays so the repositories start clean
        writeEmptyArray(customersFile);
        writeEmptyArray(accountsFile);

        CustomerRepository customerRepo = new CustomerRepository(customersFile);
        AccountRepository  accountRepo  = new AccountRepository(accountsFile);
        customerRepo.load();
        accountRepo.load();

        customerService = new CustomerService(customerRepo, accountRepo);
    }

    @Test
    @DisplayName("Should register a valid customer successfully")
    void addCustomer_ValidData_Succeeds() {
        Customer c = customerService.addCustomer("CUS001", "Roshan Shetty",
                "roshan@example.com", "9876543210");

        assertNotNull(c);
        assertEquals("CUS001", c.customerId());
        assertEquals("Roshan Shetty", c.name());
        assertEquals("roshan@example.com", c.email()); // normalized lowercase
    }

    @Test
    @DisplayName("Should normalize email to lowercase on registration")
    void addCustomer_EmailNormalization() {
        Customer c = customerService.addCustomer("CUS002", "Alice B",
                "ALICE@Example.COM", "1234567890");
        assertEquals("alice@example.com", c.email());
    }

    @Test
    @DisplayName("Should reject duplicate customer ID")
    void addCustomer_DuplicateId_ThrowsDuplicateCustomerException() {
        customerService.addCustomer("CUS003", "Bob Smith",
                "bob@example.com", "1234567890");

        assertThrows(DuplicateCustomerException.class, () ->
                customerService.addCustomer("CUS003", "Another Bob",
                        "anotherbob@example.com", "0987654321"));
    }

    @Test
    @DisplayName("Should reject blank customer name")
    void addCustomer_BlankName_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () ->
                customerService.addCustomer("CUS004", "  ",
                        "test@example.com", "1234567890"));
    }

    @Test
    @DisplayName("Should reject invalid email format")
    void addCustomer_InvalidEmail_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () ->
                customerService.addCustomer("CUS005", "Dave Lee",
                        "not-an-email", "1234567890"));
    }

    @Test
    @DisplayName("Should reject invalid phone number")
    void addCustomer_InvalidPhone_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () ->
                customerService.addCustomer("CUS006", "Eva Green",
                        "eva@example.com", "abc12345"));
    }

    @Test
    @DisplayName("Should reject invalid customer ID format")
    void addCustomer_InvalidIdFormat_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () ->
                customerService.addCustomer("12345", "Frank Brown",
                        "frank@example.com", "9876543210"));
    }

    @Test
    @DisplayName("Should find all registered customers")
    void getAllCustomers_ReturnsAll() {
        customerService.addCustomer("CUS007", "Grace H", "grace@example.com", "9876543210");
        customerService.addCustomer("CUS008", "Henry I", "henry@example.com", "9876543211");

        List<Customer> all = customerService.getAllCustomers();
        assertEquals(2, all.size());
    }

    @Test
    @DisplayName("Should find customer by name fragment")
    void findByName_PartialMatch_ReturnsResults() {
        customerService.addCustomer("CUS009", "Ivan Johnson",
                "ivan@example.com", "9876543212");

        List<Customer> found = customerService.findByName("Ivan");
        assertEquals(1, found.size());
        assertEquals("Ivan Johnson", found.get(0).name());
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private void writeEmptyArray(Path path) {
        try {
            java.nio.file.Files.writeString(path, "[]");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }
}
