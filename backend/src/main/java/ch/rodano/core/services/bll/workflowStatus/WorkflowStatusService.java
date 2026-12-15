package ch.rodano.core.services.bll.workflowStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.workflow.WorkflowStatusSearch;
import ch.rodano.configuration.model.validator.Validator;
import ch.rodano.configuration.model.workflow.Action;
import ch.rodano.configuration.model.workflow.Workflow;
import ch.rodano.configuration.model.workflow.WorkflowState;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.form.Form;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatus;
import ch.rodano.core.model.workflow.Workflowable;

public interface WorkflowStatusService {

	//// Workflow status functions

	/**
	 * Persist a workflow status after checking its data family's locks and removal state.
	 * @param family the scope, event, form, dataset and field context of the status
	 * @param workflowStatus the status to save
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void save(
		DataFamily family,
		WorkflowStatus workflowStatus,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Transition a workflow status to a different state and execute the workflow's rules.
	 * Selecting the current state makes no changes.
	 * @param family the data family containing the status
	 * @param workflowStatus the status to update
	 * @param state the target workflow state
	 * @param data additional data available to workflow rules
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void updateState(
		DataFamily family,
		WorkflowStatus workflowStatus,
		WorkflowState state,
		Map<String, Object> data,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Remove a workflow status after checking its data family's locks and removal state.
	 * @param family the data family containing the status
	 * @param workflowStatus the status to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void remove(
		DataFamily family,
		WorkflowStatus workflowStatus,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Search workflow statuses using the supplied filters and pagination.
	 * @param search the status selection and pagination criteria
	 * @return the matching page of workflow statuses
	 */
	PagedResult<WorkflowStatus> search(WorkflowStatusSearch search);

	//// Workflowable functions

	/**
	 * Initialize a workflow on a workflowable.
	 *
	 * @return The workflow status created
	 */
	WorkflowStatus create(
		DataFamily family,
		Workflowable workflowable,
		Workflow workflow,
		Optional<WorkflowState> state,
		Optional<Action> action,
		Optional<Validator> validator,
		Map<String, Object> data,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Initialize a workflow on a workflowable with default state and no validator and no data
	 * Mainly used to create a workflow initialized by a user.
	 *
	 * @return The workflow status created
	 */
	WorkflowStatus create(
		final DataFamily family,
		Workflowable workflowable,
		Workflow workflow,
		Action action,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Initialize a workflow on a workflowable with default state, no action and no validator.
	 * Mainly used to create a system workflow.
	 *
	 * @return The workflow status created
	 */
	WorkflowStatus create(
		DataFamily family,
		Workflowable workflowable,
		Workflow workflow,
		Map<String, Object> data,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Initialize all workflows configured on a workflowable.
	 * @param workflowable  The workflowable
	 * @return              All the workflow statuses created
	 */
	List<WorkflowStatus> createAll(
		DataFamily family,
		Workflowable workflowable,
		Map<String, Object> data,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Reset mandatory workflow statuses on a workflowable and remove the remaining statuses.
	 * @param family the data family containing the workflowable
	 * @param workflowable the object whose workflow statuses are reset or removed
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void resetMandatoryAndRemoveTheRest(
		DataFamily family,
		Workflowable workflowable,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Resolve the scope, event, form or field carrying a workflow status.
	 * @param workflowStatus the status whose owner to resolve
	 * @return the workflow-bearing entity
	 */
	Workflowable getWorkflowable(WorkflowStatus workflowStatus);

	/**
	 * Get all workflow statuses on a workflowable.
	 * @return  All workflow statuses attached to the workflowable
	 */
	List<WorkflowStatus> getAll(Workflowable workflowable);

	/**
	 * Get all workflow statuses with the provided workflow on a workflowable.
	 * @return  All workflow statuses attached to the workflowable
	 */
	List<WorkflowStatus> getAll(Workflowable workflowable, Workflow workflow);

	/**
	 * Get all workflow statuses with the provided workflow state on a workflowable.
	 * @return  All workflow statuses attached to the workflowable
	 */
	List<WorkflowStatus> getAll(Workflowable workflowable, WorkflowState workflowState);

	/**
	 * Get the current workflow status with the provided workflow, if any.
	 * @return  The most recently modified workflow status
	 */
	Optional<WorkflowStatus> getMostRecent(Workflowable workflowable, Workflow workflow);

	/**
	 * Get the current workflow status with the provided workflow state, if any.
	 * @return  The most recently modified workflow status
	 */
	Optional<WorkflowStatus> getMostRecent(Workflowable workflowable, WorkflowState workflowState);

	/**
	 * Get workflow statuses linked to a given form (workflow statuses on the form itself or on its descendant entities).
	 * @param scope The scope containing the form
	 * @param event The optional event containing the form (empty if the form is directly attached to a scope)
	 * @param form The form
	 * @return A list of workflow statuses
	 */
	List<WorkflowStatus> getContained(
		Scope scope,
		Optional<Event> event,
		Form form
	);

	/**
	 * Get workflow statuses linked to the provided forms (workflow statuses on the forms themselves or on their descendant entities).
	 * @param scope The scope containing the forms
	 * @param event The optional event containing the form (empty if the form is directly attached to a scope)
	 * @param forms The forms
	 * @return A list of workflow statuses
	 */
	Map<Form, List<WorkflowStatus>> getContained(
		Scope scope,
		Optional<Event> event,
		List<Form> forms
	);

	/**
	 * Resolve the containing entities referenced by a workflow status.
	 * @param workflowStatus the status whose context to reconstruct
	 * @return the data family containing the status
	 */
	DataFamily createDataFamily(WorkflowStatus workflowStatus);

}
