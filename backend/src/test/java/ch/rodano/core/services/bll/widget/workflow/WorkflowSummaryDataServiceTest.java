package ch.rodano.core.services.bll.widget.workflow;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.api.dto.widget.SummaryDTO;
import ch.rodano.configuration.model.reports.WorkflowSummary;
import ch.rodano.configuration.model.workflow.WorkflowableEntity;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class WorkflowSummaryDataServiceTest extends DatabaseTest {
	@Autowired
	private WorkflowSummaryService service;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private WorkflowStatusService workflowStatusService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FormService formService;

	private WorkflowSummary summary(final WorkflowableEntity entity, final String workflowId) {
		final var summary = new WorkflowSummary();
		summary.setId("TEST_SUMMARY");
		summary.setStudy(studyService.getStudy());
		summary.setLeafScopeModelId("PATIENT");
		summary.setWorkflowEntity(entity);
		summary.setWorkflowIds(List.of(workflowId));
		return summary;
	}

	private Map<String, Long> counts(final SummaryDTO summary, final Long pk) {
		return summary.rows().stream().filter(r -> pk.equals(r.scope().pk())).findFirst().orElseThrow().values();
	}

	@Test
	@DisplayName("Scope workflow summaries group states by child scope and sum ancestor totals without removed scopes")
	public void summarizesScopeWorkflowStates() {
		final var country = testHelperService.createCountry(context);
		final var firstCenter = testHelperService.createCenter(country, context);
		final var secondCenter = testHelperService.createCenter(country, context);
		final var firstPatients = testHelperService.createPatients(2, firstCenter, context);
		testHelperService.createPatient(secondCenter, context);
		final var removed = testHelperService.createPatient(secondCenter, context);
		scopeService.delete(removed, context, TEST_RATIONALE);
		final var patient = firstPatients.getFirst();
		final var workflow = studyService.getStudy().getWorkflow("PATIENT_STATUS");
		workflowStatusService.updateState(new DataFamily(patient), workflowStatusService.getAll(patient, workflow).getFirst(), workflow.getState("WITHDRAWN"), Map.of(), context, TEST_RATIONALE);

		final var result = service.getSummary(summary(WorkflowableEntity.SCOPE, "PATIENT_STATUS"), country);
		assertEquals(3, result.rows().size());
		assertEquals(2L, counts(result, country.getPk()).get("REGISTERED"));
		assertEquals(1L, counts(result, country.getPk()).get("WITHDRAWN"));
		assertEquals(1L, counts(result, firstCenter.getPk()).get("REGISTERED"));
		assertEquals(1L, counts(result, firstCenter.getPk()).get("WITHDRAWN"));
		assertEquals(1L, counts(result, secondCenter.getPk()).get("REGISTERED"));
		assertEquals(0L, counts(result, secondCenter.getPk()).get("WITHDRAWN"));
		final var columnIds = result.columns().stream().map(c -> c.id()).collect(Collectors.toSet());
		assertTrue(columnIds.containsAll(workflow.getStates().stream().map(s -> s.getId()).toList()));
		assertTrue(columnIds.contains("total"));
	}

	@Test
	@DisplayName("Event summaries apply event model and expected date filters and exclude removed events")
	public void filtersEventSummaries() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var baseline = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var expected = eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0);
		assertTrue(expected.isExpected());
		final var summary = summary(WorkflowableEntity.EVENT, "DATA_MANAGEMENT_STATUS");
		summary.setFilterEventModelIds(new TreeSet<>(List.of("BASELINE", "VISIT_6")));
		assertEquals(2L, counts(service.getSummary(summary, center), center.getPk()).get("READY_TO_REVIEW"));
		summary.setFilterExpectedEvents(true);
		assertEquals(1L, counts(service.getSummary(summary, center), center.getPk()).get("READY_TO_REVIEW"));
		eventService.delete(patient, baseline, context, TEST_RATIONALE);
		final var empty = service.getSummary(summary, center);
		assertEquals(1, empty.rows().size());
		assertTrue(counts(empty, center.getPk()).values().stream().allMatch(v -> v == 0L));
	}

	@Test
	@DisplayName("Aggregate event summaries reflect form workflow state changes")
	public void summarizesAggregateEvents() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var summary = summary(WorkflowableEntity.EVENT, "VISIT_REPORTING");
		summary.setFilterEventModelIds(new TreeSet<>(List.of("BASELINE")));
		assertEquals(1L, counts(service.getSummary(summary, center), center.getPk()).get("EMPTY"));
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		final var workflow = studyService.getStudy().getWorkflow("FORM_REPORTING");
		workflowStatusService.updateState(new DataFamily(patient, event, form), workflowStatusService.getAll(form, workflow).getFirst(), workflow.getState("SAVED"), Map.of(), context, TEST_RATIONALE);
		final var result = service.getSummary(summary, center);
		assertEquals(0L, counts(result, center.getPk()).get("EMPTY"));
		assertEquals(1L, counts(result, center.getPk()).get("INCOMPLETE"));
	}

	@Test
	@DisplayName("Scope workflow-state CSV exports preserve scope lineage and include removed scopes only when requested")
	public void exportsScopeWorkflowStates() throws Exception {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var removed = testHelperService.createPatient(center, context);
		scopeService.delete(removed, context, TEST_RATIONALE);
		final var summary = summary(WorkflowableEntity.SCOPE, "PATIENT_STATUS");
		final var activeOutput = new ByteArrayOutputStream();
		service.getExport(activeOutput, summary, List.of(center), false, new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(activeOutput.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals(2, rows.size());
			final var header = Arrays.asList(rows.getFirst());
			final var patientLabel = patient.getScopeModel().getLocalizedShortname("en");
			assertEquals(patient.getPk().toString(), rows.get(1)[header.indexOf(patientLabel + " ID")]);
			assertEquals("REGISTERED", rows.get(1)[header.indexOf("Current workflow status")]);
			assertEquals("false", rows.get(1)[header.indexOf("Removed")]);
		}
		final var allOutput = new ByteArrayOutputStream();
		service.getExport(allOutput, summary, List.of(center), true, new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(allOutput.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals(3, rows.size());
			final var header = Arrays.asList(rows.getFirst());
			final var patientLabel = patient.getScopeModel().getLocalizedShortname("en");
			final var removedRow = rows.stream().skip(1).filter(r -> removed.getPk().toString().equals(r[header.indexOf(patientLabel + " ID")])).findFirst().orElseThrow();
			assertEquals("true", removedRow[header.indexOf("Removed")]);
			assertEquals(center.getCode(), removedRow[header.indexOf(center.getScopeModel().getLocalizedShortname("en"))]);
			assertTrue(rows.stream().allMatch(r -> r.length == header.size()));
		}
	}

	@Test
	@DisplayName("Summary requests reject leaf roots and configurations mixing aggregate workflows")
	public void rejectsInvalidSummaryRequests() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		assertThrows(UnsupportedOperationException.class, () -> service.getSummary(summary(WorkflowableEntity.SCOPE, "PATIENT_STATUS"), patient));
		final var invalid = summary(WorkflowableEntity.EVENT, "VISIT_REPORTING");
		invalid.setWorkflowIds(List.of("VISIT_REPORTING", "DATA_MANAGEMENT_STATUS"));
		assertThrows(UnsupportedOperationException.class, () -> service.getSummary(invalid, center));
	}
}
