package com.bank.exception;

public class InvalidTransferException extends BankingException {
    public InvalidTransferException(String reason) {
        super("Invalid transfer: " + reason);
    }
}
