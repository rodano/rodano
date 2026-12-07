package ch.rodano.api;

import java.time.Instant;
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

import ch.rodano.api.actor.RobotCreationDTO;
import ch.rodano.api.actor.RobotDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.user.UserService;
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
	private ScopeService scopeService;

	@Autowired
	private EventDAOService eventDAOService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Autowired
	private UserService userService;

	private Scope patient;
	private Event event;

	@BeforeEach
	public void createPatient() {
		final var center = testHelperService.createCenter(context);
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
}
