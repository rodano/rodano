package ch.rodano.core.services.bll.study;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringTestConfiguration
@Transactional
public class BundledStudyConfigurationTest extends DatabaseTest {
	@Test
	@DisplayName("Bundled TEST study covers representative Rodano configuration models")
	@Tag("REPRESENTATIVE_STUDY")
	public void bundledTestStudyContainsRepresentativeModels() {
		final var study = studyService.getStudy();

		assertAll(
			() -> assertEquals("TEST", study.getId()),
			() -> assertNotNull(study.getScopeModel("PATIENT").getEventModel("VISIT_6")),
			() -> assertNotNull(study.getDatasetModel("VISIT_DOCUMENTATION")),
			() -> assertNotNull(study.getFormModel("MS_HISTORY")),
			() -> assertNotNull(study.getWorkflow("QUERY")),
			() -> assertNotNull(study.getProfile("PATIENT"))
		);
	}
}
