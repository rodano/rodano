package ch.rodano.api;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.field.FieldDTO;
import ch.rodano.api.form.FormInfoDTO;
import ch.rodano.api.workflow.WorkflowStatusDTO;
import ch.rodano.api.workflow.WorkflowUpdateDTO;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.dao.workflow.WorkflowStatusDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class WorkflowLifecycleControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FormService formService;
	@Autowired
	private WorkflowStatusService workflowStatusService;
	@Autowired
	private WorkflowStatusDAOService workflowStatusDAOService;

	@Test
	@DisplayName("Field workflow statuses can be created and updated, and resolved to their scope form")
	public void createsAndUpdatesScopeFieldWorkflowStatus() throws Exception {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("GENDER"));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "FEMALE", context, TEST_RATIONALE);
		final var path = "/scopes/" + patient.getPk() + "/datasets/" + dataset.getPk() + "/fields/" + field.getPk() + "/workflows";
		final var dto = client.post().uri(path)
			.body(new WorkflowUpdateDTO("QUERY", "CREATE_QUERY", "Please confirm gender", null, null))
			.exchange().expectStatus().isOk().expectBody(FieldDTO.class).returnResult().getResponseBody();
		assertEquals(field.getPk(), dto.getPk());
		final var status = workflowStatusService.getAll(field, studyService.getStudy().getWorkflow("QUERY")).getFirst();
		assertEquals("OPEN", status.getStateId());
		final var info = get("/workflows/" + status.getPk() + "/form", FormInfoDTO.class);
		assertEquals(patient.getPk(), info.scopePk());
		assertNull(info.eventPk());
		assertEquals(field.getPk(), info.field().getPk());
		assertEquals(formService.get(patient, studyService.getStudy().getFormModel("DEMOGRAPHICS")).getPk(), info.formPk());
		client.put().uri(path + "/" + status.getPk())
			.body(new WorkflowUpdateDTO("QUERY", "ANSWER_QUERY", "Gender confirmed", null, null))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertEquals("ANSWERED", workflowStatusDAOService.getWorkflowStatusByPk(status.getPk()).getStateId());
		assertEquals(2, workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size());
	}

	@Test
	@DisplayName("Event field workflows resolve the event and form containing the field")
	public void resolvesEventFieldForm() throws Exception {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var datasetModel = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var dataset = datasetService.get(event, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("EDSS_SCORE"));
		fieldService.updateValue(patient, Optional.of(event), dataset, field, "2.5", context, TEST_RATIONALE);
		client.post().uri("/scopes/{scopePk}/events/{eventPk}/datasets/{datasetPk}/fields/{fieldPk}/workflows", patient.getPk(), event.getPk(), dataset.getPk(), field.getPk())
			.body(new WorkflowUpdateDTO("QUERY", "CREATE_QUERY", "Please confirm score", null, null))
			.exchange().expectStatus().isOk();
		final var status = workflowStatusService.getAll(field, studyService.getStudy().getWorkflow("QUERY")).getFirst();
		final var info = get("/workflows/" + status.getPk() + "/form", FormInfoDTO.class);
		assertEquals(patient.getPk(), info.scopePk());
		assertEquals(event.getPk(), info.eventPk());
		assertEquals(formService.get(event, studyService.getStudy().getFormModel("EDSS")).getPk(), info.formPk());
		assertEquals(field.getPk(), info.field().getPk());
	}

	@Test
	@DisplayName("Workflow searches apply ancestor, scope and state filters and paginate matching statuses")
	public void searchesWorkflowStatuses() {
		final var center = testHelperService.createCenter(context);
		final var patients = testHelperService.createPatients(2, center, context);
		testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var result = client.get().uri(uri -> uri.path("/workflows")
			.queryParam("workflowIds", "PATIENT_STATUS").queryParam("stateIds", "REGISTERED")
			.queryParam("ancestorScopePks", center.getPk()).queryParam("scopePks", patients.getFirst().getPk())
			.queryParam("fullText", " ").queryParam("sortBy", "creationTime").queryParam("orderAscending", true)
			.queryParam("pageSize", 1).queryParam("pageIndex", 0).build())
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<PagedResult<WorkflowStatusDTO>>() {}).returnResult().getResponseBody();
		assertEquals(1, result.getPaging().total());
		assertEquals(1, result.getObjects().size());
		assertEquals("REGISTERED", result.getObjects().getFirst().getStatusId());
		final var status = workflowStatusService.getAll(patients.getFirst(), studyService.getStudy().getWorkflow("PATIENT_STATUS")).getFirst();
		assertEquals(status.getPk(), result.getObjects().getFirst().getPk());
		final var defaults = get("/workflows?scopePks=" + patients.getFirst().getPk(), new ParameterizedTypeReference<PagedResult<WorkflowStatusDTO>>() {});
		assertTrue(defaults.getPaging().total() > 0);
		assertTrue(defaults.getObjects().stream().allMatch(w -> patients.getFirst().getPk().equals(w.getScopeFk())));
	}
}
