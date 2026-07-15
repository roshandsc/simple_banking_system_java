package com.bank.exception;

public class CustomerNotFoundException extends BankingException {
    public CustomerNotFoundException(String customerId) {
        super("Customer not found with ID: " + customerId);
    }
}
