package com.bank.model;

import com.bank.model.enums.AccountStatus;
import com.bank.model.enums.AccountType;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A current (checking) bank account. Permitted subtype of {@link BankAccount}.
 * <p>
 * Jackson reconstructs this via the {@code @JsonCreator} constructor when
 * the JSON {@code accountType} field equals {@code "CURRENT"}.
 * </p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class CurrentAccount extends BankAccount {

    @JsonCreator
    public CurrentAccount(
            @JsonProperty("accountNumber")  String accountNumber,
            @JsonProperty("customerId")     String customerId,
            @JsonProperty("balance")        BigDecimal balance,
            @JsonProperty("accountStatus")  AccountStatus accountStatus,
            @JsonProperty("createdDate")    LocalDateTime createdDate
    ) {
        super(accountNumber, customerId, balance, accountStatus, createdDate);
    }

    @Override
    public AccountType getAccountType() {
        return AccountType.CURRENT;
    }
}
