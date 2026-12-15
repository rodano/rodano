package ch.rodano.core.services.dao.workflow;

import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.workflow.WorkflowStatusSearch;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.WorkflowStatusAuditTrail;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.workflow.WorkflowStatus;

public interface WorkflowStatusDAOService {
	/**
	 * Find a workflow status by primary key, including removed statuses.
	 * @param pk the workflow status primary key
	 * @return the status, or {@code null} if absent
	 */
	WorkflowStatus getWorkflowStatusByPk(Long pk);

	/**
	 * Find non-removed statuses attached directly to a scope, excluding event, form and field statuses.
	 * @param scopePk the scope primary key
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByScopePk(Long scopePk);

	/**
	 * Find non-removed statuses of a workflow attached directly to a scope.
	 * @param scopePk the scope primary key
	 * @param workflowId the workflow identifier
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByScopePk(Long scopePk, String workflowId);

	/**
	 * Find non-removed statuses attached directly to scopes, excluding event, form and field statuses.
	 * @param scopePks the scope primary keys; an empty collection yields an empty list
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByScopePks(Collection<Long> scopePks);

	/**
	 * Find non-removed statuses attached directly to an event, excluding form and field statuses.
	 * @param eventPk the event primary key
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByEventPk(Long eventPk);

	/**
	 * Find non-removed statuses of a workflow attached directly to an event.
	 * @param eventPk the event primary key
	 * @param workflowId the workflow identifier
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByEventPk(Long eventPk, String workflowId);

	/**
	 * Find non-removed statuses attached directly to events, excluding form and field statuses.
	 * @param eventPks the event primary keys; an empty collection yields an empty list
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByEventPks(Collection<Long> eventPks);

	/**
	 * Find non-removed statuses associated with a form.
	 * @param formPk the form primary key
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFormPk(Long formPk);

	/**
	 * Find non-removed statuses of a workflow associated with a form.
	 * @param formPk the form primary key
	 * @param workflowId the workflow identifier
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFormPk(Long formPk, String workflowId);

	/**
	 * Find non-removed statuses associated with forms.
	 * @param formPks the form primary keys; an empty collection yields an empty list
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFormPks(Collection<Long> formPks);

	/**
	 * Find non-removed statuses associated with a field.
	 * @param fieldPk the field primary key
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFieldPk(Long fieldPk);

	/**
	 * Find non-removed statuses of a workflow associated with a field.
	 * @param fieldPk the field primary key
	 * @param workflowId the workflow identifier
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFieldPk(Long fieldPk, String workflowId);

	/**
	 * Find non-removed statuses associated with fields.
	 * @param fieldPks the field primary keys; an empty collection yields an empty list
	 * @return the matching statuses, or an empty list
	 */
	List<WorkflowStatus> getWorkflowStatusesByFieldPks(Collection<Long> fieldPks);

	/**
	 * Create or update a workflow status and record changes in its audit trail.
	 * @param ws the status to persist
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveWorkflowStatus(WorkflowStatus ws, DatabaseActionContext context, String rationale);

	/**
	 * Mark a workflow status as removed without deleting its row.
	 * @param ws the workflow status to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void removeWorkflowStatus(WorkflowStatus ws, DatabaseActionContext context, String rationale);

	/**
	 * Read workflow status audit snapshots in chronological order.
	 * @param workflowStatus the audited status
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<WorkflowStatusAuditTrail> getAuditTrails(WorkflowStatus workflowStatus, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param workflowStatus the audited status
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<WorkflowStatusAuditTrail> getAuditTrailsForProperty(WorkflowStatus workflowStatus, Optional<Timeframe> timeframe, Function<WorkflowStatusAuditTrail, Object> property);

	/**
	 * Read snapshots where the selected property values differ from the preceding snapshot within the timeframe.
	 * @param workflowStatus the audited status
	 * @param timeframe optional exclusive date bounds
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	NavigableSet<WorkflowStatusAuditTrail> getAuditTrailsForProperties(WorkflowStatus workflowStatus, Optional<Timeframe> timeframe, List<Function<WorkflowStatusAuditTrail, Object>> properties);

	/**
	 * Search non-removed statuses, excluding removed scopes, events, forms and field datasets joined by the query.
	 * @param search the scope, workflow and optional filtering, ordering and pagination criteria
	 * @return a page of matching statuses with pagination metadata
	 */
	PagedResult<WorkflowStatus> search(WorkflowStatusSearch search);
}
