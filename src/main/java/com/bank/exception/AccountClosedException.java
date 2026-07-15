package com.bank.exception;

public class AccountClosedException extends BankingException {
    public AccountClosedException(String accountNumber) {
        super("Account '" + accountNumber + "' is closed and cannot process transactions.");
    }
}
