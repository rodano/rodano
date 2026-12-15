package ch.rodano.core.services.dao.file;

import java.util.Collection;
import java.util.List;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.file.File;

public interface FileDAOService {
	/**
	 * Find file metadata by primary key, regardless of submission or history state.
	 * @param pk the file primary key
	 * @return the file, or {@code null} if absent
	 */
	File getFileByPk(Long pk);

	/**
	 * Find file metadata by UUID, regardless of submission or history state.
	 * @param uuid the storage UUID
	 * @return the file, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple files match
	 */
	File getFileByUUID(final String uuid);

	/**
	 * Find submitted files in a scope whose metadata is not linked to a historical field audit snapshot.
	 * @param scopePk the scope primary key
	 * @return the matching files, or an empty list
	 */
	List<File> getFileByScopePk(Long scopePk);

	/**
	 * Find submitted files in a dataset whose metadata is not linked to a historical field audit snapshot.
	 * @param datasetPk the dataset primary key
	 * @return the matching files, or an empty list
	 */
	List<File> getFileByDatasetPk(Long datasetPk);

	/**
	 * Create or update file metadata; stored file content is managed separately.
	 * @param file the metadata to persist
	 * @param context the database action context
	 * @param rationale the persistence rationale
	 */
	void saveFile(File file, DatabaseActionContext context, String rationale);

	/**
	 * Permanently delete file metadata without deleting its stored content.
	 * @param file the file metadata to delete
	 */
	void deleteFile(File file);

	/**
	 * Find submitted files in an event whose metadata is not linked to a historical field audit snapshot.
	 * @param eventPk the event primary key
	 * @return the matching files, or an empty list
	 */
	List<File> getFileByEventPk(Long eventPk);

	/**
	 * Find the submitted file for a field with no historical audit link.
	 * @param fieldPk the field primary key
	 * @return the file, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple files match
	 */
	File getFileByFieldPk(Long fieldPk);

	/**
	 * Find submitted files for fields, excluding metadata linked to historical audit snapshots.
	 * @param fieldPks the field primary keys; an empty collection yields an empty list
	 * @return the matching files, or an empty list
	 */
	List<File> getFileByFieldPks(final Collection<Long> fieldPks);

	/**
	 * Find an unsubmitted upload for a field.
	 * @param fieldPk the field primary key
	 * @return the upload, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple uploads match
	 */
	File getUnsubmittedFileByFieldPk(Long fieldPk);

	/**
	 * Find all unsubmitted uploads.
	 * @return the uploads, or an empty collection
	 */
	Collection<File> getUnsubmittedFiles();

	/**
	 * Find unsubmitted uploads whose users have no session row; session age is not checked.
	 * @return the matching uploads, or an empty collection
	 */
	Collection<File> getUnsubmittedFilesByLoggedOutUsers();
}
