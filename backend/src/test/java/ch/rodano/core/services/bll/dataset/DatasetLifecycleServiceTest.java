package ch.rodano.core.services.bll.dataset;

import java.security.InvalidParameterException;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.configuration.exceptions.NoRespectForConfigurationException;
import ch.rodano.core.model.exception.InconsistentStateDetectedException;
import ch.rodano.core.model.exception.LockedObjectException;
import ch.rodano.core.model.exception.MissingDataException;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class DatasetLifecycleServiceTest extends DatabaseTest {
	@Autowired
	private DatasetService service;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private EventService eventService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private DatasetDAOService datasetDAOService;
	@Autowired
	private TestHelperService testHelperService;

	@Test
	@DisplayName("Dataset reset clears populated fields and dataset save persists changes while locked parents reject both operations")
	public void resetsAndSavesDataset() throws Exception {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = service.get(scope, model);
		final var field = fieldService.get(dataset, model.getFieldModel("GENDER"));
		fieldService.updateValue(scope, Optional.empty(), dataset, field, "FEMALE", context, TEST_RATIONALE);
		assertEquals(dataset.getPk(), service.get(field).getPk());
		dataset.setId("SAVED_DATASET");
		service.save(scope, Optional.empty(), dataset, context, TEST_RATIONALE);
		unitOfWorkService.clear();
		assertEquals("SAVED_DATASET", datasetDAOService.getDatasetByPk(dataset.getPk()).getId());
		service.reset(scope, Optional.empty(), dataset, context, TEST_RATIONALE);
		unitOfWorkService.clear();
		assertNull(fieldService.get(dataset, field.getFieldModel()).getValue());
		final var reloadedScope = scopeService.get(dataset);
		scopeService.lock(reloadedScope, context);
		assertThrows(LockedObjectException.class, () -> service.save(reloadedScope, Optional.empty(), dataset, context, TEST_RATIONALE));
		assertThrows(LockedObjectException.class, () -> service.reset(reloadedScope, Optional.empty(), dataset, context, TEST_RATIONALE));
	}

	@Test
	@DisplayName("Dataset creation validates scope and event configuration and preserves explicit dataset identifiers")
	public void validatesDatasetCreation() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = eventService.get(scope, testHelperService.getBaselineEventModel(), 0);
		final var scopeModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var eventModel = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		assertThrows(NoRespectForConfigurationException.class, () -> service.create(scope, eventModel, context, TEST_RATIONALE));
		assertThrows(NoRespectForConfigurationException.class, () -> service.create(scope, event, scopeModel, context, TEST_RATIONALE));
		final var multiple = studyService.getStudy().getDatasetModel("DMT_GRID");
		final var dataset = service.create(scope, multiple, context, "", Optional.of("EXPLICIT_DATASET"));
		assertNotNull(dataset.getPk());
		assertEquals("EXPLICIT_DATASET", dataset.getId());
		assertEquals(multiple.getFieldModels().size(), fieldService.getAll(dataset).size());
		assertThrows(InvalidParameterException.class, () -> service.get(scope, multiple));
	}

	@Test
	@DisplayName("Unique dataset lookups reject missing and duplicate datasets for scopes and events")
	public void validatesUniqueDatasetLookups() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = eventService.get(scope, testHelperService.getBaselineEventModel(), 0);
		final var scopeModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var eventModel = studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION");
		assertThrows(MissingDataException.class, () -> service.get(scope, eventModel));
		assertThrows(MissingDataException.class, () -> service.get(event, scopeModel));
		service.create(scope, scopeModel, context, TEST_RATIONALE);
		service.create(scope, event, eventModel, context, TEST_RATIONALE);
		assertThrows(InconsistentStateDetectedException.class, () -> service.get(scope, scopeModel));
		assertThrows(InconsistentStateDetectedException.class, () -> service.get(event, eventModel));
	}

	@Test
	@DisplayName("Model-filtered dataset lookup includes removed instances without including other models")
	public void findsRemovedDatasetsByModel() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var model = studyService.getStudy().getDatasetModel("DMT_GRID");
		final var dataset = service.create(scope, model, context, TEST_RATIONALE);
		service.remove(scope, Optional.empty(), dataset, context, TEST_RATIONALE);
		assertTrue(service.getAll(scope, List.of(model)).isEmpty());
		assertTrue(service.getAllIncludingRemoved(List.of(model)).stream().anyMatch(d -> d.getPk().equals(dataset.getPk())));
		assertTrue(service.getAllIncludingRemoved(List.of(model)).stream().allMatch(d -> d.getDatasetModelId().equals(model.getId())));
	}
}
