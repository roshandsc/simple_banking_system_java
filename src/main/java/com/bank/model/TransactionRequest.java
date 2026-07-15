package com.bank.model;

import com.bank.model.enums.TransactionType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Mutable request value object that enters the transaction processing queue.
 *
 * <p>
 * The separation between {@code TransactionRequest} (intent) and
 * {@link Transaction} (committed record) serves two purposes:
 * <ol>
 *   <li>Idempotency: the {@code requestId} is checked before processing begins.
 *       If a request with the same ID was already completed, the previous
 *       {@link Transaction} is returned instead of re-applying money movement.</li>
 *   <li>Queue readiness: requests can be enqueued and consumed asynchronously
 *       by {@link com.bank.service.TransactionService} without mixing
 *       mutable queue state with the immutable committed record.</li>
 * </ol>
 * </p>
 */
public final class TransactionRequest {

    private final String          requestId;
    private final TransactionType transactionType;
    private final String          sourceAccountNumber;
    private final String          destinationAccountNumber;
    private final BigDecimal      amount;

    public TransactionRequest(
            TransactionType transactionType,
            String          sourceAccountNumber,
            String          destinationAccountNumber,
            BigDecimal      amount
    ) {
        // Auto-generate a unique request ID using UUID v4
        this.requestId                = UUID.randomUUID().toString();
        this.transactionType          = transactionType;
        this.sourceAccountNumber      = sourceAccountNumber;
        this.destinationAccountNumber = destinationAccountNumber;
        this.amount                   = amount;
    }

    public String          getRequestId()                { return requestId; }
    public TransactionType getTransactionType()          { return transactionType; }
    public String          getSourceAccountNumber()      { return sourceAccountNumber; }
    public String          getDestinationAccountNumber() { return destinationAccountNumber; }
    public BigDecimal      getAmount()                   { return amount; }

    @Override
    public String toString() {
        return "TransactionRequest{requestId='%s', type=%s, src='%s', dest='%s', amount=%s}"
                .formatted(requestId, transactionType, sourceAccountNumber,
                        destinationAccountNumber, amount);
    }
}
