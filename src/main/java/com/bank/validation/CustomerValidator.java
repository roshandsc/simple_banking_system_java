package com.bank.validation;

import com.bank.model.Customer;

import java.util.regex.Pattern;

/**
 * Stateless validator for {@link Customer} field constraints.
 * <p>
 * Validation rules are centralised here so that {@code CustomerService}
 * delegates all field-level checks without repeating regex patterns.
 * </p>
 */
public final class CustomerValidator {

    /**
     * Email regex: requires a local part, {@code @}, a domain with at least one
     * dot, and a TLD of 2 or more characters. Does not exhaustively cover all
     * RFC 5321 edge cases — appropriate for a banking demo context.
     */
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /**
     * Phone: 7–15 digits, optional leading '+' for international format.
     * Rejects alphabetic characters and most special symbols.
     */
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("^\\+?[0-9]{7,15}$");

    /**
     * Customer ID: CUS followed by 3–6 digits, e.g. CUS001 or CUS000001.
     */
    public static final Pattern CUSTOMER_ID_PATTERN =
            Pattern.compile("^CUS[0-9]{3,6}$");

    private CustomerValidator() {}

    /**
     * Validates all fields of a {@link Customer}.
     * Throws {@link IllegalArgumentException} with a descriptive message for
     * the first violated rule found.
     *
     * @param customer the customer to validate
     * @throws IllegalArgumentException if any field fails validation
     */
    public static void validate(Customer customer) {
        validateName(customer.name());
        validateEmail(customer.email());
        validatePhone(customer.phoneNumber());
        validateCustomerId(customer.customerId());
    }

    public static void validateCustomerId(String customerId) {
        if (customerId == null || customerId.isBlank()) {
            throw new IllegalArgumentException("Customer ID must not be blank.");
        }
        if (!CUSTOMER_ID_PATTERN.matcher(customerId.toUpperCase()).matches()) {
            throw new IllegalArgumentException(
                    "Customer ID must match pattern CUSxxx (e.g. CUS001). Provided: " + customerId);
        }
    }

    public static void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Customer name must not be blank.");
        }
        // Must contain at least two alphabetic characters to reject gibberish
        long alphaCount = name.chars().filter(Character::isLetter).count();
        if (alphaCount < 2) {
            throw new IllegalArgumentException(
                    "Customer name must contain meaningful alphabetic characters. Provided: " + name);
        }
    }

    public static void validateEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email address must not be blank.");
        }
        // Compare against normalized lowercase form
        if (!EMAIL_PATTERN.matcher(email.toLowerCase()).matches()) {
            throw new IllegalArgumentException(
                    "Email address format is invalid. Provided: " + email);
        }
    }

    public static void validatePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Phone number must not be blank.");
        }
        if (!PHONE_PATTERN.matcher(phone).matches()) {
            throw new IllegalArgumentException(
                    "Phone number must be 7–15 digits with an optional leading '+'. Provided: " + phone);
        }
    }
}
