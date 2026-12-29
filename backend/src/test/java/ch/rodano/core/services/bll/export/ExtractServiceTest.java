package ch.rodano.core.services.bll.export;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.export.extract.ExtractService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class ExtractServiceTest extends DatabaseTest {

	@Autowired
	private ExtractService extractService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private EventService eventService;

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Autowired
	private EventDAOService eventDAOService;

	@Autowired
	private DatasetDAOService datasetDAOService;

	private Scope createScopeWithDatedEvent() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = eventService.get(scope, testHelperService.getBaselineEventModel(), 0);
		event.setDate(ZonedDateTime.now());
		eventService.save(scope, event, context, TEST_RATIONALE);
		return scope;
	}

	private List<String> exportedDatasetIds(final Scope scope, final String datasetModelId) throws Exception {
		final var output = new ByteArrayOutputStream();
		extractService.getDataExtract(output, studyService.getStudy().getDatasetModel(datasetModelId), "en", List.of(scope), false);
		try(final var reader = new CSVReader(new StringReader(output.toString()))) {
			final var rows = reader.readAll();
			final var datasetIdIndex = Arrays.asList(rows.getFirst()).indexOf("DATASET_ID");
			return rows.stream().skip(1).map(row -> row[datasetIdIndex]).toList();
		}
	}

	@Test
	@DisplayName("Extracts exclude datasets in removed scopes while retaining their stored datasets")
	@Tag("DATA_EXPORT")
	public void excludesRemovedScopes() throws Exception {
		final var scope = createScopeWithDatedEvent();
		for(final var modelId : List.of("PATIENT_DOCUMENTATION", "VISIT_DOCUMENTATION")) {
			assertEquals(1, exportedDatasetIds(scope, modelId).size());
		}
		scope.setRemoved(true);
		scopeDAOService.saveScope(scope, context, TEST_RATIONALE);
		for(final var modelId : List.of("PATIENT_DOCUMENTATION", "VISIT_DOCUMENTATION")) {
			assertTrue(exportedDatasetIds(scope, modelId).isEmpty());
		}
		scope.setRemoved(false);
		scopeDAOService.saveScope(scope, context, TEST_RATIONALE);
		for(final var modelId : List.of("PATIENT_DOCUMENTATION", "VISIT_DOCUMENTATION")) {
			assertEquals(1, exportedDatasetIds(scope, modelId).size());
		}
	}

	@Test
	@DisplayName("Extracts exclude datasets in removed events and retain scope datasets")
	@Tag("DATA_EXPORT")
	public void excludesRemovedEvents() throws Exception {
		final var scope = createScopeWithDatedEvent();
		final var event = eventService.get(scope, testHelperService.getBaselineEventModel(), 0);
		final var model = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		final var dataset = datasetService.get(event, model);
		assertEquals(List.of(dataset.getPk().toString()), exportedDatasetIds(scope, model.getId()));
		event.setRemoved(true);
		eventDAOService.saveEvent(event, context, TEST_RATIONALE);
		assertFalse(dataset.isRemoved());
		assertTrue(exportedDatasetIds(scope, model.getId()).isEmpty());
		assertEquals(1, exportedDatasetIds(scope, "PATIENT_DOCUMENTATION").size());
		event.setRemoved(false);
		eventDAOService.saveEvent(event, context, TEST_RATIONALE);
		assertEquals(List.of(dataset.getPk().toString()), exportedDatasetIds(scope, model.getId()));
	}

	@Test
	@DisplayName("Extracts exclude removed datasets in enabled scopes and include restored datasets")
	@Tag("DATA_EXPORT")
	public void excludesRemovedDatasets() throws Exception {
		final var scope = createScopeWithDatedEvent();
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(scope, model);
		assertEquals(List.of(dataset.getPk().toString()), exportedDatasetIds(scope, model.getId()));
		dataset.setRemoved(true);
		datasetDAOService.saveDataset(dataset, context, TEST_RATIONALE);
		assertFalse(scope.isRemoved());
		assertTrue(exportedDatasetIds(scope, model.getId()).isEmpty());
		assertEquals(1, exportedDatasetIds(scope, "VISIT_DOCUMENTATION").size());
		unitOfWorkService.clear();
		final var restoredDataset = datasetDAOService.getDatasetByPk(dataset.getPk());
		restoredDataset.setRemoved(false);
		datasetDAOService.saveDataset(restoredDataset, context, TEST_RATIONALE);
		assertEquals(List.of(dataset.getPk().toString()), exportedDatasetIds(scope, model.getId()));
	}

	private void updateValue(final Scope patient, final String fieldModelId, final String value) throws Exception {
		final var dataset = datasetService.get(patient, studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION"));
		final var field = fieldService.get(dataset, dataset.getDatasetModel().getFieldModel(fieldModelId));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, value, context, TEST_RATIONALE);
	}

	@Test
	@DisplayName("Extract contains one line per dataset with each field value in its own column")
	@Tag("DATA_EXPORT")
	public void testExtractPivotsFields() throws Exception {
		testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var center = testHelperService.createCenter(context);
		final var firstPatient = testHelperService.createPatient(center, context);
		final var secondPatient = testHelperService.createPatient(center, context);

		updateValue(firstPatient, "EYES_COLOR", "Blue");
		updateValue(secondPatient, "HORSEPOWER", "125");

		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var out = new ByteArrayOutputStream();
		extractService.getDataExtract(out, datasetModel, "en", List.of(center), true);

		final List<String[]> lines;
		try(var reader = new CSVReader(new StringReader(out.toString()))) {
			lines = reader.readAll();
		}

		//the patient of the other center must not be exported
		assertEquals(3, lines.size());

		final var header = Arrays.asList(lines.getFirst());
		final var codeIndex = header.indexOf(firstPatient.getScopeModel().getId().toUpperCase());
		final var eyesColorIndex = header.indexOf(datasetModel.getFieldModel("EYES_COLOR").getExportColumnLabel().toUpperCase());
		final var horsepowerIndex = header.indexOf(datasetModel.getFieldModel("HORSEPOWER").getExportColumnLabel().toUpperCase());

		final var firstLine = lines.stream().filter(l -> l[codeIndex].equals(firstPatient.getCode())).findFirst().orElseThrow();
		assertEquals("Blue", firstLine[eyesColorIndex]);
		assertFalse(firstLine[eyesColorIndex + 1].isEmpty(), "The modification date must follow the value");
		assertTrue(firstLine[horsepowerIndex].isEmpty());

		final var secondLine = lines.stream().filter(l -> l[codeIndex].equals(secondPatient.getCode())).findFirst().orElseThrow();
		assertTrue(secondLine[eyesColorIndex].isEmpty());
		assertEquals("125", secondLine[horsepowerIndex]);
	}
}
