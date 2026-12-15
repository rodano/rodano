package ch.rodano.core.services.bll.scope;

import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.model.exception.LockedObjectException;
import ch.rodano.core.model.scope.exceptions.ScopeCodeAlreadyUsedException;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class ScopeLifecycleServiceTest extends DatabaseTest {
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private ScopeRelationService scopeRelationService;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FormService formService;
	@Autowired
	private WorkflowStatusService workflowStatusService;

	@Test
	@DisplayName("Scope candidates receive generated codes and creation initializes datasets, forms, events and workflows")
	public void createsScopeFromCandidate() {
		final var parent = testHelperService.createCenter(context);
		final var model = studyService.getStudy().getScopeModel("PATIENT");
		final var start = ZonedDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		final var expectedCode = scopeService.getNextCode(model, parent);
		final var candidate = scopeService.createCandidate(model, start, parent);
		assertNull(candidate.getPk());
		assertEquals(expectedCode, candidate.getCode());
		assertEquals(expectedCode, candidate.getShortname());
		assertEquals(start, candidate.getStartDate());
		assertEquals(model.isVirtual(), candidate.getVirtual());
		final var created = scopeService.createFromCandidate(candidate, model, parent, context, "");
		assertNotNull(created.getPk());
		assertEquals(parent.getPk(), scopeRelationService.getDefaultParent(created).getPk());
		assertFalse(datasetService.getAll(created).isEmpty());
		assertFalse(formService.getAll(created).isEmpty());
		assertFalse(eventService.getAll(created).isEmpty());
		assertFalse(workflowStatusService.getAll(created, studyService.getStudy().getWorkflow("PATIENT_STATUS")).isEmpty());
		final var duplicate = scopeService.createCandidate(model, start, parent);
		duplicate.setCode(created.getCode());
		assertThrows(ScopeCodeAlreadyUsedException.class, () -> scopeService.createFromCandidate(duplicate, model, parent, context, TEST_RATIONALE));
	}

	@Test
	@DisplayName("Restoring a removed ancestor makes its descendants visible without changing their removed flags")
	public void restoresScopeHierarchy() {
		final var parent = testHelperService.createCenter(context);
		final var child = testHelperService.createPatient(parent, context);
		assertFalse(scopeService.isRemovedOrInRemovedScope(child));
		scopeService.delete(parent, context, "");
		assertTrue(scopeService.isRemovedOrInRemovedScope(parent));
		assertTrue(scopeService.isRemovedOrInRemovedScope(child));
		assertFalse(child.isRemoved());
		assertTrue(scopeService.getAllIncludingRemoved(parent.getScopeModel()).stream().anyMatch(s -> s.getPk().equals(parent.getPk())));
		scopeService.restore(parent, context, TEST_RATIONALE);
		assertFalse(parent.isRemoved());
		assertFalse(scopeService.isRemovedOrInRemovedScope(child));
		assertTrue(scopeService.getAll(parent.getScopeModel()).stream().anyMatch(s -> s.getPk().equals(parent.getPk())));
	}

	@Test
	@DisplayName("Locked scopes cannot be restored and deleting the root scope leaves it enabled")
	public void protectsLockedScopesAndRoot() {
		final var scope = testHelperService.createCenter(context);
		scopeService.delete(scope, context, TEST_RATIONALE);
		scope.setLocked(true);
		assertThrows(LockedObjectException.class, () -> scopeService.restore(scope, context, TEST_RATIONALE));
		assertTrue(scope.isRemoved());
		final var root = scopeService.getRootScope();
		scopeService.delete(root, context, TEST_RATIONALE);
		assertFalse(root.isRemoved());
	}

	@Test
	@DisplayName("Single and bulk leaf counts agree across hierarchy levels and exclude removed descendants")
	public void countsEnabledLeafScopes() {
		final var ancestor = testHelperService.createCountry(context);
		final var parent = testHelperService.createCenter(ancestor, context);
		final var leaves = testHelperService.createPatients(3, parent, context);
		scopeService.delete(leaves.getLast(), context, TEST_RATIONALE);
		assertEquals(2, scopeService.getLeafCount(parent));
		assertEquals(2, scopeService.getLeafCount(ancestor));
		assertEquals(0, scopeService.getLeafCount(leaves.getFirst()));
		assertEquals(Map.of(ancestor, 2, parent, 2, leaves.getFirst(), 0), scopeService.getLeafCount(List.of(ancestor, parent, leaves.getFirst())));
		assertEquals(Map.of(leaves.getFirst(), 0), scopeService.getLeafCount(List.of(leaves.getFirst())));
		assertTrue(scopeService.getLeafCount(List.of()).isEmpty());
	}

	@Test
	@DisplayName("Relation timeframes describe self, ancestor and unrelated scopes and expose default relation dates")
	public void resolvesHierarchyTimeframes() {
		final var ancestor = testHelperService.createCountry(context);
		final var parent = testHelperService.createCenter(ancestor, context);
		final var child = testHelperService.createPatient(parent, context);
		final var unrelated = testHelperService.createCenter(context);
		final var relation = scopeRelationService.getDefaultParentRelation(child);
		final var start = ZonedDateTime.parse("2020-01-01T00:00:00Z");
		final var stop = start.plusYears(1);
		relation.setStartDate(start);
		relation.setEndDate(stop);
		scopeRelationService.saveScopeRelation(relation, context, TEST_RATIONALE);
		final var timeframe = scopeService.getRelationTimeframe(ancestor, child).orElseThrow();
		assertEquals(Optional.of(start), timeframe.startDate());
		assertEquals(Optional.of(stop), timeframe.stopDate());
		assertEquals(start, scopeService.getDefaultStartDate(child));
		assertEquals(stop, scopeService.getDefaultStopDate(child));
		assertTrue(scopeService.getRelationTimeframe(unrelated, child).isEmpty());
		final var self = scopeService.getRelationTimeframe(child, child).orElseThrow();
		assertEquals(Optional.of(child.getStartDate()), self.startDate());
		assertTrue(self.isInfiniteStopDate());
	}
}
