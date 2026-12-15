package ch.rodano.core.services.dao.dataset;

import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.DatasetAuditTrail;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Timeframe;

/**
 * Persist datasets and read their audit history. Scope-based queries return only directly attached datasets,
 * excluding event datasets. Collection queries exclude removed datasets unless named {@code getAll...},
 * selected by primary key, or explicitly configured to include them. Unordered queries do not promise result order.
 */
public interface DatasetDAOService {

	/**
	 * Get the dataset associated with a given primary key
	 * @param pk the dataset primary key
	 * @return the dataset, including removed datasets, or {@code null} if absent
	 */
	Dataset getDatasetByPk(Long pk);

	/**
	 * Find datasets by primary keys, including removed datasets.
	 * @param pks the primary keys; an empty collection yields an empty list
	 * @return the matching datasets, without placeholders for missing keys
	 */
	List<Dataset> getDatasetsByPks(Collection<Long> pks);

	/**
	 * Search for datasets matching the provided criteria
	 * @param scopePk The primary key of the scope
	 * @param eventPk The primary key of the event. When empty, look for datasets that are directly attached to the scope.
	 * @param includeDeleted whether to include removed datasets
	 * @param datasetModelIds The dataset model ids to filter by
	 * @return The list of datasets matching the criteria
	 */
	List<Dataset> search(Long scopePk, Optional<Long> eventPk, boolean includeDeleted, Optional<Collection<String>> datasetModelIds);

	/**
	 * Get all the datasets (including deleted) matching the provided dataset model ids
	 *
	 * @param datasetModelIds The dataset model ids
	 * @return The datasets matching the dataset model ids
	 */
	List<Dataset> getAllDatasetsByDatasetModelIds(Collection<String> datasetModelIds);

	/**
	 * Find non-removed datasets attached directly to a scope, excluding event datasets.
	 *
	 * @param scopePk The scope pk
	 * @return The datasets associated with the scope pk
	 */
	List<Dataset> getDatasetsByScopePk(Long scopePk);

	/**
	 * Get the datasets associated with a given scope pk and dataset model ids
	 *
	 * @param scopePk The scope pk
	 * @param datasetModelIds The dataset model ids
	 * @return The datasets associated with the scope pk and dataset model ids
	 */
	List<Dataset> getDatasetsByScopePkAndDatasetModelIds(Long scopePk, Collection<String> datasetModelIds);

	/**
	 * Get all the datasets (including deleted) associated with the given scope pk
	 *
	 * @param scopePk The scope pk
	 * @return The datasets associated with the scope
	 */
	List<Dataset> getAllDatasetsByScopePk(Long scopePk);

	/**
	 * Get all the datasets (including deleted) associated with the given scope pk and dataset model ids
	 * @param scopePk The scope pk
	 * @param datasetModelIds The dataset model ids
	 * @return The datasets associated with the scope pk and dataset model ids
	 */
	List<Dataset> getAllDatasetsByScopePkAndDatasetModelIds(Long scopePk, Collection<String> datasetModelIds);

	/**
	 * Get the datasets associated with a given event pk
	 *
	 * @param eventPk The event pk
	 * @return The datasets associated with the event pk
	 */
	List<Dataset> getDatasetsByEventPk(Long eventPk);

	/**
	 * Get the datasets associated with a given event pk and dataset model ids
	 *
	 * @param eventPk The event pk
	 * @param datasetModelIds The dataset model ids
	 * @return The datasets associated with the event pk and dataset model ids
	 */
	List<Dataset> getDatasetsByEventPkAndDatasetModelIds(Long eventPk, Collection<String> datasetModelIds);

	/**
	 * Get all the datasets (including deleted) associated with the given event pk
	 *
	 * @param eventPk The event pk
	 * @return The datasets associated with the event pk
	 */
	List<Dataset> getAllDatasetsByEventPk(Long eventPk);

	/**
	 * Get all the datasets (including deleted) associated with the given event pk and dataset model ids
	 * @param eventPk The pk of the event
	 * @param datasetModelIds The dataset model ids
	 * @return The datasets associated with the event pk and dataset model ids
	 */
	List<Dataset> getAllDatasetsByEventPkAndDatasetModelIds(Long eventPk, Collection<String> datasetModelIds);

	/**
	 * Mark a dataset as removed in the database.
	 *
	 * @param dataset The dataset to remove
	 * @param context The context of the action
	 * @param rationale The rationale for the operation
	 */
	void removeDataset(Dataset dataset, DatabaseActionContext context, String rationale);

	/**
	 * Clear a dataset's removal flag in the database and record the restoration in its audit trail.
	 *
	 * @param dataset The dataset to restore
	 * @param context The context of the action
	 * @param rationale The rationale for the operation
	 */
	void restoreDataset(Dataset dataset, DatabaseActionContext context, String rationale);

	/**
	 * Save a dataset in the database
	 *
	 * @param dataset The dataset to create/update
	 * @param context The context of the action
	 * @param rationale The rationale for the operation
	 */
	void saveDataset(Dataset dataset, DatabaseActionContext context, String rationale);

	/**
	 * Read dataset audit snapshots in chronological order.
	 * @param dataset the audited dataset
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<DatasetAuditTrail> getAuditTrails(Dataset dataset, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param dataset the audited dataset
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<DatasetAuditTrail> getAuditTrailsForProperty(Dataset dataset, Optional<Timeframe> timeframe, Function<DatasetAuditTrail, Object> property);

	/**
	 * Read snapshots where the selected property values differ from the preceding snapshot within the timeframe.
	 * @param dataset the audited dataset
	 * @param timeframe optional exclusive date bounds
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	NavigableSet<DatasetAuditTrail> getAuditTrailsForProperties(Dataset dataset, Optional<Timeframe> timeframe, List<Function<DatasetAuditTrail, Object>> properties);

}
