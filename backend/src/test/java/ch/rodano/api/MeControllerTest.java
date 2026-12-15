package ch.rodano.api;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.actor.ImpersonationDTO;
import ch.rodano.api.actor.UserDTO;
import ch.rodano.api.scope.ScopeMiniDTO;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class MeControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private UserService userService;

	private List<ScopeMiniDTO> scopes(final String query) {
		return get("/me/scopes" + query, new ParameterizedTypeReference<List<ScopeMiniDTO>>() {});
	}

	@Test
	@DisplayName("Current-user details and root scopes reflect the authenticated account")
	public void returnsCurrentUserAndRoots() {
		final var expected = userService.getUserByEmail(adminOnStudyEmail);
		final var user = get("/me", UserDTO.class);
		assertEquals(expected.getPk(), user.getPk());
		assertEquals(expected.getEmail(), user.getEmail());
		assertEquals(expected.getName(), user.getName());
		final var roots = get("/me/root-scopes", new ParameterizedTypeReference<List<ScopeMiniDTO>>() {});
		assertEquals(List.of(scopeService.getRootScope().getPk()), roots.stream().map(ScopeMiniDTO::getPk).toList());
		authenticate(investigatorOnStudyEmail);
		assertEquals(investigatorOnStudyEmail, get("/me", UserDTO.class).getEmail());
	}

	@Test
	@DisplayName("Scope discovery defaults to readable nonleaf models and includes leaf scopes when explicitly selected")
	public void filtersScopeModels() {
		final var country = testHelperService.createCountry(context);
		final var center = testHelperService.createCenter(country, context);
		final var patient = testHelperService.createPatient(center, context);
		final var defaults = scopes("");
		assertFalse(defaults.isEmpty());
		assertTrue(defaults.stream().noneMatch(s -> studyService.getStudy().getScopeModel(s.getModelId()).isLeaf()));
		final var defaultPks = defaults.stream().map(ScopeMiniDTO::getPk).collect(Collectors.toSet());
		assertTrue(defaultPks.containsAll(Set.of(country.getPk(), center.getPk())));
		assertFalse(defaultPks.contains(patient.getPk()));
		final var countryIndex = defaults.stream().map(ScopeMiniDTO::getPk).toList().indexOf(country.getPk());
		final var centerIndex = defaults.stream().map(ScopeMiniDTO::getPk).toList().indexOf(center.getPk());
		assertTrue(countryIndex < centerIndex);
		final var patients = scopes("?scopeModelIds=PATIENT");
		assertTrue(patients.stream().allMatch(s -> s.getModelId().equals("PATIENT")));
		assertTrue(patients.stream().anyMatch(s -> s.getPk().equals(patient.getPk())));
	}

	@Test
	@DisplayName("Feature and entity-right filters return scopes on which the actor has the required access")
	public void filtersRequiredPermissions() {
		final var center = testHelperService.createCenter(context);
		final var byFeature = scopes("?feature=MANAGE_MAILS&scopeModelIds=CENTER");
		assertTrue(byFeature.stream().anyMatch(s -> s.getPk().equals(center.getPk())));
		final var byRight = scopes("?rightEntity=SCOPE_MODEL&rightId=CENTER&right=READ&scopeModelIds=CENTER");
		assertEquals(byFeature.stream().map(ScopeMiniDTO::getPk).collect(Collectors.toSet()), byRight.stream().map(ScopeMiniDTO::getPk).collect(Collectors.toSet()));
		authenticate(investigatorOnStudyEmail);
		assertTrue(scopes("?feature=MANAGE_MAILS&scopeModelIds=CENTER").isEmpty());
	}

	@Test
	@DisplayName("Incomplete permission filters and mixed feature and entity-right filters are rejected")
	public void rejectsInvalidPermissionFilters() {
		client.get().uri("/me/scopes?rightEntity=SCOPE_MODEL").exchange().expectStatus().isBadRequest();
		client.get().uri("/me/scopes?feature=MANAGE_MAILS&rightEntity=SCOPE_MODEL&rightId=CENTER&right=READ")
			.exchange().expectStatus().isBadRequest();
	}

	@Test
	@DisplayName("Ordinary accounts cannot impersonate another profile")
	public void rejectsImpersonation() {
		client.put().uri("/me/impersonate").body(new ImpersonationDTO("INVESTIGATOR"))
			.exchange().expectStatus().isUnauthorized();
		assertEquals(adminOnStudyEmail, get("/me", UserDTO.class).getEmail());
	}
}
