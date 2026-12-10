package ch.rodano.api;

import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Tag("AUDIT_TRAIL_REASON")
public class DatasetRationaleControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private DatasetDAOService datasetDAOService;
	@Autowired
	private EventService eventService;

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	public void datasetRemovalAndRestorationRequireValidRationaleBodies(final boolean onEvent) {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var event = onEvent ? Optional.of(eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0))
			: Optional.<ch.rodano.core.model.event.Event>empty();
		final var model = studyService.getStudy().getDatasetModel(onEvent ? "RELAPSES_GRID" : "DMT_GRID");
		final var dataset = event.map(visit -> datasetService.create(patient, visit, model, context, TEST_RATIONALE))
			.orElseGet(() -> datasetService.create(patient, model, context, TEST_RATIONALE));
		final var path = "/scopes/" + patient.getPk() + event.map(visit -> "/events/" + visit.getPk()).orElse("") + "/datasets/" + dataset.getPk();

		for(final var operation : new String[] { "remove", "restore" }) {
			final var historyCount = datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size();
			client.put().uri(path + "/" + operation)
				.exchange().expectStatus().isBadRequest();
			for(final var body : new String[] { "{}", "{\"message\":null}", "{\"message\":\"\"}", "{\"message\":\" \\t\\n\"}" }) {
				client.put().uri(path + "/" + operation).contentType(MediaType.APPLICATION_JSON).body(body)
					.exchange().expectStatus().isBadRequest();
			}
			unitOfWorkService.clear();
			assertEquals(operation.equals("restore"), datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
			assertEquals(historyCount, datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty()).size());

			final var message = "Dataset review: " + operation + " & confirm + é";
			client.put().uri(path + "/" + operation).body(new RationaleDTO(message))
				.exchange().expectStatus().isOk();
			unitOfWorkService.clear();
			assertEquals(operation.equals("remove"), datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
			final var history = datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty());
			assertEquals(historyCount + 1, history.size());
			assertTrue(history.last().getAuditContext().contains(message));
		}
		assertFalse(datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
	}
}
