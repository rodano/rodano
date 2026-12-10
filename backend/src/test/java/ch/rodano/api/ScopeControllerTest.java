package ch.rodano.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.ControllerTest;
import ch.rodano.test.SpringTestConfiguration;

@SpringTestConfiguration
public class ScopeControllerTest extends ControllerTest {
	private static final String CENTER_INVESTIGATOR_EMAIL = "test+iinves@rodano.ch";

	@Autowired
	private ScopeDAOService scopeDAOService;

	private Scope frenchPatient1;

	// TODO replace this initialisation by proper scope creation
	@BeforeEach
	public void setup() {
		frenchPatient1 = scopeDAOService.getScopeByCode("FR-01-01");
	}

	@Test
	@DisplayName("Users cannot remove scopes outside their role scopes")
	@Tag("SCOPE_ACCESS")
	public void scopeRemovalIsRestrictedToRoleScopes() {
		final var foreignPatient = scopeDAOService.getScopeByCode("AT-01-01");
		authenticate(CENTER_INVESTIGATOR_EMAIL);

		client.put().uri("/scopes/{scopePk}/remove", foreignPatient.getPk())
			.body(new ch.rodano.api.dto.RationaleDTO("Unauthorized removal"))
			.exchange().expectStatus().isUnauthorized();
		unitOfWorkService.clear();
		assertFalse(scopeDAOService.getScopeByPk(foreignPatient.getPk()).isRemoved());
	}

	@Test
	@DisplayName("Test the search")
	public void scopesAreSearchable() {
		// login as an admin
		authenticate(adminOnStudyEmail);

		// look for all scopes
		var scopes = get("/scopes", PagedResult.class);

		final var allScopes = scopeDAOService.getAllScopes();
		assertEquals(allScopes.size(), scopes.getObjects().size());
	}

	@Test
	@DisplayName("Users can read scopes within their role but not scopes outside it")
	@Tag("SCOPE_ACCESS")
	public void scopeReadsAreRestrictedToRoleScopes() {
		final var foreignPatient = scopeDAOService.getScopeByCode("AT-01-01");
		authenticate(CENTER_INVESTIGATOR_EMAIL);

		client.get().uri("/scopes/{scopePk}", frenchPatient1.getPk())
			.exchange().expectStatus().isOk();
		client.get().uri("/scopes/{scopePk}", foreignPatient.getPk())
			.exchange().expectStatus().isUnauthorized();
	}
}
