import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdir, mkdtemp, readFile, rm, writeFile} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import test from 'node:test';
import {Xslt, XmlParser} from 'xslt-processor';

import generatePdf from './generate_pdf.js';

const merger = path.resolve(import.meta.dirname, '../junit-report-merger/Reporter.java');
const stylesheet = await readFile(path.join(import.meta.dirname, 'junit.xsl'), 'utf8');

function render(xml) {
	const parser = new XmlParser();
	return new Xslt().xsltProcess(parser.xmlParse(xml), parser.xmlParse(stylesheet));
}

test('merges and renders skipped tests without treating them as passed', async t => {
	const fixture = await mkdtemp(path.join(tmpdir(), 'rodano-test-report-'));
	t.after(() => rm(fixture, {recursive: true, force: true}));
	await Promise.all([
		mkdir(path.join(fixture, 'target/surefire-reports'), {recursive: true}),
		mkdir(path.join(fixture, 'target/test-requirements'), {recursive: true})
	]);
	await Promise.all([
		writeFile(path.join(fixture, 'pom.xml'), '<project><name>Test report</name></project>'),
		writeFile(path.join(fixture, 'target/surefire-reports/TEST-example.Mixed.xml'), `
			<testsuite name="Mixed" tests="4" failures="1" errors="1" skipped="1" time="1">
				<testcase name="passes" />
				<testcase name="skips"><skipped message="Not available">Reason text</skipped></testcase>
				<testcase name="fails"><failure message="Failed" /></testcase>
				<testcase name="errors"><error message="Error" /></testcase>
			</testsuite>`),
		writeFile(path.join(fixture, 'target/surefire-reports/TEST-example.Skipped.xml'), `
			<testsuite name="Skipped suite" tests="1" failures="0" errors="0" skipped="1" time="0">
				<testcase name="skipsOnly"><skipped message="Disabled" /></testcase>
			</testsuite>`),
		writeFile(path.join(fixture, 'target/test-requirements/example.Mixed.xml'), `
			<testclass>
				<testcase name="passes"><requirement name="MIXED" /><requirement name="PASS" /></testcase>
				<testcase name="skips"><requirement name="MIXED" /><requirement name="FAIL" /></testcase>
				<testcase name="fails"><requirement name="FAIL" /></testcase>
			</testclass>`),
		writeFile(path.join(fixture, 'target/test-requirements/example.Skipped.xml'), `
			<testclass>
				<testcase name="skipsOnly"><requirement name="SKIPPED" /></testcase>
			</testclass>`)
	]);

	execFileSync('java', [merger], {cwd: fixture});
	const report = path.join(fixture, 'test-output/results.xml');
	const xml = await readFile(report, 'utf8');
	assert.match(xml, /<testsuites[^>]*skipped="2"/);
	assert.match(xml, /<skipped message="Not available">Reason text<\/skipped>/);
	const html = await render(xml);
	const compact = html.replace(/\s+/g, ' ');
	assert.match(compact, /<h1 class="fail">.*?1\/5 passed.*?2 skipped.*?<\/h1>/);
	assert.match(compact, /<h2 class="fail">.*?Mixed.*?1\/4 passed.*?1 skipped.*?<\/h2>/);
	assert.match(compact, /<h2 class="skipped">.*?Skipped suite.*?0\/1 passed.*?1 skipped.*?<\/h2>/);
	assert.match(compact, /<li class="skipped">.*?skips.*?Skipped: Not available: Reason text.*?<\/li>/);
	assert.match(compact, /<tr class="skipped">.*?<code>MIXED<\/code>.*?Incomplete.*?<\/tr>/);
	assert.match(compact, /<tr class="skipped">.*?<code>SKIPPED<\/code>.*?Skipped.*?<\/tr>/);
	assert.match(compact, /<tr class="fail">.*?<code>FAIL<\/code>.*?Failed.*?<\/tr>/);
	assert.match(compact, /<tr class="success">.*?<code>PASS<\/code>.*?Passed.*?<\/tr>/);

	const pdf = path.join(fixture, 'test-output/results.pdf');
	await generatePdf(report, pdf);
	assert.equal((await readFile(pdf)).subarray(0, 5).toString(), '%PDF-');
});

test('fails the merge when test reports are missing or unreadable', async t => {
	const fixture = await mkdtemp(path.join(tmpdir(), 'rodano-test-report-'));
	t.after(() => rm(fixture, {recursive: true, force: true}));
	await writeFile(path.join(fixture, 'pom.xml'), '<project><name>Test report</name></project>');
	const merge = () => execFileSync('java', [merger], {cwd: fixture, stdio: 'pipe'});

	assert.throws(merge, /Missing test reports folder/);

	const reports = path.join(fixture, 'target/surefire-reports');
	await mkdir(reports, {recursive: true});
	assert.throws(merge, /No test report in folder/);

	await writeFile(path.join(reports, 'TEST-example.Broken.xml'), '<testsuite name="Broken" tests="1">');
	assert.throws(merge, /Unable to read test report .*TEST-example\.Broken\.xml/);
});

test('renders skipped tests when the root has no skipped count', async() => {
	const html = await render(`
		<testsuites name="Frontend" tests="2" failures="0" errors="0">
			<testsuite name="Frontend suite" tests="2" failures="0" errors="0">
				<testcase name="passed" />
				<testcase name="skipped"><skipped /></testcase>
			</testsuite>
		</testsuites>`);
	const compact = html.replace(/\s+/g, ' ');
	assert.match(compact, /<h1 class="skipped">.*?1\/2 passed.*?1 skipped.*?<\/h1>/);
	assert.match(compact, /<h2 class="skipped">.*?1\/2 passed.*?1 skipped.*?<\/h2>/);
	assert.match(compact, /<li class="success">.*?passed.*?<\/li>/);
	assert.match(compact, /<li class="skipped">.*?skipped.*?Skipped.*?<\/li>/);
});
