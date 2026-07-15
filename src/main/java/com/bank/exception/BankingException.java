package com.bank.exception;

/**
 * Base class for all domain-specific banking exceptions.
 * <p>
 * Extends {@link RuntimeException} so callers are not forced to catch
 * checked exceptions for banking business-rule violations. All subclasses
 * represent predictable, recoverable domain failures — not programming errors.
 * </p>
 */
public class BankingException extends RuntimeException {

    public BankingException(String message) {
        super(message);
    }

    public BankingException(String message, Throwable cause) {
        super(message, cause);
    }
}
