package com.bank.repository;

import com.bank.exception.DuplicateCustomerException;
import com.bank.exception.PersistenceException;
import com.bank.model.Customer;
import com.bank.util.JsonUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * File-backed repository for {@link Customer} entities.
 *
 * <p>
 * In-memory structure: {@code LinkedHashMap<String, Customer>} keyed by
 * {@code customerId}.
 * <ul>
 *   <li>{@code LinkedHashMap} preserves insertion order so "View Customers"
 *       displays customers in registration order — a natural expectation for
 *       a banking teller screen.</li>
 *   <li>Lookup is O(1) average on hash access.</li>
 * </ul>
 * </p>
 *
 * <p>Business rules (e.g. validation, duplicate checks) belong in
 * {@code CustomerService}, not here. This class only handles persistence.</p>
 */
public class CustomerRepository implements Repository<String, Customer> {

    private final Path                      filePath;
    // LinkedHashMap preserves insertion order while providing O(1) lookup
    private final Map<String, Customer>     store = new LinkedHashMap<>();

    public CustomerRepository(Path filePath) {
        this.filePath = filePath;
    }

    @Override
    public void save(Customer customer) {
        if (store.containsKey(customer.customerId())) {
            throw new DuplicateCustomerException(customer.customerId());
        }
        store.put(customer.customerId(), customer);
        persist();
    }

    @Override
    public void saveAll(List<Customer> customers) {
        store.clear();
        customers.forEach(c -> store.put(c.customerId(), c));
        persist();
    }

    @Override
    public Optional<Customer> findById(String customerId) {
        return Optional.ofNullable(store.get(customerId));
    }

    /** Searches by name (case-insensitive substring match). O(n). */
    public List<Customer> findByNameContaining(String nameFragment) {
        String lower = nameFragment.toLowerCase();
        return store.values().stream()
                .filter(c -> c.name().toLowerCase().contains(lower))
                .toList();
    }

    /** Searches by email (exact match after normalization). O(n). */
    public Optional<Customer> findByEmail(String email) {
        String lower = email.toLowerCase();
        return store.values().stream()
                .filter(c -> c.email().equalsIgnoreCase(lower))
                .findFirst();
    }

    @Override
    public List<Customer> findAll() {
        return new ArrayList<>(store.values());
    }

    public boolean existsById(String customerId) {
        return store.containsKey(customerId);
    }

    @Override
    public void load() {
        List<Customer> loaded = JsonUtil.readCustomers(filePath);
        store.clear();
        for (Customer c : loaded) {
            if (store.containsKey(c.customerId())) {
                throw new PersistenceException(
                        "Duplicate customerId '%s' detected in %s. File may be corrupted."
                                .formatted(c.customerId(), filePath));
            }
            store.put(c.customerId(), c);
        }
    }

    @Override
    public void persist() {
        JsonUtil.writeCustomers(filePath, new ArrayList<>(store.values()));
    }

    public int count() {
        return store.size();
    }
}
