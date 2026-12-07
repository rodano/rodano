package ch.rodano.test;

import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

@Transactional
public abstract class TransactionalControllerTest extends ControllerTest {
	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	private String adminToken;

	@BeforeAll
	public void initializeTransactionalTests() {
		bindClientToMockMvc();
		openAdminSession();
	}

	/**
	 * Unlike the real server used by {@link ControllerTest}, MockMvc handles requests in the test thread,
	 * so they see the fixtures created in each test's transaction, which is rolled back afterward
	 */
	private void bindClientToMockMvc() {
		client = RestTestClient.bindTo(mockMvc)
			.defaultHeader(HttpHeaders.USER_AGENT, "Integration Test")
			.configureMessageConverters(converters -> converters.registerDefaults().withJsonConverter(new JacksonJsonHttpMessageConverter(jsonMapper)))
			.build();
	}

	/**
	 * Authenticate once, outside the test transactions: the login binds an audit context to the current transaction,
	 * which the actions performed in the test would otherwise reuse
	 */
	private void openAdminSession() {
		authenticate(adminOnStudyEmail);
		adminToken = token.orElseThrow();
		token = Optional.empty();
	}

	@BeforeEach
	public void useAdminSession() {
		token = Optional.of(adminToken);
	}

	@AfterAll
	public void closeAdminSession() {
		if(adminToken != null) {
			token = Optional.of(adminToken);
			client.delete().uri("/sessions").exchange().expectStatus().isNoContent();
			token = Optional.empty();
		}
	}
}
