package com.bank.validation;

import com.bank.exception.InvalidTransactionAmountException;

import java.math.BigDecimal;

/**
 * Centralised money validation.
 * <p>
 * All rules live here so that deposit, withdrawal, and transfer code paths
 * share the same guard without duplicating logic.
 * </p>
 *
 * <p>
 * Scale rule: amounts are accepted up to 2 decimal places. Any value with
 * more precision than {@code 10^-2} is rejected so that rounding surprises
 * are caught at the boundary rather than silently absorbed.
 * </p>
 */
public final class MoneyValidator {

    /** Maximum permitted scale (2 decimal places → cents). */
    public static final int MAX_SCALE = 2;

    private MoneyValidator() {}

    /**
     * Validates that {@code amount} is a positive, non-null value with at most
     * {@value #MAX_SCALE} decimal places.
     *
     * @param amount the amount to validate
     * @throws InvalidTransactionAmountException if any rule is violated
     */
    public static void validate(BigDecimal amount) {
        if (amount == null) {
            throw new InvalidTransactionAmountException("Amount must not be null.");
        }
        // Use compareTo for numeric comparison — equals() would treat 1.0 ≠ 1.00
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTransactionAmountException(
                    "Amount must be greater than zero. Provided: " + amount.toPlainString());
        }
        // Reject values with more decimal places than permitted (e.g. 10.001)
        if (amount.scale() > MAX_SCALE) {
            throw new InvalidTransactionAmountException(
                    "Amount exceeds maximum precision of %d decimal places. Provided: %s"
                            .formatted(MAX_SCALE, amount.toPlainString()));
        }
    }
}
