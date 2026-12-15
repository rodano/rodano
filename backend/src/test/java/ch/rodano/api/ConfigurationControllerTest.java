package ch.rodano.api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;

import tools.jackson.databind.json.JsonMapper;

import ch.rodano.api.config.DatasetModelDTO;
import ch.rodano.api.config.EventModelDTO;
import ch.rodano.api.config.FieldModelDTO;
import ch.rodano.api.config.FormModelDTO;
import ch.rodano.api.config.MenuDTO;
import ch.rodano.api.config.PublicStudyDTO;
import ch.rodano.api.config.ResourceCategoryDTO;
import ch.rodano.api.config.StudyDTO;
import ch.rodano.api.workflow.WorkflowDTO;
import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.core.services.bll.role.RoleService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.utils.ACL;
import ch.rodano.core.utils.RightsService;
import ch.rodano.test.ControllerTest;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class ConfigurationControllerTest extends ControllerTest {
	@Autowired
	private UserService userService;

	@Autowired
	private RightsService rightsService;

	@Autowired
	private RoleService roleService;

	@Test
	@DisplayName("Public study configuration is available without authentication")
	void getPublicStudy() {
		final var publicStudy = get("/config/public-study", PublicStudyDTO.class);
		final var study = studyService.getStudy();
		assertEquals(study.getId(), publicStudy.getId());
		assertEquals(study.getShortname(), publicStudy.getShortname());
		assertEquals(study.getActivatedLanguages().stream().map(l -> l.getId()).toList(), publicStudy.getActivatedLanguages().stream().map(l -> l.getId()).toList());
		assertEquals(study.getDefaultLanguageId(), publicStudy.getDefaultLanguage().getId());
	}

	@Test
	@DisplayName("Private study configuration requires authentication")
	void rejectAnonymousConfigurationAccess() {
		for(final var path : List.of("/config", "/config/study", "/config/menu", "/config/field-models", "/config/workflows", "/config/resource-categories")) {
			client.get().uri(path).exchange().expectStatus().isUnauthorized();
		}
	}

	@Test
	@DisplayName("Authenticated users can read study configuration")
	void getStudy() {
		authenticate(investigatorOnStudyEmail);
		final var study = get("/config/study", StudyDTO.class);
		assertEquals(studyService.getStudy().getId(), study.getId());
		assertEquals(studyService.getStudy().getRootScopeModel().getId(), study.getRootScopeModelId());
		assertFalse(study.getScopeModels().isEmpty());
	}

	@Test
	@DisplayName("Menu configuration includes only permitted menus")
	void getMenus() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var menus = get("/config/menu", new ParameterizedTypeReference<List<MenuDTO>>() {});
		assertEquals(
			studyService.getStudy().getMenus().stream().filter(acl::hasRight).map(m -> m.getId()).toList(),
			menus.stream().map(MenuDTO::id).toList()
		);
		assertTrue(menus.size() < studyService.getStudy().getMenus().size());
	}

	@Test
	@DisplayName("Searchable field configuration includes only readable dataset models")
	void getSearchableFieldModels() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var fieldModels = get("/config/searchable-field-models", new ParameterizedTypeReference<List<FieldModelDTO>>() {});
		assertEquals(
			studyService.getStudy().getSearchableFieldModels().stream()
				.filter(f -> acl.hasRight(f.getDatasetModel(), Rights.READ)).map(f -> f.getDatasetModel().getId() + ':' + f.getId()).toList(),
			fieldModels.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList()
		);
		assertFalse(fieldModels.isEmpty());
	}

	@Test
	@DisplayName("Event model configuration follows read permissions")
	void getEventModels() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var eventModels = get("/config/event-models", new ParameterizedTypeReference<List<EventModelDTO>>() {});
		assertEquals(
			studyService.getStudy().getEventModels().stream().filter(e -> acl.hasRight(e, Rights.READ)).map(e -> e.getId()).toList(),
			eventModels.stream().map(EventModelDTO::getId).toList()
		);
		assertFalse(eventModels.isEmpty());
	}

	@Test
	@DisplayName("Field model configuration follows dataset read permissions")
	void getFieldModels() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var fieldModels = get("/config/field-models", new ParameterizedTypeReference<List<FieldModelDTO>>() {});
		assertEquals(
			studyService.getStudy().getFieldModels().stream()
				.filter(f -> acl.hasRight(f.getDatasetModel(), Rights.READ)).map(f -> f.getDatasetModel().getId() + ':' + f.getId()).toList(),
			fieldModels.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList()
		);
		assertTrue(fieldModels.size() < studyService.getStudy().getFieldModels().size());
	}

	@Test
	@DisplayName("Workflow configuration includes only permitted workflows")
	void getWorkflows() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var workflows = get("/config/workflows", new ParameterizedTypeReference<List<WorkflowDTO>>() {});
		assertEquals(
			studyService.getStudy().getWorkflows().stream().filter(acl::hasRight).map(w -> w.getId()).toList(),
			workflows.stream().map(w -> w.id).toList()
		);
		assertTrue(workflows.size() < studyService.getStudy().getWorkflows().size());
	}

	@Test
	@DisplayName("Configuration downloads preserve the study definition")
	void downloadConfiguration() {
		authenticate(adminOnStudyEmail);
		final var configuration = client.get().uri("/config").exchange().expectStatus().isOk()
			.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
			.expectBody(String.class).returnResult().getResponseBody();
		final var json = JsonMapper.builder().build().readTree(configuration);
		assertEquals(studyService.getStudy().getId(), json.get("id").asString());
		assertEquals(studyService.getStudy().getScopeModels().size(), json.get("scopeModels").size());
		assertEquals(studyService.getStudy().getDatasetModels().size(), json.get("datasetModels").size());
	}

	@Test
	@DisplayName("Configuration downloads require configuration management permission")
	void rejectConfigurationDownloadWithoutPermission() {
		authenticate(investigatorOnStudyEmail);
		client.get().uri("/config").exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Scope model workflows exclude aggregators by default and support explicit filtering")
	void filterScopeModelWorkflows() {
		final var acl = authenticateWithPermissions(adminOnStudyEmail);
		final var scopeModel = studyService.getStudy().getScopeModel("PATIENT");
		final var path = "/config/scope-model/" + scopeModel.getId() + "/workflows";
		final var defaults = get(path, new ParameterizedTypeReference<List<WorkflowDTO>>() {});
		final var nonAggregators = get(path + "?isAggregator=false", new ParameterizedTypeReference<List<WorkflowDTO>>() {});
		final var aggregators = get(path + "?isAggregator=true", new ParameterizedTypeReference<List<WorkflowDTO>>() {});
		assertEquals(
			scopeModel.getWorkflows().stream().filter(acl::hasRight).filter(w -> !w.isAggregator()).map(w -> w.getId()).toList(),
			defaults.stream().map(w -> w.id).toList()
		);
		assertEquals(defaults.stream().map(w -> w.id).toList(), nonAggregators.stream().map(w -> w.id).toList());
		assertEquals(
			scopeModel.getWorkflows().stream().filter(acl::hasRight).filter(w -> w.isAggregator()).map(w -> w.getId()).toList(),
			aggregators.stream().map(w -> w.id).toList()
		);
		assertFalse(defaults.isEmpty());
		assertFalse(aggregators.isEmpty());
		assertTrue(defaults.stream().noneMatch(w -> w.aggregator));
		assertTrue(aggregators.stream().allMatch(w -> w.aggregator));
	}

	@Test
	@DisplayName("Scope model form configuration includes only readable forms assigned to that model")
	void getScopeModelForms() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var scopeModel = studyService.getStudy().getScopeModel("PATIENT");
		final var forms = get("/config/scope-model/" + scopeModel.getId() + "/form-models", new ParameterizedTypeReference<List<FormModelDTO>>() {});
		assertEquals(
			scopeModel.getFormModels().stream().filter(f -> acl.hasRight(f, Rights.READ)).map(f -> f.getId()).toList(),
			forms.stream().map(FormModelDTO::getId).toList()
		);
		assertFalse(forms.isEmpty());
	}

	@Test
	@DisplayName("Scope model dataset configuration includes read and write permissions")
	void getScopeModelDatasets() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var scopeModel = studyService.getStudy().getScopeModel("PATIENT");
		final var datasets = get("/config/scope-model/" + scopeModel.getId() + "/dataset-models", new ParameterizedTypeReference<List<DatasetModelDTO>>() {});
		assertEquals(
			scopeModel.getDatasetModels().stream().filter(d -> acl.hasRight(d, Rights.READ)).map(d -> d.getId()).toList(),
			datasets.stream().map(DatasetModelDTO::getId).toList()
		);
		assertFalse(datasets.isEmpty());
		for(final var dataset : datasets) {
			final var model = scopeModel.getDatasetModels().stream().filter(d -> d.getId().equals(dataset.getId())).findFirst().orElseThrow();
			assertEquals(acl.hasRight(model, Rights.WRITE), dataset.isCanWrite());
			assertEquals(model.getShortname(), dataset.getShortname());
			assertEquals(model.getFieldModels().stream().sorted().map(f -> f.getId()).toList(), dataset.getFieldModels().stream().map(FieldModelDTO::getId).toList());
		}
	}

	@Test
	@DisplayName("Scope model dataset configuration excludes datasets without read permission")
	void excludeUnreadableScopeModelDatasets() {
		authenticate(investigatorOnStudyEmail);
		final var datasets = get("/config/scope-model/CENTER/dataset-models", new ParameterizedTypeReference<List<DatasetModelDTO>>() {});
		assertFalse(studyService.getStudy().getScopeModel("CENTER").getDatasetModels().isEmpty());
		assertTrue(datasets.isEmpty());
	}

	@Test
	@DisplayName("Scope model field configuration supports filtering to searchable fields")
	void filterScopeModelFields() {
		final var acl = authenticateWithPermissions(investigatorOnStudyEmail);
		final var study = studyService.getStudy();
		final var scopeModel = study.getScopeModel("PATIENT");
		final var path = "/config/scope-model/" + scopeModel.getId() + "/field-models";
		final var fields = get(path, new ParameterizedTypeReference<List<FieldModelDTO>>() {});
		final var unfiltered = get(path + "?searchable=false", new ParameterizedTypeReference<List<FieldModelDTO>>() {});
		final var searchable = get(path + "?searchable=true", new ParameterizedTypeReference<List<FieldModelDTO>>() {});
		final var expected = scopeModel.getDatasetModels().stream().filter(d -> acl.hasRight(d, Rights.READ))
			.flatMap(d -> d.getFieldModels().stream()).toList();
		assertEquals(expected.stream().map(f -> f.getDatasetModel().getId() + ':' + f.getId()).toList(),
			fields.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList());
		assertEquals(fields.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList(),
			unfiltered.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList());
		assertEquals(expected.stream().filter(study.getSearchableFieldModels()::contains).map(f -> f.getDatasetModel().getId() + ':' + f.getId()).toList(),
			searchable.stream().map(f -> f.getDatasetModelId() + ':' + f.getId()).toList());
		assertFalse(searchable.isEmpty());
		assertTrue(searchable.size() < fields.size());
	}

	@Test
	@DisplayName("Scope models without configured workflows return an empty list")
	void getEmptyScopeModelWorkflows() {
		authenticate(adminOnStudyEmail);
		final var workflows = get("/config/scope-model/COUNTRY/workflows", new ParameterizedTypeReference<List<WorkflowDTO>>() {});
		assertTrue(workflows.isEmpty());
	}

	@Test
	@DisplayName("Menu layouts preserve configured sections and widgets")
	void getMenuLayout() {
		authenticate(adminOnStudyEmail);
		final var menu = studyService.getStudy().getAllMenu("DOCUMENTS");
		final var response = get("/config/menu/" + menu.getId() + "/layout", String.class);
		final var sections = JsonMapper.builder().build().readTree(response).get("sections");
		assertEquals(menu.getLayout().getSections().size(), sections.size());
		assertFalse(sections.isEmpty());
		for(var index = 0; index < sections.size(); index++) {
			final var model = menu.getLayout().getSections().get(index);
			final var section = sections.get(index);
			assertEquals(model.getId(), section.get("id").asString());
			assertEquals(model.getWidgets().size(), section.get("widgets").size());
		}
	}

	@Test
	@DisplayName("Resource categories reflect active role permissions and preserve their metadata")
	void getResourceCategories() {
		authenticate(adminOnStudyEmail);
		final var roles = roleService.getActiveRoles(userService.getUserByEmail(adminOnStudyEmail));
		final var expected = roles.stream().flatMap(r -> r.getProfile().getResourceCategories().stream()).distinct().toList();
		final var categories = get("/config/resource-categories", new ParameterizedTypeReference<List<ResourceCategoryDTO>>() {});
		assertEquals(expected.stream().map(c -> c.getId()).collect(Collectors.toSet()), categories.stream().map(ResourceCategoryDTO::getId).collect(Collectors.toSet()));
		assertEquals(expected.size(), categories.size());
		assertFalse(categories.isEmpty());
		for(final var category : categories) {
			final var model = expected.stream().filter(c -> c.getId().equals(category.getId())).findFirst().orElseThrow();
			assertEquals(model.getShortname(), category.getShortname());
			assertEquals(model.getDescription(), category.getDescription());
			assertEquals(model.getColor(), category.getColor());
			assertEquals(model.getIcon(), category.getIcon());
		}
	}

	@Test
	@DisplayName("Resource categories exclude categories not granted to active roles")
	void getResourceCategoriesWithoutPermission() {
		authenticate(investigatorOnStudyEmail);
		final var categories = get("/config/resource-categories", new ParameterizedTypeReference<List<ResourceCategoryDTO>>() {});
		assertTrue(categories.isEmpty());
	}

	@Test
	@DisplayName("Field autocomplete ignores blank and single-character searches")
	void ignoreShortAutocompleteSearches() {
		authenticate(investigatorOnStudyEmail);
		for(final var search : List.of("", " ", "A")) {
			final var results = client.get()
				.uri(builder -> builder.path("/config/dataset-models/CHILD/field-models/CHILD_NAME/autocomplete").queryParam("text", search).build())
				.exchange().expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<String>>() {}).returnResult().getResponseBody();
			assertTrue(results.isEmpty());
		}
	}

	@Test
	@DisplayName("Field autocomplete matches substrings without case sensitivity and limits results to one hundred")
	void searchAutocompleteDictionary() throws IOException {
		authenticate(investigatorOnStudyEmail);
		final List<String> expected;
		try(final var reader = new BufferedReader(new InputStreamReader(
			getClass().getResourceAsStream("/dictionaries/names.txt"), StandardCharsets.UTF_8
		))) {
			expected = reader.lines().filter(line -> line.toLowerCase(Locale.ROOT).contains("an")).limit(100).toList();
		}
		final var path = "/config/dataset-models/CHILD/field-models/CHILD_NAME/autocomplete?text=";
		final var lowercase = get(path + "an", new ParameterizedTypeReference<List<String>>() {});
		final var uppercase = get(path + "AN", new ParameterizedTypeReference<List<String>>() {});
		assertEquals(100, lowercase.size());
		assertEquals(expected, lowercase);
		assertEquals(lowercase, uppercase);
	}

	private ACL authenticateWithPermissions(final String email) {
		authenticate(email);
		return rightsService.getACL(userService.getUserByEmail(email));
	}
}
