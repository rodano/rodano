package ch.rodano.core.services.bll.field;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.plugin.validator.exception.ValidatorException;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringTestConfiguration
@Transactional
public class RequiredFieldValidationTest extends DatabaseTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private ValidationService validationService;

	@ParameterizedTest
	@CsvSource({
		"EYES_COLOR,Blue", "HORSEPOWER,120", "BIRTH_DATE,1980", "DATE_OF_FIRST_STUDY_DRUG,Unknown.Unknown.Unknown",
		"GENDER,FEMALE", "EMPLOYMENT_TYPE,FULL_TIME", "VEHICLE,CAR"
	})
	@Tag("FIELD_VALIDATION")
	@Tag("BLOCKING_VALIDATOR")
	public void requiredValidatorBlocksEmptyValuesButAcceptsPopulatedFields(final String fieldModelId, final String value) throws Exception {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, model);
		final var fieldModel = model.getFieldModel(fieldModelId);
		final var originalValidators = fieldModel.getValidatorIds();
		try {
			fieldModel.setValidatorIds(List.of("REQUIRED"));
			final var field = fieldService.get(dataset, fieldModel);
			fieldService.updateValue(patient, Optional.empty(), dataset, field, "", context, TEST_RATIONALE);
			assertThrows(ValidatorException.class, () -> validationService.applyBlockingValidators(patient, Optional.empty(), dataset, field));
			fieldService.updateValue(patient, Optional.empty(), dataset, field, value, context, TEST_RATIONALE);
			assertDoesNotThrow(() -> validationService.applyBlockingValidators(patient, Optional.empty(), dataset, field));
		}
		finally {
			fieldModel.setValidatorIds(originalValidators);
		}
	}
}
