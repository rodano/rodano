package ch.rodano.core.services.bll.widget.workflow;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvException;

import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.services.dao.workflow.WorkflowStatusDAOService;
import ch.rodano.core.services.plugin.validator.exception.BadlyFormattedValue;
import ch.rodano.core.services.plugin.validator.exception.InvalidValueException;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class WorkflowSummaryServiceTest extends DatabaseTest {
	@Autowired
	private WorkflowSummaryService workflowSummaryService;

	@Autowired
	private WorkflowStatusService workflowStatusService;

	@Autowired
	private WorkflowStatusDAOService workflowStatusDAOService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private TestHelperService testHelperService;

	@Test
	@DisplayName("Historical workflow export includes each audit row for a workflow")
	@Tag("AUDIT_TRAIL_EXPORT")
	public void historicalExportIncludesWorkflowAuditRows() throws IOException, CsvException, InvalidValueException, BadlyFormattedValue {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("DATE_OF_FIRST_SYMPTOMS"));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "01.2015", context, TEST_RATIONALE);

		final var queryWorkflow = studyService.getStudy().getWorkflow("QUERY");
		final var family = new DataFamily(patient, dataset, field);
		final var status = workflowStatusService.create(
			family,
			field,
			queryWorkflow,
			Optional.of(queryWorkflow.getState("OPEN")),
			Optional.empty(),
			Optional.empty(),
			Collections.emptyMap(),
			context,
			"Initial query"
		);
		workflowStatusService.updateState(
			family,
			status,
			queryWorkflow.getState("ANSWERED"),
			Collections.emptyMap(),
			context,
			"Answer query"
		);
		final var auditTrails = workflowStatusDAOService.getAuditTrails(status, Optional.empty(), Optional.empty());
		assertEquals(2, auditTrails.size());

		final var output = new ByteArrayOutputStream();
		workflowSummaryService.getHistoricalExport(
			output,
			studyService.getStudy().getWorkflowSummary("QUERY"),
			List.of(center),
			true,
			new String[] { "en" }
		);

		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			final var auditIdColumn = Arrays.asList(rows.getFirst()).indexOf("Workflow audit ID");
			final var exportedAuditIds = rows.stream()
				.skip(1)
				.map(row -> row[auditIdColumn])
				.collect(Collectors.toSet());
			final var expectedAuditIds = auditTrails.stream().map(trail -> Long.toString(trail.getPk())).collect(Collectors.toSet());
			assertTrue(exportedAuditIds.containsAll(expectedAuditIds));
		}
	}
}
