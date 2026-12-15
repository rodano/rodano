package ch.rodano.api.file;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import org.apache.commons.codec.binary.Base32;

import ch.rodano.api.exception.http.BadArgumentException;
import ch.rodano.api.request.context.RequestContextService;
import ch.rodano.configuration.model.dataset.DatasetModel;
import ch.rodano.configuration.model.event.EventModel;
import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.configuration.model.scope.ScopeModel;
import ch.rodano.core.model.audit.AuditAction;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.exception.UnauthorizedException;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.file.File;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.bll.file.FileService;
import ch.rodano.core.services.bll.role.RoleService;
import ch.rodano.core.services.dao.dataset.DatasetDAOService;
import ch.rodano.core.services.dao.event.EventDAOService;
import ch.rodano.core.services.dao.field.FieldDAOService;
import ch.rodano.core.services.dao.scope.ScopeDAOService;
import ch.rodano.core.utils.RightsService;
import ch.rodano.core.utils.UtilsServiceImpl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class FileControllerTest {
	@TempDir
	private Path directory;
	private FileController controller;
	private FileService fileService;
	private RightsService rightsService;
	private Scope scope;
	private Event event;
	private Dataset dataset;
	private Field field;
	private User user;
	private DatabaseActionContext context;
	private final byte[] content = { 0, 1, -1, 42 };

	@BeforeEach
	public void setupController() throws Exception {
		fileService = mock(FileService.class);
		rightsService = mock(RightsService.class);
		final var scopeDAO = mock(ScopeDAOService.class);
		final var eventDAO = mock(EventDAOService.class);
		final var datasetDAO = mock(DatasetDAOService.class);
		final var fieldDAO = mock(FieldDAOService.class);
		final var roleService = mock(RoleService.class);
		final var requestContext = mock(RequestContextService.class);
		context = new DatabaseActionContext(new AuditAction(Optional.empty(), "File controller tests"));
		when(requestContext.getDatabaseActionContext()).thenReturn(context);
		controller = new FileController(requestContext, null, null, roleService, rightsService, fileService, new UtilsServiceImpl(), scopeDAO, eventDAO, fieldDAO, datasetDAO);
		scope = new Scope();
		scope.setPk(1L);
		scope.setScopeModel(new ScopeModel());
		event = new Event();
		event.setPk(2L);
		event.setScopeFk(scope.getPk());
		event.setEventModel(new EventModel());
		dataset = new Dataset();
		dataset.setPk(3L);
		dataset.setScopeFk(scope.getPk());
		dataset.setDatasetModel(new DatasetModel());
		field = new Field();
		field.setPk(4L);
		field.setDatasetFk(dataset.getPk());
		user = new User();
		user.setPk(5L);
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
		when(scopeDAO.getScopeByPk(scope.getPk())).thenReturn(scope);
		when(eventDAO.getEventByPk(event.getPk())).thenReturn(event);
		when(datasetDAO.getDatasetByPk(dataset.getPk())).thenReturn(dataset);
		when(fieldDAO.getFieldByPk(field.getPk())).thenReturn(field);
	}

	@AfterEach
	public void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	private File file(final boolean onEvent, final boolean onField) throws Exception {
		final var file = new File();
		file.setPk(6L);
		file.setScopeFk(scope.getPk());
		file.setEventFk(onEvent ? event.getPk() : null);
		file.setDatasetFk(onField ? dataset.getPk() : null);
		file.setFieldFk(onField ? field.getPk() : null);
		file.setName("scan.bin");
		file.setChecksum(MessageDigest.getInstance("SHA-1").digest(content));
		return file;
	}

	private MockMultipartFile upload() {
		return new MockMultipartFile("file", "scan.bin", "application/octet-stream", content);
	}

	@Test
	@DisplayName("Temporary scope and event uploads return file metadata and checksum-based field values")
	public void uploadsTemporaryFiles() throws Exception {
		final var scopeFile = file(false, false);
		final var eventFile = file(true, false);
		when(fileService.create(eq(user), eq(scope), eq(Optional.empty()), eq("scan.bin"), any(InputStream.class), eq(context), eq("File upload"))).thenReturn(scopeFile);
		when(fileService.create(eq(user), eq(scope), eq(Optional.of(event)), eq("scan.bin"), any(InputStream.class), eq(context), eq("File upload"))).thenReturn(eventFile);
		final var scopeDto = controller.createScopeFieldFile(scope.getPk(), upload());
		assertEquals(scope.getPk(), scopeDto.scopePk());
		assertNull(scopeDto.eventPk());
		assertNull(scopeDto.fieldPk());
		assertEquals(new Base32().encodeToString(scopeFile.getChecksum()), scopeDto.checksum());
		assertEquals("scan_" + scopeDto.checksum() + ".bin", scopeDto.uniqueName());
		final var eventDto = controller.createEventFieldFile(scope.getPk(), event.getPk(), upload());
		assertEquals(event.getPk(), eventDto.eventPk());
		assertEquals("scan.bin", eventDto.name());
		verify(rightsService).checkRight(eq(user), anyList(), eq(event.getEventModel()), eq(Rights.READ));
	}

	@Test
	@DisplayName("Field uploads propagate matching scope, event, dataset and field references")
	public void uploadsFieldFiles() throws Exception {
		final var scopeFile = file(false, true);
		when(fileService.create(eq(user), eq(scope), eq(Optional.empty()), eq(dataset), eq(field), eq("scan.bin"), any(InputStream.class), eq(context), eq("File upload"))).thenReturn(scopeFile);
		final var scopeDto = controller.createScopeFieldFile(scope.getPk(), dataset.getPk(), field.getPk(), upload());
		assertEquals(dataset.getPk(), scopeDto.datasetPk());
		assertEquals(field.getPk(), scopeDto.fieldPk());
		dataset.setEventFk(event.getPk());
		final var eventFile = file(true, true);
		when(fileService.create(eq(user), eq(scope), eq(Optional.of(event)), eq(dataset), eq(field), eq("scan.bin"), any(InputStream.class), eq(context), eq("File upload"))).thenReturn(eventFile);
		final var eventDto = controller.createEventFieldFile(scope.getPk(), event.getPk(), dataset.getPk(), field.getPk(), upload());
		assertEquals(event.getPk(), eventDto.eventPk());
		assertEquals(field.getPk(), eventDto.fieldPk());
	}

	@Test
	@DisplayName("Scope and event file downloads return original bytes and attachment headers")
	public void downloadsFiles() throws Exception {
		final var file = file(false, true);
		final var stored = directory.resolve("scan.bin");
		Files.write(stored, content);
		when(fileService.getFileByPk(file.getPk())).thenReturn(file);
		when(fileService.getStoredFile(file)).thenReturn(stored.toFile());
		final var direct = controller.getFile(file.getPk());
		assertEquals(MediaType.APPLICATION_OCTET_STREAM, direct.getHeaders().getContentType());
		assertEquals("attachment;filename=scan.bin", direct.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
		final var bytes = new ByteArrayOutputStream();
		direct.getBody().writeTo(bytes);
		assertArrayEquals(content, bytes.toByteArray());
		final var scopeResponse = controller.getFileOnScope(scope.getPk(), dataset.getPk(), field.getPk(), file.getPk());
		final var scopeBytes = new ByteArrayOutputStream();
		scopeResponse.getBody().writeTo(scopeBytes);
		assertArrayEquals(content, scopeBytes.toByteArray());
		dataset.setEventFk(event.getPk());
		file.setEventFk(event.getPk());
		final var eventResponse = controller.getFileOnEvent(scope.getPk(), event.getPk(), dataset.getPk(), field.getPk(), file.getPk());
		final var eventBytes = new ByteArrayOutputStream();
		eventResponse.getBody().writeTo(eventBytes);
		assertArrayEquals(content, eventBytes.toByteArray());
	}

	@Test
	@DisplayName("Mismatched event ownership rejects uploads before checking rights or storing content")
	public void rejectsMismatchedEvent() {
		event.setScopeFk(99L);
		assertThrows(BadArgumentException.class, () -> controller.createEventFieldFile(scope.getPk(), event.getPk(), upload()));
		verifyNoInteractions(fileService, rightsService);
	}

	@Test
	@DisplayName("Denied scope rights reject uploads before file storage")
	public void rejectsUnauthorizedUpload() {
		doThrow(new UnauthorizedException()).when(rightsService).checkRight(eq(user), anyList(), eq(scope.getScopeModel()), eq(Rights.READ));
		assertThrows(UnauthorizedException.class, () -> controller.createScopeFieldFile(scope.getPk(), upload()));
		verifyNoInteractions(fileService);
	}
}
