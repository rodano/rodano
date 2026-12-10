package ch.rodano.api;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.dataset.DatasetCreationDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class DatasetScopeLockControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private DatasetDAOService datasetDAOService;

	@Test
	@Tag("SCOPE_LOCK")
	public void lockedScopePreventsDatasetCreationRemovalAndRestoration() {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var model = studyService.getStudy().getDatasetModel("DMT_GRID");
		final var dataset = datasetService.create(patient, model, context, TEST_RATIONALE);
		final var removedDataset = datasetService.create(patient, model, context, TEST_RATIONALE);
		datasetService.delete(patient, Optional.empty(), removedDataset, context, TEST_RATIONALE);
		final var creation = new DatasetCreationDTO();
		creation.setId("new-dataset");
		creation.setModelId(model.getId());
		creation.setFields(List.of());

		client.put().uri("/scopes/{scopePk}/lock", patient.getPk()).exchange().expectStatus().isOk();
		client.post().uri("/scopes/{scopePk}/datasets", patient.getPk()).body(creation)
			.exchange().expectStatus().isBadRequest();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/remove", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Duplicate")).exchange().expectStatus().isBadRequest();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/restore", patient.getPk(), removedDataset.getPk())
			.body(new RationaleDTO("Confirmed")).exchange().expectStatus().isBadRequest();
		unitOfWorkService.clear();
		assertFalse(datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
		assertTrue(datasetDAOService.getDatasetByPk(removedDataset.getPk()).isRemoved());

		client.put().uri("/scopes/{scopePk}/unlock", patient.getPk()).exchange().expectStatus().isOk();
		client.post().uri("/scopes/{scopePk}/datasets", patient.getPk()).body(creation)
			.exchange().expectStatus().isCreated();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/remove", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Duplicate")).exchange().expectStatus().isOk();
		client.put().uri("/scopes/{scopePk}/datasets/{datasetPk}/restore", patient.getPk(), removedDataset.getPk())
			.body(new RationaleDTO("Confirmed")).exchange().expectStatus().isOk();
		unitOfWorkService.clear();
		assertTrue(datasetDAOService.getDatasetByPk(dataset.getPk()).isRemoved());
		assertFalse(datasetDAOService.getDatasetByPk(removedDataset.getPk()).isRemoved());
	}
}
