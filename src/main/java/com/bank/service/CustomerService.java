package com.bank.service;

import com.bank.exception.CustomerNotFoundException;
import com.bank.model.BankAccount;
import com.bank.model.Customer;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.validation.CustomerValidator;

import java.util.List;
import java.util.Optional;

/**
 * Business logic for customer lifecycle operations.
 *
 * <p>This service owns all customer-related rules:
 * <ul>
 *   <li>Validation of new customer data.</li>
 *   <li>Duplicate rejection (coordinated with CustomerRepository).</li>
 *   <li>Customer search and listing.</li>
 *   <li>Fetching accounts owned by a customer.</li>
 * </ul>
 * Persistence details are delegated to {@link CustomerRepository}.
 * </p>
 */
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final AccountRepository  accountRepository;

    public CustomerService(CustomerRepository customerRepository,
                           AccountRepository  accountRepository) {
        this.customerRepository = customerRepository;
        this.accountRepository  = accountRepository;
    }

    /**
     * Registers a new customer after validating all fields.
     *
     * @param customerId  identifier in CUSxxx format
     * @param name        full name
     * @param email       raw email (will be normalized to lowercase)
     * @param phoneNumber phone number string
     * @return the newly created {@link Customer}
     * @throws IllegalArgumentException if any field fails validation
     * @throws com.bank.exception.DuplicateCustomerException if the ID is already registered
     */
    public Customer addCustomer(String customerId, String name,
                                String email, String phoneNumber) {
        // Guard clauses — validate before building the object
        CustomerValidator.validateCustomerId(customerId.toUpperCase());
        CustomerValidator.validateName(name);
        CustomerValidator.validateEmail(email);
        CustomerValidator.validatePhone(phoneNumber);

        Customer customer = new Customer(
                customerId.toUpperCase(), name.trim(), email, phoneNumber.trim());

        // CustomerRepository.save() throws DuplicateCustomerException on conflict
        customerRepository.save(customer);
        return customer;
    }

    /**
     * Finds a customer by ID.
     *
     * @throws CustomerNotFoundException if no customer matches the ID
     */
    public Customer findById(String customerId) {
        return customerRepository.findById(customerId.toUpperCase())
                .orElseThrow(() -> new CustomerNotFoundException(customerId));
    }

    public Optional<Customer> findOptionalById(String customerId) {
        return customerRepository.findById(customerId.toUpperCase());
    }

    public List<Customer> findByName(String nameFragment) {
        return customerRepository.findByNameContaining(nameFragment);
    }

    public List<Customer> getAllCustomers() {
        return customerRepository.findAll();
    }

    public boolean customerExists(String customerId) {
        return customerRepository.existsById(customerId.toUpperCase());
    }

    /** Returns all bank accounts owned by a given customer. */
    public List<BankAccount> getCustomerAccounts(String customerId) {
        // Verify customer exists first
        findById(customerId); // throws CustomerNotFoundException if missing
        return accountRepository.findByCustomerId(customerId.toUpperCase());
    }

    public int totalCustomers() {
        return customerRepository.count();
    }
}
