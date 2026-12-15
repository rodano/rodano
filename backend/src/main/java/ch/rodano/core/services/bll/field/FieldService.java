package ch.rodano.core.services.bll.field;

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import ch.rodano.configuration.model.field.FieldModel;
import ch.rodano.configuration.model.field.PossibleValue;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.exception.LockedObjectException;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatus;
import ch.rodano.core.services.plugin.validator.exception.BadlyFormattedValue;
import ch.rodano.core.services.plugin.validator.exception.InvalidValueException;

public interface FieldService {

	/**
	 * Create a field.
	 * @param dataset       The dataset
	 * @param fieldModel    Field model
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @return              New field
	 */
	Field create(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		FieldModel fieldModel,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Create all fields in the dataset.
	 * @param dataset       The dataset
	 * @param context       Action context
	 * @param rationale     The rationale for the operation
	 * @return              New fields
	 */
	List<Field> createAll(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Get the possible values of the field as defined in the field model, or use the possible value provider, if defined.
	 * @return A list of possible values for the field
	 */
	List<PossibleValue> getPossibleValues(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field
	);

	/**
	 * Format the string value of a field to a readable label.
	 * @return A readable label of the field value
	 */
	String valueToLabel(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field,
		String value,
		String... languages
	);

	/**
	 * Get the latest value of the field at the provided point in time. If the date is not provided,
	 * the latest value of the field is returned.
	 * @return The latest value of the field.
	 */
	String getLatestValue(Field field, Optional<ZonedDateTime> date);

	/**
	 * Create a readable label from the field's value.
	 * @return A readable label
	 */
	String getValueLabel(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field,
		Optional<ZonedDateTime> date,
		String... languages
	);

	/**
	 * Convert the current stored value using the field model's value type.
	 * @param field the field whose value to convert
	 * @return the typed value, or {@code null} for an empty value
	 */
	Object getValueObject(Field field);

	/**
	 * Convert a current or historical value using the field model's value type.
	 * @param field the field whose value to convert
	 * @param date the historical cutoff, or empty for the current value
	 * @return the typed value, or {@code null} when no value exists at the requested time
	 */
	Object getValueObject(Field field, Optional<ZonedDateTime> date);

	/**
	 * Evaluate the value formula of a nonplugin field without persisting the result.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field whose default to evaluate
	 * @return the calculated default, or {@code null} for plugin fields or fields without a formula
	 */
	String getDefaultValue(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field
	);

	/**
	 * Calculate a plugin field's value using its formula or export plugin.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to calculate
	 * @return the calculated value, or an empty string for a nonplugin field
	 */
	String getPluginValue(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field
	);

	/**
	 * Get a stored value, using the default formula only for an empty current value.
	 * Historical values are returned without applying a default.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to interpret
	 * @param date the historical cutoff, or empty for the current value
	 * @return the stored or default value, which may be {@code null}
	 */
	String getInterpretedValue(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field,
		Optional<ZonedDateTime> date
	);

	/**
	 * Update a field value and save it
	 *
	 * @param field   The field
	 * @param value   The new value
	 * @param context The context of the update
	 */
	void updateValue(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field,
		String value,
		DatabaseActionContext context,
		String rationale
	) throws InvalidValueException, BadlyFormattedValue;

	/**
	 * Reset a field's workflows and clear its value, executing rules when a value was present.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to reset
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @throws LockedObjectException if the field's data family is locked
	 */
	void reset(
		Scope scope,
		Optional<Event> event,
		Dataset dataset,
		Field field,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Get the fields contained in a collection of datasets.
	 * @param datasets the containing datasets
	 * @return the fields in those datasets
	 */
	List<Field> get(Collection<Dataset> datasets);

	/**
	 * Get all fields contained in a dataset.
	 * @param dataset the containing dataset
	 * @return the dataset's fields
	 */
	List<Field> getAll(Dataset dataset);

	/**
	 * Get fields of selected models contained in a dataset.
	 * @param dataset the containing dataset
	 * @param fieldModels the field models to include
	 * @return the matching fields
	 */
	List<Field> getAll(Dataset dataset, Collection<FieldModel> fieldModels);

	/**
	 * Get the first field matching a model in a dataset.
	 * @param dataset the containing dataset
	 * @param fieldModel the required field model
	 * @return the matching field
	 * @throws NoSuchElementException if no field matches
	 */
	Field get(Dataset dataset, FieldModel fieldModel);

	/**
	 * Resolve the field referenced by a workflow status.
	 * @param workflowStatus the workflow status to resolve
	 * @return the referenced field, or empty when the status has no field reference
	 */
	Optional<Field> get(WorkflowStatus workflowStatus);

}
