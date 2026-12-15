package ch.rodano.core.services.bll.field;

import java.util.Optional;

import ch.rodano.configuration.model.validator.Validator;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.plugin.validator.exception.ValidatorException;

public interface ValidationService {

	/**
	 * Apply the field model's nonblocking validators to the current value.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to check
	 * @throws ValidatorException if a validator rejects the value or cannot validate it
	 */
	void applyNonBlockingValidators(Scope scope, Optional<Event> event, Dataset dataset, Field field) throws ValidatorException;

	/**
	 * Apply the field model's blocking validators to the current value.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to check
	 * @throws ValidatorException if a validator rejects the value or cannot validate it
	 */
	void applyBlockingValidators(Scope scope, Optional<Event> event, Dataset dataset, Field field) throws ValidatorException;

	/**
	 * Check a field's current value against a specific validator.
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the field to check
	 * @param validator the validator to apply
	 * @throws ValidatorException if the validator rejects the value or cannot validate it
	 */
	void checkValue(Scope scope, Optional<Event> event, Dataset dataset, Field field, Validator validator) throws ValidatorException;

	/**
	 * Validate a field and synchronize its validator workflow statuses.
	 * @param scope the scope containing the field
	 * @param event the optional event containing the field
	 * @param dataset the dataset containing the field
	 * @param field the field to validate
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void validateField(Scope scope, Optional<Event> event, Dataset dataset, Field field, DatabaseActionContext context, String rationale);
}
