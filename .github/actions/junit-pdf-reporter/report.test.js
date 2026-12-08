import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdir, mkdtemp, readFile, rm, writeFile} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import test from 'node:test';
import {Xslt, XmlParser} from 'xslt-processor';

const merger = path.resolve(import.meta.dirname, '../junit-report-merger/Reporter.java');
const reporter = path.join(import.meta.dirname, 'index.js');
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

	const report = path.join(fixture, 'test-output/results.xml');
	const mergeOutput = execFileSync('java', [merger], {cwd: fixture, encoding: 'utf8'});
	assert.equal(mergeOutput.trimEnd(), `XML report generated: ${report}`);
	const xml = await readFile(report, 'utf8');
	assert.match(xml, /<testsuites[^>]*skipped="2"/);
	assert.match(xml, /<testsuites[^>]*timestamp="\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z"/);
	assert.doesNotMatch(xml, /<testsuites[^>]*\bdate=/);
	assert.match(xml, /<skipped message="Not available">Reason text<\/skipped>/);
	const html = await render(xml);
	const compact = html.replace(/\s+/g, ' ');
	assert.match(compact, /<h1 class="fail">.*?1\/5 passed.*?2 skipped.*?<\/h1>/);
	assert.match(compact, /<h1[^>]*>.*?<span>\s*<time id="run-date" datetime="\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z">[^<]+<\/time>\s*<\/span>\s*<span>1s<\/span>\s*<\/h1>/);
	assert.doesNotMatch(compact, /Run on/);
	assert.match(compact, /<h2 class="fail">.*?Mixed.*?1\/4 passed.*?1 skipped.*?<\/h2>/);
	assert.match(compact, /<h2 class="skipped">.*?Skipped suite.*?0\/1 passed.*?1 skipped.*?<\/h2>/);
	assert.match(compact, /<li class="status skipped">skips<span class="requirement">MIXED<\/span><span class="requirement">FAIL<\/span><div class="failure">Skipped: Not available: Reason text<\/div><\/li>/);
	assert.doesNotMatch(compact, /<th>Status<\/th>/);
	assert.match(compact, /<tr class="skipped"> <td> <code class="status skipped" title="Incomplete">MIXED<\/code> <\/td>/);
	assert.match(compact, /<tr class="skipped"> <td> <code class="status skipped" title="Skipped">SKIPPED<\/code> <\/td>/);
	assert.match(compact, /<tr class="fail"> <td> <code class="status fail" title="Failed">FAIL<\/code> <\/td>/);
	assert.match(compact, /<tr class="success"> <td> <code class="status success" title="Passed">PASS<\/code> <\/td>/);
	assert.match(compact, /<li class="status success">passes<span class="requirement">MIXED<\/span><span class="requirement">PASS<\/span><\/li>/);
	assert.match(compact, /<li class="status fail">errors<div class="failure">Error<\/div><\/li>/);

	const pdf = path.join(fixture, 'test-output/results.pdf');
	const output = execFileSync(process.execPath, [reporter], {cwd: fixture, encoding: 'utf8'});
	assert.ok(output.trimEnd().endsWith(`PDF report generated: ${pdf}`));
	const htmlReport = path.join(fixture, 'test-output/results.html');
	assert.match(output, new RegExp(`HTML report generated: ${htmlReport.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`));
	assert.match(await readFile(htmlReport, 'utf8'), /@font-face \{ font-family: 'Roboto'.*<\/style><\/head>/s);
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
	assert.match(compact, /<li class="status success">passed<\/li>/);
	assert.match(compact, /<li class="status skipped">skipped<div class="failure">Skipped<\/div><\/li>/);
	assert.doesNotMatch(compact, /<span>s<\/span>/);
	assert.doesNotMatch(compact, /<time/);
});

test('lists distinct configurator specifications without duplicating backend invocations', async() => {
	const html = await render(`
		<testsuites name="Tests" tests="4">
			<testsuite name="Configurator" tests="2">
				<testcase name="deletions" description="deletes profile">
					<requirement name="DELETE_PROFILE" />
				</testcase>
				<testcase name="deletions" description="deletes another profile">
					<requirement name="DELETE_PROFILE" />
				</testcase>
			</testsuite>
			<testsuite name="Backend" tests="2">
				<testcase name="deleteProfile(boolean)[1]" description="Deletes a profile">
					<requirement name="DELETE_PROFILE" />
				</testcase>
				<testcase name="deleteProfile(boolean)[2]" description="Deletes a profile">
					<requirement name="DELETE_PROFILE" />
				</testcase>
			</testsuite>
		</testsuites>`);
	const compact = html.replace(/\s+/g, ' ');
	const table = compact.match(/<table>.*?<\/table>/)[0];
	assert.match(table, /Configurator - deletions: deletes profile/);
	assert.match(table, /Configurator - deletions: deletes another profile/);
	assert.equal((table.match(/Backend - deleteProfile: Deletes a profile/g) ?? []).length, 1);
	assert.match(compact, /<li class="status success">deletions<span class="description">deletes profile<\/span><span class="requirement">DELETE_PROFILE<\/span><\/li>/);
});

test('uses the earliest suite timestamp when the root has none', async() => {
	const html = await render(`
		<testsuites name="Frontend" time="3">
			<testsuite name="later" timestamp="2026-12-08T09:10:11.900Z" time="1" />
			<testsuite name="earlier" timestamp="2026-12-08T09:08:07.321Z" time="2" />
		</testsuites>`);
	const compact = html.replace(/\s+/g, ' ');
	assert.match(compact, /<h1[^>]*>.*?<span>\s*<time id="run-date" datetime="2026-12-08T09:08:07Z">2026-12-08T09:08:07Z<\/time>\s*<\/span>\s*<span>3s<\/span>\s*<\/h1>/);
	assert.match(compact, /<h2[^>]*>later.*?<span>\s*<time datetime="2026-12-08T09:10:11Z">2026-12-08T09:10:11Z<\/time>\s*<\/span>\s*<span>1s<\/span>\s*<\/h2>/);
	assert.match(compact, /<h2[^>]*>earlier.*?<span>\s*<time datetime="2026-12-08T09:08:07Z">2026-12-08T09:08:07Z<\/time>\s*<\/span>\s*<span>2s<\/span>\s*<\/h2>/);
});

test('prefers the report timestamp and omits unavailable class dates', async() => {
	const html = await render(`
		<testsuites name="Frontend" timestamp="2026-12-08T09:10:11Z" time="3">
			<testsuite name="dated" timestamp="2026-12-08T10:08:07+01:00" time="1" />
			<testsuite name="undated" timestamp=" " time="2" />
		</testsuites>`);
	const compact = html.replace(/\s+/g, ' ');
	assert.match(compact, /<h1[^>]*>.*?<time id="run-date" datetime="2026-12-08T09:10:11Z">2026-12-08T09:10:11Z<\/time>/);
	assert.match(compact, /<h2[^>]*>dated.*?<time datetime="2026-12-08T10:08:07\+01:00">2026-12-08T10:08:07\+01:00<\/time>/);
	assert.doesNotMatch(compact.match(/<h2[^>]*>undated.*?<\/h2>/)[0], /<time/);
});
