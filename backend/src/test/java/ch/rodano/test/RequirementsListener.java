package ch.rodano.test;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import org.junit.platform.engine.TestTag;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * Records the display name and the requirements of each test, so the test report can show them.
 * Surefire reports only contain the method names, so this writes one file per test class in target/test-requirements,
 * merged into the test report by the junit-report-merger action.
 * Requirements are the tags written in UPPER_SNAKE_CASE, other tags are categories.
 */
public class RequirementsListener implements TestExecutionListener {
	private static final Pattern REQUIREMENT = Pattern.compile("^[A-Z][A-Z0-9_]*$");
	private static final Path FOLDER = Path.of(System.getProperty("basedir", "."), "target", "test-requirements");

	private record TestCase(String name, String description, List<String> requirements) {}

	@Override
	public void testPlanExecutionFinished(final TestPlan testPlan) {
		final Map<String, List<TestCase>> testCasesByClass = new TreeMap<>();
		for(final var root : testPlan.getRoots()) {
			for(final var test : testPlan.getDescendants(root)) {
				if(test.isTest() && test.getSource().orElse(null) instanceof final MethodSource source) {
					testCasesByClass.computeIfAbsent(source.getClassName(), _ -> new ArrayList<>()).add(createTestCase(testPlan, test, source));
				}
			}
		}
		try {
			Files.createDirectories(FOLDER);
			for(final var entry : testCasesByClass.entrySet()) {
				write(FOLDER.resolve(entry.getKey() + ".xml"), entry.getKey(), entry.getValue());
			}
		}
		catch(final IOException e) {
			throw new UncheckedIOException(e);
		}
		catch(final XMLStreamException e) {
			throw new IllegalStateException(e);
		}
	}

	private static TestCase createTestCase(final TestPlan testPlan, final TestIdentifier test, final MethodSource source) {
		//the invocations of parameterized and repeated tests are named after their parameters or their repetition, so use the name of their method
		final var named = testPlan.getParent(test)
			.filter(parent -> parent.getSource().filter(MethodSource.class::isInstance).isPresent())
			.orElse(test);
		final var displayName = named.getDisplayName();
		//tests without display name are named after their method, which is already the name of the test case
		final var description = displayName.startsWith(source.getMethodName() + "(") ? "" : displayName;
		final var requirements = test.getTags().stream()
			.map(TestTag::getName)
			.filter(tag -> REQUIREMENT.matcher(tag).matches())
			.sorted()
			.toList();
		//Surefire names test cases with their legacy reporting name, without the parentheses of methods without parameters
		final var name = test.getLegacyReportingName().replaceFirst("\\(\\)$", "");
		return new TestCase(name, description, requirements);
	}

	private static void write(final Path file, final String className, final List<TestCase> testCases) throws IOException, XMLStreamException {
		try(OutputStream output = Files.newOutputStream(file)) {
			final XMLStreamWriter writer = XMLOutputFactory.newInstance().createXMLStreamWriter(output, "UTF-8");
			try {
				writer.writeStartDocument("UTF-8", "1.0");
				writer.writeStartElement("testclass");
				writer.writeAttribute("name", className);
				for(final var testCase : testCases) {
					writer.writeStartElement("testcase");
					writer.writeAttribute("name", testCase.name());
					writer.writeAttribute("description", testCase.description());
					for(final var requirement : testCase.requirements()) {
						writer.writeEmptyElement("requirement");
						writer.writeAttribute("name", requirement);
					}
					writer.writeEndElement();
				}
				writer.writeEndElement();
				writer.writeEndDocument();
			}
			finally {
				writer.close();
			}
		}
	}
}
