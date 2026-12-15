package ch.rodano.api.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.scope.ScopeService;
import ch.rodano.core.utils.ACL;
import ch.rodano.core.utils.Permission;
import ch.rodano.test.DatabaseTest;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
@Transactional
public class FormDTOServiceTest extends DatabaseTest {
	@Autowired
	private FormDTOService service;
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FormService formService;
	@Autowired
	private ScopeService scopeService;

	private Scope patient;
	private Event event;
	private ACL investigator;

	@BeforeEach
	public void createPatient() {
		patient = testHelperService.createPatient(testHelperService.createCenter(context), context);
		event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		investigator = new ACL(null, Optional.of(patient), List.of(new Permission(studyService.getStudy().getProfile("INVESTIGATOR"), Timeframe.INFINITE_TIMEFRAME)));
	}

	@Test
	@DisplayName("Event form DTOs expose identity, timestamps and visible workflows with authorized write access")
	public void mapsEventFormDetails() {
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		final var dto = service.createDTO(patient, event, form, investigator);
		assertEquals(patient.getPk(), dto.getScopePk());
		assertEquals(patient.getId(), dto.getScopeId());
		assertEquals(patient.getCodeAndShortname(), dto.getScopeCodeAndShortname());
		assertEquals(event.getPk(), dto.getEventPk());
		assertEquals(event.getId(), dto.getEventId());
		assertEquals(eventService.getLabel(patient, event, "en"), dto.getEventShortname());
		assertEquals(form.getPk(), dto.getPk());
		assertEquals(form.getCreationTime(), dto.getCreationTime());
		assertEquals(form.getLastUpdateTime(), dto.getLastUpdateTime());
		assertEquals("EDSS", dto.getModelId());
		assertNotNull(dto.getModel());
		assertFalse(dto.isRemoved());
		assertFalse(dto.isInRemoved());
		assertFalse(dto.isInLocked());
		assertTrue(dto.isCanWrite());
		assertFalse(dto.isCanBeRemoved());
		assertFalse(dto.isPrintable());
		assertTrue(dto.getWorkflowStatuses().stream().anyMatch(w -> "FORM_REPORTING".equals(w.getWorkflowId())));
	}

	@Test
	@DisplayName("Form lists follow configured event and scope ordering regardless of input order")
	public void sortsFormLists() {
		final var eventForms = new ArrayList<>(formService.getAll(event));
		Collections.reverse(eventForms);
		final var eventDtos = service.createDTOs(patient, Optional.of(event), eventForms, investigator);
		assertEquals(event.getEventModel().getFormModelIds(), eventDtos.stream().map(FormDTO::getModelId).toList());
		final var scopeForms = new ArrayList<>(formService.getAll(patient));
		Collections.reverse(scopeForms);
		final var scopeDtos = service.createDTOs(patient, Optional.empty(), scopeForms, investigator);
		final var presentModelIds = scopeForms.stream().map(f -> f.getFormModel().getId()).toList();
		assertEquals(patient.getScopeModel().getFormModelIds().stream().filter(presentModelIds::contains).toList(), scopeDtos.stream().map(FormDTO::getModelId).toList());
		assertTrue(service.createDTOs(patient, Optional.of(event), List.of(), investigator).isEmpty());
	}

	@Test
	@DisplayName("Form write access and workflow visibility require ACL permissions")
	public void restrictsPermissions() {
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		final var denied = service.createDTO(patient, event, form, new ACL(null, Optional.of(patient), List.of()));
		assertFalse(denied.isCanWrite());
		assertFalse(denied.isCanBeRemoved());
		assertTrue(denied.getWorkflowStatuses().isEmpty());
		assertTrue(denied.getPossibleWorkflows().isEmpty());
	}

	@Test
	@DisplayName("Locked events prevent form writes and workflow creation; removed events mark their forms")
	public void reflectsEventLocksAndRemoval() {
		final var form = formService.get(event, studyService.getStudy().getFormModel("EDSS"));
		eventService.lock(patient, event, context, TEST_RATIONALE);
		final var locked = service.createDTO(patient, event, form, investigator);
		assertTrue(locked.isInLocked());
		assertFalse(locked.isCanWrite());
		assertTrue(locked.getPossibleWorkflows().isEmpty());
		eventService.unlock(patient, event, context, TEST_RATIONALE);
		eventService.delete(patient, event, context, TEST_RATIONALE);
		final var removed = service.createDTO(patient, event, form, investigator);
		assertTrue(removed.isInRemoved());
		assertFalse(removed.isCanWrite());
		assertTrue(removed.getPossibleWorkflows().isEmpty());
	}

	@Test
	@DisplayName("Scope forms omit event details and expose print and optional removal settings")
	public void mapsScopeFormSettings() {
		final var model = studyService.getStudy().getFormModel("DEMOGRAPHICS");
		model.setOptional(true);
		model.setXslTemplate("form-template.xsl");
		model.getPrintButtonLabel().put("en", "Print demographics");
		final var form = formService.get(patient, model);
		final var dto = service.createDTO(patient, form, investigator);
		assertNull(dto.getEventPk());
		assertNull(dto.getEventId());
		assertTrue(dto.isCanWrite());
		assertTrue(dto.isCanBeRemoved());
		assertTrue(dto.isPrintable());
		assertEquals(model.getPrintButtonLabel(), dto.getPrintButtonLabel());
		final var withEventContext = service.createDTO(patient, event, form, investigator);
		assertNull(withEventContext.getEventPk());
		scopeService.lock(patient, context);
		final var locked = service.createDTO(patient, form, investigator);
		assertTrue(locked.isInLocked());
		assertFalse(locked.isCanWrite());
		assertFalse(locked.isCanBeRemoved());
	}
}
