package ch.rodano.api;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.api.epro.EPROInvitationDTO;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@SpringTestConfiguration
public class EproInvitationControllerTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;

	@Test
	@Tag("EPRO_SUBJECT_ACCESS")
	public void invitationsReuseActiveCredentialsAndRotateRevokedCredentials() {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var invitation = invite(patient.getPk());
		assertEquals(invitation.key(), invite(patient.getPk()).key());
		client.get().uri("/scopes/{scopePk}", patient.getPk())
			.headers(headers -> headers.setBasicAuth(patient.getId(), invitation.key()))
			.exchange().expectStatus().isOk();
		client.put().uri("/epro/{scopePk}/revoke", patient.getPk()).exchange().expectStatus().isNoContent();
		client.get().uri("/scopes/{scopePk}", patient.getPk())
			.headers(headers -> headers.setBasicAuth(patient.getId(), invitation.key()))
			.exchange().expectStatus().isUnauthorized();

		final var replacement = invite(patient.getPk());
		assertNotEquals(invitation.key(), replacement.key());
		client.get().uri("/scopes/{scopePk}", patient.getPk())
			.headers(headers -> headers.setBasicAuth(patient.getId(), invitation.key()))
			.exchange().expectStatus().isUnauthorized();
		client.get().uri("/scopes/{scopePk}", patient.getPk())
			.headers(headers -> headers.setBasicAuth(patient.getId(), replacement.key()))
			.exchange().expectStatus().isOk();
	}

	private EPROInvitationDTO invite(final Long scopePk) {
		return client.put().uri("/epro/{scopePk}/invite", scopePk).exchange().expectStatus().isOk()
			.expectBody(EPROInvitationDTO.class).returnResult().getResponseBody();
	}

	@ParameterizedTest
	@ValueSource(strings = { "invite", "revoke" })
	public void unknownScopeReturnsNotFound(final String operation) {
		client.put().uri("/epro/{scopePk}/{operation}", Long.MAX_VALUE, operation)
			.exchange().expectStatus().isNotFound();
	}
}
