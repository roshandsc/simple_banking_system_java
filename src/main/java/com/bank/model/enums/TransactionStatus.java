package com.bank.model.enums;

/**
 * Records whether a transaction attempt resulted in a committed money movement
 * or a recorded failure. Both outcomes are persisted for audit purposes.
 */
public enum TransactionStatus {
    SUCCESS,
    FAILED
}
