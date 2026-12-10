package ch.rodano.api;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.dataset.DatasetDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class RemovedEventAndDatasetAccessControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private DatasetDAOService datasetDAOService;
	@Autowired
	private EventService eventService;
	@Autowired
	private EventDAOService eventDAOService;

	private Scope patient;

	@BeforeEach
	public void createPatient() {
		patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
	}

	@Test
	@Tag("LOGICAL_DELETION")
	public void removedDatasetsRemainStoredButHiddenUntilRestored() {
		final var dataset = datasetService.create(patient, studyService.getStudy().getDatasetModel("DMT_GRID"), context, TEST_RATIONALE);
		final var adminToken = token.orElseThrow();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/remove", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Duplicate")).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
		assertTrue(datasets().stream().anyMatch(candidate -> candidate.getPk().equals(dataset.getPk())));

		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertFalse(datasets().stream().anyMatch(candidate -> candidate.getPk().equals(dataset.getPk())));
		client.get().uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), dataset.getPk())
			.exchange().expectStatus().isUnauthorized();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/restore", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Confirmed")).exchange().expectStatus().isUnauthorized();

		token = Optional.of(adminToken);
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/restore", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Confirmed")).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertFalse(datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		assertTrue(datasets().stream().anyMatch(candidate -> candidate.getPk().equals(dataset.getPk())));
	}

	@Test
	@Tag("LOGICAL_DELETION")
	public void removedEventsRemainStoredButHiddenUntilRestored() {
		final var event = eventService.get(patient, patient.getScopeModel().getEventModel("VISIT_6"), 0);
		final var path = "/scopes/" + patient.getPk() + "/events/" + event.getPk();
		final var adminToken = token.orElseThrow();
		client.put().uri(path + "/remove").body(new RationaleDTO("Duplicate visit"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(eventDAOService.getEventByPk(event.getPk()).isRemoved());
		client.get().uri(path).exchange().expectStatus().isOk();
		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		client.get().uri(path).exchange().expectStatus().isUnauthorized();
		token = Optional.of(adminToken);
		client.put().uri(path + "/restore").body(new RationaleDTO("Visit confirmed"))
			.exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertFalse(eventDAOService.getEventByPk(event.getPk()).isRemoved());
		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		client.get().uri(path).exchange().expectStatus().isOk();
	}

	private List<DatasetDTO> datasets() {
		return client.get().uri("/scopes/{scopePk}/datasets", patient.getPk()).exchange().expectStatus().isOk()
			.expectBody(new org.springframework.core.ParameterizedTypeReference<List<DatasetDTO>>() {}).returnResult().getResponseBody();
	}
}
