package ch.rodano.core.services.bll.export.scope;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.scope.ScopeSearch;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class ScopeExportServiceTest extends DatabaseTest {
	@Autowired
	private ScopeExportService service;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private UserService userService;
	@Autowired
	private TestHelperService testHelperService;

	private List<String[]> export(final ScopeSearch search) throws Exception {
		final var output = new ByteArrayOutputStream();
		service.exportScopes(output, search, new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			return reader.readAll();
		}
	}

	@Test
	@DisplayName("Nonleaf scope exports include parent labels, assigned users and enabled leaf counts")
	public void exportsScopeHierarchyAndAssignedUser() throws Exception {
		final var ancestor = testHelperService.createCountry(context);
		final var parent = testHelperService.createCenter(ancestor, context);
		final var leaves = testHelperService.createPatients(2, parent, context);
		scopeService.remove(leaves.getLast(), context, TEST_RATIONALE);
		final var profile = parent.getScopeModel().getDefaultProfile().orElseThrow();
		final var candidate = new User();
		candidate.setName("Assigned scope user");
		candidate.setEmail("scope-export@example.org");
		candidate.setExternallyManaged(true);
		final var user = userService.createUser(candidate, profile, parent, "https://example.org", context);
		final var search = new ScopeSearch().enforceScopeModelId(parent.getScopeModelId()).setPks(Optional.of(List.of(parent.getPk())));
		final var rows = export(search);
		assertEquals(2, rows.size());
		final var header = Arrays.asList(rows.getFirst());
		final var row = rows.get(1);
		assertEquals(header.size(), row.length);
		final var label = parent.getScopeModel().getLocalizedShortname("en");
		assertEquals(ancestor.getLocalizedShortname("en"), row[header.indexOf(ancestor.getScopeModel().getLocalizedShortname("en"))]);
		assertEquals(parent.getCode(), row[header.indexOf(label + " code")]);
		assertEquals(parent.getLocalizedShortname("en"), row[header.indexOf(label + " name")]);
		assertEquals(user.getName(), row[header.indexOf(profile.getLocalizedShortname("en"))]);
		assertEquals("1", row[header.indexOf(studyService.getStudy().getLeafScopeModel().getLocalizedShortname("en"))]);
		assertEquals("false", row[header.indexOf("Removed")]);
	}

	@Test
	@DisplayName("Leaf scope exports exclude removed scopes by default and include their status when requested")
	public void exportsLeafScopeRemovalStatus() throws Exception {
		final var parent = testHelperService.createCenter(context);
		final var leaves = testHelperService.createPatients(2, parent, context);
		scopeService.remove(leaves.getLast(), context, TEST_RATIONALE);
		final var model = leaves.getFirst().getScopeModel();
		final var search = new ScopeSearch().enforceScopeModelId(model.getId()).setParentPks(Optional.of(List.of(parent.getPk())));
		final var activeRows = export(search);
		assertEquals(2, activeRows.size());
		assertEquals(leaves.getFirst().getCode(), activeRows.get(1)[1]);
		final var rows = export(search.setIncludeRemoved(true));
		assertEquals(3, rows.size());
		final var header = Arrays.asList(rows.getFirst());
		assertFalse(header.contains(model.getLocalizedShortname("en")));
		for(final var leaf : leaves) {
			final var row = rows.stream().skip(1).filter(r -> r[header.indexOf(model.getLocalizedShortname("en") + " code")].equals(leaf.getCode())).findFirst().orElseThrow();
			assertEquals(header.size(), row.length);
			assertEquals(Boolean.toString(leaf.isRemoved()), row[header.indexOf("Removed")]);
		}
	}

	@Test
	@DisplayName("Root scope exports omit parent columns and filtered empty exports retain their header")
	public void exportsRootAndEmptyResults() throws Exception {
		final Scope root = scopeService.getRootScope();
		final var search = new ScopeSearch().enforceScopeModelId(root.getScopeModelId()).setPks(Optional.of(List.of(root.getPk())));
		final var rows = export(search);
		assertEquals(2, rows.size());
		assertEquals(4, rows.getFirst().length);
		assertEquals(root.getCode(), rows.get(1)[0]);
		assertEquals(root.getLocalizedShortname("en"), rows.get(1)[1]);
		assertEquals(scopeService.getLeafCount(root).toString(), rows.get(1)[2]);
		final var empty = export(search.setPks(Optional.of(List.of(Long.MAX_VALUE))));
		assertEquals(1, empty.size());
		assertTrue(Arrays.equals(rows.getFirst(), empty.getFirst()));
	}
}
