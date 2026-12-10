package ch.rodano.api;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Tag("SCOPE_LOCK")
public class ScopeEventLockPropagationTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private EventService eventService;
	@Autowired
	private EventDAOService eventDAOService;
	@Autowired
	private ScopeDAOService scopeDAOService;

	@Test
	public void descendantCanBeUnlockedAndEditedWhileAncestorRemainsLocked() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/unlock", patient.getPk()).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertEquals(true, scopeDAOService.getScopeByPk(center.getPk()).getLocked());
		assertEquals(false, scopeDAOService.getScopeByPk(patient.getPk()).getLocked());
		client.post().uri("/scopes/{scopePk}/datasets", patient.getPk())
			.body(java.util.Map.of("id", "unlocked-dataset", "modelId", "DMT_GRID", "fields", java.util.List.of()))
			.exchange().expectStatus().isCreated();
	}

	@Test
	public void lockingParentLocksEventsOfAlreadyLockedDescendant() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/unlock", patient.getPk(), event.getPk())
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(scopeDAOService.getScopeByPk(patient.getPk()).getLocked());
		assertFalse(eventDAOService.getEventByPk(event.getPk()).getLocked());

		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(scopeDAOService.getScopeByPk(patient.getPk()).getLocked());
		assertTrue(eventDAOService.getEventByPk(event.getPk()).getLocked());
	}

	@Test
	public void unlockingParentUnlocksEventsOfAlreadyUnlockedDescendant() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		client.put().uri("/scopes/{scopePk}/lock", center.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/unlock", patient.getPk()).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/events/{eventPk}/lock", patient.getPk(), event.getPk())
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertFalse(scopeDAOService.getScopeByPk(patient.getPk()).getLocked());
		assertTrue(eventDAOService.getEventByPk(event.getPk()).getLocked());

		client.put().uri("/scopes/{scopePk}/unlock", center.getPk()).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertFalse(scopeDAOService.getScopeByPk(patient.getPk()).getLocked());
		assertFalse(eventDAOService.getEventByPk(event.getPk()).getLocked());
	}
}
