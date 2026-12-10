package ch.rodano.api;

import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.actor.RobotCreationDTO;
import ch.rodano.api.actor.RobotDTO;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.scope.ScopeRelationService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

@SpringTestConfiguration
public class AuditTrailTimeframeControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private EventService eventService;
	@Autowired
	private ScopeRelationService scopeRelationService;

	@Test
	@Tag("AUDIT_TRAIL_TIMEFRAME")
	@Tag("AUDIT_TRAIL_ACCESS")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void eventAndDatasetHistoryExcludeChangesAfterTransferAndDenyUnrelatedScopes() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var unrelated = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var dataset = datasetService.create(patient, studyService.getStudy().getDatasetModel("DMT_GRID"), context, TEST_RATIONALE);
		final var end = ZonedDateTime.now().plusSeconds(5);
		final var beforeContext = auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, "Before transfer", end.minusSeconds(1));
		event.setExpectedDate(end.minusDays(1));
		eventService.save(patient, event, beforeContext, "Before transfer");
		datasetService.delete(patient, Optional.empty(), dataset, beforeContext, "Before transfer");
		scopeRelationService.transfer(patient, testHelperService.createCenter(context), end, context);
		final var afterContext = auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, "After transfer", end.plusSeconds(1));
		event.setExpectedDate(end.plusDays(1));
		eventService.save(patient, event, afterContext, "After transfer");
		datasetService.restore(patient, Optional.empty(), dataset, afterContext, "After transfer");
		final var role = new RoleCreationDTO();
		role.setScopePk(center.getPk());
		role.setProfileId("DATAMANAGER");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);
		unitOfWorkService.clear();
		client.get().uri("/scopes/{scopePk}/events/{eventPk}/versions", patient.getPk(), event.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isOk().expectBody().jsonPath("$[-1].auditContext").isEqualTo("Before transfer");
		client.get().uri("/scopes/{scopePk}/datasets/{datasetPk}/versions", patient.getPk(), dataset.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isOk().expectBody().jsonPath("$[-1].removed").isEqualTo(true);
		final var unrelatedEvent = eventService.get(unrelated, testHelperService.getBaselineEventModel(), 0);
		client.get().uri("/scopes/{scopePk}/events/{eventPk}/versions", unrelated.getPk(), unrelatedEvent.getPk())
			.headers(headers -> headers.setBasicAuth(robot.getName(), robot.getKey()))
			.exchange().expectStatus().isUnauthorized();
	}
}
