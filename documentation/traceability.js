import {mkdir, readFile, writeFile} from 'node:fs/promises';
import {dirname, join, resolve} from 'node:path';
import {SaxesParser} from 'saxes';
import {escapeHtml, renderRegulatoryReferences} from './requirements.js';

export const TEST_REPORTS = {
	'backend': '../backend/test-output/results.xml',
	'configurator': '../frontends/configurator/test-output/results.xml',
	'main-frontend': '../frontends/main/test-output/results.xml'
};

export const TEST_COMPONENTS = Object.keys(TEST_REPORTS);

export async function readTestReports(directory) {
	return Object.fromEntries(await Promise.all(Object.entries(TEST_REPORTS).map(async([component, relativePath]) => {
		const file = resolve(directory, relativePath);
		try {
			return [component, await readFile(file, 'utf8')];
		}
		catch(error) {
			if(error.code === 'ENOENT') {
				throw new Error(`Missing ${component} JUnit report: ${file}. Run the backend, Configurator and main frontend tests before building the documentation. See documentation/README.md for the commands.`, {cause: error});
			}
			throw error;
		}
	})));
}

const REQUIREMENT_PATTERN = /^[A-Z][A-Z0-9_]*$/;

function collectTestCases(node, suiteName, callback) {
	const currentSuite = node.name === 'testsuite' ? node.attributes.name ?? 'testsuite' : suiteName;
	if(node.name === 'testcase') {
		callback(node, currentSuite);
	}
	node.children.forEach(child => collectTestCases(child, currentSuite, callback));
}

function parseJUnitReport(xml, component, knownRequirements) {
	const document = {children: []};
	const stack = [document];
	const parser = new SaxesParser();
	parser.on('error', error => {
		throw new Error(`Invalid ${component} JUnit report: ${error.message}`, {cause: error});
	});
	parser.on('opentag', ({name, attributes}) => {
		const node = {name, attributes, children: []};
		stack.at(-1).children.push(node);
		stack.push(node);
	});
	parser.on('closetag', () => stack.pop());
	parser.write(xml).close();
	const [root] = document.children;
	if(!['testsuite', 'testsuites'].includes(root.name)) {
		throw new Error(`Expected a single JUnit testsuite root in ${component} JUnit report`);
	}
	const testsByRequirement = new Map();
	collectTestCases(root, root.attributes.name ?? component, (testCase, suite) => {
		const name = testCase.attributes.name;
		if(!name) {
			throw new Error(`A testcase in the ${component} JUnit report has no name`);
		}
		const resultElements = testCase.children.map(child => child.name);
		const status = resultElements.some(element => element === 'failure' || element === 'error') ? 'failed' : resultElements.includes('skipped') ? 'skipped' : 'passed';
		const test = {
			suite,
			classname: testCase.attributes.classname ?? suite,
			name,
			description: testCase.attributes.description ?? '',
			status
		};
		const requirementNames = new Set(testCase.children.filter(child => child.name === 'requirement').map(child => child.attributes.name));
		for(const requirementName of requirementNames) {
			if(!requirementName) {
				throw new Error(`Test "${name}" in the ${component} JUnit report has a requirement without a name`);
			}
			if(!knownRequirements.has(requirementName)) {
				throw new Error(`Unknown requirement "${requirementName}" in ${component} test "${name}"`);
			}
			if(!testsByRequirement.has(requirementName)) {
				testsByRequirement.set(requirementName, []);
			}
			testsByRequirement.get(requirementName).push(test);
		}
	});
	return testsByRequirement;
}

function summarize(tests) {
	if(tests.length === 0) {
		return 'no evidence';
	}
	if(tests.some(test => test.status === 'failed')) {
		return 'failed';
	}
	if(tests.every(test => test.status === 'skipped')) {
		return 'skipped';
	}
	if(tests.some(test => test.status === 'skipped')) {
		return 'incomplete';
	}
	return 'passed';
}

export function buildTraceabilityMatrix(inventory, reports) {
	if(!Array.isArray(inventory.requirements)) {
		throw new Error('The requirements inventory must contain a requirements array');
	}
	const definitions = new Map();
	for(const requirement of inventory.requirements) {
		if(!REQUIREMENT_PATTERN.test(requirement.name) || definitions.has(requirement.name)) {
			throw new Error(`Invalid or duplicate inventory requirement "${requirement.name}"`);
		}
		definitions.set(requirement.name, requirement);
	}
	for(const component of Object.keys(reports)) {
		if(!TEST_COMPONENTS.includes(component)) {
			throw new Error(`Unknown test report component "${component}"`);
		}
	}
	for(const requirement of inventory.requirements) {
		if(!requirement.page?.url || !requirement.page.title || typeof requirement.statement !== 'string') {
			throw new Error(`Requirement "${requirement.name}" is missing inventory details`);
		}
		if(!Array.isArray(requirement.regulations) || requirement.regulations.some(reference => !reference?.id || !reference.regulationId || !reference.regulation || !reference.title || !reference.url)) {
			throw new Error(`Requirement "${requirement.name}" has invalid regulatory references. Rebuild the documentation inventory.`);
		}
	}

	const missing = TEST_COMPONENTS.filter(component => reports[component] === undefined || reports[component] === null);
	if(missing.length > 0) {
		throw new Error(`Missing JUnit reports: ${missing.join(', ')}. Run the backend, Configurator and main frontend tests before building the documentation.`);
	}
	const knownRequirements = new Set(definitions.keys());
	const parsedReports = Object.fromEntries(TEST_COMPONENTS.map(component => [
		component,
		parseJUnitReport(reports[component], component, knownRequirements)
	]));

	return {
		schemaVersion: 1,
		requirements: inventory.requirements.map(requirement => {
			const components = Object.fromEntries(TEST_COMPONENTS.map(component => {
				const report = parsedReports[component];
				const tests = report.get(requirement.name) ?? [];
				return [component, {status: summarize(tests), tests}];
			}));
			const allTests = Object.values(components).flatMap(component => component.tests);
			const status = summarize(allTests);
			return {
				name: requirement.name,
				statement: requirement.statement,
				specification: {
					url: `${requirement.page.url}#${requirement.name}`,
					pageTitle: requirement.page.title,
					section: requirement.section
				},
				regulations: requirement.regulations,
				components,
				status
			};
		})
	};
}

function fillRequirementInventory(tree, inventory) {
	const rows = inventory.requirements.map(requirement => `<tr>
		<td><a href="${escapeHtml(requirement.page.url)}#${escapeHtml(requirement.name)}"><code>${escapeHtml(requirement.name)}</code></a></td>
		<td>${escapeHtml(requirement.statement)}</td>
		<td><a href="${escapeHtml(requirement.page.url)}${requirement.section?.id ? `#${escapeHtml(requirement.section.id)}` : ''}">${escapeHtml(requirement.section?.title || requirement.page.title)}</a></td>
		<td>${requirement.regulations.length > 0 ? tree.render(renderRegulatoryReferences(requirement.regulations)) : '—'}</td>
	</tr>`).join('\n');
	let hasInventory = false;
	let hasCount = false;
	tree.walk(node => {
		if(node.attrs?.['data-requirement-inventory'] !== undefined) {
			node.content = [rows];
			hasInventory = true;
		}
		if(node.attrs?.['data-requirement-count'] !== undefined) {
			node.content = [String(inventory.requirements.length)];
			hasCount = true;
		}
		return node;
	});
	if(!hasInventory || !hasCount) {
		throw new Error('The requirement inventory page must contain its table and count placeholders');
	}
}

export async function writeTraceabilityMatrix(collection, reports) {
	const matrix = buildTraceabilityMatrix({requirements: collection.requirements}, reports);
	const page = collection.pages.find(page => page.url === '/traceability-matrix/');
	if(!page) {
		throw new Error('The traceability matrix page is missing');
	}
	const labels = {'backend': 'Backend', 'configurator': 'Configurator', 'main-frontend': 'Main frontend'};
	const rows = matrix.requirements.map(requirement => {
		const evidence = Object.entries(requirement.components)
			.filter(([, {tests}]) => tests.length > 0)
			.map(([component, {status, tests}]) => {
				const items = tests.map(test => {
					const suite = test.suite === test.classname ? test.suite : `${test.suite} / ${test.classname}`;
					return `<li>${escapeHtml(suite)}: ${escapeHtml(test.name)}${test.description ? ` — ${escapeHtml(test.description)}` : ''} <strong>(${test.status})</strong></li>`;
				}).join('');
				return `<p><strong>${labels[component]}: ${status}</strong></p><ul>${items}</ul>`;
			}).join('');
		return `<tr>
			<th scope="row"><a href="${escapeHtml(requirement.specification.url)}"><code>${escapeHtml(requirement.name)}</code></a><p>${escapeHtml(requirement.statement)}</p></th>
			<td>${requirement.status}</td>
			<td>${evidence || '—'}</td>
			<td>${requirement.regulations.length > 0 ? page.tree.render(renderRegulatoryReferences(requirement.regulations)) : '—'}</td>
		</tr>`;
	}).join('\n');
	let hasMatrix = false;
	page.tree.walk(node => {
		if(node.attrs?.['data-traceability-matrix'] !== undefined) {
			node.content = [rows];
			hasMatrix = true;
		}
		return node;
	});
	if(!hasMatrix) {
		throw new Error('The traceability matrix page must contain its table placeholder');
	}
	await writeFile(page.outputPath, page.tree.render(page.tree), 'utf8');
}

export async function writeRequirementInventory(collection, outputDirectory) {
	const inventory = {
		schemaVersion: 1,
		requirements: collection.requirements,
		regulatoryMappings: collection.regulatoryMappings
	};
	const page = collection.pages.find(page => page.url === '/requirements/');
	if(!page) {
		throw new Error('The requirement inventory page is missing');
	}
	fillRequirementInventory(page.tree, inventory);
	const jsonFile = join(outputDirectory, 'test-output', 'requirements.json');
	await mkdir(dirname(jsonFile), {recursive: true});
	await Promise.all([
		writeFile(jsonFile, `${JSON.stringify(inventory, null, 2)}\n`, 'utf8'),
		writeFile(page.outputPath, page.tree.render(page.tree), 'utf8')
	]);
	return inventory;
}
