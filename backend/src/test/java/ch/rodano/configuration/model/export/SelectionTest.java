package ch.rodano.configuration.model.export;

import java.io.IOException;
import java.util.List;

import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Document;

import ch.rodano.configuration.model.common.Entity;
import ch.rodano.core.services.bll.study.StudyService;
import ch.rodano.test.SpringTestConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringTestConfiguration
public class SelectionTest {
	@Autowired
	private StudyService studyService;

	@AfterEach
	public void reloadStudy() throws IOException {
		studyService.reload();
	}

	private SelectionNode select(final Entity entity, final String id, final SelectionNode... children) {
		final var node = new SelectionNode();
		node.setNodeEntity(entity);
		node.setNodeId(id);
		node.setSelections(List.of(children));
		return node;
	}

	private String evaluate(final Document document, final String expression) throws Exception {
		return XPathFactory.newInstance().newXPath().evaluate(expression, document);
	}

	@Test
	@DisplayName("Empty selections export study metadata without scope models")
	public void exportsStudyWithoutSelections() throws Exception {
		final var study = studyService.getStudy();
		study.setSelections(List.of());
		final var document = Selection.getExportForXml(study, "en");
		assertEquals(study.getId(), document.getDocumentElement().getAttribute("id"));
		assertEquals("0", evaluate(document, "count(/*/scopeModels/scopeModel)"));
	}

	@Test
	@DisplayName("Selected events, forms and layouts are exported with fields and a deduplicated form matrix")
	public void exportsSelectedHierarchy() throws Exception {
		final var study = studyService.getStudy();
		study.setSelections(List.of(select(Entity.SCOPE_MODEL, "PATIENT",
			select(Entity.EVENT_MODEL, "BASELINE", select(Entity.FORM_MODEL, "EDSS", select(Entity.LAYOUT, "MAIN_LAYOUT"))),
			select(Entity.EVENT_MODEL, "VISIT_6", select(Entity.FORM_MODEL, "EDSS", select(Entity.LAYOUT, "MAIN_LAYOUT"))))));
		final var document = Selection.getExportForXml(study, "en");
		assertEquals("1", evaluate(document, "count(/*/scopeModels/scopeModel)"));
		assertEquals("PATIENT", evaluate(document, "string(/*/scopeModels/scopeModel/@id)"));
		assertEquals("2", evaluate(document, "count(//eventModel)"));
		assertEquals("2", evaluate(document, "count(//eventModel/formModels/formModel[@id='EDSS'])"));
		assertEquals("0", evaluate(document, "count(//formModels/formModel[@id!='EDSS'])"));
		assertEquals("2", evaluate(document, "count(//layouts/layout[@id='MAIN_LAYOUT'])"));
		assertEquals("1", evaluate(document, "count(//page_matrix[@id='EDSS'])"));
		assertEquals(study.getFormModel("EDSS").getLocalizedShortname("en"), evaluate(document, "string(//page_matrix/@shortname)"));
		final var field = study.getDatasetModel("VISIT_DOCUMENTATION").getFieldModel("EDSS_SCORE");
		assertEquals(field.getLocalizedLabel("en"), evaluate(document, "string((//formModel/fieldModel[@id='EDSS_SCORE']/label)[1])"));
		assertEquals(Integer.toString(field.getPossibleValues().size()), evaluate(document, "string(count((//formModel/fieldModel[@id='EDSS_SCORE'])[1]/possibleValues/possibleValue))"));
	}

	@Test
	@DisplayName("Selected repeatable layouts include dataset labels and date validation metadata")
	public void exportsRepeatableLayoutMetadata() throws Exception {
		final var study = studyService.getStudy();
		study.setSelections(List.of(select(Entity.SCOPE_MODEL, "PATIENT",
			select(Entity.EVENT_MODEL, "VISIT_6", select(Entity.FORM_MODEL, "RELAPSES", select(Entity.LAYOUT, "RELAPSES_GRID"))))));
		final var document = Selection.getExportForXml(study, "en");
		assertEquals("true", evaluate(document, "string(//layout/repeatable)"));
		assertEquals(study.getDatasetModel("RELAPSES_GRID").getLocalizedShortname("en"), evaluate(document, "string(//layout/addLabel)"));
		assertEquals("0", evaluate(document, "count(//layouts/layout[@id!='RELAPSES_GRID'])"));
		assertEquals("1", evaluate(document, "count(//formModel/fieldModel[@id='RLP_START_DATE']/validators/validator[@id='NOT_IN_THE_FUTURE'])"));
		assertEquals("1", evaluate(document, "count(//formModel/fieldModel[@id='RLP_START_DATE']/validators/validator[@id='NOT_BEFORE_1900'])"));
		assertEquals("RELAPSES_GRID", evaluate(document, "string((//layout/lines/line/cell/datasetModelId)[1])"));
	}
}
