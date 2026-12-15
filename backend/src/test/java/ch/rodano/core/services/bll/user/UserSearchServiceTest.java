package ch.rodano.core.services.bll.user;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.core.model.exception.UnauthorizedException;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.scope.ScopeExtension;
import ch.rodano.core.model.user.User;
import ch.rodano.core.model.user.UserSearch;
import ch.rodano.core.services.bll.role.RoleService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class UserSearchServiceTest extends DatabaseTest {
	@Autowired
	private UserService userService;
	@Autowired
	private RoleService roleService;
	@Autowired
	private TestHelperService testHelperService;

	private User user(final String email, final Scope scope) {
		final var user = new User();
		user.setName("Search user " + email);
		user.setEmail(email);
		user.setExternallyManaged(true);
		return userService.createUser(user, studyService.getStudy().getProfile("INVESTIGATOR"), scope, "https://example.org", context);
	}

	@Test
	@DisplayName("User searches derive readable profiles and scope branches from the actor's roles")
	public void derivesSearchRestrictions() {
		final var center = testHelperService.createCenter(context);
		final var local = user("local@example.org", center);
		final var outside = user("outside@example.org", testHelperService.createCenter(context));
		final var roles = roleService.getActiveRoles(local);
		final var search = new UserSearch();
		final var result = userService.search(search, local, roles);
		assertEquals(Set.of(center.getPk()), search.getScopePks().orElseThrow());
		assertEquals(ScopeExtension.BRANCH, search.getExtension().orElseThrow());
		final var expectedProfiles = roles.getFirst().getProfile().getProfiles(Rights.READ).stream().map(p -> p.getId()).collect(Collectors.toSet());
		assertEquals(expectedProfiles, search.getProfileIds().orElseThrow());
		assertTrue(result.getObjects().stream().anyMatch(u -> u.getPk().equals(local.getPk())));
		assertFalse(result.getObjects().stream().anyMatch(u -> u.getPk().equals(outside.getPk())));
	}

	@Test
	@DisplayName("Explicit user search scopes and profiles require the actor's read permissions")
	public void checksExplicitSearchRestrictions() {
		final var center = testHelperService.createCenter(context);
		final var local = user("restricted@example.org", center);
		final var roles = roleService.getActiveRoles(local);
		final var allowed = new UserSearch().enforceScopePks(Set.of(center.getPk())).enforceProfileIds(Set.of("INVESTIGATOR")).setEmail(Optional.of(local.getEmail()));
		assertEquals(Set.of(local.getPk()), userService.search(allowed, local, roles).getObjects().stream().map(User::getPk).collect(Collectors.toSet()));
		final var outside = testHelperService.createCenter(context);
		assertThrows(UnauthorizedException.class, () -> userService.search(new UserSearch().enforceScopePks(Set.of(outside.getPk())), local, roles));
		assertThrows(UnauthorizedException.class, () -> userService.search(new UserSearch().enforceProfileIds(Set.of("ADMIN")), local, roles));
	}

	@Test
	@DisplayName("User CSV exports include role profile, scope, status and empty optional phone values")
	public void exportsUserRoles() throws Exception {
		final var center = testHelperService.createCenter(context);
		final var user = user("export@example.org", center);
		final var roles = roleService.getActiveRoles(user);
		final var search = new UserSearch().setEmail(Optional.of(user.getEmail()));
		final var output = new ByteArrayOutputStream();
		userService.exportUsers(output, search, user, roles, new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals(2, rows.size());
			final var header = Arrays.asList(rows.getFirst());
			final var row = rows.get(1);
			assertEquals(header.size(), row.length);
			assertEquals(user.getName(), row[header.indexOf("Name")]);
			assertEquals(user.getEmail(), row[header.indexOf("E-mail")]);
			assertEquals("", row[header.indexOf("Phone")]);
			assertEquals(roles.getFirst().getProfile().getLocalizedShortname("en"), row[header.indexOf("Profile")]);
			assertEquals(center.getCodeAndShortname(), row[header.indexOf("Scope")]);
			assertEquals(roles.getFirst().getStatus().getLabel(), row[header.indexOf("Status")]);
			assertEquals("false", row[header.indexOf("Removed")]);
		}
	}
}
