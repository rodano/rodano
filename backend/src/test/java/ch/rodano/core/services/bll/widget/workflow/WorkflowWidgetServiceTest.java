package ch.rodano.core.services.bll.widget.workflow;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.opencsv.CSVReader;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.configuration.model.reports.WorkflowStatesSelector;
import ch.rodano.configuration.model.reports.WorkflowWidget;
import ch.rodano.configuration.model.reports.WorkflowWidgetColumn;
import ch.rodano.configuration.model.reports.WorkflowWidgetColumnType;
import ch.rodano.configuration.model.workflow.WorkflowableEntity;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatusInfo;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.services.bll.workflowStatus.DataFamily;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.core.utils.UtilsService;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class WorkflowWidgetServiceTest extends DatabaseTest {
	private static final String[] LANGUAGES = { "en" };

	@Autowired
	private WorkflowWidgetService service;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private WorkflowStatusService workflowStatusService;
	@Autowired
	private ScopeService scopeService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FormService formService;

	private Scope center;
	private List<Scope> patients;

	@BeforeEach
	public void createScopes() {
		center = testHelperService.createCenter(context);
		patients = testHelperService.createPatients(3, center, context);
	}

	private WorkflowStatesSelector selector(final String workflowId, final String... states) {
		final var selector = new WorkflowStatesSelector();
		selector.setWorkflowId(workflowId);
		selector.setStateIds(Set.of(states));
		return selector;
	}

	private WorkflowWidget widget(final WorkflowableEntity entity, final String workflowId, final String... states) {
		final var widget = new WorkflowWidget();
		widget.setStudy(studyService.getStudy());
		widget.setWorkflowEntity(entity);
		widget.setWorkflowStatesSelectors(List.of(selector(workflowId, states)));
		return widget;
	}

	private PagedResult<WorkflowStatusInfo> data(final WorkflowWidget widget) {
		return service.getData(widget, List.of(center), LANGUAGES, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
	}

	@Test
	@DisplayName("Scope widget returns localized workflow details and scope lineage without duplicate rows")
	public void returnsScopeDetails() {
		final var workflow = studyService.getStudy().getWorkflow("PATIENT_STATUS");
		final var state = workflow.getState("REGISTERED");
		final var result = data(widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED"));
		assertEquals(3, result.getPaging().total());
		assertEquals(3, result.getObjects().size());
		for(var index = 0; index < patients.size(); index++) {
			final var patient = patients.get(index);
			final var info = result.getObjects().get(index);
			assertEquals(patient.getPk(), info.getScopePk());
			assertEquals(patient.getCode(), info.getScopeCode());
			assertEquals(patient.getShortname(), info.getScopeShortname());
			assertEquals("PATIENT", info.getScopeModelId());
			assertEquals(center.getCode(), info.getParentScopeCode());
			assertEquals(workflowStatusService.getAll(patient, workflow).getFirst().getPk(), info.getPk());
			assertEquals(workflow.getLocalizedShortname(LANGUAGES), info.getWorkflow());
			assertEquals(state.getLocalizedShortname(LANGUAGES), info.getStatus());
			assertEquals(state.getIcon(), info.getStatusIcon());
			assertEquals(state.getColor(), info.getStatusColor());
			assertNotNull(info.getStatusDate());
			assertNull(info.getEventPk());
			assertTrue(info.getAncestors().stream().anyMatch(a -> a.pk().equals(center.getPk())));
			assertTrue(info.getAncestors().stream().anyMatch(a -> a.pk().equals(patient.getPk())));
		}
	}

	@Test
	@DisplayName("Scope and workflow-state restrictions exclude other hierarchy branches and nonmatching states")
	public void restrictsScopesAndStates() {
		final var otherCenter = testHelperService.createCenter(context);
		testHelperService.createPatient(otherCenter, context);
		assertEquals(patients.stream().map(Scope::getPk).toList(),
			data(widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED")).getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
		final var patient = patients.getFirst();
		final var workflow = studyService.getStudy().getWorkflow("PATIENT_STATUS");
		final var status = workflowStatusService.getAll(patient, workflow).getFirst();
		workflowStatusService.updateState(new DataFamily(patient), status, workflow.getState("WITHDRAWN"), Map.of(), context, TEST_RATIONALE);
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "WITHDRAWN");
		assertEquals(List.of(patient.getPk()), data(widget).getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
		final var direct = service.getData(widget, List.of(patient), LANGUAGES, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
		assertEquals(List.of(patient.getPk()), direct.getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
		workflowStatusService.remove(new DataFamily(patient), status, context, TEST_RATIONALE);
		assertTrue(data(widget).getObjects().isEmpty());
	}

	@Test
	@DisplayName("Multiple workflow selectors combine matching states without duplicating statuses")
	public void combinesWorkflowSelectors() {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		widget.setWorkflowStatesSelectors(List.of(selector("PATIENT_STATUS", "REGISTERED"), selector("SIGNATURE", "UNSIGNED")));
		final var result = data(widget);
		assertEquals(6, result.getPaging().total());
		assertEquals(6, result.getObjects().stream().map(WorkflowStatusInfo::getPk).distinct().count());
		for(final var patient : patients) {
			final var infos = result.getObjects().stream().filter(i -> i.getScopePk().equals(patient.getPk())).toList();
			assertEquals(Set.of("Registered", "Unsigned"), infos.stream().map(WorkflowStatusInfo::getStatus).collect(Collectors.toSet()));
		}
	}

	@Test
	@DisplayName("Scope widgets exclude workflows carried by removed scopes")
	public void excludesRemovedScopes() {
		scopeService.remove(patients.getFirst(), context, TEST_RATIONALE);
		assertEquals(patients.subList(1, 3).stream().map(Scope::getPk).toList(),
			data(widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED")).getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
	}

	@Test
	@DisplayName("Pagination retains the total and honors explicit descending scope sorting")
	public void pagesSortedResults() {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		for(var index = 0; index < patients.size(); index++) {
			final var result = service.getData(widget, List.of(center), LANGUAGES, Optional.empty(), Optional.of("scopeCode"), Optional.of(false), Optional.of(1), Optional.of(index));
			assertEquals(3, result.getPaging().total());
			assertEquals(1, result.getObjects().size());
			assertEquals(patients.reversed().get(index).getPk(), result.getObjects().getFirst().getScopePk());
		}
		final var fallback = service.getData(widget, List.of(center), LANGUAGES, Optional.empty(), Optional.of("unknown"), Optional.of(true), Optional.empty(), Optional.empty());
		assertEquals(patients.stream().map(Scope::getPk).toList(), fallback.getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
	}

	@Test
	@DisplayName("Full-text search matches scope codes, parent codes and workflowable model labels")
	public void searchesScopeDetails() {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		final var patient = patients.getFirst();
		final var byCode = service.getData(widget, List.of(center), LANGUAGES, Optional.of(patient.getCode()), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
		assertEquals(List.of(patient.getPk()), byCode.getObjects().stream().map(WorkflowStatusInfo::getScopePk).toList());
		for(final var text : List.of(center.getCode(), "PATIENT", studyService.getStudy().getScopeModel("PATIENT").getLocalizedShortname(LANGUAGES))) {
			final var result = service.getData(widget, List.of(center), LANGUAGES, Optional.of(text), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
			assertEquals(3, result.getPaging().total());
		}
		final var result = service.getData(widget, List.of(center), LANGUAGES, Optional.of("no-matching-scope"), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
		assertTrue(result.getObjects().isEmpty());
		assertEquals(0, result.getPaging().total());
	}

	@Test
	@DisplayName("Event widgets return expected dates, filter expected events and exclude removed events")
	public void returnsEventDetails() {
		final var patient = patients.getFirst();
		final var eventModel = studyService.getStudy().getScopeModel("PATIENT").getEventModel("VISIT_6");
		final var event = eventService.get(patient, eventModel, 0);
		assertTrue(event.isExpected());
		final var widget = widget(WorkflowableEntity.EVENT, "DATA_MANAGEMENT_STATUS", "READY_TO_REVIEW");
		final var expectedInfo = data(widget).getObjects().stream().filter(i -> event.getPk().equals(i.getEventPk())).findFirst().orElseThrow();
		assertEquals(eventModel.getId(), expectedInfo.getEventId());
		assertEquals(eventModel.getDefaultLocalizedShortname(), expectedInfo.getEventLabel());
		assertTrue(areDatesWithinASecond(event.getDateOrExpectedDate().toLocalDateTime(), expectedInfo.getEventDate().toLocalDateTime()));
		widget.setFilterExpectedEvents(true);
		assertFalse(data(widget).getObjects().stream().anyMatch(i -> event.getPk().equals(i.getEventPk())));
		eventService.updateDate(patient, event, ZonedDateTime.now().minusDays(1), context, TEST_RATIONALE);
		final var datedInfo = data(widget).getObjects().stream().filter(i -> event.getPk().equals(i.getEventPk())).findFirst().orElseThrow();
		assertEquals(event.getPk(), datedInfo.getEventPk());
		assertTrue(areDatesWithinASecond(event.getDate().toLocalDateTime(), datedInfo.getEventDate().toLocalDateTime()));
		eventService.remove(patient, event, context, TEST_RATIONALE);
		assertFalse(data(widget).getObjects().stream().anyMatch(i -> event.getPk().equals(i.getEventPk())));
	}

	@Test
	@DisplayName("Form widgets return form labels and dates for forms attached to events")
	public void returnsFormDetails() {
		final var patient = patients.getFirst();
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var formModel = studyService.getStudy().getFormModel("EDSS");
		final var form = formService.get(event, formModel);
		final var widget = widget(WorkflowableEntity.FORM, "FORM_REPORTING", "NOT_SAVED");
		final var info = data(widget).getObjects().stream().filter(i -> form.getPk().equals(i.getFormPk())).findFirst().orElseThrow();
		assertEquals(patient.getPk(), info.getScopePk());
		assertEquals(event.getPk(), info.getEventPk());
		assertEquals(formModel.getId(), info.getFormModelId());
		assertEquals(formModel.getLocalizedShortname(LANGUAGES), info.getFormLabel());
		assertNotNull(info.getFormDate());
	}

	@Test
	@DisplayName("Field widgets return populated field details and exclude empty values and removed datasets")
	public void returnsFieldDetails() throws Exception {
		final var patient = patients.getFirst();
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var fieldModel = datasetModel.getFieldModel("GENDER");
		final var field = fieldService.get(dataset, fieldModel);
		final var workflow = studyService.getStudy().getWorkflow("QUERY");
		final var status = workflowStatusService.create(new DataFamily(patient, dataset, field), field, workflow, Optional.of(workflow.getState("OPEN")), Optional.empty(), Optional.empty(), Map.of(), context, TEST_RATIONALE);
		final var widget = widget(WorkflowableEntity.FIELD, "QUERY", "OPEN");
		widget.setFilterExpectedEvents(true);
		assertTrue(data(widget).getObjects().isEmpty());
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "FEMALE", context, TEST_RATIONALE);
		final var info = data(widget).getObjects().getFirst();
		assertEquals(status.getPk(), info.getPk());
		assertEquals(patient.getPk(), info.getScopePk());
		assertEquals(field.getPk(), info.getFieldPk());
		assertEquals(datasetModel.getId(), info.getDatasetModelId());
		assertEquals(fieldModel.getId(), info.getFieldModelId());
		assertEquals(fieldModel.getLocalizedLabel(LANGUAGES), info.getFieldLabel());
		assertNotNull(info.getFieldDate());
		assertNull(info.getEventPk());
		datasetService.remove(patient, Optional.empty(), dataset, context, TEST_RATIONALE);
		assertTrue(data(widget).getObjects().isEmpty());
	}

	@Test
	@DisplayName("Aggregate event widgets calculate workflow states from form workflows")
	public void returnsAggregateStates() {
		final var patient = patients.getFirst();
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var widget = widget(WorkflowableEntity.EVENT, "VISIT_REPORTING", "EMPTY");
		assertTrue(data(widget).getObjects().stream().anyMatch(i -> event.getPk().equals(i.getEventPk())));
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		final var workflow = studyService.getStudy().getWorkflow("FORM_REPORTING");
		final var status = workflowStatusService.getAll(form, workflow).getFirst();
		workflowStatusService.updateState(new DataFamily(patient, event, form), status, workflow.getState("SAVED"), Map.of(), context, TEST_RATIONALE);
		assertFalse(data(widget).getObjects().stream().anyMatch(i -> event.getPk().equals(i.getEventPk())));
		widget.setWorkflowStatesSelectors(List.of(selector("VISIT_REPORTING", "INCOMPLETE")));
		final var info = data(widget).getObjects().getFirst();
		assertEquals(event.getPk(), info.getEventPk());
		assertEquals(studyService.getStudy().getWorkflow("VISIT_REPORTING").getState("INCOMPLETE").getLocalizedShortname(LANGUAGES), info.getStatus());
	}

	@Test
	@DisplayName("Aggregate scope widgets resolve workflow states from populated fields")
	public void returnsAggregateScopeStates() throws Exception {
		final var patient = patients.getFirst();
		final var datasetModel = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, datasetModel);
		final var field = fieldService.get(dataset, datasetModel.getFieldModel("GENDER"));
		fieldService.updateValue(patient, Optional.empty(), dataset, field, "FEMALE", context, TEST_RATIONALE);
		final var workflow = studyService.getStudy().getWorkflow("QUERY");
		workflowStatusService.create(new DataFamily(patient, dataset, field), field, workflow, Optional.of(workflow.getState("OPEN")), Optional.empty(), Optional.empty(), Map.of(), context, TEST_RATIONALE);
		final var widget = widget(WorkflowableEntity.SCOPE, "QUERY_SUMMARY", "OPEN");
		final var infos = data(widget).getObjects();
		assertEquals(1, infos.size());
		final var info = infos.getFirst();
		assertEquals(patient.getPk(), info.getScopePk());
		assertEquals(workflow.getState("OPEN").getLocalizedShortname(LANGUAGES), info.getStatus());
		assertNull(info.getEventPk());
		assertNull(info.getFormPk());
	}

	private WorkflowWidgetColumn column(final WorkflowWidgetColumnType type) {
		final var column = new WorkflowWidgetColumn();
		column.setType(type);
		column.setLabel(Map.of("en", type.name()));
		return column;
	}

	private List<String[]> export(final WorkflowWidget widget) throws Exception {
		final var output = new ByteArrayOutputStream();
		service.getExport(output, widget, List.of(center), LANGUAGES);
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			return reader.readAll();
		}
	}

	@Test
	@DisplayName("CSV export includes scope lineage and default workflow columns")
	public void exportsScopeLineage() throws Exception {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		widget.setColumns(List.of(column(WorkflowWidgetColumnType.SCOPE_CODE), column(WorkflowWidgetColumnType.PARENT_SCOPE_CODE), column(WorkflowWidgetColumnType.EVENT_LABEL)));
		final var rows = export(widget);
		final var infos = data(widget).getObjects();
		assertEquals(4, rows.size());
		final var header = Arrays.asList(rows.getFirst());
		assertFalse(header.contains("SCOPE_CODE"));
		assertFalse(header.contains("PARENT_SCOPE_CODE"));
		final var patientLabel = studyService.getStudy().getScopeModel("PATIENT").getLocalizedShortname(LANGUAGES);
		final var centerLabel = studyService.getStudy().getScopeModel("CENTER").getLocalizedShortname(LANGUAGES);
		for(var index = 0; index < patients.size(); index++) {
			final var row = rows.get(index + 1);
			assertEquals(header.size(), row.length);
			assertEquals(patients.get(index).getPk().toString(), row[header.indexOf(patientLabel + " ID")]);
			assertEquals(patients.get(index).getCode(), row[header.indexOf(patientLabel)]);
			assertEquals(center.getCode(), row[header.indexOf(centerLabel)]);
			assertEquals("", row[header.indexOf("EVENT_LABEL")]);
			assertEquals(infos.get(index).getWorkflow(), row[header.indexOf("Workflow")]);
			assertEquals(infos.get(index).getStatus(), row[header.indexOf("Status")]);
			assertEquals(infos.get(index).getStatusDate().format(UtilsService.HUMAN_READABLE_DATE_TIME), row[header.indexOf("Status date")]);
		}
	}

	@Test
	@DisplayName("CSV export formats custom dates and avoids duplicate workflow columns")
	public void exportsCustomStatusColumns() throws Exception {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		widget.setColumns(List.of(column(WorkflowWidgetColumnType.WORKFLOW_LABEL), column(WorkflowWidgetColumnType.STATUS_LABEL), column(WorkflowWidgetColumnType.STATUS_DATE)));
		final var rows = export(widget);
		final var header = Arrays.asList(rows.getFirst());
		assertFalse(header.contains("Workflow"));
		assertFalse(header.contains("Status"));
		assertFalse(header.contains("Status date"));
		final var infos = data(widget).getObjects();
		for(var index = 0; index < infos.size(); index++) {
			final var info = infos.get(index);
			final var row = rows.get(index + 1);
			assertEquals(header.size(), row.length);
			assertEquals(info.getWorkflow(), row[header.indexOf("WORKFLOW_LABEL")]);
			assertEquals(info.getStatus(), row[header.indexOf("STATUS_LABEL")]);
			assertEquals(info.getStatusDate().format(UtilsService.HUMAN_READABLE_DATE_TIME), row[header.indexOf("STATUS_DATE")]);
		}
	}

	@Test
	@DisplayName("Empty scope access and mixed aggregate workflow configurations are rejected")
	public void rejectsInvalidRequests() {
		final var widget = widget(WorkflowableEntity.SCOPE, "PATIENT_STATUS", "REGISTERED");
		assertThrows(IllegalArgumentException.class, () -> service.getData(widget, List.of(), LANGUAGES, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
		widget.setWorkflowStatesSelectors(List.of(selector("VISIT_REPORTING", "EMPTY"), selector("PATIENT_STATUS", "REGISTERED")));
		assertThrows(UnsupportedOperationException.class, () -> data(widget));
	}
}
