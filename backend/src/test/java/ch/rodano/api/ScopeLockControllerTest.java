package ch.rodano.api;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.dataset.DatasetSubmissionDTO;
import ch.rodano.api.dataset.DatasetUpdateDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.api.field.FieldUpdateDTO;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.core.services.dao.field.FieldDAOService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class ScopeLockControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private EventService eventService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private EventDAOService eventDAOService;

	@Autowired
	private FieldDAOService fieldDAOService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Autowired
	private FormService formService;

	private Scope center;
	private Scope patient;
	private Event event;

	@BeforeEach
	public void createPatient() {
		center = testHelperService.createCenter(context);
		patient = testHelperService.createPatient(center, context);
		event = eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0);
	}

	@Test
	@DisplayName("Locking a scope locks its descendants and prevents their removal until unlocked")
	@Tag("SCOPE_LOCK")
	public void lockPropagatesToDescendants() {
		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		unitOfWorkService.clear();

		assertAll(
			() -> assertTrue(scopeDAOService.getScopeByPk(center.getPk()).getLocked()),
			() -> assertTrue(scopeDAOService.getScopeByPk(patient.getPk()).getLocked()),
			() -> assertTrue(eventDAOService.getEventByPk(event.getPk()).getLocked())
		);
		client.put().uri("/scopes/{scopePk}/remove", patient.getPk())
			.body(new RationaleDTO("Remove patient"))
			.exchange().expectStatus().isBadRequest();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/remove", patient.getPk(), event.getPk())
			.body(new RationaleDTO("Remove visit"))
			.exchange().expectStatus().isBadRequest();

		unitOfWorkService.clear();
		assertAll(
			() -> assertFalse(scopeDAOService.getScopeByPk(patient.getPk()).isRemoved()),
			() -> assertFalse(eventDAOService.getEventByPk(event.getPk()).isRemoved())
		);
		client.put().uri("/scopes/{scopePk}/unlock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/remove", patient.getPk(), event.getPk())
			.body(new RationaleDTO("Remove visit"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(eventDAOService.getEventByPk(event.getPk()).isRemoved());
	}

	@Test
	@DisplayName("An ancestor scope lock prevents field changes on descendant scopes and events")
	@Tag("SCOPE_LOCK")
	public void ancestorScopeLockPreventsFieldChanges() {
		final var patientDatasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var patientDataset = datasetService.get(patient, patientDatasetModel);
		final var patientField = fieldService.get(patientDataset, patientDatasetModel.getFieldModel("EYES_COLOR"));
		final var initialPatientValue = patientField.getValue();
		final var eventDatasetModel = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var eventDataset = datasetService.get(event, eventDatasetModel);
		final var eventField = fieldService.get(eventDataset, eventDatasetModel.getFieldModel("COMMENT"));
		final var initialEventValue = eventField.getValue();

		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), patientDataset.getPk())
			.body(updateField(patientDataset, "EYES_COLOR", "Blue"))
			.exchange().expectStatus().isBadRequest();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/datasets/{datasetPk}", patient.getPk(), event.getPk(), eventDataset.getPk())
			.body(updateField(eventDataset, "COMMENT", "Visit note"))
			.exchange().expectStatus().isBadRequest();

		unitOfWorkService.clear();
		assertAll(
			() -> assertEquals(initialPatientValue, fieldDAOService.getFieldByPk(patientField.getPk()).getValue()),
			() -> assertEquals(initialEventValue, fieldDAOService.getFieldByPk(eventField.getPk()).getValue())
		);

		client.put().uri("/scopes/{scopePk}/unlock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), patientDataset.getPk())
			.body(updateField(patientDataset, "EYES_COLOR", "Blue"))
			.exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/datasets/{datasetPk}", patient.getPk(), event.getPk(), eventDataset.getPk())
			.body(updateField(eventDataset, "COMMENT", "Visit note"))
			.exchange().expectStatus().isOk();

		unitOfWorkService.clear();
		assertAll(
			() -> assertEquals("Blue", fieldDAOService.getFieldByPk(patientField.getPk()).getValue()),
			() -> assertEquals("Visit note", fieldDAOService.getFieldByPk(eventField.getPk()).getValue())
		);
	}

	@Test
	@DisplayName("A locked scope prevents field changes until it is unlocked")
	@Tag("SCOPE_LOCK")
	public void lockedScopePreventsFieldChanges() {
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, model);
		final var field = fieldService.get(dataset, model.getFieldModel("EYES_COLOR"));
		final var initialValue = field.getValue();

		client.put().uri("/scopes/{scopePk}/lock", patient.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), dataset.getPk())
			.body(updateField(dataset, "EYES_COLOR", "Blue"))
			.exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertEquals(initialValue, fieldDAOService.getFieldByPk(field.getPk()).getValue());

		client.put().uri("/scopes/{scopePk}/unlock", patient.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), dataset.getPk())
			.body(updateField(dataset, "EYES_COLOR", "Blue"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertEquals("Blue", fieldDAOService.getFieldByPk(field.getPk()).getValue());
	}

	@Test
	@DisplayName("A locked event prevents field changes until it is unlocked")
	@Tag("EVENT_LOCK")
	public void lockedEventPreventsFieldChanges() {
		final var model = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var dataset = datasetService.get(event, model);
		final var field = fieldService.get(dataset, model.getFieldModel("COMMENT"));
		final var initialValue = field.getValue();

		client.put().uri("/scopes/{scopePk}/events/{eventPk}/lock", patient.getPk(), event.getPk())
			.exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/datasets/{datasetPk}", patient.getPk(), event.getPk(), dataset.getPk())
			.body(updateField(dataset, "COMMENT", "Visit note"))
			.exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertEquals(initialValue, fieldDAOService.getFieldByPk(field.getPk()).getValue());

		client.put().uri("/scopes/{scopePk}/events/{eventPk}/unlock", patient.getPk(), event.getPk())
			.exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/datasets/{datasetPk}", patient.getPk(), event.getPk(), dataset.getPk())
			.body(updateField(dataset, "COMMENT", "Visit note"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertEquals("Visit note", fieldDAOService.getFieldByPk(field.getPk()).getValue());
	}

	@Test
	@DisplayName("A locked scope prevents form submissions until unlocked")
	@Tag("SCOPE_LOCK")
	public void lockedScopePreventsFormSubmissions() {
		final var model = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var dataset = datasetService.get(event, model);
		final var field = fieldService.get(dataset, model.getFieldModel("COMMENT"));
		final var originalValue = field.getValue();
		final var form = formService.getAll(event).stream()
			.filter(candidate -> candidate.getFormModel().getDatasetModels().contains(model)).findFirst().orElseThrow();
		final var submission = new DatasetSubmissionDTO();
		submission.setUpdatedDatasets(List.of(updateField(dataset, "COMMENT", "Form note")));
		submission.setNewDatasets(List.of());
		submission.setRemovedDatasets(java.util.Map.of());
		submission.setRestoredDatasets(List.of());

		client.put().uri("/scopes/{scopePk}/lock", patient.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/forms/{formPk}", patient.getPk(), event.getPk(), form.getPk())
			.body(submission).exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertEquals(originalValue, fieldDAOService.getFieldByPk(field.getPk()).getValue());

		client.put().uri("/scopes/{scopePk}/unlock", patient.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/forms/{formPk}", patient.getPk(), event.getPk(), form.getPk())
			.body(submission).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertEquals("Form note", fieldDAOService.getFieldByPk(field.getPk()).getValue());
	}

	private DatasetUpdateDTO updateField(final Dataset dataset, final String modelId, final String value) {
		final var field = new FieldUpdateDTO();
		field.setModelId(modelId);
		field.setValue(value);
		final var update = new DatasetUpdateDTO();
		update.setPk(dataset.getPk());
		update.setFields(List.of(field));
		return update;
	}
}
