package com.bank.model;

import com.bank.model.enums.TransactionStatus;
import com.bank.model.enums.TransactionType;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Immutable record representing a completed (or failed) banking transaction.
 *
 * <p>
 * A Java record is the natural fit here because transaction data is write-once:
 * once committed or recorded as failed, no field changes. Records provide
 * built-in equals, hashCode, and toString for free.
 * </p>
 *
 * <p>
 * <strong>Date-time strategy:</strong> {@link LocalDateTime} is used for
 * {@code transactionDateTime} because this application operates in a single
 * JVM process without timezone negotiation. All times are captured in the
 * system's local timezone. For a multi-region production system, {@code Instant}
 * with explicit timezone conversion would be preferred.
 * </p>
 *
 * <p>
 * {@code sourceAccountNumber} is null for DEPOSIT operations (no sender).
 * {@code destinationAccountNumber} is null for WITHDRAWAL operations (no recipient).
 * Both are populated for TRANSFER operations.
 * {@code failureReason} is null for SUCCESS transactions.
 * </p>
 */
@JsonIgnoreProperties({"successful", "failed"})
public record Transaction(
        String            transactionId,
        TransactionType   transactionType,
        String            sourceAccountNumber,
        String            destinationAccountNumber,
        BigDecimal        amount,
        LocalDateTime     transactionDateTime,
        TransactionStatus transactionStatus,
        String            failureReason
) {
    /**
     * Jackson deserialization constructor. All fields are explicitly mapped
     * so that null values for optional fields (failureReason, source/dest) are
     * handled correctly by Jackson without requiring setter methods.
     */
    @JsonCreator
    public Transaction(
            @JsonProperty("transactionId")            String transactionId,
            @JsonProperty("transactionType")          TransactionType transactionType,
            @JsonProperty("sourceAccountNumber")      String sourceAccountNumber,
            @JsonProperty("destinationAccountNumber") String destinationAccountNumber,
            @JsonProperty("amount")                   BigDecimal amount,
            @JsonProperty("transactionDateTime")      LocalDateTime transactionDateTime,
            @JsonProperty("transactionStatus")        TransactionStatus transactionStatus,
            @JsonProperty("failureReason")            String failureReason
    ) {
        this.transactionId            = transactionId;
        this.transactionType          = transactionType;
        this.sourceAccountNumber      = sourceAccountNumber;
        this.destinationAccountNumber = destinationAccountNumber;
        this.amount                   = amount;
        this.transactionDateTime      = transactionDateTime;
        this.transactionStatus        = transactionStatus;
        this.failureReason            = failureReason;
    }

    public boolean isSuccessful() {
        return transactionStatus == TransactionStatus.SUCCESS;
    }

    public boolean isFailed() {
        return transactionStatus == TransactionStatus.FAILED;
    }

    @Override
    public String toString() {
        return """
                Transaction{id='%s', type=%s, status=%s, amount=%s, \
                src='%s', dest='%s', time=%s%s}""".formatted(
                transactionId, transactionType, transactionStatus,
                amount.toPlainString(),
                sourceAccountNumber      != null ? sourceAccountNumber      : "-",
                destinationAccountNumber != null ? destinationAccountNumber : "-",
                transactionDateTime,
                failureReason != null ? ", reason='" + failureReason + "'" : ""
        );
    }
}
