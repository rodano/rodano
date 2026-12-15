package ch.rodano.core.services.bll.dataset;

import java.security.InvalidParameterException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.dataset.DatasetModel;
import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.exception.InconsistentStateDetectedException;
import ch.rodano.core.model.exception.MissingDataException;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.utils.ACL;

public interface DatasetService {

	/**
	 * Create and persist a candidate dataset, which serves as a pre-filled shell for a new dataset. The caller must run
	 * this inside a transaction that is rolled back after all candidate data has been materialized.
	 * @param scope         Dataset scope
	 * @param event         Dataset event
	 * @param datasetModel  Dataset model
	 * @param actor         Actor of the action
	 * @return              The dataset candidate
	 */
	Dataset createCandidate(
		Scope scope,
		Optional<Event> event,
		DatasetModel datasetModel,
		Actor actor
	);

	/**
	 * Create all datasets on a scope.
	 * @param scope     The scope
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 * @return          Created datasets
	 */
	List<Dataset> createAll(
		Scope scope,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create all datasets on event.
	 * @param scope     The scope
	 * @param event     The event
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 * @return          Created datasets
	 */
	List<Dataset> createAll(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create a dataset on scope.
	 * @param scope         Scope
	 * @param datasetModel  Dataset model
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @param id            Dataset ID
	 * @return              The new dataset
	 */
	Dataset create(
		Scope scope,
		DatasetModel datasetModel,
		DatabaseActionContext context,
		String rationale,
		Optional<String> id
	);

	/**
	 * Create a dataset on scope.
	 * @param scope         Scope
	 * @param datasetModel  Dataset model
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @return              The new dataset
	 */
	Dataset create(
		Scope scope,
		DatasetModel datasetModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create a dataset on event.
	 * @param scope         Scope
	 * @param event         Event
	 * @param datasetModel  Dataset model
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @return              The new dataset
	 */
	Dataset create(
		Scope scope,
		Event event,
		DatasetModel datasetModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create a dataset on event.
	 * @param scope         Scope
	 * @param event         Event
	 * @param datasetModel  Dataset model
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @param id            Dataset ID
	 * @return              The new dataset
	 */
	Dataset create(
		Scope scope,
		Event event,
		DatasetModel datasetModel,
		DatabaseActionContext context,
		String rationale,
		Optional<String> id
	);

	/**
	 * Persist a dataset after checking its rationale, parent state and locks.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the dataset to save
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void save(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Remove a dataset after validating its rationale, parent state and locks.
	 * Repeated removal makes no changes.
	 *
	 * @param scope Scope containing the dataset
	 * @param event Event containing the dataset, if applicable
	 * @param dataset Dataset to remove
	 * @param context Database action context
	 * @param rationale Required reason for the removal
	 */
	void delete(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Restore a dataset after validating its rationale, parent state and locks.
	 * Restoring an enabled dataset makes no changes.
	 *
	 * @param scope Scope containing the dataset
	 * @param event Event containing the dataset, if applicable
	 * @param dataset Dataset to restore
	 * @param context Database action context
	 * @param rationale Required reason for the restoration
	 */
	void restore(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Reset nonplugin fields in a dataset after checking parent locks.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the dataset whose fields to reset
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void reset(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Recalculate and persist plugin field values for a dataset.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the dataset whose plugin values to refresh
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void recalculatePluginValues(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Resolve the dataset containing a field.
	 * @param field the field to resolve
	 * @return the containing dataset
	 */
	Dataset get(Field field);

	/**
	 * Search for datasets for the given scope and event and the provided ACL
	 * @param scope The scope
	 * @param event The optional event. When empty, look for datasets that are directly attached to the scope.
	 * @param datasetModels An optional filter on dataset models
	 * @param acl The ACL
	 * @return Datasets associated with the scope or one of its events, filtered by the ACL
	 */
	List<Dataset> search(Scope scope, Optional<Event> event, Optional<Collection<DatasetModel>> datasetModels, ACL acl);

	/**
	 * Get datasets of the selected models across all scopes and events, including removed datasets.
	 * @param datasetModels the models to include
	 * @return the matching datasets, including removed datasets
	 */
	List<Dataset> getAllIncludingRemoved(Collection<DatasetModel> datasetModels);

	/**
	 * Get datasets directly attached to a scope, including removed datasets.
	 * @param scope the containing scope
	 * @return the scope datasets, including removed datasets
	 */
	List<Dataset> getAllIncludingRemoved(Scope scope);

	/**
	 * Get model-filtered datasets directly attached to a scope, including removed datasets.
	 * @param scope the containing scope
	 * @param datasetModels the models to include
	 * @return the matching scope datasets, including removed datasets
	 */
	List<Dataset> getAllIncludingRemoved(Scope scope, Collection<DatasetModel> datasetModels);

	/**
	 * Get nonremoved datasets directly attached to a scope.
	 * @param scope the containing scope
	 * @return the nonremoved scope datasets
	 */
	List<Dataset> getAll(Scope scope);

	/**
	 * Get nonremoved datasets of selected models directly attached to a scope.
	 * @param scope the containing scope
	 * @param datasetModels the models to include
	 * @return the matching nonremoved scope datasets
	 */
	List<Dataset> getAll(Scope scope, Collection<DatasetModel> datasetModels);

	/**
	 * Get the unique nonremoved dataset of a single-instance model on a scope.
	 * @param scope the containing scope
	 * @param datasetModel the single-instance dataset model
	 * @return the matching dataset
	 * @throws InvalidParameterException if the model permits multiple datasets
	 * @throws MissingDataException if no dataset matches
	 * @throws InconsistentStateDetectedException if multiple datasets match
	 */
	Dataset get(Scope scope, DatasetModel datasetModel);

	/**
	 * Get datasets attached to an event, including removed datasets.
	 * @param event the containing event
	 * @return the event datasets, including removed datasets
	 */
	List<Dataset> getAllIncludingRemoved(Event event);

	/**
	 * Get model-filtered datasets attached to an event, including removed datasets.
	 * @param event the containing event
	 * @param datasetModels the models to include
	 * @return the matching event datasets, including removed datasets
	 */
	List<Dataset> getAllIncludingRemoved(Event event, Collection<DatasetModel> datasetModels);

	/**
	 * Get nonremoved datasets attached to an event.
	 * @param event the containing event
	 * @return the nonremoved event datasets
	 */
	List<Dataset> getAll(Event event);

	/**
	 * Get nonremoved datasets of selected models attached to an event.
	 * @param event the containing event
	 * @param datasetModels the models to include
	 * @return the matching nonremoved event datasets
	 */
	List<Dataset> getAll(Event event, Collection<DatasetModel> datasetModels);

	/**
	 * Get the unique nonremoved dataset of a single-instance model on an event.
	 * @param event the containing event
	 * @param datasetModel the single-instance dataset model
	 * @return the matching dataset
	 * @throws InvalidParameterException if the model permits multiple datasets
	 * @throws MissingDataException if no dataset matches
	 * @throws InconsistentStateDetectedException if multiple datasets match
	 */
	Dataset get(Event event, DatasetModel datasetModel);

	/**
	 * Validate all fields in the dataset.
	 * @param scope     Dataset scope
	 * @param event     Dataset event
	 * @param dataset   The dataset
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 */
	void validateFields(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);
}
