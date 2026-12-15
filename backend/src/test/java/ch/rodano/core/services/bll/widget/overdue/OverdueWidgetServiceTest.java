package ch.rodano.core.services.bll.widget.overdue;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.opencsv.CSVReader;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.dto.widget.overdue.OverdueDTO;
import ch.rodano.configuration.model.scope.ScopeModel;
import ch.rodano.configuration.model.study.Study;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.services.bll.study.StudyService;
import ch.rodano.core.utils.UtilsService;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class OverdueWidgetServiceTest {
	private StudyService studyService;
	private OverdueProvider provider;
	private OverdueWidgetService service;

	@BeforeEach
	public void setupProviders() {
		studyService = mock(StudyService.class);
		provider = mock(OverdueProvider.class);
		when(provider.getWidgetId()).thenReturn("OVERDUE_TEST");
		service = new OverdueWidgetServiceImpl(studyService, List.of(provider));
	}

	private void configureStudyLabels() {
		final var study = mock(Study.class);
		final var leaf = mock(ScopeModel.class);
		final var parent = mock(ScopeModel.class);
		when(studyService.getStudy()).thenReturn(study);
		when(study.getLeafScopeModel()).thenReturn(leaf);
		when(leaf.getDefaultParent()).thenReturn(parent);
		when(parent.getDefaultLocalizedShortname()).thenReturn("Parent scope");
		when(leaf.getDefaultLocalizedShortname()).thenReturn("Leaf scope");
		when(provider.getExportOverdueColumnName()).thenReturn("Last action");
	}

	@Test
	@DisplayName("Overdue data requests preserve provider paging, search filters and sort parameters")
	public void delegatesDataRequests() {
		final var scope = new Scope();
		final var scopes = List.of(scope);
		final var fullText = Optional.of("scope search");
		final var sortBy = Optional.of("scopeCode");
		final var ascending = Optional.of(false);
		final var pageSize = Optional.of(10);
		final var pageIndex = Optional.of(2);
		final var result = new PagedResult<OverdueDTO>(List.of(), 10, 2, 25);
		when(provider.getData(scopes, fullText, sortBy, ascending, pageSize, pageIndex)).thenReturn(result);
		assertSame(result, service.getData("OVERDUE_TEST", scopes, new String[] { "en" }, fullText, sortBy, ascending, pageSize, pageIndex));
		verify(provider).getData(scopes, fullText, sortBy, ascending, pageSize, pageIndex);
		assertEquals(25, result.getPaging().total());
		when(provider.getExportFilename()).thenReturn("overdue.csv");
		assertEquals("overdue.csv", service.getExportFilename("OVERDUE_TEST"));
		verifyNoInteractions(studyService);
	}

	@Test
	@DisplayName("Overdue CSV exports format scope codes, last dates and overdue counts and mark missing values")
	public void exportsOverdueValues() throws Exception {
		configureStudyLabels();
		final var date = ZonedDateTime.parse("2020-06-15T12:00:00Z");
		final var dated = new OverdueDTO("PARENT", 1L, "Parent, one", "LEAF", 2L, "Leaf one", 3L, date, 5L);
		final var missing = new OverdueDTO("PARENT", 1L, "Parent, one", "LEAF", 4L, "Leaf two", null, null, null);
		final var scopes = List.of(new Scope());
		when(provider.getExport(scopes)).thenReturn(List.of(dated, missing));
		final var output = new ByteArrayOutputStream();
		service.export("OVERDUE_TEST", output, scopes, new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals(3, rows.size());
			assertArrayEquals(new String[] { "Parent scope", "Leaf scope", "Last action", "Days overdue" }, rows.getFirst());
			assertArrayEquals(new String[] { "Parent, one", "Leaf one", date.format(UtilsService.HUMAN_READABLE_DATE_TIME), "5" }, rows.get(1));
			assertArrayEquals(new String[] { "Parent, one", "Leaf two", "Has never been performed", "NA" }, rows.get(2));
		}
	}

	@Test
	@DisplayName("Empty overdue exports preserve the CSV header")
	public void exportsEmptyResults() throws Exception {
		configureStudyLabels();
		when(provider.getExport(List.of())).thenReturn(List.of());
		final var output = new ByteArrayOutputStream();
		service.export("OVERDUE_TEST", output, List.of(), new String[] { "en" });
		try(final var reader = new CSVReader(new StringReader(output.toString(StandardCharsets.UTF_8)))) {
			final var rows = reader.readAll();
			assertEquals(1, rows.size());
			assertEquals("Days overdue", rows.getFirst()[3]);
		}
	}

	@Test
	@DisplayName("Unregistered overdue widgets are rejected for data, export and filename requests")
	public void rejectsUnknownWidgets() {
		assertThrows(UnsupportedOperationException.class, () -> service.getData("UNKNOWN", List.of(), new String[] { "en" }, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
		assertThrows(UnsupportedOperationException.class, () -> service.export("UNKNOWN", new ByteArrayOutputStream(), List.of(), new String[] { "en" }));
		assertThrows(UnsupportedOperationException.class, () -> service.getExportFilename("UNKNOWN"));
		verifyNoInteractions(studyService);
	}
}
