package com.bank.util;

import com.bank.exception.PersistenceException;
import com.bank.model.BankAccount;
import com.bank.model.Customer;
import com.bank.model.Transaction;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/**
 * Centralised JSON serialization and safe file-write utility.
 *
 * <p>
 * <strong>Safe write strategy (write-then-replace):</strong>
 * <ol>
 *   <li>Serialize the collection to JSON bytes in memory.</li>
 *   <li>Write to a {@code .tmp} sibling file next to the target.</li>
 *   <li>Atomically move the {@code .tmp} file over the target using
 *       {@link StandardCopyOption#ATOMIC_MOVE} when the filesystem supports it.</li>
 *   <li>Fall back to a non-atomic {@link StandardCopyOption#REPLACE_EXISTING}
 *       copy on filesystems (e.g. cross-device) that reject atomic moves.</li>
 * </ol>
 * This avoids leaving a truncated or partially written primary file if the JVM
 * crashes mid-write. The primary file is only replaced once the full payload
 * is on disk.
 * </p>
 */
public final class JsonUtil {

    private static final ObjectMapper MAPPER;

    static {
        MAPPER = new ObjectMapper();
        // Register JavaTimeModule so LocalDateTime serializes as ISO-8601 string
        MAPPER.registerModule(new JavaTimeModule());
        // Disable writing dates as timestamps; use human-readable ISO format
        MAPPER.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        // Pretty-print for readability
        MAPPER.enable(SerializationFeature.INDENT_OUTPUT);
    }

    private JsonUtil() {}

    // ── Read helpers ────────────────────────────────────────────────────────

    public static List<Customer> readCustomers(Path path) {
        return readList(path, new TypeReference<>() {});
    }

    public static List<BankAccount> readAccounts(Path path) {
        return readList(path, new TypeReference<>() {});
    }

    public static List<Transaction> readTransactions(Path path) {
        return readList(path, new TypeReference<>() {});
    }

    public static Map<String, Object> readMetadata(Path path) {
        return readMap(path, new TypeReference<>() {});
    }

    // ── Write helpers ───────────────────────────────────────────────────────

    public static void writeCustomers(Path path, List<Customer> customers) {
        safeWrite(path, customers);
    }

    public static void writeAccounts(Path path, List<BankAccount> accounts) {
        safeWrite(path, accounts);
    }

    public static void writeTransactions(Path path, List<Transaction> transactions) {
        safeWrite(path, transactions);
    }

    public static void writeMetadata(Path path, Map<String, Object> metadata) {
        safeWrite(path, metadata);
    }

    // ── Generic internal helpers ─────────────────────────────────────────────

    private static <T> List<T> readList(Path path, TypeReference<List<T>> typeRef) {
        try {
            if (!Files.exists(path) || Files.size(path) == 0) {
                return new java.util.ArrayList<>();
            }
            return MAPPER.readValue(path.toFile(), typeRef);
        } catch (IOException e) {
            throw new PersistenceException(
                    "Failed to read JSON from: " + path + ". File may be corrupted.", e);
        }
    }

    private static <K, V> Map<K, V> readMap(Path path, TypeReference<Map<K, V>> typeRef) {
        try {
            if (!Files.exists(path) || Files.size(path) == 0) {
                return new java.util.LinkedHashMap<>();
            }
            return MAPPER.readValue(path.toFile(), typeRef);
        } catch (IOException e) {
            throw new PersistenceException(
                    "Failed to read JSON metadata from: " + path + ". File may be corrupted.", e);
        }
    }

    /**
     * Serializes {@code data} and writes it to {@code target} using the
     * write-then-replace strategy described in the class Javadoc.
     */
    private static void safeWrite(Path target, Object data) {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            // Step 1 – serialize to the temp file
            MAPPER.writeValue(tmp.toFile(), data);

            // Step 2 – atomically move temp → target
            try {
                Files.move(tmp, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                // Step 3 fallback for cross-device or FAT32 filesystems
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new PersistenceException(
                    "Failed to write JSON to: " + target, e);
        } finally {
            // Guarantee the temp file is cleaned up even if the move failed
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // Non-critical — orphan .tmp file at worst; does not corrupt data
            }
        }
    }

    /** Returns the singleton ObjectMapper for any one-off deserialization needs. */
    public static ObjectMapper getMapper() {
        return MAPPER;
    }
}
