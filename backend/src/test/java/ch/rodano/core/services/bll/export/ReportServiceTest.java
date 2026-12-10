package ch.rodano.core.services.bll.export;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.configuration.model.dataset.DatasetModel;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.export.report.ReportService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringTestConfiguration
@Transactional
public class ReportServiceTest extends DatabaseTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private EventService eventService;
	@Autowired
	private ReportService reportService;

	@ParameterizedTest
	@ValueSource(strings = { "documentation", "clinical", "mixed", "empty" })
	public void eventsReportIncludesOnlyEventsWithClinicalDatasetModels(final String configuration) throws Exception {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var scopeModel = patient.getScopeModel();
		final var eventModel = testHelperService.getBaselineEventModel();
		final var event = eventService.get(patient, eventModel, 0);
		event.setExpectedDate(ZonedDateTime.now());
		eventService.save(patient, event, context, TEST_RATIONALE);

		final var models = studyService.getStudy().getDatasetModels();
		final var documentation = models.stream().filter(DatasetModel::isScopeDocumentation).findFirst().orElseThrow().getId();
		final var clinical = models.stream().filter(model -> !model.isScopeDocumentation()).findFirst().orElseThrow().getId();
		eventModel.setDatasetModelIds(switch(configuration) {
			case "documentation" -> List.of(documentation);
			case "clinical" -> List.of(clinical);
			case "mixed" -> List.of(documentation, clinical);
			default -> List.of();
		});

		final var output = new ByteArrayOutputStream();
		reportService.getVisitReport(output, List.of(center), scopeModel);
		try(var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals("Event ID", rows.getFirst()[4]);
			final var count = rows.stream().skip(1).filter(row -> row[4].equals(event.getPk().toString())).count();
			assertEquals(configuration.equals("clinical") || configuration.equals("mixed") ? 1L : 0L, count);
		}
	}
}
