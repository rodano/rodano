package ch.rodano.core.services.bll.widget.workflow;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.Optional;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.configuration.model.reports.WorkflowWidget;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.workflow.WorkflowStatusInfo;

public interface WorkflowWidgetService {

	/**
	 * Get workflow statuses matching a widget's configuration and scope selection.
	 * @param widget the workflow widget configuration
	 * @param scopes the scopes to include
	 * @param languages the language identifiers in fallback order
	 * @param fullText an optional text filter
	 * @param sortBy an optional sort column
	 * @param orderAscending an optional ascending-order flag
	 * @param pageSize an optional page size
	 * @param pageIndex an optional zero-based page index
	 * @return the matching page of workflow status information
	 */
	PagedResult<WorkflowStatusInfo> getData(
		WorkflowWidget widget,
		Collection<Scope> scopes,
		String[] languages,
		Optional<String> fullText,
		Optional<String> sortBy,
		Optional<Boolean> orderAscending,
		Optional<Integer> pageSize,
		Optional<Integer> pageIndex
	);

	/**
	 * Write workflow statuses matching a widget and scope selection as CSV.
	 * @param out the destination stream
	 * @param widget the workflow widget configuration
	 * @param scopes the scopes to include
	 * @param languages the language identifiers in fallback order
	 * @throws IOException if the CSV cannot be written
	 */
	void getExport(OutputStream out, WorkflowWidget widget, Collection<Scope> scopes, String[] languages) throws IOException;
}
