package ch.rodano.api;

import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import ch.rodano.api.actor.RobotCreationDTO;
import ch.rodano.api.actor.RobotDTO;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.api.workflow.WorkflowUpdateDTO;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatus;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.bll.workflowStatus.AggregateWorkflowDAOService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.dao.workflow.WorkflowStatusDAOService;
import ch.rodano.core.services.plugin.validator.exception.BadlyFormattedValue;
import ch.rodano.core.services.plugin.validator.exception.InvalidValueException;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class WorkflowStatusControllerTest extends TransactionalControllerTest {
	private record SignatureFixture(Scope scope, WorkflowStatus workflowStatus) {}

	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private WorkflowStatusService workflowStatusService;

	@Autowired
	private AggregateWorkflowDAOService aggregateWorkflowDAOService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private FormService formService;

	@Autowired
	private WorkflowStatusDAOService workflowStatusDAOService;

	@Autowired
	private UserService userService;

	@Test
	@DisplayName("A signature accepts the current user's credentials and records the signer and time")
	@Tag("ELECTRONIC_SIGNATURE")
	public void signatureRecordsSignerAndTime() {
		final var fixture = createSignatureFixture();
		final var user = userService.getUserByEmail(adminOnStudyEmail);
		final var before = Instant.now();

		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), fixture.workflowStatus().getPk())
			.body(new WorkflowUpdateDTO("SIGNATURE", "SIGN", null, adminOnStudyEmail, TEST_USER_PASSWORD))
			.exchange().expectStatus().isOk();

		final var after = Instant.now();
		unitOfWorkService.clear();
		final var trails = workflowStatusDAOService.getAuditTrails(fixture.workflowStatus(), Optional.empty(), Optional.empty());
		final var signature = trails.stream().filter(trail -> "SIGNED".equals(trail.getStateId())).findFirst().orElseThrow();

		assertAll(
			() -> assertEquals(2, trails.size()),
			() -> assertEquals("SIGNED", workflowStatusDAOService.getWorkflowStatusByPk(fixture.workflowStatus().getPk()).getStateId()),
			() -> assertEquals(user.getPk(), signature.getAuditUserFk()),
			() -> assertNull(signature.getAuditRobotFk()),
			() -> assertTrue(signature.getAuditDatetime().toInstant().isAfter(before.minusSeconds(1))),
			() -> assertTrue(signature.getAuditDatetime().toInstant().isBefore(after.plusSeconds(1)))
		);
	}

	@Test
	@DisplayName("A workflow action unavailable in the current state is rejected without adding history")
	@Tag("WORKFLOW_SEQUENCE")
	public void actionUnavailableInCurrentStateIsRejected() {
		final var fixture = createSignatureFixture();
		final var action = new WorkflowUpdateDTO("SIGNATURE", "SIGN", null, adminOnStudyEmail, TEST_USER_PASSWORD);
		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), fixture.workflowStatus().getPk())
			.body(action)
			.exchange().expectStatus().isOk();

		unitOfWorkService.clear();
		final var status = workflowStatusDAOService.getWorkflowStatusByPk(fixture.workflowStatus().getPk());
		final var trailCount = workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size();

		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), fixture.workflowStatus().getPk())
			.body(action)
			.exchange().expectStatus().isBadRequest()
			.expectBody().jsonPath("$.message").isEqualTo("The selected action is not available in the current workflow state");

		unitOfWorkService.clear();
		assertAll(
			() -> assertEquals("SIGNED", workflowStatusDAOService.getWorkflowStatusByPk(status.getPk()).getStateId()),
			() -> assertEquals(trailCount, workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size())
		);
	}

	@ParameterizedTest
	@MethodSource("aggregateWorkflowTargets")
	@DisplayName("An aggregate workflow action unavailable in its current state is rejected")
	@Tag("WORKFLOW_SEQUENCE")
	public void aggregateActionUnavailableInCurrentStateIsRejected(final boolean onForm, final String workflowId) throws InvalidValueException, BadlyFormattedValue {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var form = formService.get(patient, studyService.getStudy().getFormModel("MS_HISTORY"));
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("DATE_OF_FIRST_SYMPTOMS"));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "01.2015", context, TEST_RATIONALE);

		final var verificationWorkflow = studyService.getStudy().getWorkflow("SOURCE_DATA_VERIFICATION");
		final var status = workflowStatusService.create(
			new DataFamily(patient, dataset, field),
			field,
			verificationWorkflow,
			Optional.of(verificationWorkflow.getState("VERIFIED")),
			Optional.empty(),
			Optional.empty(),
			Collections.emptyMap(),
			context,
			TEST_RATIONALE
		);
		final var family = onForm ? new DataFamily(patient, form) : new DataFamily(patient);
		final var aggregateState = aggregateWorkflowDAOService.getAggregateState(family, studyService.getStudy().getWorkflow(workflowId)).orElseThrow();
		assertEquals("VERIFIED", aggregateState.getId());
		final var trailCount = workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size();

		final var uri = onForm
			? "/scopes/%d/forms/%d/workflows/%s/VERIFY_ALL".formatted(patient.getPk(), form.getPk(), workflowId)
			: "/scopes/%d/workflows/%s/VERIFY_ALL".formatted(patient.getPk(), workflowId);
		client.put()
			.uri(uri)
			.body(new WorkflowUpdateDTO(workflowId, "VERIFY_ALL", null, null, null))
			.exchange().expectStatus().isBadRequest()
			.expectBody().jsonPath("$.message").isEqualTo("The selected action is not available in the current workflow state");

		unitOfWorkService.clear();
		assertAll(
			() -> assertEquals("VERIFIED", workflowStatusDAOService.getWorkflowStatusByPk(status.getPk()).getStateId()),
			() -> assertEquals(trailCount, workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size())
		);
	}

	private Stream<Arguments> aggregateWorkflowTargets() {
		return Stream.of(
			Arguments.argumentSet("form", true, "FORM_VERIFICATION_SUMMARY"),
			Arguments.argumentSet("scope", false, "SCOPE_VERIFICATION_SUMMARY")
		);
	}

	@Test
	@DisplayName("A profile without the workflow action right cannot perform the action")
	@Tag("WORKFLOW_PROFILE_RIGHTS")
	public void profileWithoutWorkflowActionRightIsDenied() {
		final var fixture = createSignatureFixture();
		final var status = fixture.workflowStatus();
		final var trailCount = workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size();
		final var adminToken = token.orElseThrow();

		token = Optional.empty();
		authenticate(dataManagerOnStudyEmail);
		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), status.getPk())
			.body(new WorkflowUpdateDTO("SIGNATURE", "SIGN", null, adminOnStudyEmail, TEST_USER_PASSWORD))
			.exchange().expectStatus().isUnauthorized();

		unitOfWorkService.clear();
		assertAll(
			() -> assertEquals("UNSIGNED", workflowStatusDAOService.getWorkflowStatusByPk(status.getPk()).getStateId()),
			() -> assertEquals(trailCount, workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size())
		);
		token = Optional.of(adminToken);
	}

	@ParameterizedTest
	@MethodSource("invalidSignatureCredentials")
	@DisplayName("A signature rejects missing or incorrect credentials without changing the workflow")
	@Tag("ELECTRONIC_SIGNATURE")
	public void signatureRejectsInvalidCredentials(
		final String email,
		final String password,
		final HttpStatus expectedStatus
	) {
		final var fixture = createSignatureFixture();
		final var initialTrails = workflowStatusDAOService.getAuditTrails(fixture.workflowStatus(), Optional.empty(), Optional.empty()).size();

		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), fixture.workflowStatus().getPk())
			.body(new WorkflowUpdateDTO("SIGNATURE", "SIGN", null, email, password))
			.exchange().expectStatus().isEqualTo(expectedStatus)
			.expectBody().jsonPath("$.message").isEqualTo(expectedStatus == HttpStatus.BAD_REQUEST
				? "You have to provide e-mail and password to perform this action"
				: "Wrong e-mail or password");

		unitOfWorkService.clear();
		final var status = workflowStatusDAOService.getWorkflowStatusByPk(fixture.workflowStatus().getPk());
		assertAll(
			() -> assertEquals("UNSIGNED", status.getStateId()),
			() -> assertEquals(initialTrails, workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty()).size())
		);
	}

	private Stream<Arguments> invalidSignatureCredentials() {
		return Stream.of(
			Arguments.argumentSet("missing email", null, TEST_USER_PASSWORD, HttpStatus.BAD_REQUEST),
			Arguments.argumentSet("missing password", adminOnStudyEmail, null, HttpStatus.BAD_REQUEST),
			Arguments.argumentSet("blank password", adminOnStudyEmail, " ", HttpStatus.BAD_REQUEST),
			Arguments.argumentSet("another user's email", investigatorOnStudyEmail, TEST_USER_PASSWORD, HttpStatus.UNAUTHORIZED),
			Arguments.argumentSet("incorrect password", adminOnStudyEmail, "incorrect-password", HttpStatus.UNAUTHORIZED)
		);
	}

	@Test
	@DisplayName("A robot cannot execute an action that requires a signature")
	@Tag("ELECTRONIC_SIGNATURE")
	public void robotCannotSign() {
		final var fixture = createSignatureFixture();
		final var role = new RoleCreationDTO();
		role.setScopePk(1L);
		role.setProfileId("ADMIN");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);

		client.put()
			.uri("/scopes/{scopePk}/workflows/{workflowPk}", fixture.scope().getPk(), fixture.workflowStatus().getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.body(new WorkflowUpdateDTO("SIGNATURE", "SIGN", null, adminOnStudyEmail, TEST_USER_PASSWORD))
			.exchange().expectStatus().isBadRequest()
			.expectBody().jsonPath("$.message").isEqualTo("Only users can update a workflow that requires a signature");

		unitOfWorkService.clear();
		assertEquals("UNSIGNED", workflowStatusDAOService.getWorkflowStatusByPk(fixture.workflowStatus().getPk()).getStateId());
	}

	private SignatureFixture createSignatureFixture() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var workflow = studyService.getStudy().getWorkflow("SIGNATURE");
		final var status = workflowStatusService.getMostRecent(patient, workflow).orElseThrow();
		assertEquals("UNSIGNED", status.getStateId());
		return new SignatureFixture(patient, status);
	}
}
