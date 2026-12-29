package ch.rodano.api;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvException;

import ch.rodano.api.config.DatasetModelDTO;
import ch.rodano.configuration.model.dataset.DatasetModel;
import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.core.helpers.UserCreatorService;
import ch.rodano.core.helpers.builder.UserBuilder;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.bll.user.UserSecurityService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.core.utils.RightsService;
import ch.rodano.test.ControllerTest;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Tag("DATA_EXPORT")
public class ExtractControllerTest extends ControllerTest {
	@Autowired
	private ScopeDAOService scopeDAOService;

	@Autowired
	private UserService userService;

	@Autowired
	private RightsService rightsService;

	@Autowired
	private UserCreatorService userCreatorService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	@DisplayName("Exportable dataset selection combines scope and event models without duplicates and follows read permissions")
	void selectsReadableExportableDatasetModels() {
		authenticate(investigatorOnStudyEmail);
		final var scopeModel = studyService.getStudy().getScopeModel("PATIENT");
		final var acl = rightsService.getACL(userService.getByEmail(investigatorOnStudyEmail));
		final var expected = Stream.concat(scopeModel.getDatasetModels().stream(), scopeModel.getEventModels().stream().flatMap(e -> e.getDatasetModels().stream()))
			.filter(DatasetModel::isExportable).filter(d -> acl.hasRight(d, Rights.READ)).distinct().sorted().toList();
		final var models = get("/extracts/dataset-models?scopeModelId=PATIENT", new ParameterizedTypeReference<List<DatasetModelDTO>>() {});
		assertEquals(expected.stream().map(DatasetModel::getId).toList(), models.stream().map(DatasetModelDTO::getId).toList());
		assertFalse(models.isEmpty());
		assertTrue(models.stream().allMatch(DatasetModelDTO::isExportable));
		assertTrue(models.stream().anyMatch(d -> d.getId().equals("PATIENT_DOCUMENTATION")));
		assertTrue(models.stream().anyMatch(d -> d.getId().equals("VISIT_DOCUMENTATION")));
		assertFalse(models.stream().anyMatch(d -> d.getId().equals("SF_36_A")));
	}

	@Test
	@DisplayName("Dataset model selection is empty when no exportable dataset is readable")
	void excludesUnreadableScopeDatasets() {
		authenticate("test+dentrya@rodano.ch");
		final var models = get("/extracts/dataset-models?scopeModelId=CENTER", new ParameterizedTypeReference<List<DatasetModelDTO>>() {});
		assertTrue(models.isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/extracts?datasetModelIds=PATIENT_DOCUMENTATION", "/extracts/specifications?datasetModelIds=PATIENT_DOCUMENTATION", "/extracts/dataset-models?scopeModelId=PATIENT" })
	@DisplayName("Extraction endpoints require authentication")
	void rejectsAnonymousRequests(final String path) {
		client.get().uri(path).exchange().expectStatus().isUnauthorized();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/extracts", "/extracts/specifications" })
	@DisplayName("Data and specification exports reject non-exportable datasets and missing model selection")
	void rejectsInvalidDatasetModels(final String path) {
		authenticate(adminOnStudyEmail);
		client.get().uri(path + "?datasetModelIds=ADDRESS").exchange().expectStatus().isBadRequest();
		client.get().uri(path).exchange().expectStatus().isBadRequest();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/extracts", "/extracts/specifications" })
	@DisplayName("Data and specification exports reject unknown dataset models before starting a download")
	void rejectsUnknownDatasetModels(final String path) {
		authenticate(adminOnStudyEmail);
		for(final var selection : List.of("UNKNOWN_DATASET", "PATIENT_DOCUMENTATION,UNKNOWN_DATASET", "UNKNOWN_DATASET,PATIENT_DOCUMENTATION")) {
			client.get().uri(path + "?datasetModelIds=" + selection).exchange()
				.expectStatus().isBadRequest()
				.expectHeader().contentTypeCompatibleWith("application/json")
				.expectHeader().doesNotExist(HttpHeaders.CONTENT_DISPOSITION)
				.expectBody()
				.jsonPath("$.status").isEqualTo(400)
				.jsonPath("$.error").isEqualTo("Bad Request")
				.jsonPath("$.message").isEqualTo("Unknown dataset model: UNKNOWN_DATASET")
				.jsonPath("$.path").isEqualTo("uri=" + path);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "/extracts", "/extracts/specifications" })
	@DisplayName("Data and specification exports require read permission for every requested dataset model")
	void rejectsUnreadableDatasetModels(final String path) {
		authenticate("test+sponsor@rodano.ch");
		client.get().uri(path + "?datasetModelIds=PATIENT_DOCUMENTATION,SF_36_A").exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Specification exports require export permission")
	void rejectsSpecificationsWithoutExportPermission() {
		authenticate(investigatorOnStudyEmail);
		client.get().uri("/extracts/specifications?datasetModelIds=PATIENT_DOCUMENTATION").exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Explicit scope exports require export permission on the selected scope")
	void rejectsScopeWithoutExportPermission() {
		authenticate(investigatorOnStudyEmail);
		final var scope = scopeDAOService.getScopeByCode("FR-01");
		client.get().uri("/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk={pk}", scope.getPk()).exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Single-dataset CSV exports contain field values only from the selected scope and its descendants")
	void exportsScopedDatasetValues() throws Exception {
		authenticate(adminOnStudyEmail);
		final var scope = scopeDAOService.getScopeByCode("FR-01-01");
		final var response = download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk=" + scope.getPk(), "text/csv", "PATIENT_DOCUMENTATION.csv");
		final var lines = readCsv(response);
		assertEquals(2, lines.size());
		final var header = Arrays.asList(lines.getFirst());
		final var row = lines.get(1);
		assertEquals(scope.getCode(), row[header.indexOf("PATIENT")]);
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		assertEquals("Brown", row[header.indexOf(model.getFieldModel("EYES_COLOR").getExportColumnLabel().toUpperCase())]);
		assertTrue(header.stream().noneMatch(h -> h.endsWith("_MODIFICATION_DATE")));
	}

	@Test
	@DisplayName("Modification dates are optional CSV columns without changing the selected dataset values")
	void exportsModificationDates() throws Exception {
		authenticate(adminOnStudyEmail);
		final var scope = scopeDAOService.getScopeByCode("FR-01-01");
		final var path = "/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk=" + scope.getPk();
		final var withoutDates = readCsv(download(path + "&withModificationDates=false", "text/csv", "PATIENT_DOCUMENTATION.csv"));
		final var withDates = readCsv(download(path + "&withModificationDates=true", "text/csv", "PATIENT_DOCUMENTATION.csv"));
		assertEquals(withoutDates.size(), withDates.size());
		final var header = Arrays.asList(withDates.getFirst());
		final var column = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION").getFieldModel("EYES_COLOR").getExportColumnLabel().toUpperCase();
		assertEquals("Brown", withDates.get(1)[header.indexOf(column)]);
		assertFalse(withDates.get(1)[header.indexOf(column + "_MODIFICATION_DATE")].isBlank());
		assertTrue(header.size() > withoutDates.getFirst().length);
	}

	@Test
	@DisplayName("Exports without an explicit scope use the actor's permitted root scopes")
	void exportsFromPermittedRootScopes() throws Exception {
		authenticate(dataManagerOnStudyEmail);
		final var root = scopeDAOService.getRootScope();
		final var implicit = readCsv(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION", "text/csv", "PATIENT_DOCUMENTATION.csv"));
		final var explicit = readCsv(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk=" + root.getPk(), "text/csv", "PATIENT_DOCUMENTATION.csv"));
		assertTrue(implicit.size() > 1);
		assertEquals(explicit.stream().map(Arrays::asList).toList(), implicit.stream().map(Arrays::asList).toList());
	}

	@Test
	@DisplayName("A scoped export role limits implicit and explicit exports to its scope hierarchy")
	void limitsExportsToScopedRoleHierarchy() throws Exception {
		final var scope = scopeDAOService.getScopeByCode("FR-01");
		final var builder = UserBuilder.createUser("Scoped export user", "test+scoped-export-" + UUID.randomUUID() + "@rodano.ch")
			.setHashedPassword(new BCryptPasswordEncoder(UserSecurityService.BCRYPT_STRENGTH).encode(TEST_USER_PASSWORD))
			.addRole(scope, studyService.getStudy().getProfile("DATAMANAGER"));
		final var transaction = new TransactionTemplate(transactionManager);
		final var user = transaction.execute(_ -> userCreatorService.createAndEnable(builder, createDatabaseActionContext()));
		try {
			authenticate(user.getEmail());
			final var implicit = readCsv(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION", "text/csv", "PATIENT_DOCUMENTATION.csv"));
			final var explicit = readCsv(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk=" + scope.getPk(), "text/csv", "PATIENT_DOCUMENTATION.csv"));
			assertEquals(explicit.stream().map(Arrays::asList).toList(), implicit.stream().map(Arrays::asList).toList());
			final var header = Arrays.asList(implicit.getFirst());
			assertTrue(implicit.size() > 1);
			assertTrue(implicit.stream().skip(1).allMatch(row -> scope.getCode().equals(row[header.indexOf("CENTER")])));
			authenticate(adminOnStudyEmail);
			final var studyExport = readCsv(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION", "text/csv", "PATIENT_DOCUMENTATION.csv"));
			assertTrue(implicit.size() < studyExport.size());
			authenticate(user.getEmail());
			for(final var excludedScope : List.of(scopeDAOService.getRootScope(), scopeDAOService.getScopeByCode("FR-02"))) {
				client.get().uri("/extracts?datasetModelIds=PATIENT_DOCUMENTATION&scopePk=" + excludedScope.getPk())
					.exchange().expectStatus().isUnauthorized();
			}
		}
		finally {
			transaction.executeWithoutResult(_ -> {
				unitOfWorkService.clear();
				userService.remove(userService.getByPk(user.getPk()), createDatabaseActionContext(), TEST_RATIONALE);
			});
		}
	}

	@Test
	@DisplayName("Multiple dataset exports return a ZIP containing one scoped CSV per requested model")
	void exportsMultipleDatasetsAsZip() throws Exception {
		authenticate(adminOnStudyEmail);
		final var scope = scopeDAOService.getScopeByCode("FR-01-01");
		final var entries = readZip(download("/extracts?datasetModelIds=PATIENT_DOCUMENTATION,VISIT_DOCUMENTATION&scopePk=" + scope.getPk(), "application/zip", "extracts.zip"));
		assertEquals(List.of("PATIENT_DOCUMENTATION.csv", "VISIT_DOCUMENTATION.csv"), List.copyOf(entries.keySet()));
		for(final var content : entries.values()) {
			final var lines = readCsv(content);
			assertTrue(lines.size() > 1);
			final var codeIndex = Arrays.asList(lines.getFirst()).indexOf("PATIENT");
			assertTrue(lines.stream().skip(1).allMatch(row -> scope.getCode().equals(row[codeIndex])));
		}
	}

	@Test
	@DisplayName("Dataset specification CSV describes exported fields and optional modification-date columns")
	void exportsDatasetSpecifications() throws Exception {
		authenticate(dataManagerOnStudyEmail);
		final var path = "/extracts/specifications?datasetModelIds=PATIENT_DOCUMENTATION";
		final var withoutDates = readCsv(download(path, "text/csv", "PATIENT_DOCUMENTATION_SPECIFICATIONS.csv"));
		final var withDates = readCsv(download(path + "&withModificationDates=true", "text/csv", "PATIENT_DOCUMENTATION_SPECIFICATIONS.csv"));
		final var header = Arrays.asList(withoutDates.getFirst());
		assertTrue(header.containsAll(List.of("DATASET_ID", "FIELD_ID", "TYPE", "POSSIBLE_VALUES")));
		final var fieldIndex = header.indexOf("FIELD_ID");
		final var modelIndex = header.indexOf("DATASET_ID");
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var fieldIds = withoutDates.stream().skip(1).map(row -> row[fieldIndex]).toList();
		assertTrue(fieldIds.containsAll(model.getFieldModelsExportables().stream().map(f -> f.getExportColumnLabel().toUpperCase()).toList()));
		assertTrue(withoutDates.stream().skip(1).allMatch(row -> model.getId().equals(row[modelIndex])));
		assertTrue(fieldIds.stream().noneMatch(id -> id.endsWith("_MODIFICATION_DATE")));
		assertTrue(withDates.stream().skip(1).anyMatch(row -> row[fieldIndex].endsWith("_MODIFICATION_DATE")));
		assertTrue(withDates.size() > withoutDates.size());
	}

	@Test
	@DisplayName("Multiple dataset specifications return individually named CSV files in a ZIP")
	void exportsMultipleSpecificationsAsZip() throws Exception {
		authenticate(adminOnStudyEmail);
		final var entries = readZip(download("/extracts/specifications?datasetModelIds=PATIENT_DOCUMENTATION,VISIT_DOCUMENTATION", "application/zip", "specifications.zip"));
		assertEquals(List.of("PATIENT_DOCUMENTATION_SPECIFICATIONS.csv", "VISIT_DOCUMENTATION_SPECIFICATIONS.csv"), List.copyOf(entries.keySet()));
		for(final var entry : entries.entrySet()) {
			final var modelId = entry.getKey().replace("_SPECIFICATIONS.csv", "");
			final var lines = readCsv(entry.getValue());
			assertTrue(lines.size() > 1);
			assertTrue(lines.stream().skip(1).allMatch(row -> modelId.equals(row[0])));
		}
	}

	private byte[] download(final String path, final String contentType, final String filename) {
		return client.get().uri(path).exchange().expectStatus().isOk()
			.expectHeader().contentTypeCompatibleWith(contentType)
			.expectHeader().valueEquals(HttpHeaders.CONTENT_DISPOSITION, "attachment;filename=" + filename)
			.expectBody(byte[].class).returnResult().getResponseBody();
	}

	private List<String[]> readCsv(final byte[] content) throws IOException, CsvException {
		try(final var reader = new CSVReader(new StringReader(new String(content, StandardCharsets.UTF_8)))) {
			return reader.readAll();
		}
	}

	private Map<String, byte[]> readZip(final byte[] content) throws IOException {
		final Map<String, byte[]> entries = new LinkedHashMap<>();
		try(final var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
			for(var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				assertFalse(entries.containsKey(entry.getName()), "Archive entries must be unique");
				entries.put(entry.getName(), zip.readAllBytes());
				zip.closeEntry();
			}
		}
		return entries;
	}
}
