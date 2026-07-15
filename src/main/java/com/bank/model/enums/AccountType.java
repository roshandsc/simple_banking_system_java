package com.bank.model.enums;

/**
 * Discriminates between the two permitted account subtypes.
 * Used polymorphically through BankAccount.getAccountType().
 */
public enum AccountType {
    SAVINGS,
    CURRENT
}
