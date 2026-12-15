package ch.rodano.core.services.bll.widget.overdue;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.Optional;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.dto.widget.overdue.OverdueDTO;
import ch.rodano.core.model.scope.Scope;

public interface OverdueWidgetService {
	/**
	 * Retrieve overdue entries through the provider registered for a widget.
	 * @param widgetId the widget identifier
	 * @param scopes the scopes to include
	 * @param languages the language identifiers in fallback order
	 * @param fullText an optional text filter
	 * @param sortBy an optional sort column
	 * @param orderAscending an optional ascending-order flag
	 * @param pageSize an optional page size
	 * @param pageIndex an optional zero-based page index
	 * @return the matching page of overdue entries
	 * @throws UnsupportedOperationException if no provider handles the widget
	 */
	PagedResult<OverdueDTO> getData(
		String widgetId,
		Collection<Scope> scopes,
		String[] languages,
		Optional<String> fullText,
		Optional<String> sortBy,
		Optional<Boolean> orderAscending,
		Optional<Integer> pageSize,
		Optional<Integer> pageIndex
	);

	/**
	 * Write all overdue entries for a widget as CSV.
	 * @param widgetId the widget identifier
	 * @param os the destination stream
	 * @param scopes the scopes to include
	 * @param languages the language identifiers in fallback order
	 * @throws IOException if the CSV cannot be written
	 * @throws UnsupportedOperationException if no provider handles the widget
	 */
	void export(
		String widgetId,
		OutputStream os,
		Collection<Scope> scopes,
		String[] languages
	) throws IOException;

	/**
	 * Get the export filename supplied by a widget's provider.
	 * @param widgetId the widget identifier
	 * @return the export filename
	 * @throws UnsupportedOperationException if no provider handles the widget
	 */
	String getExportFilename(String widgetId);
}
