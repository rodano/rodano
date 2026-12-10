package ch.rodano.api;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.core.model.audit.AuditTrail;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.core.services.dao.form.FormDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class DatasetAndFormAuditLifecycleTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private DatasetDAOService datasetDAOService;
	@Autowired
	private FormService formService;
	@Autowired
	private FormDAOService formDAOService;
	@Autowired
	private UserService userService;

	@Test
	@Tag("AUDIT_TRAIL")
	@Tag("AUDIT_TRAIL_HISTORY")
	public void datasetAndFormLifecycleRetainsActorTimeContextAndPreviousStates() {
		final var before = Instant.now().minusSeconds(1);
		final var actor = userService.getUserByEmail(adminOnStudyEmail);
		final var creation = auditActionService.createAuditActionAndGenerateContext(Optional.of(actor), "Create dataset and form");
		final var patient = testHelperService.createPatient(testHelperService.createCenter(creation), creation);
		final var dataset = datasetService.create(patient, studyService.getStudy().getDatasetModel("DMT_GRID"), creation, "Create dataset and form");
		final var form = formService.get(patient, studyService.getStudy().getFormModel("MS_HISTORY"));
		final var removal = auditActionService.createAuditActionAndGenerateContext(Optional.of(actor), "Remove dataset and form");
		datasetService.delete(patient, Optional.empty(), dataset, removal, "Remove dataset and form");
		formService.delete(patient, Optional.empty(), form, removal, "Remove dataset and form");
		final var restoration = auditActionService.createAuditActionAndGenerateContext(Optional.of(actor), "Restore dataset and form");
		datasetService.restore(patient, Optional.empty(), dataset, restoration, "Restore dataset and form");
		formService.restore(patient, Optional.empty(), form, restoration, "Restore dataset and form");
		unitOfWorkService.clear();
		final var after = Instant.now().plusSeconds(1);
		final var datasets = datasetDAOService.getAuditTrails(dataset, Optional.empty(), Optional.empty());
		final var forms = formDAOService.getAuditTrails(form, Optional.empty(), Optional.empty());
		assertEquals(3, datasets.size());
		assertEquals(3, forms.size());
		assertFalse(datasets.first().isRemoved());
		assertTrue(datasets.stream().skip(1).findFirst().orElseThrow().isRemoved());
		assertFalse(datasets.last().isRemoved());
		assertFalse(forms.first().isRemoved());
		assertTrue(forms.stream().skip(1).findFirst().orElseThrow().isRemoved());
		assertFalse(forms.last().isRemoved());
		assertTrue(datasets.first().getAuditContext().contains("Create dataset and form"));
		assertTrue(datasets.last().getAuditContext().contains("Restore dataset and form"));
		assertTrue(forms.last().getAuditContext().contains("Restore dataset and form"));
		for(final var history : java.util.List.of(datasets, forms)) {
			for(final AuditTrail trail : history) {
				assertEquals(actor.getPk(), trail.getAuditUserFk());
				assertNotNull(trail.getAuditActionFk());
				assertTrue(trail.getAuditDatetime().toInstant().isAfter(before));
				assertTrue(trail.getAuditDatetime().toInstant().isBefore(after));
				assertFalse(trail.getAuditContext().isBlank());
			}
		}
		client.get().uri("/scopes/{scopePk}/datasets/{datasetPk}/versions", patient.getPk(), dataset.getPk())
			.exchange().expectStatus().isOk().expectBody()
			.jsonPath("$[0].removed").isEqualTo(false).jsonPath("$[1].removed").isEqualTo(true).jsonPath("$[2].removed").isEqualTo(false);
		client.get().uri("/scopes/{scopePk}/forms/{formPk}/versions", patient.getPk(), form.getPk())
			.exchange().expectStatus().isOk().expectBody()
			.jsonPath("$[0].removed").isEqualTo(false).jsonPath("$[1].removed").isEqualTo(true).jsonPath("$[2].removed").isEqualTo(false);
	}
}
