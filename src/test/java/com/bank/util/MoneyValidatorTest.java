package com.bank.util;

import com.bank.exception.InvalidTransactionAmountException;
import com.bank.validation.MoneyValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MoneyValidator Tests")
class MoneyValidatorTest {

    @Test
    @DisplayName("Valid positive amount with 2 decimal places should pass")
    void validate_ValidAmount_NoException() {
        assertDoesNotThrow(() -> MoneyValidator.validate(new BigDecimal("100.00")));
        assertDoesNotThrow(() -> MoneyValidator.validate(new BigDecimal("0.01")));
        assertDoesNotThrow(() -> MoneyValidator.validate(new BigDecimal("999999.99")));
    }

    @Test
    @DisplayName("Null amount should throw InvalidTransactionAmountException")
    void validate_NullAmount_Throws() {
        assertThrows(InvalidTransactionAmountException.class, () ->
                MoneyValidator.validate(null));
    }

    @Test
    @DisplayName("Zero amount should throw InvalidTransactionAmountException")
    void validate_ZeroAmount_Throws() {
        assertThrows(InvalidTransactionAmountException.class, () ->
                MoneyValidator.validate(BigDecimal.ZERO));
    }

    @Test
    @DisplayName("Negative amount should throw InvalidTransactionAmountException")
    void validate_NegativeAmount_Throws() {
        assertThrows(InvalidTransactionAmountException.class, () ->
                MoneyValidator.validate(new BigDecimal("-50.00")));
    }

    @Test
    @DisplayName("Amount with more than 2 decimal places should throw InvalidTransactionAmountException")
    void validate_TooManyDecimalPlaces_Throws() {
        assertThrows(InvalidTransactionAmountException.class, () ->
                MoneyValidator.validate(new BigDecimal("10.001")));
    }

    @Test
    @DisplayName("Amount with exactly 2 decimal places should pass")
    void validate_ExactlyTwoDecimalPlaces_NoException() {
        assertDoesNotThrow(() -> MoneyValidator.validate(new BigDecimal("50.50")));
    }
}
