import {mkdir, writeFile} from 'node:fs/promises';
import {hostname} from 'node:os';
import {dirname, resolve} from 'node:path';
import type {TestCase, TestModule, Vitest} from 'vitest/node';
import type {Reporter} from 'vitest/reporters';

//requirements are the tags written in UPPER_SNAKE_CASE, other tags are categories
const REQUIREMENT_PATTERN = /^[A-Z][A-Z0-9_]*$/;

interface Options {
	suiteName: string;
	outputFile: string;
}

interface ReportedError {
	message: string;
	name?: string;
	stack?: string;
}

interface Suite {
	xml: string;
	tests: number;
	failures: number;
}

function escapeXml(value: string | number): string {
	return (
		String(value)
			//remove characters that are not allowed in XML 1.0
			//eslint-disable-next-line no-control-regex
			.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]/g, '')
			.replace(/&/g, '&amp;')
			.replace(/"/g, '&quot;')
			.replace(/</g, '&lt;')
			.replace(/>/g, '&gt;')
	);
}

function element(name: string, attributes: Record<string, string | number>, content = ''): string {
	const serializedAttributes = Object.entries(attributes)
		.map(([key, value]) => ` ${key}="${escapeXml(value)}"`)
		.join('');
	return content ? `<${name}${serializedAttributes}>${content}</${name}>` : `<${name}${serializedAttributes}/>`;
}

function seconds(milliseconds: number): number {
	return Math.round(milliseconds) / 1000;
}

function failure(error: ReportedError): string {
	return element('failure', {message: error.message, type: error.name ?? 'Error'}, escapeXml(error.stack ?? ''));
}

function testCaseElement(testCase: TestCase, classname: string): string {
	const result = testCase.result();
	const requirements = testCase.tags.filter(tag => REQUIREMENT_PATTERN.test(tag)).map(tag => element('requirement', {name: tag}));
	let outcome: string[] = [];
	if(result.state === 'failed') {
		outcome = result.errors.map(failure);
	}
	else if(result.state === 'skipped' || result.state === 'pending') {
		outcome = [element('skipped', {})];
	}
	const time = seconds(testCase.diagnostic()?.duration ?? 0);
	return element('testcase', {classname, name: testCase.fullName, time}, [...requirements, ...outcome].join(''));
}

function testSuite(testModule: TestModule, timestamp: string): Suite {
	const name = testModule.relativeModuleId;
	const testCases = Array.from(testModule.children.allTests());
	//errors that prevent tests from running, such as syntax errors or failing hooks, are reported as failed test cases
	const errors = testModule.errors().map(error => element('testcase', {classname: name, name, time: 0}, failure(error)));
	const tests = testCases.length + errors.length;
	const failures = testCases.filter(testCase => testCase.result().state === 'failed').length + errors.length;
	const skipped = testCases.filter(testCase => ['skipped', 'pending'].includes(testCase.result().state)).length;
	const attributes = {
		name,
		timestamp,
		hostname: hostname(),
		tests,
		failures,
		errors: 0,
		skipped,
		time: seconds(testModule.diagnostic().duration)
	};
	const content = [...testCases.map(testCase => testCaseElement(testCase, name)), ...errors].join('');
	return {xml: element('testsuite', attributes, content), tests, failures};
}

/**
 * Writes a JUnit report containing the requirements verified by each test, so the test report can show them.
 * The built-in JUnit reporter does not write the test tags.
 */
export default class JUnitRequirementsReporter implements Reporter {
	private readonly options: Options;
	private root = '';
	private start = new Date();

	constructor(options: Options) {
		this.options = options;
	}

	onInit(vitest: Vitest) {
		this.root = vitest.config.root;
	}

	onTestRunStart() {
		this.start = new Date();
	}

	async onTestRunEnd(testModules: readonly TestModule[]) {
		const timestamp = this.start.toISOString();
		const suites = testModules.map(testModule => testSuite(testModule, timestamp));
		const attributes = {
			name: this.options.suiteName,
			timestamp,
			tests: suites.reduce((total, suite) => total + suite.tests, 0),
			failures: suites.reduce((total, suite) => total + suite.failures, 0),
			errors: 0,
			time: seconds(Date.now() - this.start.getTime())
		};
		const report = element('testsuites', attributes, suites.map(suite => suite.xml).join(''));
		const file = resolve(this.root, this.options.outputFile);
		await mkdir(dirname(file), {recursive: true});
		await writeFile(file, `<?xml version="1.0" encoding="UTF-8"?>\n${report}\n`, 'utf-8');
	}
}
