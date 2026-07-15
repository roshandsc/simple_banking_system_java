package com.bank.service;

import com.bank.model.Transaction;
import com.bank.model.enums.TransactionStatus;
import com.bank.model.enums.TransactionType;
import com.bank.repository.TransactionRepository;
import com.bank.util.TransactionFilter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Read-only query operations over the transaction history.
 *
 * <p>All methods use the Stream API with lambda expressions and {@link Collectors}
 * for filtering, sorting, grouping, and aggregating transaction data.
 * No mutation of any repository occurs in this service.</p>
 *
 * <p><strong>Time complexity summary:</strong>
 * <ul>
 *   <li>Filter operations:  O(n)</li>
 *   <li>Sort operations:    O(n log n)</li>
 *   <li>Max/total:          O(n)</li>
 *   <li>Group-by:           O(n)</li>
 *   <li>Top-5 (bounded PQ): effectively O(n log 5) ≈ O(n)</li>
 * </ul>
 * </p>
 */
public class TransactionQueryService {

    private final TransactionRepository transactionRepository;

    public TransactionQueryService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    // ── Core filter ─────────────────────────────────────────────────────────

    /**
     * Applies a {@link TransactionFilter} predicate to the full transaction list.
     * This method is the composition point — complex queries chain filters
     * using {@link TransactionFilter#and(TransactionFilter)}.
     */
    public List<Transaction> filter(TransactionFilter predicate) {
        return transactionRepository.findAll().stream()
                .filter(predicate::test)
                .toList();
    }

    // ── Status filters ──────────────────────────────────────────────────────

    public List<Transaction> getSuccessful() {
        return filter(tx -> tx.transactionStatus() == TransactionStatus.SUCCESS);
    }

    public List<Transaction> getFailed() {
        return filter(tx -> tx.transactionStatus() == TransactionStatus.FAILED);
    }

    // ── Type filters ────────────────────────────────────────────────────────

    public List<Transaction> getDeposits() {
        return filter(tx -> tx.transactionType() == TransactionType.DEPOSIT);
    }

    public List<Transaction> getWithdrawals() {
        return filter(tx -> tx.transactionType() == TransactionType.WITHDRAWAL);
    }

    public List<Transaction> getTransfers() {
        return filter(tx -> tx.transactionType() == TransactionType.TRANSFER);
    }

    // ── Amount filters ──────────────────────────────────────────────────────

    /**
     * Returns all transactions with amount strictly above the given threshold.
     * Uses BigDecimal.compareTo — never converts to double.
     */
    public List<Transaction> getAboveAmount(BigDecimal threshold) {
        return filter(tx -> tx.amount().compareTo(threshold) > 0);
    }

    // ── Combined search ─────────────────────────────────────────────────────

    /**
     * Flexible search supporting multiple optional criteria combined with AND.
     *
     * @param type     null means any type
     * @param status   null means any status
     * @param minAmount null means no minimum
     */
    public List<Transaction> search(TransactionType type,
                                    TransactionStatus status,
                                    BigDecimal minAmount) {
        TransactionFilter f = tx -> true; // identity filter

        if (type != null) {
            f = f.and(tx -> tx.transactionType() == type);
        }
        if (status != null) {
            f = f.and(tx -> tx.transactionStatus() == status);
        }
        if (minAmount != null) {
            f = f.and(tx -> tx.amount().compareTo(minAmount) >= 0);
        }
        return filter(f);
    }

    // ── Sorting ─────────────────────────────────────────────────────────────

    /** O(n log n): sorts by amount descending (largest first). */
    public List<Transaction> sortedByAmountDesc() {
        return transactionRepository.findAll().stream()
                .sorted(Comparator.comparing(Transaction::amount).reversed())
                .toList();
    }

    /** O(n log n): sorts by transaction date ascending (oldest first). */
    public List<Transaction> sortedByDateAsc() {
        return transactionRepository.findAll().stream()
                .sorted(Comparator.comparing(Transaction::transactionDateTime))
                .toList();
    }

    /** O(n log n): sorts by date descending (newest first). */
    public List<Transaction> sortedByDateDesc() {
        return transactionRepository.findAll().stream()
                .sorted(Comparator.comparing(Transaction::transactionDateTime).reversed())
                .toList();
    }

    // ── Aggregations ─────────────────────────────────────────────────────────

    /**
     * Finds the transaction with the highest amount.
     * O(n) using Stream.max with a Comparator.
     * Only considers SUCCESS transactions to reflect actual money movements.
     */
    public Optional<Transaction> largestSuccessfulTransaction() {
        return getSuccessful().stream()
                .max(Comparator.comparing(Transaction::amount));
    }

    /**
     * Returns the top 5 largest successful transactions.
     *
     * <p>Uses a bounded sort (sort full list, take 5) here for simplicity.
     * For very large histories a min-heap of size 5 could be used for
     * O(n log 5) = O(n) performance, but the difference is negligible below
     * millions of records. The sort approach is clearer and easier to audit.
     * </p>
     */
    public List<Transaction> topFiveLargestSuccessful() {
        return getSuccessful().stream()
                .sorted(Comparator.comparing(Transaction::amount).reversed())
                .limit(5)
                .toList();
    }

    /**
     * Total amount for successful transactions of a given type.
     * Uses BigDecimal reduction — never converts to double.
     */
    public BigDecimal totalSuccessfulAmount(TransactionType type) {
        return transactionRepository.findAll().stream()
                .filter(tx -> tx.transactionType() == type
                           && tx.transactionStatus() == TransactionStatus.SUCCESS)
                .map(Transaction::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ── Grouping ─────────────────────────────────────────────────────────────

    /**
     * Groups transactions by {@link TransactionType}.
     * O(n) using Collectors.groupingBy.
     */
    public Map<TransactionType, List<Transaction>> groupByType() {
        return transactionRepository.findAll().stream()
                .collect(Collectors.groupingBy(Transaction::transactionType));
    }

    /**
     * Groups transactions by calendar date (LocalDate extracted from LocalDateTime).
     * O(n) using Collectors.groupingBy.
     */
    public Map<LocalDate, List<Transaction>> groupByDate() {
        return transactionRepository.findAll().stream()
                .collect(Collectors.groupingBy(
                        tx -> tx.transactionDateTime().toLocalDate()));
    }

    /**
     * Counts transactions per day.
     * O(n) using Collectors.counting.
     */
    public Map<LocalDate, Long> transactionsPerDay() {
        return transactionRepository.findAll().stream()
                .collect(Collectors.groupingBy(
                        tx -> tx.transactionDateTime().toLocalDate(),
                        Collectors.counting()));
    }

    /**
     * Counts transactions by type.
     */
    public Map<TransactionType, Long> countByType() {
        return transactionRepository.findAll().stream()
                .collect(Collectors.groupingBy(Transaction::transactionType,
                        Collectors.counting()));
    }
}
