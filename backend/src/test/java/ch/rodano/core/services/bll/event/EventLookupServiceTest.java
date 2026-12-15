package ch.rodano.core.services.bll.event;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.configuration.model.event.EventModel;
import ch.rodano.configuration.model.feature.FeatureStatic;
import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.utils.ACL;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringTestConfiguration
@Transactional
public class EventLookupServiceTest extends DatabaseTest {
	@Autowired
	private EventService service;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private FormService formService;
	@Autowired
	private TestHelperService testHelperService;

	@Test
	@DisplayName("Event searches enforce dated model permissions, sort results and include removed events only with the required feature")
	public void searchesAuthorizedEvents() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = service.get(scope, testHelperService.getBaselineEventModel(), 0);
		final var acl = mock(ACL.class);
		when(acl.hasRight(any(ZonedDateTime.class), eq(event.getEventModel()), eq(Rights.READ))).thenReturn(true);
		assertEquals(List.of(event.getPk()), service.search(scope, acl).stream().map(Event::getPk).toList());
		service.remove(scope, event, context, TEST_RATIONALE);
		assertTrue(service.search(scope, acl).isEmpty());
		when(acl.hasRight(FeatureStatic.MANAGE_REMOVED_DATA)).thenReturn(true);
		assertEquals(List.of(event.getPk()), service.search(scope, acl).stream().map(Event::getPk).toList());
		when(acl.hasRight(any(ZonedDateTime.class), any(EventModel.class), eq(Rights.READ))).thenReturn(true);
		final var actual = service.search(scope, acl);
		final var expected = new ArrayList<>(service.getAllIncludingRemoved(scope));
		Collections.sort(expected);
		assertEquals(expected.stream().map(Event::getPk).toList(), actual.stream().map(Event::getPk).toList());
	}

	@Test
	@DisplayName("Event lookup resolves linked datasets and forms and model-filtered retrieval includes removed instances")
	public void resolvesEventLinksAndModels() {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var model = testHelperService.getBaselineEventModel();
		final var event = service.get(scope, model, 0);
		final var dataset = datasetService.get(event, studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION"));
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		assertEquals(event.getPk(), service.get(dataset).orElseThrow().getPk());
		assertEquals(event.getPk(), service.get(form).orElseThrow().getPk());
		final var scopeForm = formService.get(scope, studyService.getStudy().getFormModel("DEMOGRAPHICS"));
		assertTrue(service.get(scopeForm).isEmpty());
		assertEquals(List.of(event.getPk()), service.getAll(scope, model).stream().map(Event::getPk).toList());
		final var expectedEvent = service.get(scope, scope.getScopeModel().getEventModel("VISIT_6"), 0);
		assertNotNull(expectedEvent.getExpectedDate());
		assertEquals(expectedEvent.getExpectedDate(), service.getTheoreticalDate(scope, expectedEvent));
		service.remove(scope, event, context, TEST_RATIONALE);
		assertTrue(service.getAll(scope, model).isEmpty());
		assertTrue(service.getAllIncludingRemoved(model).stream().anyMatch(e -> e.getPk().equals(event.getPk())));
	}

	@Test
	@DisplayName("Event labels substitute localized field values from event and scope datasets")
	public void labelsEventsWithFieldValues() throws Exception {
		final var scope = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = service.get(scope, testHelperService.getBaselineEventModel(), 0);
		final var eventDataset = datasetService.get(event, studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION"));
		final var scopeDataset = datasetService.get(scope, studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION"));
		final var numeric = fieldService.get(eventDataset, eventDataset.getDatasetModel().getFieldModel("EDSS_SCORE"));
		final var category = fieldService.get(scopeDataset, scopeDataset.getDatasetModel().getFieldModel("GENDER"));
		fieldService.updateValue(scope, Optional.of(event), eventDataset, numeric, "2.5", context, TEST_RATIONALE);
		fieldService.updateValue(scope, Optional.empty(), scopeDataset, category, "FEMALE", context, TEST_RATIONALE);
		final var model = event.getEventModel();
		final var originalPattern = model.getLabelPattern();
		try {
			model.setLabelPattern("${datasetModelId:VISIT_DOCUMENTATION-fieldModelId:EDSS_SCORE} / ${datasetModelId:PATIENT_DOCUMENTATION-fieldModelId:GENDER}");
			assertEquals(numeric.getFieldModel().valueToLabel(numeric.getValue(), "en") + " / " + category.getFieldModel().valueToLabel(category.getValue(), "en"), service.getLabel(scope, event, "en"));
			model.setLabelPattern("");
			assertEquals(model.getLocalizedShortname("en"), service.getLabel(scope, event, "en"));
		}
		finally {
			model.setLabelPattern(originalPattern);
		}
		assertFalse(service.getEventModels(scope).isEmpty());
		scope.setLocked(true);
		assertTrue(service.getEventModels(scope).isEmpty());
	}
}
