import assert from 'node:assert/strict';
import test from 'node:test';

import {buildTraceabilityMatrix} from '../traceability.js';
import {processPage, RequirementCollection} from '../requirements.js';

function requirement(name) {
	return {
		name,
		statement: `${name} behavior`,
		page: {url: '/specifications/', title: 'Specifications'},
		section: {id: 'features', title: 'Features'},
		regulations: []
	};
}

function testCase(name, requirements, outcome = '') {
	const tags = requirements.map(requirementName => `<requirement name="${requirementName}"/>`).join('');
	return `<testcase classname="ExampleTest" name="${name}">${tags}${outcome}</testcase>`;
}

function report(...testCases) {
	return `<testsuites name="Test reports"><testsuite name="Example suite">${testCases.join('')}</testsuite></testsuites>`;
}

function reports(backend) {
	return {'backend': backend, 'configurator': report(), 'main-frontend': report()};
}

test('traceability matrix', async t => {
	await t.test('retains the specification regulatory references and exact requirement link', () => {
		const collection = new RequirementCollection();
		collection.add(processPage([
			{tag: 'h1', content: ['Specifications']},
			{tag: 'p', attrs: {'data-requirement-id': 'AUDIT_TRAIL', 'data-regulation': 'us-electronic-records-audit-trail eu-gmp-audit-trail'}, content: ['Changes are recorded.']}
		], '/specifications/'));
		collection.check();
		const matrix = buildTraceabilityMatrix({requirements: collection.requirements}, {
			'backend': report(testCase('records changes', ['AUDIT_TRAIL'])),
			'configurator': report(),
			'main-frontend': report()
		});
		const [requirement] = matrix.requirements;
		assert.deepEqual(requirement.regulations.map(({id, regulation, clause}) => [id, regulation, clause]), [
			['us-electronic-records-audit-trail', '21 CFR Part 11', '§11.10(e)'],
			['eu-gmp-audit-trail', 'EU GMP Annex 11', '§9']
		]);
		assert.deepEqual(requirement.regulations, collection.requirements[0].regulations);
		assert.equal(requirement.statement, 'Changes are recorded.');
		assert.equal(requirement.specification.url, '/specifications/#AUDIT_TRAIL');
		assert.equal(requirement.status, 'passed');
	});

	await t.test('rejects inventory citations without stable reference metadata', () => {
		const inventory = {requirements: [{...requirement('AUDIT_TRAIL'), regulations: ['Annex 11 §9']}]};
		assert.throws(() => buildTraceabilityMatrix(inventory, {}), /Requirement "AUDIT_TRAIL" has invalid regulatory references. Rebuild the documentation inventory/);
	});

	await t.test('aggregates passed, failed, skipped, mixed and unverified evidence', () => {
		const inventory = {requirements: ['PASS', 'FAIL', 'SKIPPED', 'MIXED', 'NONE'].map(requirement)};
		const matrix = buildTraceabilityMatrix(inventory, {
			'backend': report(
				testCase('passes', ['PASS']),
				testCase('fails', ['FAIL'], '<failure message="assertion failed"/>'),
				testCase('skipped', ['SKIPPED'], '<skipped/>'),
				testCase('passes one check', ['MIXED'])
			),
			'configurator': report(
				testCase('passes after failure', ['FAIL']),
				testCase('skipped check', ['MIXED'], '<skipped/>')
			),
			'main-frontend': report()
		});
		const status = Object.fromEntries(matrix.requirements.map(item => [item.name, item.status]));
		assert.deepEqual(status, {PASS: 'passed', FAIL: 'failed', SKIPPED: 'skipped', MIXED: 'incomplete', NONE: 'no evidence'});
		assert.equal(matrix.requirements.find(item => item.name === 'FAIL').components.backend.tests[0].status, 'failed');
		assert.equal(matrix.requirements.find(item => item.name === 'MIXED').components.configurator.status, 'skipped');
	});

	await t.test('requires every component report before aggregating evidence', () => {
		assert.throws(() => buildTraceabilityMatrix({requirements: [requirement('FEATURE')]}, {
			backend: report(testCase('verifies feature', ['FEATURE']))
		}), /Missing JUnit reports: configurator, main-frontend\. Run .* tests before building/);
	});

	await t.test('rejects a test report that references an unknown requirement', () => {
		assert.throws(
			() => buildTraceabilityMatrix({requirements: [requirement('KNOWN')]}, reports(report(testCase('unknown tag', ['UNKNOWN'])))),
			/Unknown requirement "UNKNOWN" in backend test "unknown tag"/
		);
	});

	await t.test('decodes escaped JUnit attributes and retains test details', () => {
		const inventory = {requirements: [requirement('FEATURE')]};
		const xml = '<testsuites name="report &amp; tests"><testsuite name="Suite &quot;one&quot;"><testcase classname="ExampleTest" name="works &quot;well&quot;" description="A &gt; B &amp; C &#39;D&#x27;"><requirement name="FEATURE"/></testcase></testsuite></testsuites>';
		const matrix = buildTraceabilityMatrix(inventory, {'backend': xml, 'configurator': report(), 'main-frontend': report()});
		const [reportedTest] = matrix.requirements[0].components.backend.tests;
		assert.deepEqual(
			{suite: reportedTest.suite, classname: reportedTest.classname, name: reportedTest.name, description: reportedTest.description},
			{suite: 'Suite "one"', classname: 'ExampleTest', name: 'works "well"', description: 'A > B & C \'D\''}
		);
	});

	await t.test('rejects malformed JUnit XML', () => {
		assert.throws(
			() => buildTraceabilityMatrix({requirements: [requirement('FEATURE')]}, reports('<testsuites><testsuite></testsuites>')),
			/Invalid backend JUnit report:.*unexpected close tag/
		);
	});

	await t.test('reads a single root suite, nested suites, duplicate tags and error elements', () => {
		const xml = `<testsuite name="Root"><testsuite name="Nested">${testCase('error', ['FEATURE', 'FEATURE'], '<error><![CDATA[<broken>]]></error>')}</testsuite></testsuite>`;
		const matrix = buildTraceabilityMatrix({requirements: [requirement('FEATURE')]}, reports(xml));
		const [feature] = matrix.requirements;
		assert.equal(feature.status, 'failed');
		assert.equal(feature.components.backend.tests.length, 1);
		assert.equal(feature.components.backend.tests[0].suite, 'Nested');
	});

	await t.test('rejects well-formed XML that is not a JUnit report', () => {
		assert.throws(() => buildTraceabilityMatrix({requirements: []}, reports('<html/>')), /Expected a single JUnit testsuite root in backend JUnit report/);
	});

	await t.test('retains requirements without evidence when a report contains no tests', () => {
		const matrix = buildTraceabilityMatrix({requirements: [requirement('FEATURE')]}, reports('<testsuite/>'));
		assert.equal(matrix.requirements[0].status, 'no evidence');
	});

	await t.test('rejects reports with multiple root suites', () => {
		assert.throws(() => buildTraceabilityMatrix({requirements: []}, reports('<testsuite/><testsuite/>')), /Invalid backend JUnit report:.*only one root/);
	});

	await t.test('rejects malformed attribute entities instead of reporting passing evidence', () => {
		for(const name of ['A & B', '&unknown;', '&#0;']) {
			const xml = `<testsuite><testcase name="${name}"><requirement name="FEATURE"/></testcase></testsuite>`;
			assert.throws(() => buildTraceabilityMatrix({requirements: [requirement('FEATURE')]}, reports(xml)), /Invalid backend JUnit report/);
		}
	});

	await t.test('rejects duplicate requirement names in the inventory', () => {
		assert.throws(
			() => buildTraceabilityMatrix({requirements: [requirement('FEATURE'), requirement('FEATURE')]}, {}),
			/Invalid or duplicate inventory requirement "FEATURE"/
		);
	});
});
