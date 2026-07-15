package com.bank.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Immutable value object representing a bank customer.
 * <p>
 * Java record is used here because Customer data is captured once and never
 * mutated — the record's compact syntax enforces immutability by design.
 * Jackson is configured to deserialize via the canonical constructor
 * through {@code @JsonCreator} on each component.
 * </p>
 *
 * <p>Email is stored in normalized lowercase form.</p>
 */
public record Customer(
        String customerId,
        String name,
        String email,
        String phoneNumber
) {
    /**
     * Compact canonical constructor used by Jackson for deserialization.
     * Normalization (email → lowercase) is applied here so the invariant
     * holds regardless of how the object is constructed.
     */
    @JsonCreator
    public Customer(
            @JsonProperty("customerId") String customerId,
            @JsonProperty("name")       String name,
            @JsonProperty("email")      String email,
            @JsonProperty("phoneNumber") String phoneNumber
    ) {
        this.customerId   = customerId;
        this.name         = name;
        // Normalize email to lowercase at construction time
        this.email        = (email != null) ? email.toLowerCase() : null;
        this.phoneNumber  = phoneNumber;
    }

    @Override
    public String toString() {
        return "Customer{id='%s', name='%s', email='%s', phone='%s'}"
                .formatted(customerId, name, email, phoneNumber);
    }
}
