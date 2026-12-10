package ch.rodano.api;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import ch.rodano.api.actor.RobotCreationDTO;
import ch.rodano.api.actor.RobotDTO;
import ch.rodano.api.dataset.DatasetUpdateDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.api.field.FieldUpdateDTO;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.scope.ScopeRelationService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class AuditTrailControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private EventService eventService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private DatasetDAOService datasetDAOService;

	@Autowired
	private FormService formService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private ScopeService scopeService;

	@Autowired
	private ScopeRelationService scopeRelationService;

	@Autowired
	private EventDAOService eventDAOService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Autowired
	private UserService userService;

	@Autowired
	private WorkflowStatusService workflowStatusService;

	private Scope patient;
	private Event event;
	private Scope center;

	@BeforeEach
	public void createPatient() {
		center = testHelperService.createCenter(context);
		patient = testHelperService.createPatient(center, context);
		event = eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0);
	}

	@Test
	@DisplayName("Scope removal and restoration retain the actor, time, rationale and previous versions")
	@Tag("AUDIT_TRAIL_REASON")
	public void scopeRemovalAndRestorationAreAudited() {
		final var actor = userService.getUserByEmail(adminOnStudyEmail);
		final var before = Instant.now();
		client.put().uri("/scopes/{scopePk}/remove", patient.getPk())
			.body(new RationaleDTO("Incorrect enrollment"))
			.exchange().expectStatus().isOk();

		final var removed = scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty()).stream()
			.filter(trail -> trail.getAuditContext().endsWith(": Incorrect enrollment"))
			.findFirst().orElseThrow();
		assertAll(
			() -> assertTrue(removed.isRemoved()),
			() -> assertEquals(actor.getPk(), removed.getAuditUserFk()),
			() -> assertNull(removed.getAuditRobotFk()),
			() -> assertTrue(removed.getAuditDatetime().toInstant().isAfter(before.minusSeconds(1)))
		);

		client.put().uri("/scopes/{scopePk}/restore", patient.getPk())
			.body(new RationaleDTO("Enrollment confirmed"))
			.exchange().expectStatus().isOk();
		final var after = Instant.now();
		unitOfWorkService.clear();

		final var history = scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty());
		final var originalRemoval = history.stream().filter(trail -> trail.getPk().equals(removed.getPk())).findFirst().orElseThrow();
		final var restored = history.stream()
			.filter(trail -> trail.getAuditContext().endsWith(": Enrollment confirmed"))
			.findFirst().orElseThrow();
		assertAll(
			() -> assertTrue(originalRemoval.isRemoved()),
			() -> assertEquals(removed.getAuditContext(), originalRemoval.getAuditContext()),
			() -> assertFalse(restored.isRemoved()),
			() -> assertEquals(actor.getPk(), restored.getAuditUserFk()),
			() -> assertTrue(restored.getAuditDatetime().toInstant().isBefore(after.plusSeconds(1)))
		);

		client.get().uri("/scopes/{scopePk}/versions", patient.getPk()).exchange().expectStatus().isOk()
			.expectBody().jsonPath("$[-1].auditContext").isEqualTo(restored.getAuditContext());
	}

	@Test
	@DisplayName("Event removal and restoration record their rationales without erasing the removal")
	@Tag("AUDIT_TRAIL_REASON")
	public void eventRemovalAndRestorationAreAudited() {
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/remove", patient.getPk(), event.getPk())
			.body(new RationaleDTO("Duplicate visit"))
			.exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/restore", patient.getPk(), event.getPk())
			.body(new RationaleDTO("Visit confirmed"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();

		final var history = eventDAOService.getAuditTrails(event, Optional.empty(), Optional.empty());
		final var removed = history.stream().filter(trail -> "Event removed: Duplicate visit".equals(trail.getAuditContext())).findFirst().orElseThrow();
		final var restored = history.stream().filter(trail -> "Event restored: Visit confirmed".equals(trail.getAuditContext())).findFirst().orElseThrow();
		final var actor = userService.getUserByEmail(adminOnStudyEmail);
		assertAll(
			() -> assertTrue(removed.isRemoved()),
			() -> assertFalse(restored.isRemoved()),
			() -> assertEquals(actor.getPk(), removed.getAuditUserFk()),
			() -> assertEquals(actor.getPk(), restored.getAuditUserFk()),
			() -> assertTrue(removed.compareTo(restored) < 0)
		);
		client.get().uri("/scopes/{scopePk}/events/{eventPk}/versions", patient.getPk(), event.getPk())
			.exchange().expectStatus().isOk()
			.expectBody().jsonPath("$[-1].auditContext").isEqualTo("Event restored: Visit confirmed");
	}

	@Test
	@DisplayName("The scope versions endpoint returns previous values after an update")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void scopeVersionsExposePreviousValues() {
		final var originalId = patient.getId();
		final var updatedId = "updated-" + patient.getPk();
		final var rationale = "Correct patient identifier";
		patient.setId(updatedId);
		scopeService.save(patient, createDatabaseActionContext(rationale), rationale);
		unitOfWorkService.clear();

		client.get().uri("/scopes/{scopePk}/versions", patient.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$.length()").isEqualTo(2)
			.jsonPath("$[0].id").isEqualTo(originalId)
			.jsonPath("$[1].id").isEqualTo(updatedId)
			.jsonPath("$[1].auditContext").isEqualTo(rationale);
	}

	@Test
	@DisplayName("The field versions endpoint returns previous values after updates")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void fieldVersionsExposePreviousValues() {
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("EYES_COLOR"));

		updateField(dataset.getPk(), "Brown");
		updateField(dataset.getPk(), "Blue");

		client.get().uri("/scopes/{scopePk}/datasets/{datasetPk}/fields/{fieldPk}/versions", patient.getPk(), dataset.getPk(), field.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[-2].value").isEqualTo("Brown")
			.jsonPath("$[-1].value").isEqualTo("Blue");
	}

	@Test
	@DisplayName("The workflow versions endpoint exposes workflow state history")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void workflowVersionsExposeStateHistory() {
		final var workflow = studyService.getStudy().getWorkflow("SIGNATURE");
		final var status = workflowStatusService.getMostRecent(patient, workflow).orElseThrow();

		client.get().uri("/workflows/{workflowPk}/versions", status.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].stateId").isEqualTo("UNSIGNED");
	}

	@Test
	@DisplayName("Dataset and form versions endpoints expose their histories")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void datasetAndFormVersionsExposeHistory() {
		final var dataset = datasetService.create(
			patient,
			studyService.getStudy().getDatasetModel("DMT_GRID"),
			context,
			TEST_RATIONALE
		);
		final var form = formService.get(patient, studyService.getStudy().getFormModel("MS_HISTORY"));

		client.get().uri("/scopes/{scopePk}/datasets/{datasetPk}/versions", patient.getPk(), dataset.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].auditContext").isEqualTo("Create dataset: " + TEST_RATIONALE);
		client.get().uri("/scopes/{scopePk}/forms/{formPk}/versions", patient.getPk(), form.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].auditContext").exists();
	}

	@Test
	@DisplayName("The user versions endpoint exposes user history")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void userVersionsExposeHistory() {
		final var user = userService.getUserByEmail(adminOnStudyEmail);

		client.get().uri("/users/{userPk}/versions", user.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].auditContext").exists();
	}

	@Test
	@DisplayName("Robot and role versions endpoints expose their histories")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void robotAndRoleVersionsExposeHistory() {
		final var role = new RoleCreationDTO();
		role.setScopePk(patient.getPk());
		role.setProfileId("DATAMANAGER");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);
		final var robotRole = robot.getRoles().getFirst();

		client.get().uri("/robots/{robotPk}/versions", robot.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].auditContext").exists();
		client.get().uri("/robots/{robotPk}/roles/{rolePk}/versions", robot.getPk(), robotRole.getPk())
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[0].auditContext").exists();
	}

	@Test
	@DisplayName("Audit-trail versions cannot be updated or deleted through the API")
	@Tag("AUDIT_TRAIL_IMMUTABILITY")
	public void auditTrailVersionsAreReadOnly() {
		final var initialHistory = scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty());
		final var initialVersion = initialHistory.first();

		client.put().uri("/scopes/{scopePk}/versions", patient.getPk())
			.body(initialVersion)
			.exchange().expectStatus().isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
		client.delete().uri("/scopes/{scopePk}/versions", patient.getPk())
			.exchange().expectStatus().isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);

		unitOfWorkService.clear();
		final var history = scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty());
		final var unchangedVersion = history.stream()
			.filter(version -> version.getPk().equals(initialVersion.getPk()))
			.findFirst()
			.orElseThrow();
		assertAll(
			() -> assertEquals(initialHistory.size(), history.size()),
			() -> assertEquals(initialVersion.getAuditContext(), unchangedVersion.getAuditContext()),
			() -> assertEquals(initialVersion.getAuditDatetime(), unchangedVersion.getAuditDatetime()),
			() -> assertEquals(initialVersion.getAuditUserFk(), unchangedVersion.getAuditUserFk())
		);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "\t\n" })
	@DisplayName("Scope and event removal and restoration reject blank rationales")
	@Tag("AUDIT_TRAIL_REASON")
	public void removalAndRestorationRejectBlankRationales(final String rationale) {
		final var scopeHistoryCount = scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty()).size();
		final var eventHistoryCount = eventDAOService.getAuditTrails(event, Optional.empty(), Optional.empty()).size();

		for(final var operation : new String[] { "remove", "restore" }) {
			client.put().uri("/scopes/{scopePk}/{operation}", patient.getPk(), operation)
				.body(new RationaleDTO(rationale))
				.exchange().expectStatus().isBadRequest();
			client.put().uri("/scopes/{scopePk}/events/{eventPk}/{operation}", patient.getPk(), event.getPk(), operation)
				.body(new RationaleDTO(rationale))
				.exchange().expectStatus().isBadRequest();
		}

		unitOfWorkService.clear();
		assertAll(
			() -> assertFalse(scopeDAOService.getScopeByPk(patient.getPk()).isRemoved()),
			() -> assertFalse(eventDAOService.getEventByPk(event.getPk()).isRemoved()),
			() -> assertEquals(scopeHistoryCount, scopeDAOService.getAuditTrails(patient, Optional.empty(), Optional.empty()).size()),
			() -> assertEquals(eventHistoryCount, eventDAOService.getAuditTrails(event, Optional.empty(), Optional.empty()).size())
		);
	}

	@Test
	@DisplayName("A user needs the audit-trail feature even when they can read the scope")
	@Tag("AUDIT_TRAIL_ACCESS")
	public void scopeHistoryRequiresAuditTrailFeature() {
		client.get().uri("/scopes/{scopePk}/versions", patient.getPk()).exchange().expectStatus().isOk();

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		client.get().uri("/scopes/{scopePk}", patient.getPk()).exchange().expectStatus().isOk();
		client.get().uri("/scopes/{scopePk}/versions", patient.getPk()).exchange().expectStatus().isUnauthorized()
			.expectBody().jsonPath("$.message").isEqualTo("You do not have enough rights on this object. You must have rights on FEATURE VIEW_AUDIT_TRAIL");
	}

	@Test
	@DisplayName("An actor with the audit-trail feature cannot access history outside its scopes")
	@Tag("AUDIT_TRAIL_ACCESS")
	public void scopeHistoryRequiresScopeAccess() {
		final var center = testHelperService.createCenter(context);
		final var authorizedPatient = testHelperService.createPatient(center, context);
		final var role = new RoleCreationDTO();
		role.setScopePk(center.getPk());
		role.setProfileId("DATAMANAGER");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);

		client.get().uri("/scopes/{scopePk}/versions", authorizedPatient.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isOk();
		client.get().uri("/scopes/{scopePk}/versions", patient.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Scope history respects the actor's relationship timeframe")
	@Tag("AUDIT_TRAIL_TIMEFRAME")
	public void scopeHistoryRespectsActorTimeframe() {
		final var firstUpdatedId = "timeframe-before-" + patient.getPk();
		final var excludedUpdatedId = "timeframe-after-" + patient.getPk();
		final var firstUpdateTime = ZonedDateTime.now().plusSeconds(1);
		final var relationshipEndTime = ZonedDateTime.now().plusSeconds(5);
		final var excludedUpdateTime = relationshipEndTime.plusSeconds(1);

		patient.setId(firstUpdatedId);
		scopeService.save(
			patient,
			auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, "Update before relationship end", firstUpdateTime),
			"Update before relationship end"
		);
		final var newCenter = testHelperService.createCenter(context);
		scopeRelationService.transfer(patient, newCenter, relationshipEndTime, context);

		patient.setId(excludedUpdatedId);
		scopeService.save(
			patient,
			auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, "Update after relationship end", excludedUpdateTime),
			"Update after relationship end"
		);

		final var role = new RoleCreationDTO();
		role.setScopePk(center.getPk());
		role.setProfileId("DATAMANAGER");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);
		unitOfWorkService.clear();

		client.get().uri("/scopes/{scopePk}/versions", patient.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isOk()
			.expectBody()
			.jsonPath("$[-1].id").isEqualTo(firstUpdatedId);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "\t\n" })
	@DisplayName("Dataset removal and restoration reject blank rationales")
	@Tag("AUDIT_TRAIL_REASON")
	public void datasetRemovalAndRestorationRejectBlankRationales(final String rationale) {
		final var dataset = datasetService.create(
			patient,
			studyService.getStudy().getDatasetModel("DMT_GRID"),
			context,
			"Create dataset for rationale validation"
		);
		final var datasetPk = dataset.getPk();
		final var createdHistoryCount = datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size();

		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/remove", patient.getPk(), datasetPk)
			.body(new RationaleDTO(rationale))
			.exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertAll(
			() -> assertFalse(datasetDAOService.getDatasetByPk(datasetPk).isRemoved()),
			() -> assertEquals(createdHistoryCount, datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size())
		);

		datasetService.delete(patient, Optional.empty(), dataset, context, "Remove dataset for rationale validation");
		unitOfWorkService.clear();
		final var removedHistoryCount = datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/restore", patient.getPk(), datasetPk)
			.body(new RationaleDTO(rationale))
			.exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertAll(
			() -> assertTrue(datasetDAOService.getDatasetByPk(datasetPk).isRemoved()),
			() -> assertEquals(removedHistoryCount, datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size())
		);
	}

	private void updateField(final Long datasetPk, final String value) {
		final var field = new FieldUpdateDTO();
		field.setModelId("EYES_COLOR");
		field.setValue(value);

		final var update = new DatasetUpdateDTO();
		update.setPk(datasetPk);
		update.setFields(List.of(field));

		client.put()
			.uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), datasetPk)
			.header("X-Rationale", "Field history test")
			.body(update)
			.exchange().expectStatus().isOk();
	}
}
