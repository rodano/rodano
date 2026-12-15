package ch.rodano.core.services.bll.file;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ch.rodano.core.configuration.core.Configurator;
import ch.rodano.core.model.audit.AuditAction;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.exception.LockedObjectException;
import ch.rodano.core.model.exception.RemovedObjectException;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.file.File;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.dao.file.FileDAOService;
import ch.rodano.core.utils.UtilsServiceImpl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class FileServiceTest {
	@TempDir
	private Path directory;
	private FileDAOService dao;
	private FileService service;
	private Scope scope;
	private User user;
	private DatabaseActionContext context;

	@BeforeEach
	public void setupStorage() {
		dao = mock(FileDAOService.class);
		final var configurator = mock(Configurator.class);
		when(configurator.getFileFolder()).thenReturn(directory.toFile());
		service = new FileServiceImpl(dao, null, configurator, null, new UtilsServiceImpl());
		scope = new Scope();
		scope.setPk(17L);
		scope.setRemoved(false);
		scope.setLocked(false);
		user = new User();
		user.setPk(23L);
		context = new DatabaseActionContext(new AuditAction(Optional.empty(), "File service tests"));
	}

	@Test
	@DisplayName("Uploaded scope files preserve binary content and checksum and are deleted from storage and persistence")
	public void storesAndDeletesScopeFile() throws Exception {
		final byte[] content = { 0, 1, 2, -1, 42, 0, 127 };
		final var file = service.create(user, scope, Optional.empty(), "scan.bin", new ByteArrayInputStream(content), context, "");
		assertEquals(scope.getPk(), file.getScopeFk());
		assertEquals(user.getPk(), file.getUserFk());
		assertEquals("scan.bin", file.getName());
		assertNotNull(file.getUuid());
		assertEquals(directory.resolve(file.getUuid()), service.getStoredFile(file).toPath());
		assertArrayEquals(content, Files.readAllBytes(service.getStoredFile(file).toPath()));
		assertArrayEquals(MessageDigest.getInstance("SHA-1").digest(content), file.getChecksum());
		verify(dao).saveFile(file, context, "Create file");
		service.deleteFile(file);
		verify(dao).deleteFile(file);
		assertFalse(service.getStoredFile(file).exists());
	}

	@Test
	@DisplayName("Field uploads retain event, dataset and field references and the supplied audit rationale")
	public void storesFieldFile() throws Exception {
		final var event = new Event();
		event.setPk(31L);
		event.setRemoved(false);
		event.setLocked(false);
		final var dataset = new Dataset();
		dataset.setPk(41L);
		final var field = new Field();
		field.setPk(51L);
		field.setDatasetFk(dataset.getPk());
		final var file = service.create(user, scope, Optional.of(event), dataset, field, "empty.txt", new ByteArrayInputStream(new byte[0]), context, "Upload consent");
		assertEquals(event.getPk(), file.getEventFk());
		assertEquals(dataset.getPk(), file.getDatasetFk());
		assertEquals(field.getPk(), file.getFieldFk());
		assertEquals(0, Files.size(service.getStoredFile(file).toPath()));
		assertArrayEquals(MessageDigest.getInstance("SHA-1").digest(new byte[0]), file.getChecksum());
		verify(dao).saveFile(file, context, "Create file: Upload consent");
		final var replacementField = new Field();
		replacementField.setPk(52L);
		replacementField.setDatasetFk(42L);
		assertSame(file, service.linkFileToField(file, replacementField, context, "Link upload"));
		assertEquals(replacementField.getPk(), file.getFieldFk());
		assertEquals(replacementField.getDatasetFk(), file.getDatasetFk());
		verify(dao).saveFile(file, context, "Link upload");
	}

	@Test
	@DisplayName("Locked scopes and removed events reject uploads before any content is stored")
	public void rejectsLockedOrRemovedParents() throws Exception {
		scope.setLocked(true);
		assertThrows(LockedObjectException.class, () -> service.create(user, scope, Optional.empty(), "scan.txt", new ByteArrayInputStream(new byte[] { 1 }), context, "Upload"));
		scope.setLocked(false);
		final var event = new Event();
		event.setRemoved(true);
		assertThrows(RemovedObjectException.class, () -> service.create(user, scope, Optional.of(event), new Dataset(), new Field(), "scan.txt", new ByteArrayInputStream(new byte[] { 1 }), context, "Upload"));
		verifyNoInteractions(dao);
		try(final var files = Files.list(directory)) {
			assertEquals(0, files.count());
		}
	}

	@Test
	@DisplayName("Logged-out users' unsubmitted uploads are removed while unrelated stored content remains")
	public void cleansUpUnsubmittedFiles() throws Exception {
		final var abandoned = new File();
		abandoned.setUuid("abandoned");
		final var retained = directory.resolve("submitted");
		Files.write(directory.resolve("abandoned"), new byte[] { 1 });
		Files.write(retained, new byte[] { 2 });
		when(dao.getUnsubmittedFilesByLoggedOutUsers()).thenReturn(List.of(abandoned));
		service.deleteUnsubmittedFiles();
		verify(dao).deleteFile(abandoned);
		assertFalse(Files.exists(directory.resolve("abandoned")));
		assertTrue(Files.exists(retained));
	}
}
