package ch.rodano.core.services.dao.form;

import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.FormAuditTrail;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.form.Form;

/**
 * Persist forms and read their audit history. Scope-based queries return only directly attached forms,
 * excluding event forms. Collection queries exclude removed forms unless named {@code getAll...}
 * or explicitly configured to include them. Unordered queries do not promise result order.
 */
public interface FormDAOService {

	/**
	 * Get the form associated with a given primary key
	 * @param pk the form primary key
	 * @return the form, including removed forms, or {@code null} if absent
	 */
	Form getFormByPk(Long pk);

	/**
	 * Search for forms matching the provided criteria
	 * @param scopePk The primary key of the scope
	 * @param eventPk The primary key of the event. When empty, look for forms that are directly attached to the scope.
	 * @param includeDeleted whether to include removed forms
	 * @param formModelIds The form model ids to filter by
	 * @return The list of forms matching the criteria
	 */
	List<Form> search(Long scopePk, Optional<Long> eventPk, boolean includeDeleted, Optional<Collection<String>> formModelIds);

	/**
	 * Find non-removed forms attached directly to a scope, excluding event forms.
	 *
	 * @param scopePk The scope pk
	 * @return The forms associated with the scope pk
	 */
	List<Form> getFormsByScopePk(Long scopePk);

	/**
	 * Get the forms associated with a given scope pk and form model ids
	 *
	 * @param scopePk The scope pk
	 * @param formModelIds The form model ids
	 * @return The forms associated with the scope pk and form model ids
	 */
	List<Form> getFormsByScopePkAndFormModelIds(Long scopePk, Collection<String> formModelIds);

	/**
	 * Get all the forms (including deleted) associated with the given scope pk
	 *
	 * @param scopePk The scope pk
	 * @return The forms associated with the scope
	 */
	List<Form> getAllFormsByScopePk(Long scopePk);

	/**
	 * Get all the forms (including deleted) associated with the given scope pk and form model ids
	 * @param scopePk The scope pk
	 * @param formModelIds The form model ids
	 * @return The forms associated with the scope pk and form model ids
	 */
	List<Form> getAllFormsByScopePkAndFormModelIds(Long scopePk, Collection<String> formModelIds);

	/**
	 * Get the forms associated with a given event pk
	 *
	 * @param eventPk The event pk
	 * @return The forms associated with the event pk
	 */
	List<Form> getFormsByEventPk(Long eventPk);

	/**
	 * Get the forms associated with a given event pk and form model ids
	 *
	 * @param eventPk The event pk
	 * @param formModelIds The form model ids
	 * @return The forms associated with the event pk and form model ids
	 */
	List<Form> getFormsByEventPkAndFormModelIds(Long eventPk, Collection<String> formModelIds);

	/**
	 * Get all the forms (including deleted) associated with the given event pk
	 *
	 * @param eventPk The event pk
	 * @return The forms associated with the event pk
	 */
	List<Form> getAllFormsByEventPk(Long eventPk);

	/**
	 * Get all the forms (including deleted) associated with the given event pk and form model ids
	 * @param eventPk The pk of the event
	 * @param formModelIds The form model ids
	 * @return The forms associated with the event pk and form model ids
	 */
	List<Form> getAllFormsByEventPkAndFormModelIds(Long eventPk, Collection<String> formModelIds);

	/**
	 * Mark a form as removed in the database.
	 *
	 * @param form the form to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void removeForm(Form form, DatabaseActionContext context, String rationale);

	/**
	 * Restore a form
	 *
	 * @param form    The form to restore
	 * @param context The context in which the action takes place
	 * @param rationale The rationale for the operation
	 */
	void restoreForm(Form form, DatabaseActionContext context, String rationale);

	/**
	 * Create or update a form
	 *
	 * @param form    The form to create or update
	 * @param context The context in which the action takes place
	 * @param rationale The rationale for the operation
	 */
	void saveForm(Form form, DatabaseActionContext context, String rationale);

	/**
	 * Read form audit snapshots in chronological order.
	 * @param form the audited form
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<FormAuditTrail> getAuditTrails(Form form, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param form the audited form
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<FormAuditTrail> getAuditTrailsForProperty(Form form, Optional<Timeframe> timeframe, Function<FormAuditTrail, Object> property);

	/**
	 * Read snapshots where the selected property values differ from the preceding snapshot within the timeframe.
	 * @param form the audited form
	 * @param timeframe optional exclusive date bounds
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	NavigableSet<FormAuditTrail> getAuditTrailsForProperties(Form form, Optional<Timeframe> timeframe, List<Function<FormAuditTrail, Object>> properties);
}
