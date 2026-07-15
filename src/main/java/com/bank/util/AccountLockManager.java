package com.bank.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Manages per-account {@link ReentrantLock} instances.
 *
 * <p>
 * A {@link ConcurrentHashMap} is used so that:
 * <ul>
 *   <li>Lock lookup is O(1) on average without a global mutex.</li>
 *   <li>Two threads can retrieve their respective account locks simultaneously
 *       without serialization.</li>
 *   <li>{@code computeIfAbsent} provides an atomic "get or create" for new
 *       account numbers without double-checked locking boilerplate.</li>
 * </ul>
 * </p>
 *
 * <p>
 * <strong>Deadlock prevention:</strong> When two account locks must be held
 * simultaneously (transfer), callers MUST acquire them in lexicographic order
 * of account number. This canonical ordering is enforced by
 * {@link #acquireInOrder(String, String)} and documented in TransactionService.
 * </p>
 */
public final class AccountLockManager {

    private final ConcurrentHashMap<String, ReentrantLock> lockMap =
            new ConcurrentHashMap<>();

    /**
     * Returns the {@link ReentrantLock} for the given account number,
     * creating one if it does not yet exist.
     */
    public ReentrantLock getLock(String accountNumber) {
        return lockMap.computeIfAbsent(accountNumber, k -> new ReentrantLock(true));
    }

    /**
     * Initialises locks for all known account numbers at startup so the map is
     * pre-populated before any concurrent transaction begins.
     */
    public void initializeFor(Iterable<String> accountNumbers) {
        for (String an : accountNumbers) {
            lockMap.computeIfAbsent(an, k -> new ReentrantLock(true));
        }
    }

    /**
     * Returns the two locks in a deterministic acquisition order based on
     * lexicographic comparison of account numbers. The caller must acquire
     * {@code result[0]} first, then {@code result[1]}.
     *
     * <p>
     * This prevents the classic A→B / B→A deadlock scenario: if thread 1 is
     * transferring from A to B and thread 2 is transferring from B to A, both
     * threads will try to acquire the lock for the lexicographically smaller
     * account number first, so only one proceeds while the other waits.
     * </p>
     */
    public ReentrantLock[] acquireInOrder(String accountNumberA, String accountNumberB) {
        ReentrantLock lockA = getLock(accountNumberA);
        ReentrantLock lockB = getLock(accountNumberB);

        if (accountNumberA.compareTo(accountNumberB) <= 0) {
            return new ReentrantLock[]{ lockA, lockB };
        } else {
            return new ReentrantLock[]{ lockB, lockA };
        }
    }

    /** Exposes a read-only view of active lock entries (for diagnostics). */
    public Map<String, ReentrantLock> getLockMap() {
        return java.util.Collections.unmodifiableMap(lockMap);
    }
}
