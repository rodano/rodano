package ch.rodano.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import ch.rodano.api.actor.RobotCreationDTO;
import ch.rodano.api.actor.RobotDTO;
import ch.rodano.api.role.RoleCreationDTO;
import ch.rodano.core.services.bll.dataset.DatasetService;
import ch.rodano.core.services.bll.event.EventService;
import ch.rodano.core.services.bll.field.FieldService;
import ch.rodano.core.services.bll.form.FormService;
import ch.rodano.core.services.bll.role.RoleService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.core.services.bll.workflowStatus.WorkflowStatusService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

@SpringTestConfiguration
public class AuditTrailEndpointControlsTest extends TransactionalControllerTest {
	@Autowired
	private TestHelperService testHelperService;
	@Autowired
	private DatasetService datasetService;
	@Autowired
	private EventService eventService;
	@Autowired
	private FieldService fieldService;
	@Autowired
	private FormService formService;
	@Autowired
	private UserService userService;
	@Autowired
	private RoleService roleService;
	@Autowired
	private WorkflowStatusService workflowStatusService;

	@Test
	@Tag("AUDIT_TRAIL_IMMUTABILITY")
	@Tag("AUDIT_TRAIL_ACCESS")
	public void allVersionEndpointsAreReadOnlyAndRequireHistoryAccess() {
		final var center = testHelperService.createCenter(context);
		final var patient = testHelperService.createPatient(center, context);
		final var event = eventService.get(patient, testHelperService.getBaselineEventModel(), 0);
		final var model = studyService.getStudy().getDatasetModel("PATIENT_DOCUMENTATION");
		final var dataset = datasetService.get(patient, model);
		final var field = fieldService.get(dataset, model.getFieldModel("EYES_COLOR"));
		final var form = formService.get(patient, studyService.getStudy().getFormModel("MS_HISTORY"));
		final var workflow = workflowStatusService.getMostRecent(patient, studyService.getStudy().getWorkflow("SIGNATURE")).orElseThrow();
		final var user = userService.getUserByEmail(adminOnStudyEmail);
		final var role = new RoleCreationDTO();
		role.setScopePk(center.getPk());
		role.setProfileId("DATAMANAGER");
		final var robot = post("/robots", new RobotCreationDTO(UUID.randomUUID().toString(), role, null), RobotDTO.class);
		final var root = "/scopes/" + patient.getPk();
		final var paths = new ArrayList<>(List.of(
			root + "/events/" + event.getPk() + "/versions",
			root + "/datasets/" + dataset.getPk() + "/versions",
			root + "/datasets/" + dataset.getPk() + "/fields/" + field.getPk() + "/versions",
			root + "/forms/" + form.getPk() + "/versions",
			"/workflows/" + workflow.getPk() + "/versions",
			"/users/" + user.getPk() + "/versions",
			"/robots/" + robot.getPk() + "/versions",
			"/robots/" + robot.getPk() + "/roles/" + robot.getRoles().getFirst().getPk() + "/versions"
		));
		for(final var userRole : roleService.getRoles(user)) {
			paths.add("/users/" + user.getPk() + "/roles/" + userRole.getPk() + "/versions");
		}
		for(final var path : paths) {
			final var before = client.get().uri(path).exchange().expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
			client.put().uri(path).body("{\"auditContext\":\"forged\"}").exchange().expectStatus().isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
			client.delete().uri(path).exchange().expectStatus().isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
			unitOfWorkService.clear();
			client.get().uri(path).exchange().expectStatus().isOk().expectBody(String.class).isEqualTo(before);
		}
		token = Optional.empty();
		authenticate(investigatorOnStudyEmail);
		for(final var path : paths) {
			client.get().uri(path).exchange().expectStatus().isUnauthorized();
		}
	}
}
