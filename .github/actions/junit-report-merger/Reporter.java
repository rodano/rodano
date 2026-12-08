import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLEventFactory;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLEventWriter;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.events.Attribute;
import javax.xml.stream.events.StartElement;
import javax.xml.stream.events.XMLEvent;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

public class Reporter {
	private static final Path POM_FILE = Path.of("pom.xml");
	private static final Path SUREFIRE_REPORTS_DIR = Path.of("target", "surefire-reports");
	private static final Path RESULT_FILE = Path.of("test-output", "results.xml");
	//written by the RequirementsListener of the tests, one file per test class
	private static final Path REQUIREMENTS_DIR = Path.of("target", "test-requirements");

	private static final String TESTSUITE = "testsuite";
	//unexpected exceptions are reported as errors, failed assertions as failures
	private static final Set<String> FAILURE_ELEMENTS = Set.of("failure", "error");
	private static final String TESTCASE = "testcase";
	private static final String REQUIREMENT = "requirement";
	private static final Set<String> COPIED_ELEMENTS = Set.of(TESTSUITE, TESTCASE, "failure", "error", "skipped");

	private static final XMLInputFactory INPUT_FACTORY = createInputFactory();
	private static final XMLEventFactory EVENT_FACTORY = XMLEventFactory.newInstance();

	private record Report(List<XMLEvent> events, BigDecimal time, int tests, int failures, int errors, int skipped) {}

	private record TestCase(String description, List<String> requirements) {}

	public static void main(final String[] args) throws IOException, XMLStreamException, ParserConfigurationException, SAXException {
		final List<Report> reports = readReports(SUREFIRE_REPORTS_DIR);
		Files.createDirectories(RESULT_FILE.getParent());
		writeReport(RESULT_FILE, readProjectName(POM_FILE), reports);
		System.out.println("XML report generated: " + RESULT_FILE.toAbsolutePath());
	}

	private static XMLInputFactory createInputFactory() {
		final XMLInputFactory factory = XMLInputFactory.newInstance();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		//keep failure stack traces in a single event even when they contain entities
		factory.setProperty(XMLInputFactory.IS_COALESCING, true);
		return factory;
	}

	//the merged report is used as release evidence, so any missing or unreadable report must fail the merge instead of being silently omitted
	private static List<Report> readReports(final Path folder) throws IOException {
		if(!Files.isDirectory(folder)) {
			throw new IllegalStateException("Missing test reports folder %s".formatted(folder));
		}
		final List<Path> files;
		try(Stream<Path> paths = Files.list(folder)) {
			files = paths.filter(path -> path.getFileName().toString().endsWith(".xml")).sorted().toList();
		}
		if(files.isEmpty()) {
			throw new IllegalStateException("No test report in folder %s".formatted(folder));
		}
		final List<Report> reports = new ArrayList<>();
		for(final Path file : files) {
			try {
				reports.add(readReport(file));
			}
			catch(final IOException | XMLStreamException | NumberFormatException e) {
				throw new IllegalStateException("Unable to read test report %s".formatted(file), e);
			}
		}
		return reports;
	}

	private static Report readReport(final Path file) throws IOException, XMLStreamException {
		//Surefire names its reports after the test class, whereas the test suite is named after the display name of the class
		final String className = file.getFileName().toString().replaceFirst("^TEST-", "").replaceFirst("\\.xml$", "");
		final Map<String, TestCase> testCases = readTestCases(REQUIREMENTS_DIR.resolve(className + ".xml"));
		final List<XMLEvent> events = new ArrayList<>();
		BigDecimal time = BigDecimal.ZERO;
		int tests = 0;
		int failures = 0;
		int errors = 0;
		int skipped = 0;
		boolean inResultDetail = false;

		try(InputStream input = Files.newInputStream(file)) {
			final XMLEventReader reader = INPUT_FACTORY.createXMLEventReader(input);
			try {
				while(reader.hasNext()) {
					final XMLEvent event = reader.nextEvent();
					if(event.isStartElement()) {
						final StartElement element = event.asStartElement();
						final String name = element.getName().getLocalPart();
						if(TESTSUITE.equals(name)) {
							time = time.add(new BigDecimal(getAttribute(element, "time", "0")));
							tests += Integer.parseInt(getAttribute(element, "tests", "0"));
							failures += Integer.parseInt(getAttribute(element, "failures", "0"));
							errors += Integer.parseInt(getAttribute(element, "errors", "0"));
							skipped += Integer.parseInt(getAttribute(element, "skipped", "0"));
						}
						if(TESTCASE.equals(name)) {
							events.addAll(enrichTestCase(element, testCases.get(getAttribute(element, "name", ""))));
						}
						else if(COPIED_ELEMENTS.contains(name)) {
							events.add(event);
							inResultDetail = FAILURE_ELEMENTS.contains(name) || "skipped".equals(name);
						}
					}
					else if(event.isEndElement()) {
						final String name = event.asEndElement().getName().getLocalPart();
						if(COPIED_ELEMENTS.contains(name)) {
							events.add(event);
							inResultDetail = false;
						}
					}
					else if(inResultDetail && event.isCharacters()) {
						events.add(event);
					}
				}
			}
			finally {
				reader.close();
			}
		}
		return new Report(events, time, tests, failures, errors, skipped);
	}

	private static Map<String, TestCase> readTestCases(final Path file) throws IOException, XMLStreamException {
		final Map<String, TestCase> testCases = new HashMap<>();
		if(!Files.isRegularFile(file)) {
			return testCases;
		}
		try(InputStream input = Files.newInputStream(file)) {
			final XMLEventReader reader = INPUT_FACTORY.createXMLEventReader(input);
			try {
				List<String> requirements = null;
				while(reader.hasNext()) {
					final XMLEvent event = reader.nextEvent();
					if(event.isStartElement()) {
						final StartElement element = event.asStartElement();
						final String name = element.getName().getLocalPart();
						if(TESTCASE.equals(name)) {
							requirements = new ArrayList<>();
							testCases.put(getAttribute(element, "name", ""), new TestCase(getAttribute(element, "description", ""), requirements));
						}
						else if(REQUIREMENT.equals(name) && requirements != null) {
							requirements.add(getAttribute(element, "name", ""));
						}
					}
				}
			}
			finally {
				reader.close();
			}
		}
		return testCases;
	}

	private static List<XMLEvent> enrichTestCase(final StartElement element, final TestCase testCase) {
		if(testCase == null) {
			return List.of(element);
		}
		final List<Attribute> attributes = new ArrayList<>();
		for(final Iterator<Attribute> iterator = element.getAttributes(); iterator.hasNext();) {
			attributes.add(iterator.next());
		}
		if(!testCase.description().isEmpty()) {
			attributes.add(EVENT_FACTORY.createAttribute("description", testCase.description()));
		}
		final List<XMLEvent> events = new ArrayList<>();
		events.add(EVENT_FACTORY.createStartElement(element.getName(), attributes.iterator(), null));
		for(final String requirement : testCase.requirements()) {
			events.add(EVENT_FACTORY.createStartElement("", "", REQUIREMENT, List.of(EVENT_FACTORY.createAttribute("name", requirement)).iterator(), null));
			events.add(EVENT_FACTORY.createEndElement("", "", REQUIREMENT));
		}
		return events;
	}

	private static String getAttribute(final StartElement element, final String name, final String defaultValue) {
		final Attribute attribute = element.getAttributeByName(new QName(name));
		return attribute != null ? attribute.getValue() : defaultValue;
	}

	private static void writeReport(final Path file, final String name, final List<Report> reports) throws IOException, XMLStreamException {
		final BigDecimal time = reports.stream().map(Report::time).reduce(BigDecimal.ZERO, BigDecimal::add);
		final int tests = reports.stream().mapToInt(Report::tests).sum();
		final int failures = reports.stream().mapToInt(Report::failures).sum();
		final int errors = reports.stream().mapToInt(Report::errors).sum();
		final int skipped = reports.stream().mapToInt(Report::skipped).sum();
		final XMLEvent endLine = EVENT_FACTORY.createSpace("\n");

		try(OutputStream output = Files.newOutputStream(file)) {
			final XMLEventWriter writer = XMLOutputFactory.newInstance().createXMLEventWriter(output, "UTF-8");
			try {
				writer.add(EVENT_FACTORY.createStartDocument("UTF-8"));
				writer.add(endLine);

				//wrap all test suites in a single root element
				writer.add(EVENT_FACTORY.createStartElement("", "", "testsuites"));
				writer.add(EVENT_FACTORY.createAttribute("name", name));
				writer.add(EVENT_FACTORY.createAttribute("time", time.stripTrailingZeros().toPlainString()));
				writer.add(EVENT_FACTORY.createAttribute("tests", String.valueOf(tests)));
				writer.add(EVENT_FACTORY.createAttribute("failures", String.valueOf(failures)));
				writer.add(EVENT_FACTORY.createAttribute("errors", String.valueOf(errors)));
				writer.add(EVENT_FACTORY.createAttribute("skipped", String.valueOf(skipped)));
				writer.add(EVENT_FACTORY.createAttribute("timestamp", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()));
				writer.add(endLine);

				for(final Report report : reports) {
					for(final XMLEvent event : report.events()) {
						writer.add(event);
						if(event.isEndElement()) {
							writer.add(endLine);
						}
					}
				}

				writer.add(EVENT_FACTORY.createEndElement("", "", "testsuites"));
				writer.add(endLine);
				writer.add(EVENT_FACTORY.createEndDocument());
			}
			finally {
				writer.close();
			}
		}
	}

	private static String readProjectName(final Path pom) throws ParserConfigurationException, IOException, SAXException {
		final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		final Element project = factory.newDocumentBuilder().parse(pom.toFile()).getDocumentElement();
		return getChildText(project, "name");
	}

	private static String getChildText(final Element parent, final String name) {
		for(Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
			if(child instanceof final Element element && name.equals(element.getTagName())) {
				return element.getTextContent();
			}
		}
		throw new IllegalArgumentException("Missing element %s in %s".formatted(name, POM_FILE));
	}
}
