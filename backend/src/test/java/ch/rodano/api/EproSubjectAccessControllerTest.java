package ch.rodano.api;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

import ch.rodano.api.epro.EPROInvitationDTO;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

@SpringTestConfiguration
public class EproSubjectAccessControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private ch.rodano.core.services.dao.scope.ScopeDAOService scopeDAOService;

	@Test
	@DisplayName("An ePRO subject can access only their assigned patient scope")
	@Tag("EPRO_SUBJECT_ACCESS")
	public void subjectAccessIsRestrictedToAssignedPatient() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var otherPatient = testHelperService.createPatient(center, context);
		final var invitation = client.put()
			.uri("/epro/{scopePk}/invite", patient.getPk())
			.exchange()
			.expectStatus().isOk()
			.expectBody(EPROInvitationDTO.class)
			.returnResult()
			.getResponseBody();
		assertNotNull(invitation);

		final var robotName = patient.getId();
		final var credentials = Base64.getEncoder().encodeToString((robotName + ":" + invitation.key()).getBytes(StandardCharsets.UTF_8));
		final var authorization = "Basic " + credentials;

		client.get().uri("/scopes/{scopePk}", patient.getPk())
			.header(HttpHeaders.AUTHORIZATION, authorization)
			.exchange().expectStatus().isOk();
		client.get().uri("/scopes/{scopePk}", otherPatient.getPk())
			.header(HttpHeaders.AUTHORIZATION, authorization)
			.exchange().expectStatus().isUnauthorized();
		client.put().uri("/scopes/{scopePk}/remove", otherPatient.getPk())
			.header(HttpHeaders.AUTHORIZATION, authorization)
			.body(new ch.rodano.api.dto.RationaleDTO("Cross-subject removal"))
			.exchange().expectStatus().isUnauthorized();
		unitOfWorkService.clear();
		assertFalse(scopeDAOService.getScopeByPk(otherPatient.getPk()).isRemoved());
	}
}
