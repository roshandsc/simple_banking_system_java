package com.bank.util;

import java.math.BigDecimal;
import java.util.Scanner;

/**
 * Reusable, crash-safe console input helpers.
 *
 * <p>
 * All input is read as a complete line ({@link Scanner#nextLine()}) to avoid the
 * classic {@code nextInt()} / {@code nextLine()} mismatch that leaves a dangling
 * newline in the buffer and causes subsequent reads to receive an empty string.
 * Parsing to the target type happens after the line is captured.
 * </p>
 *
 * <p>
 * Every method that can fail (e.g. parsing an integer or BigDecimal) loops until
 * the user supplies a valid value so the application never terminates on bad input.
 * </p>
 */
public final class ConsoleInput {

    private ConsoleInput() {}

    /**
     * Reads a non-blank string from stdin.
     *
     * @param prompt the prompt to display
     * @param scanner shared Scanner instance
     * @return trimmed, non-blank user input
     */
    public static String readRequiredString(String prompt, Scanner scanner) {
        while (true) {
            System.out.print(prompt);
            String line = scanner.nextLine().trim();
            if (!line.isBlank()) {
                return line;
            }
            System.out.println("  ✗ Input must not be blank. Please try again.");
        }
    }

    /**
     * Reads an optional string from stdin. Returns {@code ""} when the user
     * presses Enter without input.
     */
    public static String readOptionalString(String prompt, Scanner scanner) {
        System.out.print(prompt);
        return scanner.nextLine().trim();
    }

    /**
     * Reads an integer menu choice in the range [{@code min}, {@code max}].
     * Loops on blank input, non-numeric input, or out-of-range values.
     */
    public static int readInt(String prompt, int min, int max, Scanner scanner) {
        while (true) {
            System.out.print(prompt);
            String line = scanner.nextLine().trim();
            if (line.isBlank()) {
                System.out.println("  ✗ Please enter a number between " + min + " and " + max + ".");
                continue;
            }
            try {
                int value = Integer.parseInt(line);
                if (value < min || value > max) {
                    System.out.println("  ✗ Please enter a number between " + min + " and " + max + ".");
                } else {
                    return value;
                }
            } catch (NumberFormatException e) {
                System.out.println("  ✗ '" + line + "' is not a valid number.");
            }
        }
    }

    /**
     * Reads a positive {@link BigDecimal} monetary amount.
     * Loops until a valid, positive value is entered.
     * Rejects values with more than 2 decimal places.
     */
    public static BigDecimal readMoney(String prompt, Scanner scanner) {
        while (true) {
            System.out.print(prompt);
            String line = scanner.nextLine().trim();
            if (line.isBlank()) {
                System.out.println("  ✗ Amount must not be blank.");
                continue;
            }
            try {
                BigDecimal amount = new BigDecimal(line);
                if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                    System.out.println("  ✗ Amount must be greater than zero.");
                    continue;
                }
                if (amount.scale() > 2) {
                    System.out.println("  ✗ Amount cannot have more than 2 decimal places.");
                    continue;
                }
                return amount;
            } catch (NumberFormatException e) {
                System.out.println("  ✗ '" + line + "' is not a valid monetary amount.");
            }
        }
    }

    /**
     * Reads any line from stdin (used for "press Enter to continue" pauses).
     */
    public static void pressEnterToContinue(Scanner scanner) {
        System.out.print("\n  Press Enter to continue...");
        scanner.nextLine();
    }
}
