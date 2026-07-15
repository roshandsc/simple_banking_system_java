package com.bank.util;

import com.bank.exception.PersistenceException;
import com.bank.model.enums.AccountType;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Generates unique, deterministic account numbers and customer sequence values.
 *
 * <p>
 * Account numbers follow the format:
 * <ul>
 *   <li>{@code SAVxxxxxxxx} for savings accounts (8-digit zero-padded counter)</li>
 *   <li>{@code CURxxxxxxxx} for current accounts (8-digit zero-padded counter)</li>
 * </ul>
 * </p>
 *
 * <p>
 * Counters are persisted in {@code db/metadata.json} so they survive restarts.
 * In-memory {@link AtomicLong} ensures thread-safe generation within a single JVM
 * process without requiring a database sequence.
 * </p>
 *
 * <p>
 * <strong>Limitation:</strong> If two JVM processes run concurrently against
 * the same {@code db/} directory, both will read the same counter value from
 * disk and may generate duplicate account numbers. This is a known architectural
 * trade-off documented in the technical debt section of the README.
 * </p>
 */
public final class IdGenerator {

    private static final String META_KEY_SAVINGS  = "savingsAccountCounter";
    private static final String META_KEY_CURRENT  = "currentAccountCounter";
    private static final String META_KEY_TXSEQ    = "transactionSequence";

    private final AtomicLong savingsCounter;
    private final AtomicLong currentCounter;
    private final AtomicLong transactionSequence;

    public IdGenerator(Map<String, Object> metadata) {
        this.savingsCounter     = new AtomicLong(parseLong(metadata, META_KEY_SAVINGS,  0L));
        this.currentCounter     = new AtomicLong(parseLong(metadata, META_KEY_CURRENT,  0L));
        this.transactionSequence = new AtomicLong(parseLong(metadata, META_KEY_TXSEQ,  0L));
    }

    /**
     * Generates the next unique account number for the given account type.
     * Thread-safe: uses {@link AtomicLong#incrementAndGet()} for lock-free
     * increment within a single JVM.
     */
    public synchronized String nextAccountNumber(AccountType type) {
        return switch (type) {
            case SAVINGS -> "SAV%08d".formatted(savingsCounter.incrementAndGet());
            case CURRENT -> "CUR%08d".formatted(currentCounter.incrementAndGet());
        };
    }

    /**
     * Exports current counter values to the provided metadata map so the
     * calling repository can persist them.
     */
    public void exportToMetadata(Map<String, Object> metadata) {
        metadata.put(META_KEY_SAVINGS, savingsCounter.get());
        metadata.put(META_KEY_CURRENT, currentCounter.get());
        metadata.put(META_KEY_TXSEQ,  transactionSequence.get());
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private static long parseLong(Map<String, Object> map, String key, long defaultValue) {
        Object val = map.get(key);
        if (val == null) return defaultValue;
        try {
            return Long.parseLong(val.toString());
        } catch (NumberFormatException e) {
            throw new PersistenceException(
                    "Metadata key '" + key + "' contains non-numeric value: " + val);
        }
    }
}
