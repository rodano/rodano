package ch.rodano.api;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.json.JsonMapper;

import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringTestConfiguration
public class OpenAPIControllerTest extends DatabaseTest {

	@Autowired
	private JsonMapper mapper;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private BuildProperties buildProperties;

	@Test
	@DisplayName("OpenAPI endpoint exports the specification for the current version")
	void exportSpecification() throws Exception {
		final var response = mockMvc.perform(MockMvcRequestBuilders.get("/api-docs").accept(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andReturn().getResponse().getContentAsByteArray();
		final var specification = mapper.readTree(response);
		assertTrue(specification.path("openapi").asText().startsWith("3."));
		assertEquals(buildProperties.getVersion(), specification.path("info").path("version").asText());
		assertTrue(specification.path("paths").size() > 0);
		assertTrue(specification.path("components").path("schemas").size() > 0);

		final var output = Path.of("target", "openapi.json");
		Files.createDirectories(output.getParent());
		Files.write(output, response);
	}
}
