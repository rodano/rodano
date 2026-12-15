package ch.rodano.core.services.bll.widget.overdue;

import java.util.Collection;
import java.util.Optional;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.dto.widget.overdue.OverdueDTO;
import ch.rodano.core.model.scope.Scope;

public interface OverdueProvider {

	/**
	 * Get the widget identifier handled by this provider.
	 * @return the configured widget identifier
	 */
	String getWidgetId();

	/**
	 * Retrieve overdue entries for the supplied scopes with filtering, ordering and pagination.
	 * @param scopes the scopes to include
	 * @param fullText an optional text filter
	 * @param sortBy an optional sort column
	 * @param orderAscending an optional ascending-order flag
	 * @param pageSize an optional page size
	 * @param pageIndex an optional zero-based page index
	 * @return the matching page of overdue entries
	 */
	PagedResult<OverdueDTO> getData(
		Collection<Scope> scopes,
		Optional<String> fullText,
		Optional<String> sortBy,
		Optional<Boolean> orderAscending,
		Optional<Integer> pageSize,
		Optional<Integer> pageIndex
	);

	/**
	 * Get the filename used to export this provider's entries.
	 * @return the export filename
	 */
	String getExportFilename();

	/**
	 * Get the export header describing this provider's overdue information.
	 * @return the overdue column heading
	 */
	String getExportOverdueColumnName();

	/**
	 * Retrieve all overdue entries to export for the supplied scopes.
	 * @param scopes the scopes to include
	 * @return the export entries without pagination
	 */
	Collection<OverdueDTO> getExport(Collection<Scope> scopes);

}
