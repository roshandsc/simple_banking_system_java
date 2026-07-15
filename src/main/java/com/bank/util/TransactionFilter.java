package com.bank.util;

import com.bank.model.Transaction;

/**
 * Domain-specific functional interface for filtering {@link Transaction} objects.
 *
 * <p>
 * Declaring a named functional interface (rather than using {@code Predicate<Transaction>}
 * directly) provides two benefits:
 * <ol>
 *   <li>Semantic clarity: callers see {@code TransactionFilter} in method signatures
 *       rather than the more generic {@code Predicate} type.</li>
 *   <li>Composability: the interface can be extended with banking-domain
 *       default methods (e.g. {@code and}, {@code or}) while retaining the
 *       domain name in stack traces and IDE tooling.</li>
 * </ol>
 * </p>
 *
 * <p>
 * Usage example:
 * <pre>{@code
 *   TransactionFilter successOnly = tx -> tx.transactionStatus() == TransactionStatus.SUCCESS;
 *   TransactionFilter largeAmount = tx -> tx.amount().compareTo(threshold) > 0;
 *   TransactionFilter combined    = successOnly.and(largeAmount);
 * }</pre>
 * </p>
 */
@FunctionalInterface
public interface TransactionFilter {

    /** Returns {@code true} if the transaction matches this filter criterion. */
    boolean test(Transaction transaction);

    /** Combines this filter with another using logical AND. */
    default TransactionFilter and(TransactionFilter other) {
        return tx -> this.test(tx) && other.test(tx);
    }

    /** Combines this filter with another using logical OR. */
    default TransactionFilter or(TransactionFilter other) {
        return tx -> this.test(tx) || other.test(tx);
    }

    /** Returns a filter that is the logical negation of this one. */
    default TransactionFilter negate() {
        return tx -> !this.test(tx);
    }
}
