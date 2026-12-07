package ch.rodano.core.services.bll.export.dct;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.configuration.model.export.DocumentHelper;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.plugin.validator.exception.BadlyFormattedValue;
import ch.rodano.core.services.plugin.validator.exception.InvalidValueException;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class CRFDocumentationServiceTest extends DatabaseTest {
	@Autowired
	private CRFDocumentationServiceImpl crfDocumentationService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private EventService eventService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private UserService userService;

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

	@Test
	@DisplayName("CRF archive PDF includes field values and their audit history")
	@Tag("CRF_ARCHIVE")
	public void crfArchivePdfContainsFieldValuesAndAuditHistory() throws InvalidValueException, BadlyFormattedValue, IOException {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var visit6 = eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0);
		final var datasetModel = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var dataset = datasetService.get(visit6, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("DATE_OF_VISIT"));
		final var validatorIds = new HashSet<>(field.getFieldModel().getValidatorIds());
		try {
			field.getFieldModel().getValidatorIds().removeAll(Set.of("AFTER_STUDY_DATE", "AFTER_LAST_VISIT"));
			fieldService.updateValue(patient, Optional.of(visit6), dataset, field, "01.03.2015", context, "Initial archive value");
			fieldService.updateValue(patient, Optional.of(visit6), dataset, field, "02.03.2015", context, "Updated archive value");
		}
		finally {
			field.getFieldModel().getValidatorIds().clear();
			field.getFieldModel().getValidatorIds().addAll(validatorIds);
		}

		final var queryWorkflow = studyService.getStudy().getWorkflow("QUERY");
		final var family = new DataFamily(patient, visit6, dataset, field);
		final var workflowStatus = workflowStatusService.create(
			family,
			field,
			queryWorkflow,
			Optional.of(queryWorkflow.getState("OPEN")),
			Optional.empty(),
			Optional.empty(),
			Collections.emptyMap(),
			context,
			"Initial workflow status"
		);
		workflowStatusService.updateState(
			family,
			workflowStatus,
			queryWorkflow.getState("ANSWERED"),
			Collections.emptyMap(),
			context,
			"Workflow answered"
		);

		final var actor = userService.getUserByEmail(TEST_USER_EMAIL);
		final var output = new ByteArrayOutputStream();
		crfDocumentationService.generateCRFArchive(actor, patient, true, output);

		try(final var document = Loader.loadPDF(output.toByteArray())) {
			final var text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("01.03.2015"));
			assertTrue(text.contains("02.03.2015"));
			assertTrue(text.contains("Initial archive value"));
			assertTrue(text.contains("Updated archive value"));
			assertTrue(text.contains("OPEN"));
			assertTrue(text.contains("ANSWERED"));
		}
	}
}
