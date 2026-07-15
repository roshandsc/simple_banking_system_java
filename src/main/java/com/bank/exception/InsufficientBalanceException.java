package com.bank.exception;

import java.math.BigDecimal;

public class InsufficientBalanceException extends BankingException {
    public InsufficientBalanceException(String accountNumber, BigDecimal balance, BigDecimal requested) {
        super("Insufficient balance on account '%s'. Available: %s, Requested: %s"
                .formatted(accountNumber, balance.toPlainString(), requested.toPlainString()));
    }
}
