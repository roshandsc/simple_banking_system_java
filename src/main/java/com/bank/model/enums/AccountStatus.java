package com.bank.model.enums;

/**
 * Represents the lifecycle state of a bank account.
 * CLOSED accounts are retained in storage but reject all financial operations.
 */
public enum AccountStatus {
    ACTIVE,
    CLOSED
}
