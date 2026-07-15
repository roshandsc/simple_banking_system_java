package com.bank.repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic contract for a simple file-backed repository.
 *
 * <p>
 * The generic parameters keep the interface useful across different domain
 * types without forcing every implementation into the same persistence scheme.
 * This abstraction genuinely reduces the duplicated "save all / find by id"
 * surface that all three repositories share.
 * </p>
 *
 * @param <ID> type of the entity's primary identifier
 * @param <T>  entity type managed by this repository
 */
public interface Repository<ID, T> {

    /** Persists a single new entity. */
    void save(T entity);

    /** Replaces all stored entities with the supplied list (bulk overwrite). */
    void saveAll(List<T> entities);

    /** Finds an entity by its primary identifier. */
    Optional<T> findById(ID id);

    /** Returns all stored entities. */
    List<T> findAll();

    /** Loads all entities from the JSON backing file into memory. */
    void load();

    /** Flushes all in-memory entities to the JSON backing file. */
    void persist();
}
