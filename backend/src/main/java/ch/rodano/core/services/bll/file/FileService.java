package ch.rodano.core.services.bll.file;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.scope.ScopeModel;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.dataset.Dataset;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.field.Field;
import ch.rodano.core.model.file.File;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.user.User;

public interface FileService {

	/**
	 * Store an uploaded file and create its unsubmitted metadata.
	 * @param user the uploading user
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope upload
	 * @param name the original filename
	 * @param content the uploaded content
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @return the stored file metadata
	 * @throws IOException if the content cannot be stored
	 */
	File create(User user, Scope scope, Optional<Event> event, String name, InputStream content, DatabaseActionContext context, String rationale) throws IOException;

	/**
	 * Store an uploaded file and link its unsubmitted metadata to a field.
	 * @param user the uploading user
	 * @param scope the containing scope
	 * @param event the containing event, or empty for a scope dataset
	 * @param dataset the containing dataset
	 * @param field the target file field
	 * @param name the original filename
	 * @param content the uploaded content
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @return the stored file metadata
	 * @throws IOException if the content cannot be stored
	 */
	File create(User user, Scope scope, Optional<Event> event, Dataset dataset, Field field, String name, InputStream content, DatabaseActionContext context, String rationale) throws IOException;

	/**
	 * Persist file metadata.
	 * @param File the metadata to save
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveFile(File File, DatabaseActionContext context, String rationale);

	/**
	 * Delete file metadata and then attempt to delete the stored content.
	 * Filesystem deletion is not rolled back with the database transaction.
	 * @param File the file to delete
	 */
	void deleteFile(File File);

	/**
	 * Look up file metadata by primary key.
	 * @param pk the file primary key
	 * @return the matching file metadata, or {@code null} when no file matches
	 */
	File getFileByPk(Long pk);

	/**
	 * Look up file metadata by storage identifier.
	 * @param uuid the storage identifier
	 * @return the matching metadata, or {@code null} when no file matches
	 */
	File getFileByUUID(String uuid);

	/**
	 * Get file metadata associated with a scope.
	 * @param scope the containing scope
	 * @return the associated files
	 */
	List<File> getFiles(Scope scope);

	/**
	 * Get file metadata associated with an event.
	 * @param event the containing event
	 * @return the associated files
	 */
	List<File> getFiles(Event event);

	/**
	 * Get file metadata associated with a dataset.
	 * @param dataset the containing dataset
	 * @return the associated files
	 */
	List<File> getFiles(Dataset dataset);

	/**
	 * Get the current submitted file associated with a field.
	 * @param field the file field
	 * @return the submitted file, or {@code null} when none matches
	 */
	File getFile(Field field);

	/**
	 * Get an unsubmitted upload associated with a field.
	 * @param field the file field
	 * @return the unsubmitted file, or {@code null} when none matches
	 */
	File getUnsubmittedFile(Field field);

	/**
	 * Write current submitted files of nonremoved descendant scopes as a ZIP archive.
	 * @param scope the ancestor scope
	 * @param scopeModel an optional model filter for descendant scopes
	 * @param out the destination ZIP stream
	 */
	void writeScopeFiles(Scope scope, Optional<ScopeModel> scopeModel, OutputStream out);

	/**
	 * Persist the dataset and field references on an uploaded file.
	 * @param file the file metadata to link
	 * @param field the target field
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 * @return the updated file metadata
	 */
	File linkFileToField(File file, Field field, DatabaseActionContext context, String rationale);

	/**
	 * Resolve the storage path without opening or checking the content.
	 * @param file the metadata containing the storage identifier
	 * @return the filesystem path of the stored content
	 */
	java.io.File getStoredFile(File file) throws FileNotFoundException;

	/**
	 * Delete unsubmitted uploads belonging to users without an open session.
	 * Each metadata row is deleted before its stored content. A database rollback does not restore deleted content.
	 */
	void deleteUnsubmittedFiles();

}
