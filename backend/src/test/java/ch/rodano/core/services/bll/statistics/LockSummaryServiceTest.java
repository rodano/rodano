package ch.rodano.core.services.bll.statistics;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.api.dto.widget.SummaryRowDTO;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.utils.UtilsService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class LockSummaryServiceTest extends DatabaseTest {
	@Autowired
	private LockSummaryService service;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private EventService eventService;

	private List<String[]> readCsv(final ByteArrayOutputStream output) throws Exception {
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			return reader.readAll();
		}
	}

	@Test
	@DisplayName("Lock summary totals locked and unlocked leaf scopes and events across child and ancestor scopes")
	public void summarizesLockCounts() {
		final var country = testHelperService.createCountry(context);
		final var center = testHelperService.createCenter(country, context);
		final var emptyCenter = testHelperService.createCenter(country, context);
		final var lockedPatient = testHelperService.createPatient(center, context);
		final var unlockedPatient = testHelperService.createPatient(center, context);
		final var lockedEvents = eventService.getAll(lockedPatient);
		final var unlockedEvents = eventService.getAll(unlockedPatient);
		assertTrue(lockedEvents.size() > 1);
		assertTrue(unlockedEvents.size() > 1);
		scopeService.lock(lockedPatient, context);
		eventService.lock(unlockedPatient, unlockedEvents.getFirst(), context, TEST_RATIONALE);
		final var removedPatient = testHelperService.createPatient(center, context);
		scopeService.delete(removedPatient, context, TEST_RATIONALE);

		final var summary = service.getSummary(country, studyService.getStudy().getScopeModel("PATIENT"));
		assertEquals("LOCK_SUMMARY", summary.id());
		assertEquals("PATIENT", summary.leafScopeModelId());
		assertEquals(4, summary.columns().size());
		assertEquals(3, summary.rows().size());
		final var rows = summary.rows().stream().collect(Collectors.toMap(r -> r.scope().pk(), SummaryRowDTO::values));
		final var expected = Map.of(
			"SCOPES_LOCKED", 1L,
			"SCOPES_UNLOCKED", 1L,
			"EVENTS_LOCKED", (long) lockedEvents.size() + 1,
			"EVENTS_UNLOCKED", (long) unlockedEvents.size() - 1
		);
		assertEquals(expected, rows.get(center.getPk()));
		assertEquals(expected, rows.get(country.getPk()));
		assertEquals(Map.of("SCOPES_LOCKED", 0L, "SCOPES_UNLOCKED", 0L, "EVENTS_LOCKED", 0L, "EVENTS_UNLOCKED", 0L), rows.get(emptyCenter.getPk()));
	}

	@Test
	@DisplayName("Scope lock export includes leaf and ancestor scope identifiers and excludes removed and inaccessible scopes")
	public void exportsScopeLocks() throws Exception {
		final var center = testHelperService.createCenter(context);
		final var patients = testHelperService.createPatients(3, center, context);
		scopeService.lock(patients.get(0), context);
		scopeService.delete(patients.get(2), context, TEST_RATIONALE);
		testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var output = new ByteArrayOutputStream();
		service.getScopeExport(output, center, studyService.getStudy().getScopeModel("PATIENT"), new String[] { "en" });
		final var rows = readCsv(output);
		assertEquals(3, rows.size());
		final var header = Arrays.asList(rows.getFirst());
		final var patientLabel = studyService.getStudy().getScopeModel("PATIENT").getLocalizedShortname("en");
		final var centerLabel = studyService.getStudy().getScopeModel("CENTER").getLocalizedShortname("en");
		final var byPatient = rows.stream().skip(1).collect(Collectors.toMap(r -> r[header.indexOf(patientLabel + " ID")], Function.identity()));
		for(final var patient : patients.subList(0, 2)) {
			final var row = byPatient.get(patient.getPk().toString());
			assertEquals(header.size(), row.length);
			assertEquals(patient.getCode(), row[header.indexOf(patientLabel)]);
			assertEquals(center.getCode(), row[header.indexOf(centerLabel)]);
			assertEquals(center.getPk().toString(), row[header.indexOf(centerLabel + " ID")]);
			assertEquals(patient.getLocked() ? "Locked" : "Unlocked", row[header.indexOf("Status")]);
		}
	}

	@Test
	@DisplayName("Event lock export includes event labels, actual dates and lock statuses without removed events")
	public void exportsEventLocks() throws Exception {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var events = eventService.getAll(patient);
		final var removed = events.getLast();
		eventService.delete(patient, removed, context, TEST_RATIONALE);
		final var baseline = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		eventService.lock(patient, baseline, context, TEST_RATIONALE);
		final var output = new ByteArrayOutputStream();
		final var patientModel = studyService.getStudy().getScopeModel("PATIENT");
		service.getEventExport(output, center, patientModel, new String[] { "en" });
		final var rows = readCsv(output);
		assertEquals(events.size(), rows.size());
		final var header = Arrays.asList(rows.getFirst());
		final var byEvent = rows.stream().skip(1).collect(Collectors.toMap(r -> r[header.indexOf("Event ID")], Function.identity()));
		for(final var event : eventService.getAll(patient)) {
			final var row = byEvent.get(event.getPk().toString());
			assertEquals(header.size(), row.length);
			assertEquals(event.getEventModel().getLocalizedShortname("en"), row[header.indexOf("Event")]);
			assertEquals(event.getLocked() ? "Locked" : "Unlocked", row[header.indexOf("Status")]);
			assertEquals(event.getDate() == null ? "" : event.getDate().format(UtilsService.HUMAN_READABLE_DATE_TIME), row[header.indexOf("Event date")]);
		}
	}
}
