package com.bank.repository;

import com.bank.util.IdGenerator;
import com.bank.util.JsonUtil;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manages the {@code db/metadata.json} file which stores:
 * <ul>
 *   <li>Account number sequence counters (savingsAccountCounter, currentAccountCounter)</li>
 *   <li>Processed request IDs for idempotency (processedRequests map)</li>
 *   <li>Any future application-level metadata</li>
 * </ul>
 */
public class MetadataRepository {

    private static final String KEY_PROCESSED_REQUESTS = "processedRequests";

    private final Path              filePath;
    private Map<String, Object>     metadata;

    public MetadataRepository(Path filePath) {
        this.filePath = filePath;
        this.metadata = new LinkedHashMap<>();
    }

    public void load() {
        this.metadata = JsonUtil.readMetadata(filePath);
        if (!metadata.containsKey(KEY_PROCESSED_REQUESTS)) {
            metadata.put(KEY_PROCESSED_REQUESTS, new LinkedHashMap<String, String>());
        }
    }

    public void persist() {
        JsonUtil.writeMetadata(filePath, metadata);
    }

    /** Returns the raw metadata map so IdGenerator can read counter values. */
    public Map<String, Object> getMetadata() {
        return metadata;
    }

    /**
     * Records that a request ID has been successfully processed,
     * mapping it to the resulting transactionId for idempotency retrieval.
     */
    @SuppressWarnings("unchecked")
    public void recordProcessedRequest(String requestId, String transactionId) {
        Map<String, String> processed =
                (Map<String, String>) metadata.computeIfAbsent(
                        KEY_PROCESSED_REQUESTS, k -> new LinkedHashMap<String, String>());
        processed.put(requestId, transactionId);
        persist();
    }

    /**
     * Returns the transaction ID that was produced by a previously processed
     * request, or {@code null} if the request has not been seen before.
     */
    @SuppressWarnings("unchecked")
    public String getTransactionIdForRequest(String requestId) {
        Map<String, String> processed =
                (Map<String, String>) metadata.getOrDefault(
                        KEY_PROCESSED_REQUESTS, new LinkedHashMap<>());
        return processed.get(requestId);
    }

    @SuppressWarnings("unchecked")
    public boolean isRequestProcessed(String requestId) {
        Map<String, String> processed =
                (Map<String, String>) metadata.getOrDefault(
                        KEY_PROCESSED_REQUESTS, new LinkedHashMap<>());
        return processed.containsKey(requestId);
    }

    /** Exports IdGenerator counters back into metadata and persists. */
    public void saveCounters(IdGenerator idGenerator) {
        idGenerator.exportToMetadata(metadata);
        persist();
    }
}
