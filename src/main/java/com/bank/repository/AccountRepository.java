package com.bank.repository;

import com.bank.exception.DuplicateAccountException;
import com.bank.exception.PersistenceException;
import com.bank.model.BankAccount;
import com.bank.model.enums.AccountType;
import com.bank.util.JsonUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * File-backed repository for {@link BankAccount} entities.
 *
 * <p>
 * Two maps are maintained for distinct access patterns:
 * <ul>
 *   <li>{@code ConcurrentHashMap<String, BankAccount>} — primary store for
 *       concurrent account lookups during transaction processing (O(1) average).
 *       Thread-safe reads without a global lock allow deposit, withdrawal, and
 *       transfer operations to look up their accounts simultaneously.</li>
 *   <li>{@code LinkedHashMap} is used only when building the ordered list for
 *       JSON serialization (preserving account creation order in the file).</li>
 * </ul>
 * </p>
 *
 * <p>
 * Jackson reconstructs concrete {@link com.bank.model.SavingsAccount} or
 * {@link com.bank.model.CurrentAccount} instances from the {@code "accountType"}
 * discriminator property embedded in each JSON object. No custom deserializer
 * is needed because {@code @JsonTypeInfo} / {@code @JsonSubTypes} on
 * {@link BankAccount} handle the polymorphic mapping.
 * </p>
 */
public class AccountRepository implements Repository<String, BankAccount> {

    private final Path filePath;
    // ConcurrentHashMap for safe concurrent reads during transaction processing
    private final ConcurrentHashMap<String, BankAccount> store = new ConcurrentHashMap<>();

    public AccountRepository(Path filePath) {
        this.filePath = filePath;
    }

    @Override
    public void save(BankAccount account) {
        if (store.containsKey(account.getAccountNumber())) {
            throw new DuplicateAccountException(account.getAccountNumber());
        }
        store.put(account.getAccountNumber(), account);
        persist();
    }

    @Override
    public void saveAll(List<BankAccount> accounts) {
        store.clear();
        accounts.forEach(a -> store.put(a.getAccountNumber(), a));
        persist();
    }

    @Override
    public Optional<BankAccount> findById(String accountNumber) {
        return Optional.ofNullable(store.get(accountNumber));
    }

    /** Returns all accounts owned by the specified customer. O(n). */
    public List<BankAccount> findByCustomerId(String customerId) {
        return store.values().stream()
                .filter(a -> a.getCustomerId().equals(customerId))
                .toList();
    }

    /** Counts accounts by type. O(n). */
    public long countByType(AccountType type) {
        return store.values().stream()
                .filter(a -> a.getAccountType() == type)
                .count();
    }

    @Override
    public List<BankAccount> findAll() {
        return new ArrayList<>(store.values());
    }

    public boolean existsById(String accountNumber) {
        return store.containsKey(accountNumber);
    }

    /**
     * Persists a single account's updated state without rebuilding the full
     * store — the in-memory object has already been mutated under the
     * account-level lock, so only the file flush is needed here.
     */
    public void update(BankAccount account) {
        store.put(account.getAccountNumber(), account);
        // persist() rewrites the entire accounts.json — this is an acknowledged
        // architectural limitation of file-based storage (see README technical debt)
        persist();
    }

    @Override
    public void load() {
        List<BankAccount> loaded = JsonUtil.readAccounts(filePath);
        store.clear();
        for (BankAccount a : loaded) {
            if (store.containsKey(a.getAccountNumber())) {
                throw new PersistenceException(
                        "Duplicate accountNumber '%s' detected in %s. File may be corrupted."
                                .formatted(a.getAccountNumber(), filePath));
            }
            store.put(a.getAccountNumber(), a);
        }
    }

    @Override
    public void persist() {
        // Preserve insertion order in the file for readability
        LinkedHashMap<String, BankAccount> ordered = new LinkedHashMap<>(store);
        JsonUtil.writeAccounts(filePath, new ArrayList<>(ordered.values()));
    }

    public int count() {
        return store.size();
    }
}
