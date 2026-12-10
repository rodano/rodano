package ch.rodano.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.dataset.DatasetDTO;
import ch.rodano.api.dataset.DatasetUpdateDTO;
import ch.rodano.api.dto.RationaleDTO;
import ch.rodano.api.field.FieldUpdateDTO;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.test.ControllerTest;
import ch.rodano.test.SpringTestConfiguration;

@SpringTestConfiguration
public class DatasetControllerTest extends ControllerTest {
	private static final ParameterizedTypeReference<List<DatasetDTO>> DATASETS_TYPE = new ParameterizedTypeReference<>() {
		//don't care
	};

	@Autowired
	private ScopeDAOService scopeDAOService;

	@Test
	@DisplayName("A candidate dataset is built and rolled back within the request's own transaction")
	public void candidateDatasetIsNotPersisted() {
		authenticate(adminOnStudyEmail);

		final var patient = scopeDAOService.getScopeByCode("FR-01-01");

		final var candidate = client.get()
			.uri("/scopes/" + patient.getPk() + "/candidate-dataset?datasetModelId=PATIENT_DOCUMENTATION")
			.exchange()
			.expectStatus().isOk()
			.expectBody(DatasetDTO.class)
			.returnResult()
			.getResponseBody();

		assertEquals("PATIENT_DOCUMENTATION", candidate.getModelId());

		//the skeleton is created by the regular creation code then rolled back to a savepoint, so it carries no key
		assertNull(candidate.getPk());
		assertFalse(candidate.getFields().isEmpty());
		assertTrue(candidate.getFields().stream().allMatch(f -> f.getPk() == null));
	}

	@Test
	@DisplayName("A dataset that is not multiple cannot be removed")
	public void notMultipleDatasetCannotBeRemoved() {
		authenticate(adminOnStudyEmail);

		final var patient = scopeDAOService.getScopeByCode("FR-01-01");
		final var dataset = client.get()
			.uri("/scopes/{scopePk}/datasets?datasetModelIds=PATIENT_DOCUMENTATION", patient.getPk())
			.exchange()
			.expectStatus().isOk()
			.expectBody(DATASETS_TYPE)
			.returnResult()
			.getResponseBody()
			.getFirst();

		client.put()
			.uri("/scopes/{scopePk}/datasets/{datasetPk}/remove", patient.getPk(), dataset.getPk())
			.body(new RationaleDTO("Remove not multiple dataset"))
			.exchange()
			.expectStatus().isForbidden();

		final var datasetAfter = client.get()
			.uri("/scopes/{scopePk}/datasets?datasetModelIds=PATIENT_DOCUMENTATION", patient.getPk())
			.exchange()
			.expectStatus().isOk()
			.expectBody(DATASETS_TYPE)
			.returnResult()
			.getResponseBody()
			.getFirst();
		assertFalse(datasetAfter.isRemoved());
	}

	@Test
	@DisplayName("A read-only profile cannot modify patient data")
	@Tag("READ_ONLY_PROFILE")
	public void readOnlyProfileCannotUpdatePatientDataset() {
		authenticate(dataManagerOnStudyEmail);

		final var patient = scopeDAOService.getScopeByCode("FR-01-01");
		final var datasets = client.get()
			.uri("/scopes/{scopePk}/datasets?datasetModelIds=PATIENT_DOCUMENTATION", patient.getPk())
			.exchange()
			.expectStatus().isOk()
			.expectBody(DATASETS_TYPE)
			.returnResult()
			.getResponseBody();
		final var dataset = datasets.getFirst();
		assertFalse(dataset.isCanWrite());

		final var field = new FieldUpdateDTO();
		field.setModelId("EYES_COLOR");
		field.setValue("Blue");
		final var update = new DatasetUpdateDTO();
		update.setPk(dataset.getPk());
		update.setFields(List.of(field));

		client.put()
			.uri("/scopes/{scopePk}/datasets/{datasetPk}", patient.getPk(), dataset.getPk())
			.header("X-Rationale", "Read-only profile test")
			.body(update)
			.exchange()
			.expectStatus().isUnauthorized();
	}
}
