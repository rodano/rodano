package ch.rodano.core.services.bll.database;

import java.util.List;

import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static ch.rodano.core.model.jooq.Tables.DATASET;
import static ch.rodano.core.model.jooq.Tables.EVENT;
import static ch.rodano.core.model.jooq.Tables.FIELD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class DatabaseConfigurationConsistencyServiceTest extends DatabaseTest {
	@Autowired
	private DatabaseConfigurationConsistencyService service;
	@Autowired
	private DSLContext create;
	@Autowired
	private TestHelperService testHelperService;

	private void assertIssue(final List<ConfigurationInconsistencyGroup> issues, final InconsistentEntity entity, final Long pk, final String missingId, final InconsistencyStatus status) {
		final var matching = issues.stream().filter(g -> g.entity() == entity && g.pks().contains(pk) && g.missingEntityId().equals(missingId)).toList();
		assertEquals(1, matching.size());
		assertEquals(status, matching.getFirst().status());
		assertEquals(status == InconsistencyStatus.NOT_FIXABLE ? ConfigurationInconsistencyType.MISSING_IN_CONFIGURATION : ConfigurationInconsistencyType.MISSING_IN_DATABASE, matching.getFirst().type());
	}

	@Test
	@DisplayName("Configured scope datasets, event datasets and fields require no changes")
	public void acceptsConsistentConfiguration() {
		testHelperService.createPatient(testHelperService.createCenter(context), context);
		assertTrue(service.fixInconsistencies(true, context, TEST_RATIONALE).isEmpty());
		assertTrue(service.fixInconsistencies(false, context, TEST_RATIONALE).isEmpty());
	}

	@Test
	@DisplayName("Missing scope and event datasets are recreated while unknown datasets are retained and reported")
	public void restoresRequiredDatasets() {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var scopeDataset = create.selectFrom(DATASET)
			.where(DATASET.SCOPE_FK.eq(patient.getPk())).and(DATASET.EVENT_FK.isNull())
			.and(DATASET.DATASET_MODEL_ID.eq("PATIENT_DOCUMENTATION")).fetchSingle();
		final var event = create.selectFrom(EVENT).where(EVENT.SCOPE_FK.eq(patient.getPk())).and(EVENT.EVENT_MODEL_ID.eq("BASELINE")).fetchSingle();
		final var eventDataset = create.selectFrom(DATASET).where(DATASET.EVENT_FK.eq(event.getPk())).and(DATASET.DATASET_MODEL_ID.eq("VISIT_DOCUMENTATION")).fetchSingle();
		create.update(DATASET).set(DATASET.DATASET_MODEL_ID, "OBSOLETE_SCOPE_DATASET").where(DATASET.PK.eq(scopeDataset.getPk())).execute();
		create.update(DATASET).set(DATASET.DATASET_MODEL_ID, "OBSOLETE_EVENT_DATASET").where(DATASET.PK.eq(eventDataset.getPk())).execute();

		final var preview = service.fixInconsistencies(true, context, TEST_RATIONALE);
		assertIssue(preview, InconsistentEntity.SCOPE, patient.getPk(), "PATIENT_DOCUMENTATION", InconsistencyStatus.FIXABLE);
		assertIssue(preview, InconsistentEntity.EVENT, event.getPk(), "VISIT_DOCUMENTATION", InconsistencyStatus.FIXABLE);
		assertIssue(preview, InconsistentEntity.SCOPE, patient.getPk(), "OBSOLETE_SCOPE_DATASET", InconsistencyStatus.NOT_FIXABLE);
		assertIssue(preview, InconsistentEntity.EVENT, event.getPk(), "OBSOLETE_EVENT_DATASET", InconsistencyStatus.NOT_FIXABLE);
		assertFalse(create.fetchExists(DATASET, DATASET.SCOPE_FK.eq(patient.getPk()).and(DATASET.DATASET_MODEL_ID.eq("PATIENT_DOCUMENTATION"))));
		assertFalse(create.fetchExists(DATASET, DATASET.EVENT_FK.eq(event.getPk()).and(DATASET.DATASET_MODEL_ID.eq("VISIT_DOCUMENTATION"))));

		final var repaired = service.fixInconsistencies(false, context, TEST_RATIONALE);
		assertIssue(repaired, InconsistentEntity.SCOPE, patient.getPk(), "PATIENT_DOCUMENTATION", InconsistencyStatus.FIXED);
		assertIssue(repaired, InconsistentEntity.EVENT, event.getPk(), "VISIT_DOCUMENTATION", InconsistencyStatus.FIXED);
		assertTrue(create.fetchExists(DATASET, DATASET.SCOPE_FK.eq(patient.getPk()).and(DATASET.DATASET_MODEL_ID.eq("PATIENT_DOCUMENTATION"))));
		assertTrue(create.fetchExists(DATASET, DATASET.EVENT_FK.eq(event.getPk()).and(DATASET.DATASET_MODEL_ID.eq("VISIT_DOCUMENTATION"))));
		assertEquals("OBSOLETE_SCOPE_DATASET", create.select(DATASET.DATASET_MODEL_ID).from(DATASET).where(DATASET.PK.eq(scopeDataset.getPk())).fetchSingle(DATASET.DATASET_MODEL_ID));
		assertEquals("OBSOLETE_EVENT_DATASET", create.select(DATASET.DATASET_MODEL_ID).from(DATASET).where(DATASET.PK.eq(eventDataset.getPk())).fetchSingle(DATASET.DATASET_MODEL_ID));
		final var remaining = service.fixInconsistencies(false, context, TEST_RATIONALE);
		assertEquals(2, remaining.size());
		assertTrue(remaining.stream().allMatch(g -> g.status() == InconsistencyStatus.NOT_FIXABLE));
	}

	@Test
	@DisplayName("Missing fields are recreated without deleting values whose field models were removed")
	public void restoresRequiredFields() {
		final var patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		final var dataset = create.selectFrom(DATASET).where(DATASET.SCOPE_FK.eq(patient.getPk())).and(DATASET.DATASET_MODEL_ID.eq("PATIENT_DOCUMENTATION")).fetchSingle();
		final var field = create.selectFrom(FIELD).where(FIELD.DATASET_FK.eq(dataset.getPk())).and(FIELD.FIELD_MODEL_ID.eq("GENDER")).fetchSingle();
		create.update(FIELD).set(FIELD.FIELD_MODEL_ID, "OBSOLETE_FIELD").set(FIELD.VALUE, "preserved value").where(FIELD.PK.eq(field.getPk())).execute();
		final var preview = service.fixInconsistencies(true, context, TEST_RATIONALE);
		assertIssue(preview, InconsistentEntity.DATASET, dataset.getPk(), "GENDER", InconsistencyStatus.FIXABLE);
		assertIssue(preview, InconsistentEntity.DATASET, dataset.getPk(), "OBSOLETE_FIELD", InconsistencyStatus.NOT_FIXABLE);
		assertFalse(create.fetchExists(FIELD, FIELD.DATASET_FK.eq(dataset.getPk()).and(FIELD.FIELD_MODEL_ID.eq("GENDER"))));
		final var repaired = service.fixInconsistencies(false, context, TEST_RATIONALE);
		assertIssue(repaired, InconsistentEntity.DATASET, dataset.getPk(), "GENDER", InconsistencyStatus.FIXED);
		assertIssue(repaired, InconsistentEntity.DATASET, dataset.getPk(), "OBSOLETE_FIELD", InconsistencyStatus.NOT_FIXABLE);
		assertTrue(create.fetchExists(FIELD, FIELD.DATASET_FK.eq(dataset.getPk()).and(FIELD.FIELD_MODEL_ID.eq("GENDER"))));
		assertEquals("preserved value", create.select(FIELD.VALUE).from(FIELD).where(FIELD.PK.eq(field.getPk())).fetchSingle(FIELD.VALUE));
		final var remaining = service.fixInconsistencies(false, context, TEST_RATIONALE);
		assertEquals(1, remaining.size());
		assertIssue(remaining, InconsistentEntity.DATASET, dataset.getPk(), "OBSOLETE_FIELD", InconsistencyStatus.NOT_FIXABLE);
	}
}
