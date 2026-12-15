package ch.rodano.core.services.dao.resource;

import java.util.List;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.resource.Resource;
import ch.rodano.core.model.resource.ResourceSearch;

public interface ResourceDAOService {

	/**
	 * Search resources
	 *
	 * @param search The predicate of resource to get
	 * @return A list of paginated resources
	 */
	PagedResult<Resource> search(ResourceSearch search);

	/**
	 * Create or update a resource
	 *
	 * @param resource The resource to save
	 * @param context  The context in which the action takes place
	 * @param rationale The rationale for the operation
	 */
	void saveResource(Resource resource, DatabaseActionContext context, String rationale);

	/**
	 * Read all resource metadata, including removed resources.
	 * @return the resources, or an empty list
	 */
	List<Resource> getAllResources();

	/**
	 * Mark a resource as removed in the database.
	 *
	 * @param resource The resource to remove
	 * @param context  The context in which the action takes place
	 * @param rationale The rationale for the operation
	 */
	void removeResource(Resource resource, DatabaseActionContext context, String rationale);

	/**
	 * Restore a resource
	 *
	 * @param resource The resource to restore
	 * @param context  The context in which the action takes place
	 * @param rationale The rationale for the operation
	 */
	void restoreResource(Resource resource, DatabaseActionContext context, String rationale);

	/**
	 * Get a resource by its pk
	 *
	 * @param pk The pk of the resource
	 * @return the resource, including removed resources, or {@code null} if absent
	 */
	Resource getResourceByPk(Long pk);
}
