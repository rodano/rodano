package ch.rodano.core.services.bll.scope;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class ScopeRemovalServiceTest extends DatabaseTest {
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private TestHelperService testHelperService;

	@Test
	@DisplayName("Removed default ancestors hide their descendants without affecting unrelated scopes")
	public void detectsRemovedDefaultAncestors() {
		final var ancestor = testHelperService.createCountry(context);
		final var parent = testHelperService.createCenter(ancestor, context);
		final var child = testHelperService.createPatient(parent, context);
		final var unrelated = testHelperService.createCenter(context);
		assertFalse(scopeService.isRemovedOrInRemovedScope(child));
		scopeService.delete(ancestor, context, TEST_RATIONALE);
		assertTrue(scopeService.isRemovedOrInRemovedScope(ancestor));
		assertTrue(scopeService.isRemovedOrInRemovedScope(parent));
		assertTrue(scopeService.isRemovedOrInRemovedScope(child));
		assertFalse(child.isRemoved());
		assertFalse(scopeService.isRemovedOrInRemovedScope(unrelated));
	}
}
