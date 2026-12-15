package ch.rodano.core.services.bll.dataset;

import java.util.Collection;
import java.util.Optional;

import ch.rodano.api.controller.form.exception.DatasetSubmissionException;
import ch.rodano.api.dataset.DatasetCreationDTO;
import ch.rodano.api.dataset.DatasetSubmissionDTO;
import ch.rodano.api.dataset.DatasetUpdateDTO;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.utils.ACL;

public interface DatasetSubmissionService {

	/**
	 * Apply updates to existing datasets after checking access and submission constraints.
	 * @param acl the access control context
	 * @param scope the containing scope
	 * @param event the containing event, or empty for scope datasets
	 * @param datasets the requested dataset updates
	 * @param context the database action context
	 * @param rationale the optional reason recorded in the audit trail
	 * @return the updated datasets
	 * @throws DatasetSubmissionException if an update cannot be applied
	 */
	Collection<Dataset> saveDatasets(
		ACL acl,
		Scope scope,
		Optional<Event> event,
		Collection<DatasetUpdateDTO> datasets,
		DatabaseActionContext context,
		Optional<String> rationale
	) throws DatasetSubmissionException;

	/**
	 * Create and populate multiple datasets after checking access and submission constraints.
	 * @param acl the access control context
	 * @param scope the containing scope
	 * @param event the containing event, or empty for scope datasets
	 * @param datasetCreationDTO the requested dataset creations
	 * @param context the database action context
	 * @param rationale the optional reason recorded in the audit trail
	 * @return the created datasets
	 * @throws DatasetSubmissionException if a creation cannot be applied
	 */
	Collection<Dataset> createAndSaveDatasets(
		ACL acl,
		Scope scope,
		Optional<Event> event,
		Collection<DatasetCreationDTO> datasetCreationDTO,
		DatabaseActionContext context,
		Optional<String> rationale
	) throws DatasetSubmissionException;

	/**
	 * Apply dataset creation, update, restoration and removal requests.
	 * @param acl the access control context
	 * @param scope the containing scope
	 * @param event the containing event, or empty for scope datasets
	 * @param datasetSubmissionDTO the requested dataset operations
	 * @param context the database action context
	 * @param rationale the optional reason recorded in the audit trail
	 * @return the datasets produced by the submission
	 * @throws DatasetSubmissionException if a requested operation cannot be applied
	 */
	Collection<Dataset> submit(ACL acl, Scope scope, Optional<Event> event, DatasetSubmissionDTO datasetSubmissionDTO, DatabaseActionContext context, Optional<String> rationale)
		throws DatasetSubmissionException;
}
