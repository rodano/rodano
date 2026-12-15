package ch.rodano.core.services.bll.event;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.event.EventModel;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.event.Progression;
import ch.rodano.core.model.exception.WrongDataConditionException;
import ch.rodano.core.model.form.Form;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatus;
import ch.rodano.core.utils.ACL;

public interface EventService {

	/**
	 * Create an event and its configured datasets, forms and workflow statuses, applying creation rules.
	 * @param scope the containing scope
	 * @param eventModel the event model to instantiate
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @return the created event, or an existing empty instance when creation reuses one
	 * @throws WrongDataConditionException if creation prerequisites are not met
	 */
	Event create(
		Scope scope,
		EventModel eventModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create the mandatory events configured on the scope model.
	 * @param scope the containing scope
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @return the mandatory event instances
	 */
	List<Event> createAll(
		Scope scope,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Persist an event after checking scope removal and scope and event locks.
	 * @param scope the containing scope
	 * @param event the event to save
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void save(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Remove an event after validating its scope and lock state.
	 * Repeated removal makes no changes.
	 *
	 * @param scope Scope containing the event
	 * @param event Event to remove
	 * @param context Database action context
	 * @param rationale Reason for the removal
	 */
	void delete(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Restore an event after validating its scope and lock state.
	 * Restoring an enabled event makes no changes.
	 *
	 * @param scope Scope containing the event
	 * @param event Event to restore
	 * @param context Database action context
	 * @param rationale Reason for the restoration
	 */
	void restore(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Lock and persist a nonremoved event in a nonremoved scope.
	 * @param scope the containing scope
	 * @param event the event to lock
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void lock(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Unlock and persist a nonremoved event in a nonremoved scope.
	 * @param scope the containing scope
	 * @param event the event to unlock
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void unlock(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Validate fields attached to the event
	 * @param scope Event's scope
	 * @param event The event
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 */
	void validateFields(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Update the event date. Note that this action can modify dates of the events that are dependent on the provided event.
	 * @param scope The event's scope
	 * @param event The event
	 * @param date  The new event date
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 * @return  Updated event
	 */
	Event updateDate(
		Scope scope,
		Event event,
		ZonedDateTime date,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Reset dates of all events on scope.
	 * @param scope The scope
	 * @param context   Action context
	 * @param rationale The rationale for the operation
	 */
	void resetDates(
		Scope scope,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Get nonremoved events in a scope.
	 * @param scope the containing scope
	 * @return the nonremoved events
	 */
	List<Event> getAll(Scope scope);

	/**
	 * Resolve the event containing a dataset.
	 * @param dataset the dataset to resolve
	 * @return its event, or empty for a dataset directly attached to a scope
	 */
	Optional<Event> get(Dataset dataset);

	/**
	 * Resolve the event containing a form.
	 * @param form the form to resolve
	 * @return its event, or empty for a form directly attached to a scope
	 */
	Optional<Event> get(Form form);

	/**
	 * Resolve the event referenced by a workflow status.
	 * @param workflowStatus the workflow status to resolve
	 * @return its event, or empty when the status has no event reference
	 */
	Optional<Event> get(WorkflowStatus workflowStatus);

	/**
	 * Get an event by its scope, model and group number.
	 * @param scope the containing scope
	 * @param eventModel the required event model
	 * @param eventGroupNumber the zero-based event group number
	 * @return the matching event
	 */
	Event get(
		Scope scope,
		EventModel eventModel,
		int eventGroupNumber
	);

	/**
	 * Search for events for the given scope and the given ACL.
	 *
	 * @param scope The scope
	 * @param acl The ACL
	 * @return Events associated with the scope
	 */
	List<Event> search(Scope scope, ACL acl);

	/**
	 * Get all the events (including removed ones) matching the provided event model.
	 *
	 * @param eventModel The event model
	 * @return The events matching the event model
	 */
	List<Event> getAllIncludingRemoved(EventModel eventModel);

	/**
	 * Get all the events (including removed ones) for the given scope.
	 *
	 * @param scope The scope
	 * @return Events associated with the scope
	 */
	List<Event> getAllIncludingRemoved(Scope scope);

	/**
	 * Get all the events (including removed ones) for the given scope and event model.
	 *
	 * @param scope The scope
	 * @param eventModel The event model
	 * @return Events associated with the scope and the event model
	 */
	List<Event> getAllIncludingRemoved(Scope scope, EventModel eventModel);

	/**
	 * Get the events for the given scope and event model.
	 *
	 * @param scope The scope
	 * @param eventModel The event mode
	 * @return Events associated with the scope and the event model
	 */
	List<Event> getAll(Scope scope, EventModel eventModel);

	/**
	 * Calculate the expected date from nonremoved reference events and the model's deadline.
	 * @param scope the containing scope
	 * @param event the event whose date to calculate
	 * @return the calculated date, or {@code null} when no dated reference is available
	 */
	ZonedDateTime getTheoreticalDate(Scope scope, Event event);

	/**
	 * Get event's progression.
	 * @param event The event
	 * @return  The event's progression
	 */
	Progression getProgression(Event event);

	/**
	 * Get the previous event in the chronological order, if any.
	 * @param event The event
	 * @return  Event preceding the given event
	 */
	Optional<Event> getPrevious(Event event);

	/**
	 * Get the next event in the chronological order, if any.
	 * @param event The event
	 * @return  Event following the given event
	 */
	Optional<Event> getNext(Event event);

	/**
	 * Get the available event models on scope.
	 * @param scope The scope
	 * @return  A list of available event models
	 */
	List<EventModel> getEventModels(Scope scope);

	/**
	 * Build an event label from its configured pattern and localized field values.
	 * @param scope the containing scope
	 * @param event the event to label
	 * @param languages the language identifiers in fallback order
	 * @return the rendered label, or the localized model shortname when no pattern is configured
	 */
	String getLabel(
		Scope scope,
		Event event,
		String... languages
	);

	/**
	 * Build an event label using the study's default language.
	 * @param scope the containing scope
	 * @param event the event to label
	 * @return the rendered label
	 */
	String getLabel(Scope scope, Event event);
}
