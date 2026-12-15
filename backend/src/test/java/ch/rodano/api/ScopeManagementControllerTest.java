package ch.rodano.api;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.config.EventModelDTO;
import ch.rodano.api.scope.ScopeCandidateDTO;
import ch.rodano.api.scope.ScopeDTO;
import ch.rodano.api.scope.ScopeRelationCreationDTO;
import ch.rodano.api.scope.ScopeRelationDTO;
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
import static org.junit.jupiter.api.Assertions.assertNull;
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
	@DisplayName("Additional scope parent relations preserve their dates and can become the default parent")
	public void createsAndDefaultsParentRelation() {
		final var originalParent = testHelperService.createCenter(context);
		final var otherParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(originalParent, context);
		final var start = ZonedDateTime.now().minusDays(2).truncatedTo(ChronoUnit.SECONDS);
		final var end = start.plusDays(10);
		final var created = client.post().uri("/scopes/{scopePk}/relations", scope.getPk())
			.body(new ScopeRelationCreationDTO(otherParent.getPk(), start, end))
			.exchange().expectStatus().isCreated().expectBody(new ParameterizedTypeReference<List<ScopeRelationDTO>>() {}).returnResult().getResponseBody();
		assertEquals(2, created.size());
		final var relation = created.stream().filter(r -> r.parent().getPk().equals(otherParent.getPk())).findFirst().orElseThrow();
		assertEquals(scope.getPk(), relation.scope().getPk());
		assertEquals(start.toInstant(), relation.startDate().toInstant());
		assertEquals(end.toInstant(), relation.stopDate().toInstant());
		assertFalse(relation.defaultRelation());
		assertEquals(originalParent.getPk(), scopeRelationService.getDefaultParent(scope).getPk());

		final var updated = client.put().uri("/scopes/{scopePk}/relations/{relationPk}/default", scope.getPk(), relation.pk())
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<ScopeRelationDTO>>() {}).returnResult().getResponseBody();
		assertEquals(List.of(otherParent.getPk()), updated.stream().filter(ScopeRelationDTO::defaultRelation).map(r -> r.parent().getPk()).toList());
		unitOfWorkService.clear();
		assertEquals(otherParent.getPk(), scopeRelationService.getDefaultParent(scopeDAOService.getScopeByPk(scope.getPk())).getPk());
	}

	@Test
	@DisplayName("Ending a non-default scope relation preserves its history and normalizes date offsets")
	public void endsParentRelation() {
		final var parent = testHelperService.createCenter(context);
		final var otherParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(parent, context);
		final var start = ZonedDateTime.now().minusDays(3).truncatedTo(ChronoUnit.SECONDS);
		final var relation = scopeRelationService.createRelation(scope, otherParent, start, Optional.empty(), context, "Additional scope parent");
		final var end = start.plusDays(1).withZoneSameInstant(ZoneOffset.ofHours(5));
		final var updated = client.put()
			.uri(builder -> builder.path("/scopes/{scopePk}/relations/{relationPk}/end").queryParam("date", end.toString()).build(scope.getPk(), relation.getPk()))
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<ScopeRelationDTO>>() {}).returnResult().getResponseBody();
		assertEquals(2, updated.size());
		final var ended = updated.stream().filter(r -> r.pk().equals(relation.getPk())).findFirst().orElseThrow();
		assertEquals(end.toInstant(), ended.stopDate().toInstant());
		assertFalse(ended.defaultRelation());
		unitOfWorkService.clear();
		assertEquals(end.toInstant(), scopeRelationService.getRelationByPk(relation.getPk()).getEndDate().toInstant());
		assertEquals(parent.getPk(), scopeRelationService.getDefaultParent(scopeDAOService.getScopeByPk(scope.getPk())).getPk());
	}

	@Test
	@DisplayName("Scope transfers end the previous default relation and establish a new default parent")
	public void transfersScopeToNewParent() {
		final var originalParent = testHelperService.createCenter(context);
		final var newParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(originalParent, context);
		final var originalRelation = scopeRelationService.getDefaultParentRelation(scope);
		final var transferDate = ZonedDateTime.now().minusHours(1).truncatedTo(ChronoUnit.SECONDS);
		final var relations = client.post().uri("/scopes/{scopePk}/relations/transfer", scope.getPk())
			.body(new ScopeRelationCreationDTO(newParent.getPk(), transferDate, null))
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<ScopeRelationDTO>>() {}).returnResult().getResponseBody();
		assertEquals(2, relations.size());
		final var oldRelation = relations.stream().filter(r -> r.pk().equals(originalRelation.getPk())).findFirst().orElseThrow();
		final var newRelation = relations.stream().filter(ScopeRelationDTO::defaultRelation).findFirst().orElseThrow();
		assertFalse(oldRelation.defaultRelation());
		assertEquals(transferDate.toInstant(), oldRelation.stopDate().toInstant());
		assertEquals(newParent.getPk(), newRelation.parent().getPk());
		assertEquals(transferDate.toInstant(), newRelation.startDate().toInstant());
		assertNull(newRelation.stopDate());
		unitOfWorkService.clear();
		assertEquals(newParent.getPk(), scopeRelationService.getDefaultParent(scopeDAOService.getScopeByPk(scope.getPk())).getPk());
	}

	@Test
	@DisplayName("Scope relation reads exclude parent scopes outside the user's role scopes")
	public void filtersParentRelationsByPermission() {
		final var visibleParent = scopeDAOService.getScopeByCode("FR-01");
		final var hiddenParent = scopeDAOService.getScopeByCode("AT-01");
		final var scope = testHelperService.createPatient(visibleParent, context);
		scopeRelationService.createRelation(scope, hiddenParent, context, "Additional parent outside the role scope");
		authenticate("test+iinves@rodano.ch");
		final var relations = get("/scopes/" + scope.getPk() + "/relations", new ParameterizedTypeReference<List<ScopeRelationDTO>>() {});
		assertEquals(List.of(visibleParent.getPk()), relations.stream().map(r -> r.parent().getPk()).toList());
		assertEquals(2, scopeRelationService.getNonRemovedParentRelations(scope).size());
	}

	@Test
	@DisplayName("Scope relation creation requires write permission on the child scope model")
	public void rejectsParentRelationWithoutWritePermission() {
		final var parent = testHelperService.createCenter(context);
		final var otherParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(parent, context);
		authenticate(dataManagerOnStudyEmail);
		client.post().uri("/scopes/{scopePk}/relations", scope.getPk())
			.body(new ScopeRelationCreationDTO(otherParent.getPk(), ZonedDateTime.now(), null))
			.exchange().expectStatus().isUnauthorized();
		assertEquals(1, scopeRelationService.getNonRemovedParentRelations(scope).size());
	}

	@Test
	@DisplayName("Scope relation creation requires write permission on the parent scope model")
	public void rejectsParentRelationWithoutParentWritePermission() {
		final var parent = testHelperService.createCenter(context);
		final var otherParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(parent, context);
		authenticate(investigatorOnStudyEmail);
		client.post().uri("/scopes/{scopePk}/relations", scope.getPk())
			.body(new ScopeRelationCreationDTO(otherParent.getPk(), ZonedDateTime.now(), null))
			.exchange().expectStatus().isUnauthorized();
		assertEquals(1, scopeRelationService.getNonRemovedParentRelations(scope).size());
	}

	@Test
	@DisplayName("Scope relation updates and transfers require write permission and preserve relations when denied")
	public void rejectsRelationUpdatesWithoutWritePermission() {
		final var parent = testHelperService.createCenter(context);
		final var otherParent = testHelperService.createCenter(context);
		final var newParent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(parent, context);
		final var start = ZonedDateTime.now().minusDays(1).truncatedTo(ChronoUnit.SECONDS);
		final var relation = scopeRelationService.createRelation(scope, otherParent, start, Optional.empty(), context, "Additional scope parent");
		authenticate(dataManagerOnStudyEmail);
		client.put().uri("/scopes/{scopePk}/relations/{relationPk}/default", scope.getPk(), relation.getPk())
			.exchange().expectStatus().isUnauthorized();
		client.put()
			.uri(builder -> builder.path("/scopes/{scopePk}/relations/{relationPk}/end").queryParam("date", start.plusHours(1).toString()).build(scope.getPk(), relation.getPk()))
			.exchange().expectStatus().isUnauthorized();
		client.post().uri("/scopes/{scopePk}/relations/transfer", scope.getPk())
			.body(new ScopeRelationCreationDTO(newParent.getPk(), ZonedDateTime.now(), null))
			.exchange().expectStatus().isUnauthorized();
		unitOfWorkService.clear();
		final var persisted = scopeRelationService.getRelationByPk(relation.getPk());
		assertFalse(persisted.getDefault());
		assertNull(persisted.getEndDate());
		assertEquals(parent.getPk(), scopeRelationService.getDefaultParent(scopeDAOService.getScopeByPk(scope.getPk())).getPk());
		assertEquals(2, scopeRelationService.getNonRemovedParentRelations(scope).size());
	}

	@Test
	@DisplayName("Unknown scopes and incomplete relation requests are rejected before creation")
	public void rejectsInvalidParentRelationRequests() {
		final var parent = testHelperService.createCenter(context);
		final var scope = testHelperService.createPatient(parent, context);
		client.post().uri("/scopes/{scopePk}/relations", Long.MAX_VALUE)
			.body(new ScopeRelationCreationDTO(parent.getPk(), ZonedDateTime.now(), null)).exchange().expectStatus().isNotFound();
		client.post().uri("/scopes/{scopePk}/relations", scope.getPk())
			.body(new ScopeRelationCreationDTO(Long.MAX_VALUE, ZonedDateTime.now(), null)).exchange().expectStatus().isNotFound();
		client.post().uri("/scopes/{scopePk}/relations", scope.getPk())
			.body(new ScopeRelationCreationDTO(parent.getPk(), null, null)).exchange().expectStatus().isBadRequest();
		client.put().uri("/scopes/{scopePk}/relations/{relationPk}/default", scope.getPk(), Long.MAX_VALUE)
			.exchange().expectStatus().isNotFound();
		assertEquals(1, scopeRelationService.getNonRemovedParentRelations(scope).size());
	}

	@Test
	@DisplayName("Unknown parent scopes and invalid scope candidates are rejected before creation")
	public void rejectsInvalidScopeCreation() {
		client.get().uri("/scopes/candidate?parentScopePk={pk}&scopeModelId=PATIENT", Long.MAX_VALUE).exchange().expectStatus().isNotFound();
		client.post().uri("/scopes").body(new ScopeCandidateDTO(1L, "", "", "PATIENT", null, null)).exchange().expectStatus().isBadRequest();
	}
}
