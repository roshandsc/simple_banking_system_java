package com.bank.exception;

/**
 * Thrown when a JSON file read, write, or atomic-replace operation fails.
 * Wraps the underlying I/O cause so the repository layer propagates structured
 * errors rather than raw IOExceptions to the service layer.
 */
public class PersistenceException extends BankingException {
    public PersistenceException(String message, Throwable cause) {
        super(message, cause);
    }

    public PersistenceException(String message) {
        super(message);
    }
}
