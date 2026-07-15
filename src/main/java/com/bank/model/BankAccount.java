package com.bank.model;

import com.bank.model.enums.AccountStatus;
import com.bank.model.enums.AccountType;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Sealed abstract class representing a bank account.
 * <p>
 * Only {@link SavingsAccount} and {@link CurrentAccount} are permitted subtypes.
 * Sealing the hierarchy makes exhaustive switch expressions possible and
 * prevents uncontrolled subclassing outside this package.
 * </p>
 *
 * <p>
 * {@code @JsonTypeInfo} instructs Jackson to embed an {@code "accountType"}
 * property in the JSON output so that the correct concrete subclass is
 * reconstructed during deserialization without requiring a custom deserializer.
 * The property name matches the {@link AccountType} enum values exactly.
 * </p>
 *
 * <p>
 * <strong>Money representation:</strong> {@link BigDecimal} is used for every
 * monetary value. Scale is fixed at 2 decimal places. Arithmetic uses
 * {@link java.math.RoundingMode#HALF_UP}. Equality uses
 * {@code compareTo()} — never {@code equals()} for numeric comparison,
 * never {@code double} or {@code float}.
 * </p>
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXISTING_PROPERTY,
        property = "accountType",
        visible = true
)
@JsonSubTypes({
        @JsonSubTypes.Type(value = SavingsAccount.class,  name = "SAVINGS"),
        @JsonSubTypes.Type(value = CurrentAccount.class, name = "CURRENT")
})
public abstract sealed class BankAccount permits SavingsAccount, CurrentAccount {

    /** Scale applied to all stored monetary amounts. */
    public static final int    MONEY_SCALE     = 2;
    public static final java.math.RoundingMode ROUNDING_MODE =
            java.math.RoundingMode.HALF_UP;

    private final String        accountNumber;
    private final String        customerId;
    private volatile BigDecimal balance;
    private volatile AccountStatus accountStatus;
    private final LocalDateTime createdDate;

    protected BankAccount(
            String accountNumber,
            String customerId,
            BigDecimal balance,
            AccountStatus accountStatus,
            LocalDateTime createdDate
    ) {
        this.accountNumber = accountNumber;
        this.customerId    = customerId;
        this.balance       = balance.setScale(MONEY_SCALE, ROUNDING_MODE);
        this.accountStatus = accountStatus;
        this.createdDate   = createdDate;
    }

    // ── Polymorphic discriminator ───────────────────────────────────────────

    /**
     * Returns the concrete account type, resolved polymorphically.
     * Used by Jackson as the type discriminator property.
     */
    public abstract AccountType getAccountType();

    // ── Getters ────────────────────────────────────────────────────────────

    public String getAccountNumber()  { return accountNumber; }
    public String getCustomerId()     { return customerId; }
    public BigDecimal getBalance()    { return balance; }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public LocalDateTime getCreatedDate()   { return createdDate; }

    // ── Balance mutation (called only inside a held ReentrantLock) ─────────

    /**
     * Applies a credit to the account balance.
     * Must only be called while the caller holds the account-level lock.
     *
     * @param amount positive, already-validated amount
     */
    public void credit(BigDecimal amount) {
        this.balance = balance.add(amount).setScale(MONEY_SCALE, ROUNDING_MODE);
    }

    /**
     * Applies a debit to the account balance.
     * Must only be called while the caller holds the account-level lock.
     *
     * @param amount positive, already-validated amount
     */
    public void debit(BigDecimal amount) {
        this.balance = balance.subtract(amount).setScale(MONEY_SCALE, ROUNDING_MODE);
    }

    /**
     * Restores the balance to a previously captured snapshot.
     * Used for rollback after a failed persistence attempt.
     * Must only be called while the caller holds the account-level lock.
     */
    public void restoreBalance(BigDecimal snapshot) {
        this.balance = snapshot.setScale(MONEY_SCALE, ROUNDING_MODE);
    }

    // ── Status mutation ────────────────────────────────────────────────────

    /** Transitions account to CLOSED state. Irreversible by design. */
    public void close() {
        this.accountStatus = AccountStatus.CLOSED;
    }

    // ── Convenience predicates ─────────────────────────────────────────────

    public boolean isActive() {
        return accountStatus == AccountStatus.ACTIVE;
    }

    public boolean isClosed() {
        return accountStatus == AccountStatus.CLOSED;
    }

    public boolean hasZeroBalance() {
        return balance.compareTo(BigDecimal.ZERO) == 0;
    }

    @Override
    public String toString() {
        return "%s{number='%s', customer='%s', balance=%s, status=%s, created=%s}"
                .formatted(getClass().getSimpleName(), accountNumber, customerId,
                        balance.toPlainString(), accountStatus, createdDate);
    }
}
