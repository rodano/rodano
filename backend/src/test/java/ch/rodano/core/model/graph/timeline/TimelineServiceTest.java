package ch.rodano.core.model.graph.timeline;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class TimelineServiceTest extends DatabaseTest {
	@Autowired
	private TimelineService service;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private EventService eventService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private FormService formService;

	private Scope center;
	private Scope patient;

	@BeforeEach
	public void createPatient() {
		center = testHelperService.createCenter(context);
		patient = testHelperService.createPatient(center, context);
	}

	private TimelineGraphData graph() {
		final var study = studyService.getStudy();
		return service.generateTimelineGraphData(study.getTimelineGraph("PATIENT_OVERVIEW"), patient, new String[] { "en" }, study);
	}

	private TimelineGraphDataSection section(final TimelineGraphData graph, final String id) {
		return graph.getSections().stream().filter(s -> s.getId().equals(id)).findFirst().orElseThrow();
	}

	private void setValue(final Dataset dataset, final Optional<Event> event, final String fieldId, final String value) throws Exception {
		final var field = fieldService.get(dataset, dataset.getDatasetModel().getFieldModel(fieldId));
		fieldService.updateValue(patient, event, dataset, field, value, context, TEST_RATIONALE);
	}

	@Test
	@DisplayName("Scope timelines separate completed and expected events and preserve graph presentation")
	public void returnsEventTimeline() {
		final var config = studyService.getStudy().getTimelineGraph("PATIENT_OVERVIEW");
		final var graph = graph();
		assertEquals(config.getId(), graph.getId());
		assertEquals(config.getHeight(), graph.getHeight());
		assertEquals(config.getLegendWidth(), graph.getLegendWidth());
		assertEquals(config.isShowScroller(), graph.isShowScroller());
		assertEquals(config.getSections().size(), graph.getSections().size());
		final var done = section(graph, "VISITS");
		final var expected = section(graph, "EXPECTED_VISITS");
		assertFalse(done.getValues().isEmpty());
		assertFalse(expected.getValues().isEmpty());
		final var configSection = config.getSections().getFirst();
		assertEquals(configSection.getLabel(), done.getLabel());
		assertEquals(configSection.getType(), done.getType());
		assertEquals(configSection.getColor(), done.getColor());
		for(final var event : eventService.getAll(patient).stream().filter(e -> configSection.getEventModelIds().contains(e.getEventModelId())).toList()) {
			final var values = event.isExpected() ? expected.getValues() : done.getValues();
			final var value = values.stream().filter(v -> event.getPk().equals(v.getMetadata().get("eventPk"))).findFirst().orElseThrow();
			assertEquals(eventService.getLabel(patient, event, "en"), value.getLabel());
			assertEquals(event.getDateOrExpectedDate(), value.getDate());
			assertEquals(Map.of("scopePk", patient.getPk(), "eventPk", event.getPk()), value.getMetadata());
		}
		assertEquals(1, graph.getPeriods().size());
		assertTrue(graph.getPeriods().getFirst().getStopDate().isAfter(graph.getPeriods().getFirst().getStartDate()));
		final var parent = section(graph, "PARENTS").getValues().getFirst();
		assertEquals(center.getCode(), parent.getLabel());
		assertTrue(parent.isOngoing());
		assertFalse(parent.getEndDate().isBefore(parent.getDate()));
	}

	@Test
	@DisplayName("Numeric timeline values include field metadata and the event form link while empty field values are omitted")
	public void returnsNumericFieldValues() throws Exception {
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var dataset = datasetService.get(event, studyService.getStudy().getDatasetModel("VISIT_DOCUMENTATION"));
		assertTrue(section(graph(), "EDSS").getValues().isEmpty());
		setValue(dataset, Optional.of(event), "EDSS_SCORE", "2.5");
		setValue(dataset, Optional.of(event), "AMBULATION", "0");
		final var values = section(graph(), "EDSS").getValues();
		assertEquals(1, values.size());
		final var value = values.getFirst();
		assertEquals(2.5, value.getValue());
		assertTrue(areDatesWithinASecond(event.getDateOrExpectedDate().toLocalDateTime(), value.getDate().toLocalDateTime()));
		assertEquals(patient.getPk(), value.getMetadata().get("scopePk"));
		assertEquals(event.getPk(), value.getMetadata().get("eventPk"));
		assertEquals("0", value.getMetadata().get("AMBULATION"));
		assertEquals(formService.get(event, studyService.getStudy().getFormModel("EDSS")).getPk(), value.getMetadata().get("formPk"));
	}

	@Test
	@DisplayName("Dataset-backed timeline periods map date fields and labels and distinguish finished and ongoing periods")
	public void returnsDatasetBackedPeriods() throws Exception {
		final var model = studyService.getStudy().getDatasetModel("DMT_GRID");
		final var treatment = datasetService.create(patient, model, context, TEST_RATIONALE);
		assertTrue(section(graph(), "DMT").getValues().isEmpty());
		setValue(treatment, Optional.empty(), "DMT_BEGIN_DATE", "01.2015");
		setValue(treatment, Optional.empty(), "DMT_END_DATE", "06.2015");
		setValue(treatment, Optional.empty(), "DMT_TREATMENT", "REBIF");
		final var ongoing = datasetService.create(patient, model, context, TEST_RATIONALE);
		setValue(ongoing, Optional.empty(), "DMT_BEGIN_DATE", "01.2016");
		setValue(ongoing, Optional.empty(), "DMT_TREATMENT", "AVONEX");
		final var values = section(graph(), "DMT").getValues();
		assertEquals(2, values.size());
		final var finishedValue = values.stream().filter(v -> "Rebif".equals(v.getLabel())).findFirst().orElseThrow();
		assertEquals(2015, finishedValue.getDate().getYear());
		assertEquals(6, finishedValue.getEndDate().getMonthValue());
		assertFalse(finishedValue.isOngoing());
		final var ongoingValue = values.stream().filter(v -> "Avonex".equals(v.getLabel())).findFirst().orElseThrow();
		assertTrue(ongoingValue.isOngoing());
		assertFalse(ongoingValue.getEndDate().isBefore(ongoingValue.getDate()));
		assertEquals(formService.get(patient, studyService.getStudy().getFormModel("DMT")).getPk(), finishedValue.getMetadata().get("formPk"));
		datasetService.delete(patient, Optional.empty(), treatment, context, TEST_RATIONALE);
		assertEquals(List.of("Avonex"), section(graph(), "DMT").getValues().stream().map(TimelineGraphDataValue::getLabel).toList());
	}
}
