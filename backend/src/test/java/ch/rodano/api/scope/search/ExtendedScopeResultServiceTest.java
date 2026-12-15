package ch.rodano.api.scope.search;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.configuration.model.rules.Operator;
import ch.rodano.core.model.scope.FieldModelCriterion;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.scope.ScopeSearch;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class ExtendedScopeResultServiceTest extends DatabaseTest {
	@Autowired
	private ExtendedScopeResultService service;

	@Autowired
	private TestHelperService testHelperService;

	@Autowired
	private ScopeService scopeService;

	@Autowired
	private DatasetService datasetService;

	@Autowired
	private FieldService fieldService;

	@Autowired
	private WorkflowStatusService workflowStatusService;

	private Scope center;
	private List<Scope> patients;

	@BeforeEach
	public void createScopes() {
		center = testHelperService.createCenter(context);
		patients = testHelperService.createPatients(3, center, context);
	}

	private ScopeSearch patientSearch() {
		return new ScopeSearch().enforceScopeModelId("PATIENT")
			.setParentPks(Optional.of(List.of(center.getPk())));
	}

	private void setFieldValue(final Scope patient, final String fieldId, final String value) throws Exception {
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel(fieldId));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, value, context, TEST_RATIONALE);
	}

	private List<Long> searchPks(final ScopeSearch search) {
		return service.search(search).getObjects().stream().map(ExtendedScopeSearchResultDTO::getPk).toList();
	}

	@Test
	@DisplayName("Extended search returns scope details, parent, searchable fields and workflow states")
	public void returnsScopeDetails() throws Exception {
		final var patient = patients.getFirst();
		setFieldValue(patient, "GENDER", "FEMALE");
		setFieldValue(patient, "EYES_COLOR", "Green");
		final var search = patientSearch().setPks(Optional.of(List.of(patient.getPk())));

		final var result = service.search(search);

		assertEquals(1, result.getPaging().total());
		assertEquals(1, result.getObjects().size());
		final var dto = result.getObjects().getFirst();
		assertEquals(patient.getPk(), dto.getPk());
		assertEquals(patient.getId(), dto.getId());
		assertEquals(patient.getCode(), dto.getCode());
		assertEquals(patient.getShortname(), dto.getShortname());
		assertEquals(patient.getLongname(), dto.getLongname());
		assertEquals("PATIENT", dto.getModelId());
		assertEquals(patient.getStartDate().truncatedTo(ChronoUnit.MILLIS), dto.getStartDate());
		assertEquals(patient.getStopDate(), dto.getStopDate());
		assertFalse(dto.isRemoved());
		assertEquals(center.getPk(), dto.getParentScope().pk());
		assertEquals(center.getCode(), dto.getParentScope().code());
		assertEquals("CENTER", dto.getParentScope().modelId());
		assertEquals(Map.of("GENDER", "FEMALE", "EYES_COLOR", "Green"), dto.getFieldValues().get("PATIENT_DOCUMENTATION"));
		assertTrue(dto.getWorkflowStatuses().stream()
			.anyMatch(status -> status.getWorkflowId().equals("PATIENT_STATUS") && status.getStatusId().equals("REGISTERED")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "PATIENT_STATUS", "ws_PATIENT_STATUS" })
	@DisplayName("Workflow sorting accepts workflow identifiers and prefixed identifiers")
	public void sortsByWorkflowState(final String customSort) {
		final var workflow = studyService.getStudy().getWorkflow("PATIENT_STATUS");
		final var patient = patients.getFirst();
		final var status = workflowStatusService.getAll(patient, workflow).getFirst();
		workflowStatusService.updateState(new DataFamily(patient), status, workflow.getState("WITHDRAWN"), Map.of(), context, TEST_RATIONALE);
		final var search = patientSearch().setPageSize(Optional.of(1));
		search.setExtendedSortBy(customSort);
		search.setSortAscending(false);
		final var result = service.search(search);
		assertEquals(3, result.getPaging().total());
		assertEquals(patient.getPk(), result.getObjects().getFirst().getPk());
		search.setSortAscending(true);
		search.setPageIndex(Optional.of(2));
		assertEquals(List.of(patient.getPk()), searchPks(search));
	}

	@Test
	@DisplayName("Workflow state filters exclude nonmatching states and removed statuses")
	public void filtersWorkflowStates() {
		final var workflow = studyService.getStudy().getWorkflow("PATIENT_STATUS");
		final var patient = patients.getFirst();
		final var status = workflowStatusService.getAll(patient, workflow).getFirst();
		workflowStatusService.updateState(new DataFamily(patient), status, workflow.getState("WITHDRAWN"), Map.of(), context, TEST_RATIONALE);
		final var search = patientSearch().setWorkflowStates(Optional.of(Map.of("PATIENT_STATUS", List.of("WITHDRAWN"))));
		assertEquals(List.of(patient.getPk()), searchPks(search));
		workflowStatusService.remove(new DataFamily(patient), status, context, TEST_RATIONALE);
		assertTrue(searchPks(search).isEmpty());
		final var dto = service.search(patientSearch().setPks(Optional.of(List.of(patient.getPk())))).getObjects().getFirst();
		assertTrue(dto.getWorkflowStatuses().stream().noneMatch(s -> s.getWorkflowId().equals("PATIENT_STATUS")));
	}

	@Test
	@DisplayName("Field criteria combine alternatives for one field and constraints across fields")
	public void combinesFieldCriteria() throws Exception {
		setFieldValue(patients.get(0), "GENDER", "FEMALE");
		setFieldValue(patients.get(0), "EYES_COLOR", "Green");
		setFieldValue(patients.get(1), "GENDER", "MALE");
		setFieldValue(patients.get(1), "EYES_COLOR", "Blue");
		setFieldValue(patients.get(2), "GENDER", "FEMALE");
		setFieldValue(patients.get(2), "EYES_COLOR", "Brown");
		final var eyeColorCriteria = List.of(
			new FieldModelCriterion("PATIENT_DOCUMENTATION", "EYES_COLOR", Operator.EQUALS, "Green"),
			new FieldModelCriterion("PATIENT_DOCUMENTATION", "EYES_COLOR", Operator.EQUALS, "Blue")
		);
		final var search = patientSearch().enforceFieldModelCriteria(eyeColorCriteria);
		assertEquals(List.of(patients.get(0).getPk(), patients.get(1).getPk()), searchPks(search));
		final var combinedCriteria = new ArrayList<>(eyeColorCriteria);
		combinedCriteria.add(new FieldModelCriterion("PATIENT_DOCUMENTATION", "GENDER", Operator.EQUALS, "FEMALE"));
		search.enforceFieldModelCriteria(combinedCriteria);
		assertEquals(List.of(patients.getFirst().getPk()), searchPks(search));
	}

	@Test
	@DisplayName("Field sorting accepts case-insensitive searchable field identifiers")
	public void sortsBySearchableField() throws Exception {
		setFieldValue(patients.get(0), "EYES_COLOR", "Green");
		setFieldValue(patients.get(1), "EYES_COLOR", "Blue");
		setFieldValue(patients.get(2), "EYES_COLOR", "Brown");
		final var search = patientSearch();
		search.setExtendedSortBy("patient_documentation.EyEs_CoLoR");
		assertEquals(List.of(patients.get(1).getPk(), patients.get(2).getPk(), patients.get(0).getPk()), searchPks(search));
		search.setSortAscending(false);
		assertEquals(List.of(patients.get(0).getPk(), patients.get(2).getPk(), patients.get(1).getPk()), searchPks(search));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "UNKNOWN", "ws_UNKNOWN", ".GENDER", "PATIENT_DOCUMENTATION.", "PATIENT_DOCUMENTATION.UNKNOWN", "UNKNOWN.GENDER", "PATIENT_DOCUMENTATION.GENDER.extra", "PATIENT_DOCUMENTATION.EMPLOYMENT" })
	@DisplayName("Unrecognized or nonsearchable custom sorts fall back to the scope sort")
	public void fallsBackForInvalidCustomSort(final String customSort) {
		final var search = patientSearch().setSortAscending(false);
		search.setExtendedSortBy(customSort);
		assertEquals(patients.reversed().stream().map(Scope::getPk).toList(), searchPks(search));
	}

	@Test
	@DisplayName("Parent and ancestor filters exclude scopes from other hierarchy branches")
	public void restrictsParentsAndAncestors() {
		final var otherCenter = testHelperService.createCenter(context);
		testHelperService.createPatient(otherCenter, context);
		final var expected = patients.stream().map(Scope::getPk).toList();
		assertEquals(expected, searchPks(patientSearch()));
		final var search = new ScopeSearch().enforceScopeModelId("PATIENT").enforceAncestorPks(List.of(center.getPk()));
		assertEquals(expected, searchPks(search));
	}

	@Test
	@DisplayName("Removed ancestors hide their descendant scopes unless removed scopes are requested")
	public void controlsScopesUnderRemovedAncestors() {
		scopeService.remove(center, context, TEST_RATIONALE);
		final var search = new ScopeSearch().enforceScopeModelId("PATIENT").enforceAncestorPks(List.of(center.getPk()));
		assertTrue(searchPks(search).isEmpty());
		search.setIncludeRemoved(true);
		assertEquals(patients.stream().map(Scope::getPk).toList(), searchPks(search));
	}

	@Test
	@DisplayName("Scope identifiers, code, full text and leaf filters restrict matching scopes")
	public void filtersScopeAttributes() {
		final var patient = patients.getFirst();
		final var search = patientSearch()
			.setIds(Optional.of(List.of(patient.getId())))
			.setCode(Optional.of(patient.getCode().toLowerCase()))
			.setFullText(Optional.of(patient.getShortname().toLowerCase()))
			.setLeaf(Optional.of(true));
		assertEquals(List.of(patient.getPk()), searchPks(search));
		search.setLeaf(Optional.of(false));
		assertTrue(searchPks(search).isEmpty());
	}

	@Test
	@DisplayName("Empty optional filter collections leave the matching scopes unchanged")
	public void ignoresEmptyOptionalFilters() {
		final var search = patientSearch()
			.setAncestorPks(Optional.of(List.of()))
			.setScopeModelAncestorPks(Optional.of(Map.of()))
			.setWorkflowStates(Optional.of(Map.of("PATIENT_STATUS", List.of())))
			.enforceFieldModelCriteria(List.of());
		assertEquals(patients.stream().map(Scope::getPk).toList(), searchPks(search));
	}

	@Test
	@DisplayName("Scope-model ancestor restrictions select only the allowed scope hierarchy")
	public void restrictsScopeModelAncestors() {
		final var search = new ScopeSearch().enforceScopeModelId("PATIENT")
			.setScopeModelAncestorPks(Optional.of(Map.of("PATIENT", List.of(center.getPk()))));
		assertEquals(patients.stream().map(Scope::getPk).toList(), searchPks(search));
	}

	@Test
	@DisplayName("Removed scopes are included only when requested")
	public void controlsRemovedScopes() {
		final var patient = patients.getFirst();
		scopeService.remove(patient, context, TEST_RATIONALE);
		final var search = patientSearch().setPks(Optional.of(List.of(patient.getPk())));
		assertTrue(service.search(search).getObjects().isEmpty());
		final var result = service.search(search.setIncludeRemoved(true));
		assertEquals(1, result.getPaging().total());
		assertEquals(patient.getPk(), result.getObjects().getFirst().getPk());
		assertTrue(result.getObjects().getFirst().isRemoved());
	}

	@Test
	@DisplayName("Paging counts distinct scopes and preserves descending order across pages")
	public void pagesSortedScopes() {
		final var search = patientSearch().setSortAscending(false).setPageSize(Optional.of(1));
		final var expected = patients.reversed().stream().map(Scope::getPk).toList();
		for(var index = 0; index < expected.size(); index++) {
			search.setPageIndex(Optional.of(index));
			final var result = service.search(search);
			assertEquals(List.of(expected.get(index)), result.getObjects().stream().map(ExtendedScopeSearchResultDTO::getPk).toList());
			assertEquals(3, result.getPaging().total());
			assertEquals(1, result.getPaging().pageSize());
			assertEquals(index, result.getPaging().pageIndex());
		}
	}

	@Test
	@DisplayName("An out-of-range page remains empty while retaining the matching total")
	public void returnsEmptyPageBeyondLastScope() {
		final var search = patientSearch().setPageSize(Optional.of(2)).setPageIndex(Optional.of(2));
		final var result = service.search(search);
		assertTrue(result.getObjects().isEmpty());
		assertEquals(3, result.getPaging().total());
		assertEquals(2, result.getPaging().pageIndex());
	}

	@Test
	@DisplayName("Nonpositive page sizes and negative page indexes are normalized")
	public void normalizesPagination() {
		final var result = service.search(patientSearch().setPageSize(Optional.of(0)).setPageIndex(Optional.of(-1)));
		assertEquals(1, result.getPaging().pageSize());
		assertEquals(0, result.getPaging().pageIndex());
		assertEquals(List.of(patients.getFirst().getPk()), result.getObjects().stream().map(ExtendedScopeSearchResultDTO::getPk).toList());
	}

	@Test
	@DisplayName("Large pagination offsets do not overflow into earlier pages")
	public void capsPaginationOffset() {
		final var result = service.search(patientSearch().setPageSize(Optional.of(Integer.MAX_VALUE)).setPageIndex(Optional.of(2)));
		assertTrue(result.getObjects().isEmpty());
		assertEquals(3, result.getPaging().total());
	}
}
