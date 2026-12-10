package ch.rodano.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ch.rodano.test.ControllerTest;
import ch.rodano.test.SpringTestConfiguration;

@SpringTestConfiguration
public class ReportControllerTest extends ControllerTest {
	@BeforeEach
	public void authenticateAdmin() {
		authenticate(adminOnStudyEmail);
	}

	@ParameterizedTest
	@ValueSource(strings = { "transfers", "events" })
	public void unknownScopeReturnsNotFound(final String report) {
		client.get().uri("/reports/{report}?scopeModelId=PATIENT&scopePk={scopePk}", report, Long.MAX_VALUE)
			.exchange().expectStatus().isNotFound();
	}
}
