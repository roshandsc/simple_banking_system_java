package com.bank.exception;

public class DuplicateCustomerException extends BankingException {
    public DuplicateCustomerException(String customerId) {
        super("A customer with ID '" + customerId + "' already exists.");
    }
}
