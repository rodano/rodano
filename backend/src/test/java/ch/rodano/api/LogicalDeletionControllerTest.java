package ch.rodano.api;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.scope.ScopeDTO;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class LogicalDeletionControllerTest extends TransactionalControllerTest {
	private final ParameterizedTypeReference<PagedResult<ScopeDTO>> paginatedScopesType = new ParameterizedTypeReference<>() {
		//don't care
	};

	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	private Scope patient;
	private Scope center;

	@BeforeEach
	public void createPatient() {
		center = testHelperService.createCenter(context);
		patient = testHelperService.createPatient(center, context);
	}

	@Test
	@DisplayName("Users without removed-data permission cannot see a patient with a removed ancestor")
	@Tag("LOGICAL_DELETION")
	public void removedAncestorHidesPatient() {
		final var adminToken = token.orElseThrow();
		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertEquals(1, searchScopes(patient.getPk()).getObjects().size());

		token = Optional.of(adminToken);
		client.put().uri("/scopes/{scopePk}/remove", center.getPk())
			.body(new RationaleDTO("Duplicate center"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertEquals(0, searchScopes(patient.getPk()).getObjects().size());

		token = Optional.of(adminToken);
		client.put().uri("/scopes/{scopePk}/restore", center.getPk())
			.body(new RationaleDTO("Center confirmed"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertEquals(1, searchScopes(patient.getPk()).getObjects().size());
	}

	@Test
	@DisplayName("Removed scopes stay stored, are hidden without permission and reappear after restoration")
	@Tag("LOGICAL_DELETION")
	public void removedScopesAreHiddenAndRestorable() {
		final var patientPk = patient.getPk();
		final var adminToken = token.orElseThrow();

		client.put().uri("/scopes/{scopePk}/remove", patientPk)
			.body(new RationaleDTO("Duplicate enrollment"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();

		assertTrue(scopeDAOService.getScopeByPk(patientPk).isRemoved());
		assertEquals(1, searchScopes(patientPk).getObjects().size());

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertEquals(0, searchScopes(patientPk).getObjects().size());

		token = Optional.of(adminToken);
		client.put().uri("/scopes/{scopePk}/restore", patientPk)
			.body(new RationaleDTO("Enrollment confirmed"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertFalse(scopeDAOService.getScopeByPk(patientPk).isRemoved());

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertEquals(1, searchScopes(patientPk).getObjects().size());
	}

	private PagedResult<ScopeDTO> searchScopes(final Long scopePk) {
		return client.get().uri("/scopes?pks={scopePk}", scopePk)
			.exchange().expectStatus().isOk()
			.expectBody(paginatedScopesType)
			.returnResult()
			.getResponseBody();
	}
}
