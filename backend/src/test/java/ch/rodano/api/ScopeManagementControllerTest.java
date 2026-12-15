package ch.rodano.api;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.config.EventModelDTO;
import ch.rodano.api.scope.ScopeCandidateDTO;
import ch.rodano.api.scope.ScopeDTO;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.scope.ScopeRelationService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class ScopeManagementControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private ScopeRelationService scopeRelationService;
	@Autowired
	private EventService eventService;
	@Autowired
	private ScopeDAOService scopeDAOService;

	@Test
	@DisplayName("Scope candidates can be created as persisted child scopes and their editable properties can be updated")
	public void createsAndUpdatesScope() {
		final var parent = testHelperService.createCenter(context);
		final var candidate = get("/scopes/candidate?parentScopePk=" + parent.getPk() + "&scopeModelId=PATIENT", ScopeCandidateDTO.class);
		assertEquals(parent.getPk(), candidate.parentScopePk());
		assertEquals("PATIENT", candidate.modelId());
		assertFalse(candidate.code().isBlank());
		assertNotNull(candidate.startDate());
		final var created = client.post().uri("/scopes").body(candidate).exchange().expectStatus().isCreated()
			.expectBody(ScopeDTO.class).returnResult().getResponseBody();
		assertNotNull(created.getPk());
		assertEquals(candidate.code(), created.getCode());
		assertEquals(candidate.shortname(), created.getShortname());
		assertEquals(parent.getPk(), scopeRelationService.getDefaultParent(scopeDAOService.getScopeByPk(created.getPk())).getPk());
		created.setShortname("Updated scope name");
		created.setLongname("Updated scope description");
		created.setDescription(new TreeMap<>(Map.of("en", "Scope API description")));
		final var updated = client.put().uri("/scopes/{scopePk}", created.getPk()).body(created).exchange().expectStatus().isOk()
			.expectBody(ScopeDTO.class).returnResult().getResponseBody();
		assertEquals("Updated scope name", updated.getShortname());
		final var persisted = get("/scopes/" + created.getPk(), ScopeDTO.class);
		assertEquals("Updated scope description", persisted.getLongname());
		assertEquals(Map.of("en", "Scope API description"), persisted.getDescription());
		assertEquals(candidate.code(), persisted.getCode());
	}

	@Test
	@DisplayName("Default parent and ancestor endpoints return the scope hierarchy and roots have no parent")
	public void readsScopeHierarchy() {
		final var ancestor = testHelperService.createCountry(context);
		final var parent = testHelperService.createCenter(ancestor, context);
		final var child = testHelperService.createPatient(parent, context);
		assertEquals(parent.getPk(), get("/scopes/" + child.getPk() + "/default-parent", ScopeDTO.class).getPk());
		final var ancestors = get("/scopes/" + child.getPk() + "/ancestors", new ParameterizedTypeReference<List<ScopeDTO>>() {});
		final var defaults = get("/scopes/" + child.getPk() + "/ancestors?onlyDefault=true", new ParameterizedTypeReference<List<ScopeDTO>>() {});
		final var expected = scopeRelationService.getDefaultAncestors(child).stream().map(s -> s.getPk()).collect(Collectors.toSet());
		assertEquals(expected, defaults.stream().map(ScopeDTO::getPk).collect(Collectors.toSet()));
		assertEquals(expected, ancestors.stream().map(ScopeDTO::getPk).collect(Collectors.toSet()));
		assertTrue(expected.contains(parent.getPk()));
		assertTrue(expected.contains(ancestor.getPk()));
		client.get().uri("/scopes/{scopePk}/default-parent", scopeService.getRootScope().getPk()).exchange().expectStatus().isOk().expectBody().isEmpty();
	}

	@Test
	@DisplayName("Available event models exclude manually forbidden models and become empty for locked scopes")
	public void readsAvailableEventModels() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var expected = eventService.getEventModels(scope).stream().filter(m -> !m.isPreventAdd()).map(m -> m.getId()).collect(Collectors.toSet());
		final var models = get("/scopes/" + scope.getPk() + "/available-event-models", new ParameterizedTypeReference<List<EventModelDTO>>() {});
		assertFalse(expected.isEmpty());
		assertEquals(expected, models.stream().map(m -> m.getId()).collect(Collectors.toSet()));
		client.put().uri("/scopes/{scopePk}/lock", scope.getPk()).exchange().expectStatus().isOk();
		client.get().uri("/scopes/{scopePk}/available-event-models", scope.getPk()).exchange().expectStatus().isOk().expectBody().json("[]");
	}

	@Test
	@DisplayName("Unknown parent scopes and invalid scope candidates are rejected before creation")
	public void rejectsInvalidScopeCreation() {
		client.get().uri("/scopes/candidate?parentScopePk={pk}&scopeModelId=PATIENT", Long.MAX_VALUE).exchange().expectStatus().isNotFound();
		client.post().uri("/scopes").body(new ScopeCandidateDTO(1L, "", "", "PATIENT", null, null)).exchange().expectStatus().isBadRequest();
	}
}
