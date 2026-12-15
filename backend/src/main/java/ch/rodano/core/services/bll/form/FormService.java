package ch.rodano.core.services.bll.form;

import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.form.FormModel;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.exception.InconsistentStateDetectedException;
import ch.rodano.core.model.exception.MissingDataException;
import ch.rodano.core.model.form.Form;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatus;
import ch.rodano.core.utils.ACL;

public interface FormService {

	/**
	 * Create all forms for a scope.
	 *
	 * @param scope The scope
	 * @return All created forms
	 */
	List<Form> createAll(
		Scope scope,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create all forms for an event.
	 *
	 * @param scope The scope
	 * @param event The event
	 * @param context the context
	 * @return All created forms
	 */
	List<Form> createAll(
		Scope scope,
		Event event,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create a form for a scope.
	 *
	 * @param scope     The scope
	 * @param formModel  The form model
	 * @return The created form
	 */
	Form create(
		Scope scope,
		FormModel formModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create a form for an event.
	 *
	 * @param event The event
	 * @param formModel  The form model
	 * @return The created form
	 */
	Form create(
		Scope scope,
		Event event,
		FormModel formModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Persist a form after checking its containing scope and event locks.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope form
	 * @param form the form to save
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void save(
		Scope scope,
		Optional<Event> event,
		Form form,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Logically remove a form after checking the containing scope and event locks.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope form
	 * @param form the form to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void delete(
		Scope scope,
		Optional<Event> event,
		Form form,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Restore a form after checking the containing scope and event locks.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope form
	 * @param form the form to restore
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void restore(
		Scope scope,
		Optional<Event> event,
		Form form,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Search for forms for the given scope and event and the given ACL.
	 *
	 * @param scope The scope
	 * @param event The optional event. When empty, look for forms that are directly attached to the scope.
	 * @param acl The ACL
	 * @return Forms associated with the scope or one of its events, filtered by the ACL
	 */
	List<Form> search(Scope scope, Optional<Event> event, ACL acl);

	/**
	 * Get forms directly attached to a scope, including removed forms.
	 * @param scope the containing scope
	 * @return the scope forms, including removed forms
	 */
	List<Form> getAllIncludingRemoved(Scope scope);

	/**
	 * Get nonremoved forms directly attached to a scope.
	 * @param scope the containing scope
	 * @return the nonremoved scope forms
	 */
	List<Form> getAll(Scope scope);

	/**
	 * Get the unique nonremoved form of a model directly attached to a scope.
	 * @param scope the containing scope
	 * @param formModel the required form model
	 * @return the matching form
	 * @throws MissingDataException if no form matches
	 * @throws InconsistentStateDetectedException if multiple forms match
	 */
	Form get(Scope scope, FormModel formModel);

	/**
	 * Get forms attached to an event, including removed forms.
	 * @param event the containing event
	 * @return the event forms, including removed forms
	 */
	List<Form> getAllIncludingRemoved(Event event);

	/**
	 * Get nonremoved forms attached to an event.
	 * @param event the containing event
	 * @return the nonremoved event forms
	 */
	List<Form> getAll(Event event);

	/**
	 * Get the first nonremoved form matching an event and model.
	 * @param event the containing event
	 * @param formModel the required form model
	 * @return the first matching form
	 * @throws MissingDataException if no form matches
	 */
	Form get(Event event, FormModel formModel);

	/**
	 * Resolve the form referenced by a workflow status.
	 * @param workflowStatus the workflow status to resolve
	 * @return the referenced form, or empty when the status has no form reference
	 */
	Optional<Form> get(WorkflowStatus workflowStatus);
}
