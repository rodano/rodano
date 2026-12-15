package ch.rodano.api;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.actor.UserDTO;
import ch.rodano.api.actor.UserUpdateDTO;
import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.api.role.RoleDTO;
import ch.rodano.core.model.role.RoleStatus;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.bll.role.RoleService;
import ch.rodano.core.services.bll.user.UserSecurityService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class UserManagementControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private UserService userService;
	@Autowired
	private RoleService roleService;

	private User createUser(final String name, final String email, final Scope scope) {
		final var user = new User();
		user.setName(name);
		user.setEmail(email);
		user.setExternallyManaged(true);
		return userService.create(user, studyService.getStudy().getProfile("INVESTIGATOR"), scope, "https://example.org", context);
	}

	@Test
	@DisplayName("User searches apply scope, profile, account and text filters and paginate sorted results")
	public void searchesUsers() {
		final var scope = testHelperService.createCenter(context);
		final var first = createUser("Search Alpha", "search-alpha@example.org", scope);
		final var second = createUser("Search Beta", "search-beta@example.org", scope);
		createUser("Search Outside", "search-outside@example.org", testHelperService.createCenter(context));
		final var result = client.get().uri(uri -> uri.path("/users")
			.queryParam("scopePks", scope.getPk()).queryParam("profileIds", "INVESTIGATOR").queryParam("states", "ENABLED")
			.queryParam("enabled", true).queryParam("externallyManaged", true).queryParam("email", " ")
			.queryParam("fullText", "Search ").queryParam("sortBy", "name").queryParam("orderAscending", false)
			.queryParam("pageSize", 1).queryParam("pageIndex", 0).build())
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<PagedResult<UserDTO>>() {}).returnResult().getResponseBody();
		assertEquals(2, result.getPaging().total());
		assertEquals(List.of(second.getPk()), result.getObjects().stream().map(UserDTO::getPk).toList());
		final var byEmail = client.get().uri(uri -> uri.path("/users").queryParam("email", first.getEmail()).queryParam("fullText", " ").build())
			.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<PagedResult<UserDTO>>() {}).returnResult().getResponseBody();
		assertEquals(List.of(first.getPk()), byEmail.getObjects().stream().map(UserDTO::getPk).toList());
	}

	@Test
	@DisplayName("Authorized user updates persist names, language preferences and phone numbers without changing email")
	public void updatesUserDetails() {
		final var user = createUser("Original name", "update-user@example.org", testHelperService.createCenter(context));
		final var result = client.put().uri("/users/{userPk}", user.getPk()).body(new UserUpdateDTO("Updated name", "fr", "+41791234567"))
			.exchange().expectStatus().isOk().expectBody(UserDTO.class).returnResult().getResponseBody();
		assertEquals("Updated name", result.getName());
		assertEquals("fr", result.getLanguageId());
		assertEquals("+41791234567", result.getPhone());
		final var persisted = get("/users/" + user.getPk(), UserDTO.class);
		assertEquals(result.getName(), persisted.getName());
		assertEquals(result.getLanguageId(), persisted.getLanguageId());
		assertEquals(result.getPhone(), persisted.getPhone());
		assertEquals(user.getEmail(), persisted.getEmail());
		client.put().uri("/users/{userPk}", user.getPk()).body(new UserUpdateDTO("", "en", null)).exchange().expectStatus().isBadRequest();
	}

	@Test
	@DisplayName("Account management can switch external authentication to local authentication and back")
	public void convertsAuthenticationManagement() {
		final var user = createUser("Managed account", "managed-user@example.org", testHelperService.createCenter(context));
		assertTrue(get("/users/" + user.getPk(), UserDTO.class).isExternallyManaged());
		client.put().uri("/users/{userPk}/convert-to-local", user.getPk()).exchange().expectStatus().isOk();
		assertFalse(get("/users/" + user.getPk(), UserDTO.class).isExternallyManaged());
		client.put().uri("/users/{userPk}/convert-to-external", user.getPk()).exchange().expectStatus().isOk();
		assertTrue(get("/users/" + user.getPk(), UserDTO.class).isExternallyManaged());
	}

	@Test
	@DisplayName("Unblocking accounts clears failed password attempts and the recovery code")
	public void unblocksUser() {
		final var user = createUser("Blocked account", "blocked-user@example.org", testHelperService.createCenter(context));
		user.setPasswordAttempts(UserSecurityService.PASSWORD_MAX_ATTEMPTS);
		user.setRecoveryCode("existing-recovery-code");
		userService.save(user, context, TEST_RATIONALE);
		assertTrue(get("/users/" + user.getPk(), UserDTO.class).isBlocked());
		final var result = client.put().uri("/users/{userPk}/unblock", user.getPk()).exchange().expectStatus().isOk()
			.expectBody(UserDTO.class).returnResult().getResponseBody();
		assertFalse(result.isBlocked());
		unitOfWorkService.clear();
		final var persisted = userService.getByPk(user.getPk());
		assertEquals(0, persisted.getPasswordAttempts());
		assertNull(persisted.getRecoveryCode());
	}

	@Test
	@DisplayName("Roles without user management permissions cannot update protected accounts or convert authentication management")
	public void rejectsUnauthorizedAccountManagement() {
		final var target = userService.getByEmail(adminOnStudyEmail);
		final var user = createUser("Protected account", "protected-user@example.org", testHelperService.createCenter(context));
		authenticate(investigatorOnStudyEmail);
		client.put().uri("/users/{userPk}", target.getPk()).body(new UserUpdateDTO("Unauthorized name", "en", null)).exchange().expectStatus().isUnauthorized();
		client.put().uri("/users/{userPk}/unblock", target.getPk()).exchange().expectStatus().isUnauthorized();
		client.put().uri("/users/{userPk}/convert-to-local", user.getPk()).exchange().expectStatus().isUnauthorized();
		client.put().uri("/users/{userPk}/convert-to-external", user.getPk()).exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Authorized role assignments remain pending until enabled and support disabling and re-enabling")
	public void managesAssignedRoleLifecycle() {
		final var scope = testHelperService.createCenter(context);
		final var user = createUser("Role account", "role-account@example.org", scope);
		final var request = new RoleCreationDTO();
		request.setScopePk(scope.getPk());
		request.setProfileId("CRA");
		final var assigned = post("/users/" + user.getPk() + "/roles", request, RoleDTO.class);
		assertEquals(user.getPk(), assigned.getUserPk());
		assertEquals(scope.getPk(), assigned.getScope().getPk());
		assertEquals(request.getProfileId(), assigned.getProfileId());
		assertEquals(RoleStatus.PENDING, assigned.getStatus());
		assertFalse(assigned.isEnabled());
		final var path = "/users/" + user.getPk() + "/roles/" + assigned.getPk();
		final var enabled = client.put().uri(path + "/enable").exchange().expectStatus().isOk().expectBody(RoleDTO.class).returnResult().getResponseBody();
		assertEquals(RoleStatus.ENABLED, enabled.getStatus());
		assertTrue(enabled.isEnabled());
		final var disabled = client.put().uri(path + "/disable").exchange().expectStatus().isOk().expectBody(RoleDTO.class).returnResult().getResponseBody();
		assertEquals(RoleStatus.DISABLED, disabled.getStatus());
		assertFalse(disabled.isEnabled());
		client.put().uri(path + "/enable").exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		final var roles = get("/users/" + user.getPk() + "/roles", new ParameterizedTypeReference<List<RoleDTO>>() {});
		assertEquals(2, roles.size());
		assertEquals(RoleStatus.ENABLED, roles.stream().filter(r -> r.getPk().equals(assigned.getPk())).findFirst().orElseThrow().getStatus());
	}

	@Test
	@DisplayName("Role lifecycle operations reject unknown users, unknown roles and mismatched ownership")
	public void rejectsInvalidRoleIdentifiers() {
		final var first = createUser("First role account", "first-role@example.org", testHelperService.createCenter(context));
		final var second = createUser("Second role account", "second-role@example.org", testHelperService.createCenter(context));
		final var roles = get("/users/" + first.getPk() + "/roles", new ParameterizedTypeReference<List<RoleDTO>>() {});
		final var role = roles.getFirst();
		for(final var operation : List.of("enable", "disable", "reject")) {
			client.put().uri("/users/{userPk}/roles/{rolePk}/{operation}", Long.MAX_VALUE, role.getPk(), operation).exchange().expectStatus().isNotFound();
			client.put().uri("/users/{userPk}/roles/{rolePk}/{operation}", first.getPk(), Long.MAX_VALUE, operation).exchange().expectStatus().isNotFound();
			client.put().uri("/users/{userPk}/roles/{rolePk}/{operation}", second.getPk(), role.getPk(), operation).exchange().expectStatus().isBadRequest();
		}
		assertEquals(RoleStatus.ENABLED, get("/users/" + first.getPk() + "/roles", new ParameterizedTypeReference<List<RoleDTO>>() {}).getFirst().getStatus());
	}

	@Test
	@DisplayName("Role creation validates required profile and scope selection and rejects unknown scopes")
	public void rejectsInvalidRoleCreation() {
		final var user = createUser("Role validation account", "role-validation@example.org", testHelperService.createCenter(context));
		final var request = new RoleCreationDTO();
		client.post().uri("/users/{userPk}/roles", user.getPk()).body(request).exchange().expectStatus().isBadRequest();
		request.setProfileId("CRA");
		request.setScopePk(Long.MAX_VALUE);
		client.post().uri("/users/{userPk}/roles", user.getPk()).body(request).exchange().expectStatus().isNotFound();
		request.setScopePk(roleService.getRoles(user).getFirst().getScopeFk());
		client.post().uri("/users/{userPk}/roles", Long.MAX_VALUE).body(request).exchange().expectStatus().isNotFound();
		assertEquals(1, get("/users/" + user.getPk() + "/roles", new ParameterizedTypeReference<List<RoleDTO>>() {}).size());
	}

	@Test
	@DisplayName("Unauthorized role changes and rejection by another user leave assignments unchanged")
	public void rejectsUnauthorizedRoleChanges() {
		final var user = createUser("Protected role account", "protected-role@example.org", testHelperService.createCenter(context));
		final var roles = get("/users/" + user.getPk() + "/roles", new ParameterizedTypeReference<List<RoleDTO>>() {});
		final var path = "/users/" + user.getPk() + "/roles/" + roles.getFirst().getPk();
		client.put().uri(path + "/reject").exchange().expectStatus().isUnauthorized();
		authenticate(investigatorOnStudyEmail);
		client.put().uri(path + "/enable").exchange().expectStatus().isUnauthorized();
		client.put().uri(path + "/disable").exchange().expectStatus().isUnauthorized();
		final var request = new RoleCreationDTO();
		request.setScopePk(roleService.getRoles(user).getFirst().getScopeFk());
		request.setProfileId("ADMIN");
		client.post().uri("/users/{userPk}/roles", user.getPk()).body(request).exchange().expectStatus().isUnauthorized();
		unitOfWorkService.clear();
		final var persistedRoles = roleService.getRoles(userService.getByPk(user.getPk()));
		assertEquals(1, persistedRoles.size());
		assertEquals(RoleStatus.ENABLED, persistedRoles.getFirst().getStatus());
	}

	@Test
	@DisplayName("Unknown user identifiers return not found for reads and updates")
	public void rejectsUnknownUser() {
		client.get().uri("/users/{userPk}", Long.MAX_VALUE).exchange().expectStatus().isNotFound();
		client.put().uri("/users/{userPk}", Long.MAX_VALUE).body(new UserUpdateDTO("Updated name", "en", null)).exchange().expectStatus().isNotFound();
	}
}
