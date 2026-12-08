package ch.rodano.core.services.bll;

import java.time.ZonedDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class AuditTrailsTest extends DatabaseTest {
	@Autowired
	private ScopeService scopeService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Test
	@DisplayName("Audit trails are recorded")
	@Tag("AUDIT_TRAIL")
	public void auditTrailsWork() {
		final var newScope = createScope();

		final var scopeVersions = scopeDAOService.getAuditTrails(newScope, Optional.empty(), Optional.empty());
		assertEquals(1, scopeVersions.size());
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	@DisplayName("Audit trails depict history correctly")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void auditTrailsDepictHistory(final boolean sameTimestamp) {
		final var newScope = createScope();

		//update ID
		final var secondId = "secondId";
		newScope.setId(secondId);

		final var secondContextRationale = "Update ID";
		final var secondTimestamp = context.auditAction().getDate().plusSeconds(1).withNano(123_000_000);
		final var secondContext = auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, secondContextRationale, secondTimestamp);
		scopeService.save(newScope, secondContext, secondContextRationale);

		//update ID again
		final var thirdId = "thirdId";
		newScope.setId(thirdId);

		final var thirdContextRationale = "Update ID again";
		final var thirdTimestamp = sameTimestamp ? secondTimestamp : secondTimestamp.plusSeconds(1);
		final var thirdContext = auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, thirdContextRationale, thirdTimestamp);
		scopeService.save(newScope, thirdContext, thirdContextRationale);

		final var scopeVersions = scopeDAOService.getAuditTrails(newScope, Optional.empty(), Optional.empty());
		assertEquals(3, scopeVersions.size());

		final var firstAuditTrail = scopeVersions.pollFirst();
		final var secondAuditTrail = scopeVersions.pollFirst();
		final var thirdAuditTrail = scopeVersions.pollFirst();

		assertAll(
			"Verify that the values of ID correspond to changes",
			() -> assertEquals(secondId, secondAuditTrail.getId()),
			() -> assertEquals(thirdId, thirdAuditTrail.getId())
		);

		assertAll(
			"Check that the audit date order is correct",
			() -> assertTrue(firstAuditTrail.getAuditDatetime().isBefore(secondAuditTrail.getAuditDatetime())),
			() -> assertEquals(secondTimestamp.toInstant(), secondAuditTrail.getAuditDatetime().toInstant()),
			() -> assertEquals(thirdTimestamp.toInstant(), thirdAuditTrail.getAuditDatetime().toInstant()),
			() -> assertTrue(secondAuditTrail.getPk() < thirdAuditTrail.getPk())
		);

		assertAll(
			"Verify that the contexts are written correctly",
			() -> assertEquals(secondContextRationale, secondAuditTrail.getAuditContext()),
			() -> assertEquals(thirdContextRationale, thirdAuditTrail.getAuditContext())
		);
	}

	@Test
	@DisplayName("Audit trail timestamps preserve milliseconds")
	@Tag("AUDIT_TRAIL_TIME")
	public void auditTimestampsPreserveMilliseconds() {
		final var scope = createScope();
		final var timestamp = ZonedDateTime.now().plusSeconds(1).withNano(123_000_000);
		final var timedContext = auditActionService.createAuditActionAndGenerateContext(Actor.SYSTEM, TEST_RATIONALE, timestamp);
		scope.setId("timestamp-test");
		scopeService.save(scope, timedContext, TEST_RATIONALE);
		unitOfWorkService.clear();

		final var version = scopeDAOService.getAuditTrails(scope, Optional.empty(), Optional.empty()).stream()
			.filter(trail -> "timestamp-test".equals(trail.getId()))
			.findFirst().orElseThrow();
		assertEquals(timestamp.toInstant(), version.getAuditDatetime().toInstant());
	}

	private Scope createScope() {
		final var centerScopeModel = studyService.getStudy().getScopeModel("CENTER");
		final var centerParent = scopeService.getAll(centerScopeModel).stream().findFirst().get();
		final var patientScopeModel = studyService.getStudy().getScopeModel("PATIENT");
		final var scopeCandidate = scopeService.createCandidate(patientScopeModel, ZonedDateTime.now(), centerParent);

		return scopeService.createFromCandidate(scopeCandidate, patientScopeModel, centerParent, context, "Create new scope");
	}
}
