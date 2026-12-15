package ch.rodano.core.services.dao.field;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.FieldAuditTrail;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.field.Field;

/**
 * Persist fields and read their values and history. Field queries do not filter removed parent datasets.
 */
public interface FieldDAOService {
	/**
	 * Find a field by primary key.
	 * @param pk the field primary key
	 * @return the field, or {@code null} if absent
	 */
	Field getFieldByPk(Long pk);

	/**
	 * Find fields belonging to the supplied datasets.
	 * @param datasetPks the dataset primary keys; an empty collection yields an empty list
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsByDatasetPks(Collection<Long> datasetPks);

	/**
	 * Find fields of selected models in a dataset.
	 * @param datasetPk the dataset primary key
	 * @param fieldModelIds the field model identifiers; an empty collection yields an empty list
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsByDatasetPkHavingFieldModelIds(Long datasetPk, Collection<String> fieldModelIds);

	/**
	 * Find dataset fields with non-null values; empty strings count as values.
	 * @param datasetPk the dataset primary key
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsFromDatasetWithAValue(Long datasetPk);

	/**
	 * Create or update a field and record changes in its audit trail.
	 * @param field the field to persist
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveField(Field field, DatabaseActionContext context, String rationale);

	/**
	 * Find fields in datasets attached directly to a scope, excluding event datasets.
	 * @param scopePk the scope primary key
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsByScopePk(Long scopePk);

	/**
	 * Find fields with non-null values in datasets attached directly to a scope.
	 * @param scopePk the scope primary key
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsFromScopeWithAValue(Long scopePk);

	/**
	 * Check for a non-null field value in datasets attached directly to a scope.
	 * @param scopePk the scope primary key
	 * @return whether at least one such field exists
	 */
	boolean doesScopeHaveFieldsWithAValue(Long scopePk);

	/**
	 * Find fields in datasets attached to an event.
	 * @param eventPk the event primary key
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsByEventPk(Long eventPk);

	/**
	 * Find fields with non-null values in datasets attached to an event.
	 * @param eventPk the event primary key
	 * @return the matching fields, or an empty list
	 */
	List<Field> getFieldsFromEventWithAValue(Long eventPk);

	/**
	 * Check for a non-null field value in datasets attached to an event.
	 * @param eventPk the event primary key
	 * @return whether at least one such field exists
	 */
	boolean doesEventHaveFieldsWithAValue(Long eventPk);

	/**
	 * Read field audit snapshots in chronological order.
	 * @param field the audited field
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<FieldAuditTrail> getAuditTrails(Field field, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param field the audited field
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<FieldAuditTrail> getAuditTrailsForProperty(Field field, Optional<Timeframe> timeframe, Function<FieldAuditTrail, Object> property);

	/**
	 * Read property-change snapshots for several fields in one query.
	 * @param fields the fields to audit; an empty collection yields an empty map
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return snapshots grouped by field primary key; fields with no snapshots are omitted
	 */
	Map<Long, NavigableSet<FieldAuditTrail>> getAuditTrailsForProperty(Collection<Field> fields, Optional<Timeframe> timeframe, Function<FieldAuditTrail, Object> property);
}
