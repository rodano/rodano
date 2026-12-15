package ch.rodano.core.services.dao.strategy;

import java.util.List;

import org.jooq.Query;
import org.jooq.Record;
import org.jooq.ResultQuery;
import org.jooq.Table;
import org.jooq.UpdatableRecord;

import ch.rodano.core.model.common.HardDeletableObject;
import ch.rodano.core.model.common.IdentifiableObject;

/**
 * Execute persistence operations and maintain object identity within the current unit of work.
 */
public interface DAOStrategy {
	/**
	 * Execute a query without caching records or objects, applying post-load hooks to persistent objects.
	 *
	 * <p>The unit-of-work cache preserves object identity, not just query results. Service operations rely on
	 * receiving the same Java instance for a persisted object throughout that unit of work, so a change made
	 * through one service is visible through references already held by its callers. For example, when a field
	 * update triggers a configured workflow transition, the previously fetched status reflects that transition:</p>
	 * <pre>{@code
	 * final var status = workflowStatusService.get(field, "ENROLLMENT");
	 * assertEquals("REGISTERED", status.getStateId());
	 * fieldService.saveValue(scope, Optional.of(event), dataset, field, "Y", context, TEST_RATIONALE);
	 * assertEquals("WITHDRAWN", status.getStateId());
	 * }</pre>
	 * <p>The workflow service must update the same cached status instance that the caller holds; this identity
	 * guarantee is scoped to the current unit of work, not shared across independent requests or units of work.
	 * This method bypasses that cache and returns independently mapped instances. If the caller fetched
	 * {@code status} through this method, it would not observe a transition applied to the cached instance.</p>
	 *
	 * <p>Use this method only for read-only processing that does not depend on observing subsequent changes
	 * through other services. Use {@link #find(Table, ResultQuery, Class)} when objects participate in such operations.</p>
	 * @param <R> the query record type
	 * @param <T> the mapped object type
	 * @param query the query to execute
	 * @param clazz the class used to map records
	 * @return the mapped objects, or an empty list
	 */
	<R extends org.jooq.Record, T extends IdentifiableObject> List<T> executeQuery(ResultQuery<R> query, Class<T> clazz);

	/**
	 * Execute a query, cache its records and reuse object instances already present in the current unit of work.
	 * Post-load hooks are applied to newly mapped persistent objects before resolving cached instances.
	 * @param <R> the table record type
	 * @param <T> the mapped object type
	 * @param table the table used as the record cache key
	 * @param query the query to execute
	 * @param clazz the class used to map records
	 * @return the matching object instances, or an empty list
	 */
	<R extends org.jooq.Record, T extends IdentifiableObject> List<T> find(Table<R> table, ResultQuery<R> query, Class<T> clazz);

	/**
	 * Execute a permanent-deletion query without evicting cached records or objects.
	 * @param query the deletion query
	 * @throws IllegalStateException if the current unit of work forbids writes
	 */
	void executeHardDeleteQuery(Query query);

	/**
	 * Insert an object, assign its generated primary key and cache the inserted record and object.
	 * @param <R> the table record type
	 * @param <T> the object type
	 * @param table the destination table
	 * @param o the object to insert
	 * @return the object instance resolved through the current unit-of-work cache
	 * @throws IllegalStateException if the current unit of work forbids writes
	 */
	<R extends Record, T extends IdentifiableObject> T insert(Table<R> table, T o);

	/**
	 * Insert record values other than the primary key without updating the supplied record or cache.
	 * @param <R> the updatable record type
	 * @param table the destination table
	 * @param record the record values to insert
	 * @throws IllegalStateException if the current unit of work forbids writes
	 */
	<R extends UpdatableRecord<R>> void insert(Table<R> table, R record);

	/**
	 * Update an existing row by primary key using the object's mapped values.
	 * The supplied object is returned without refreshing the cached record snapshot.
	 * @param <R> the table record type
	 * @param <T> the object type
	 * @param table the destination table
	 * @param o the object to persist
	 * @return the supplied object
	 * @throws IllegalStateException if the current unit of work forbids writes
	 */
	<R extends Record, T extends IdentifiableObject> T save(Table<R> table, T o);

	/**
	 * Permanently delete an object's row and evict its record and object from the current unit-of-work cache.
	 * @param <R> the table record type
	 * @param <T> the hard-deletable object type
	 * @param table the table containing the row
	 * @param o the object to delete
	 * @throws IllegalStateException if the current unit of work forbids writes
	 */
	<R extends Record, T extends HardDeletableObject> void delete(Table<R> table, T o);

	/**
	 * Read a cached record snapshot without querying the database.
	 * @param <R> the table record type
	 * @param table the record's table
	 * @param recordPk the record primary key
	 * @return the cached snapshot, or {@code null} if no snapshot is cached
	 */
	<R extends Record> Record retrieveCachedRecord(Table<R> table, Long recordPk);
}
