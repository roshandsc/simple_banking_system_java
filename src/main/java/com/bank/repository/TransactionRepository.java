package com.bank.repository;

import com.bank.exception.PersistenceException;
import com.bank.model.Transaction;
import com.bank.util.JsonUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * File-backed repository for {@link Transaction} records.
 *
 * <p>
 * <strong>Collection choices:</strong>
 * <ul>
 *   <li>{@code CopyOnWriteArrayList} maintains insertion order for chronological
 *       transaction history. It is safe for concurrent reads — the snapshot
 *       semantics of COW mean that iterators never throw
 *       {@code ConcurrentModificationException}, even while a writer appends
 *       a new transaction. Because transaction appends are far less frequent
 *       than reads (reports, history views), the COW copy-on-write cost is
 *       acceptable here.</li>
 *   <li>{@code ConcurrentHashMap<String, Transaction>} for O(1) lookup by
 *       {@code transactionId} — required for idempotency checks.</li>
 * </ul>
 * </p>
 */
public class TransactionRepository implements Repository<String, Transaction> {

    private final Path filePath;
    // Ordered history — COW safe for concurrent reads
    private final CopyOnWriteArrayList<Transaction>     history   = new CopyOnWriteArrayList<>();
    // O(1) idempotency lookup by transactionId
    private final ConcurrentHashMap<String, Transaction> idIndex   = new ConcurrentHashMap<>();

    public TransactionRepository(Path filePath) {
        this.filePath = filePath;
    }

    @Override
    public void save(Transaction transaction) {
        if (idIndex.containsKey(transaction.transactionId())) {
            throw new PersistenceException(
                    "Duplicate transactionId detected: " + transaction.transactionId());
        }
        history.add(transaction);
        idIndex.put(transaction.transactionId(), transaction);
        persist();
    }

    @Override
    public void saveAll(List<Transaction> transactions) {
        history.clear();
        idIndex.clear();
        for (Transaction t : transactions) {
            history.add(t);
            idIndex.put(t.transactionId(), t);
        }
        persist();
    }

    @Override
    public Optional<Transaction> findById(String transactionId) {
        return Optional.ofNullable(idIndex.get(transactionId));
    }

    /** Checks whether a request ID has already produced a committed transaction. */
    public boolean existsById(String transactionId) {
        return idIndex.containsKey(transactionId);
    }

    /** Returns transactions for a specific account (source or destination). O(n). */
    public List<Transaction> findByAccountNumber(String accountNumber) {
        return history.stream()
                .filter(t -> accountNumber.equals(t.sourceAccountNumber())
                          || accountNumber.equals(t.destinationAccountNumber()))
                .toList();
    }

    @Override
    public List<Transaction> findAll() {
        // Return snapshot copy; COW guarantees consistency without extra locking
        return new ArrayList<>(history);
    }

    @Override
    public void load() {
        List<Transaction> loaded = JsonUtil.readTransactions(filePath);
        history.clear();
        idIndex.clear();
        for (Transaction t : loaded) {
            if (idIndex.containsKey(t.transactionId())) {
                throw new PersistenceException(
                        "Duplicate transactionId '%s' in %s. File may be corrupted."
                                .formatted(t.transactionId(), filePath));
            }
            history.add(t);
            idIndex.put(t.transactionId(), t);
        }
    }

    @Override
    public void persist() {
        JsonUtil.writeTransactions(filePath, new ArrayList<>(history));
    }

    public int count() {
        return history.size();
    }

    public Map<String, Transaction> getIdIndex() {
        return java.util.Collections.unmodifiableMap(idIndex);
    }
}
