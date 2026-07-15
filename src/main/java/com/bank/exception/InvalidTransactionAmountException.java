package com.bank.exception;

public class InvalidTransactionAmountException extends BankingException {
    public InvalidTransactionAmountException(String reason) {
        super("Invalid transaction amount: " + reason);
    }
}
