package ch.rodano.core.services.bll.export.dct;

import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.configuration.model.export.DocumentHelper;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.plugin.validator.exception.BadlyFormattedValue;
import ch.rodano.core.services.plugin.validator.exception.InvalidValueException;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringTestConfiguration
@Transactional
public class CRFDocumentationServiceTest extends DatabaseTest {
	@Autowired
	private CRFDocumentationServiceImpl crfDocumentationService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private WorkflowStatusService workflowStatusService;

	@Autowired
	private TestHelperService testHelperService;

	@Test
	@DisplayName("Field archive XML contains field values and workflow history")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void fieldArchiveTrailsContainFieldAndWorkflowHistory() throws InvalidValueException, BadlyFormattedValue {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("DATE_OF_FIRST_SYMPTOMS"));

		fieldService.updateValue(patient, Optional.empty(), dataset, field, "01.2015", context, "First value");
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "02.2015", context, "Updated value");

		final var workflow = studyService.getStudy().getWorkflow("SOURCE_DATA_VERIFICATION");
		workflowStatusService.create(
			new DataFamily(patient, dataset, field),
			field,
			workflow,
			Optional.of(workflow.getState("VERIFIED")),
			Optional.empty(),
			Optional.empty(),
			Collections.emptyMap(),
			context,
			TEST_RATIONALE
		);

		final var trails = crfDocumentationService.generateFieldTrailsElement(
			DocumentHelper.createDocument(),
			patient,
			Optional.empty(),
			dataset,
			field,
			Optional.empty(),
			"en"
		);

		final var values = new HashSet<String>();
		for(int index = 0; index < trails.getElementsByTagName("value").getLength(); index++) {
			final var value = trails.getElementsByTagName("value").item(index).getTextContent();
			if(!value.isBlank()) {
				values.add(value);
			}
		}
		assertEquals(Set.of("01.2015", "02.2015"), values);
		assertEquals("SOURCE_DATA_VERIFICATION", trails.getElementsByTagName("workflow").item(0).getTextContent());
		assertEquals("VERIFIED", trails.getElementsByTagName("state").item(0).getTextContent());
	}
}
