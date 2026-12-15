package ch.rodano.core.services.bll.database;

import java.util.List;
import java.util.Set;

import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static ch.rodano.core.model.jooq.Tables.DATASET;
import static ch.rodano.core.model.jooq.Tables.DATASET_AUDIT;
import static ch.rodano.core.model.jooq.Tables.FORM;
import static ch.rodano.core.model.jooq.Tables.FORM_AUDIT;
import static ch.rodano.core.model.jooq.Tables.WORKFLOW_STATUS;
import static ch.rodano.core.model.jooq.Tables.WORKFLOW_STATUS_AUDIT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class DatabaseDenormalizationConsistencyServiceTest extends DatabaseTest {
	@Autowired
	private DatabaseDenormalizationConsistencyService service;
	@Autowired
	private DSLContext create;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private EventService eventService;

	private Scope patient;
	private Scope otherPatient;
	private Event event;

	@BeforeEach
	public void createScopes() {
		final var center = testHelperService.createCenter(context);
		patient = testHelperService.createPatient(center, context);
		otherPatient = testHelperService.createPatient(center, context);
		event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
	}

	private void assertGroup(final List<DenormalizationInconsistencyGroup> issues, final InconsistentEntity entity, final String modelId, final List<Long> pks, final InconsistencyStatus status) {
		final var groups = issues.stream().filter(g -> g.entity() == entity && g.modelId().equals(modelId)).toList();
		assertEquals(1, groups.size());
		assertEquals(status, groups.getFirst().status());
		assertEquals(Set.copyOf(pks), Set.copyOf(groups.getFirst().pks()));
	}

	@Test
	@DisplayName("Consistent scopes, events, forms, datasets and workflow audit rows require no repairs")
	public void leavesConsistentDataUnchanged() {
		assertTrue(service.fixInconsistencies(true).isEmpty());
		assertTrue(service.fixInconsistencies(false).isEmpty());
	}

	@Test
	@DisplayName("Dry runs report form and dataset scope mismatches; repairs restore live and audit rows")
	public void repairsFormAndDatasetScopes() {
		final var forms = create.selectFrom(FORM).where(FORM.EVENT_FK.eq(event.getPk())).fetch();
		final var datasets = create.selectFrom(DATASET).where(DATASET.EVENT_FK.eq(event.getPk())).fetch();
		assertFalse(forms.isEmpty());
		assertFalse(datasets.isEmpty());
		create.update(FORM).set(FORM.SCOPE_FK, otherPatient.getPk()).where(FORM.EVENT_FK.eq(event.getPk())).execute();
		create.update(DATASET).set(DATASET.SCOPE_FK, otherPatient.getPk()).where(DATASET.EVENT_FK.eq(event.getPk())).execute();
		create.update(FORM_AUDIT).set(FORM_AUDIT.SCOPE_FK, otherPatient.getPk()).where(FORM_AUDIT.EVENT_FK.eq(event.getPk())).execute();
		create.update(DATASET_AUDIT).set(DATASET_AUDIT.SCOPE_FK, otherPatient.getPk()).where(DATASET_AUDIT.EVENT_FK.eq(event.getPk())).execute();
		final var formAuditPks = create.select(FORM_AUDIT.PK).from(FORM_AUDIT).where(FORM_AUDIT.EVENT_FK.eq(event.getPk())).fetch(FORM_AUDIT.PK);
		final var datasetAuditPks = create.select(DATASET_AUDIT.PK).from(DATASET_AUDIT).where(DATASET_AUDIT.EVENT_FK.eq(event.getPk())).fetch(DATASET_AUDIT.PK);
		assertFalse(formAuditPks.isEmpty());
		assertFalse(datasetAuditPks.isEmpty());

		final var preview = service.fixInconsistencies(true);
		for(final var form : forms) {
			assertGroup(preview, InconsistentEntity.FORM, form.getFormModelId(), List.of(form.getPk()), InconsistencyStatus.FIXABLE);
		}
		for(final var dataset : datasets) {
			assertGroup(preview, InconsistentEntity.DATASET, dataset.getDatasetModelId(), List.of(dataset.getPk()), InconsistencyStatus.FIXABLE);
		}
		assertEquals(Set.of(otherPatient.getPk()), Set.copyOf(create.select(FORM.SCOPE_FK).from(FORM).where(FORM.EVENT_FK.eq(event.getPk())).fetch(FORM.SCOPE_FK)));
		assertEquals(Set.of(otherPatient.getPk()), Set.copyOf(create.select(DATASET_AUDIT.SCOPE_FK).from(DATASET_AUDIT).where(DATASET_AUDIT.PK.in(datasetAuditPks)).fetch(DATASET_AUDIT.SCOPE_FK)));

		final var repaired = service.fixInconsistencies(false);
		assertEquals(preview.size(), repaired.size());
		assertTrue(repaired.stream().allMatch(g -> g.status() == InconsistencyStatus.FIXED));
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(FORM.SCOPE_FK).from(FORM).where(FORM.EVENT_FK.eq(event.getPk())).fetch(FORM.SCOPE_FK)));
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(DATASET.SCOPE_FK).from(DATASET).where(DATASET.EVENT_FK.eq(event.getPk())).fetch(DATASET.SCOPE_FK)));
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(FORM_AUDIT.SCOPE_FK).from(FORM_AUDIT).where(FORM_AUDIT.PK.in(formAuditPks)).fetch(FORM_AUDIT.SCOPE_FK)));
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(DATASET_AUDIT.SCOPE_FK).from(DATASET_AUDIT).where(DATASET_AUDIT.PK.in(datasetAuditPks)).fetch(DATASET_AUDIT.SCOPE_FK)));
		assertTrue(service.fixInconsistencies(true).isEmpty());
	}

	@Test
	@DisplayName("Workflow repairs restore event and form scope references and group matching workflow models")
	public void repairsWorkflowReferences() {
		final var statuses = create.selectFrom(WORKFLOW_STATUS).where(WORKFLOW_STATUS.EVENT_FK.eq(event.getPk())).fetch();
		assertTrue(statuses.stream().anyMatch(s -> s.getFormFk() != null));
		assertTrue(statuses.stream().anyMatch(s -> s.getFormFk() == null && s.getFieldFk() == null));
		final var statusPks = statuses.getValues(WORKFLOW_STATUS.PK);
		final var audits = create.selectFrom(WORKFLOW_STATUS_AUDIT).where(WORKFLOW_STATUS_AUDIT.EVENT_FK.eq(event.getPk())).fetch();
		assertFalse(audits.isEmpty());
		final var auditPks = audits.getValues(WORKFLOW_STATUS_AUDIT.PK);
		create.update(WORKFLOW_STATUS).set(WORKFLOW_STATUS.SCOPE_FK, otherPatient.getPk()).where(WORKFLOW_STATUS.PK.in(statusPks)).execute();
		create.update(WORKFLOW_STATUS_AUDIT).set(WORKFLOW_STATUS_AUDIT.SCOPE_FK, otherPatient.getPk()).where(WORKFLOW_STATUS_AUDIT.PK.in(auditPks)).execute();

		final var preview = service.fixInconsistencies(true);
		final var formReportingPks = statuses.stream().filter(s -> s.getWorkflowId().equals("FORM_REPORTING")).map(s -> s.getPk()).toList();
		assertTrue(formReportingPks.size() > 1);
		assertGroup(preview, InconsistentEntity.WORKFLOW_STATUS, "FORM_REPORTING", formReportingPks, InconsistencyStatus.FIXABLE);
		assertEquals(Set.of(otherPatient.getPk()), Set.copyOf(create.select(WORKFLOW_STATUS.SCOPE_FK).from(WORKFLOW_STATUS).where(WORKFLOW_STATUS.PK.in(statusPks)).fetch(WORKFLOW_STATUS.SCOPE_FK)));

		final var repaired = service.fixInconsistencies(false);
		assertGroup(repaired, InconsistentEntity.WORKFLOW_STATUS, "FORM_REPORTING", formReportingPks, InconsistencyStatus.FIXED);
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(WORKFLOW_STATUS.SCOPE_FK).from(WORKFLOW_STATUS).where(WORKFLOW_STATUS.PK.in(statusPks)).fetch(WORKFLOW_STATUS.SCOPE_FK)));
		assertEquals(Set.of(patient.getPk()), Set.copyOf(create.select(WORKFLOW_STATUS_AUDIT.SCOPE_FK).from(WORKFLOW_STATUS_AUDIT).where(WORKFLOW_STATUS_AUDIT.PK.in(auditPks)).fetch(WORKFLOW_STATUS_AUDIT.SCOPE_FK)));
		assertTrue(service.fixInconsistencies(false).isEmpty());
	}
}
