import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {copyFile, cp, mkdir, mkdtemp, readdir, readFile, rm, symlink, writeFile} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import test from 'node:test';

import puppeteer from 'puppeteer';

const source = process.cwd();

test('shows a loading indicator while a Mermaid diagram loads and fullscreen only after it renders', async t => {
	const [script, stylesheet] = await Promise.all([
		readFile(path.join(source, 'src', 'js', 'diagrams.js'), 'utf8'),
		readFile(path.join(source, 'src', 'css', 'global.css'), 'utf8')
	]);
	const browser = await puppeteer.launch({args: ['--no-sandbox']});
	t.after(() => browser.close());
	const page = await browser.newPage();
	await page.setRequestInterception(true);
	const responses = {
		'/': {
			contentType: 'text/html',
			body: '<link rel="stylesheet" href="/css/global.css"><script type="module" src="/js/diagrams.js"></script><mermaid-diagram id="valid" src="/valid.mmd"></mermaid-diagram><mermaid-diagram id="missing" src="/missing.mmd"></mermaid-diagram>'
		},
		'/css/global.css': {contentType: 'text/css', body: stylesheet},
		'/js/diagrams.js': {contentType: 'text/javascript', body: script},
		'/vendor/mermaid/mermaid.esm.min.mjs': {
			contentType: 'text/javascript',
			body: 'export default {initialize() {}, render() {return {svg: \'<svg viewBox="0 0 100 100"></svg>\'};}};'
		}
	};
	page.on('request', request => {
		const {pathname} = new URL(request.url());
		return pathname.endsWith('.mmd') ? undefined : request.respond(responses[pathname] ?? {status: 404});
	});
	const [validSource, missingSource] = await Promise.all([
		page.waitForRequest(request => request.url().endsWith('/valid.mmd')),
		page.waitForRequest(request => request.url().endsWith('/missing.mmd')),
		page.goto('http://127.0.0.1/', {waitUntil: 'domcontentloaded'})
	]);
	await Promise.all([
		page.waitForSelector('#valid progress:indeterminate', {visible: true}),
		page.waitForSelector('#missing progress:indeterminate', {visible: true}),
		page.waitForSelector('#valid button', {hidden: true}),
		page.waitForSelector('#missing button', {hidden: true})
	]);
	const readProgressOpacity = () => page.$eval('#valid progress', element => getComputedStyle(element).opacity);
	assert.equal(await readProgressOpacity(), '1');
	await page.emulateMediaFeatures([{name: 'prefers-reduced-motion', value: 'reduce'}]);
	assert.equal(await readProgressOpacity(), '0');
	const loadingText = await page.waitForSelector('#valid label', {visible: true});
	assert.match(await loadingText.evaluate(element => element.innerText), /Loading diagram/);

	await validSource.respond({body: 'classDiagram'});
	await page.waitForSelector('#valid svg', {visible: true});
	await page.waitForSelector('#valid button', {visible: true});
	assert.equal(await page.$('#valid progress'), null);
	assert.ok(await page.$('#missing progress:indeterminate'));

	await missingSource.respond({status: 404});
	const error = await page.waitForSelector('#missing pre', {visible: true});
	assert.match(await error.evaluate(element => element.textContent), /Unable to load \/missing\.mmd: HTTP 404/);
	assert.equal(await page.$('#missing progress'), null);
	await page.waitForSelector('#missing button', {hidden: true});
});

test('PDF generation', async t => {
	const fixture = await mkdtemp(path.join(tmpdir(), 'rodano-pdf-test-'));
	t.after(() => rm(fixture, {recursive: true, force: true}));
	const documentation = path.join(fixture, 'documentation');
	const backend = path.join(fixture, 'backend');
	await Promise.all([mkdir(documentation), mkdir(backend)]);
	await Promise.all([
		cp(path.join(source, 'src'), path.join(documentation, 'src'), {recursive: true}),
		symlink(path.join(source, 'node_modules'), path.join(documentation, 'node_modules'), 'junction'),
		copyFile(path.join(source, '.eleventy.js'), path.join(documentation, '.eleventy.js')),
		copyFile(path.join(source, 'requirements.js'), path.join(documentation, 'requirements.js')),
		copyFile(path.join(source, 'regulations.json'), path.join(documentation, 'regulations.json')),
		copyFile(path.join(source, 'traceability.js'), path.join(documentation, 'traceability.js')),
		copyFile(path.join(source, 'package.json'), path.join(documentation, 'package.json')),
		...(await readdir(source)).filter(file => file.endsWith('.mmd')).map(file => copyFile(path.join(source, file), path.join(documentation, file))),
		copyFile(path.join(source, '..', 'backend', 'pom.xml'), path.join(backend, 'pom.xml'))
	]);
	const reports = [
		{component: 'backend', file: path.join(backend, 'test-output', 'results.xml'), xml: '<testsuite name="Backend"><testcase name="Checks &quot;email&quot; &amp; password"><requirement name="USER_ID"/></testcase><testcase name="Skipped check"><requirement name="USER_ID"/><skipped/></testcase><testcase name="Signs the form"><requirement name="ELECTRONIC_SIGNATURE"/></testcase></testsuite>'},
		{component: 'configurator', file: path.join(fixture, 'frontends', 'configurator', 'test-output', 'results.xml'), xml: '<testsuite name="Configurator"><testcase name="Add language"><requirement name="ADD_LANGUAGE"/><skipped/></testcase></testsuite>'},
		{component: 'main-frontend', file: path.join(fixture, 'frontends', 'main', 'test-output', 'results.xml'), xml: '<testsuite name="Frontend"><testcase name="Displays &lt;script&gt; &amp; statement"><requirement name="ELECTRONIC_SIGNATURE"/><failure/></testcase></testsuite>'}
	];
	await Promise.all(reports.map(async report => {
		await mkdir(path.dirname(report.file), {recursive: true});
		await writeFile(report.file, report.xml);
	}));

	function build() {
		return spawnSync(process.execPath, [path.join(source, 'node_modules', '@11ty', 'eleventy', 'cmd.cjs')], {
			cwd: documentation,
			encoding: 'utf8',
			timeout: 30000
		});
	}

	async function assertMissingReport(report) {
		const staleMatrix = path.join(documentation, '_site', 'traceability-matrix', 'index.html');
		await rm(report.file);
		await mkdir(path.dirname(staleMatrix), {recursive: true});
		await writeFile(staleMatrix, 'Stale evidence');
		const result = build();
		assert.notEqual(result.status, 0);
		const message = `${result.stdout}\n${result.stderr}`;
		assert.ok(message.includes(`Missing ${report.component} JUnit report: ${report.file}`), message);
		assert.match(message, /Run the backend, Configurator and main frontend tests before building/);
		assert.ok(!(await readdir(path.dirname(staleMatrix))).includes('index.html'));
		await writeFile(report.file, report.xml);
	}

	await t.test('fails with instructions when the backend report is missing', () => assertMissingReport(reports[0]));
	await t.test('fails with instructions when the Configurator report is missing', () => assertMissingReport(reports[1]));
	await t.test('fails with instructions when the main frontend report is missing', () => assertMissingReport(reports[2]));

	await t.test('fails the Eleventy build for malformed XML and unknown requirement tags', async() => {
		const backendReport = reports[0];
		await writeFile(backendReport.file, '<testsuite><testcase></testsuite>');
		const malformed = build();
		assert.notEqual(malformed.status, 0);
		assert.match(`${malformed.stdout}\n${malformed.stderr}`, /Invalid backend JUnit report/);
		await writeFile(backendReport.file, '<testsuite><testcase name="Unknown tag"><requirement name="UNKNOWN_REQUIREMENT"/></testcase></testsuite>');
		const unknown = build();
		assert.notEqual(unknown.status, 0);
		assert.match(`${unknown.stdout}\n${unknown.stderr}`, /Unknown requirement "UNKNOWN_REQUIREMENT"/);
		await writeFile(backendReport.file, backendReport.xml);
	});

	function generate() {
		return spawnSync(process.execPath, [path.join(source, 'scripts', 'generate-pdf.js')], {
			cwd: documentation,
			encoding: 'utf8',
			timeout: 120000
		});
	}

	await t.test('generates diagram and other documentation PDFs', async() => {
		const result = generate();
		assert.equal(result.status, 0, `${result.stdout}\n${result.stderr}`);
		const output = path.join(documentation, '_pdf');
		const files = await readdir(output);
		await Promise.all(['domain-class-diagram', 'configuration-class-diagram', 'requirements', 'traceability-matrix', 'technical-specifications', 'validation-report', 'vision'].map(async page => {
			const file = files.find(name => name.startsWith(`${page}-v`) && name.endsWith('.pdf'));
			assert.ok(file, `Missing PDF for ${page}`);
			const content = await readFile(path.join(output, file));
			assert.equal(content.subarray(0, 5).toString(), '%PDF-');
		}));
		const report = await readFile(path.join(documentation, '_site', 'validation-report', 'index.html'), 'utf8');
		assert.match(report, /data-regulation-requirements="us-electronic-records-audit-trail"><a href="\/technical-specifications\/#AUDIT_TRAIL">AUDIT_TRAIL<\/a>/);
		assert.match(report, /21 CFR Part 11 <a [^>]*>§11\.10\(i\)<\/a>, <a [^>]*>§11\.10\(j\)<\/a>/);
		const inventory = JSON.parse(await readFile(path.join(documentation, 'test-output', 'requirements.json'), 'utf8'));
		assert.ok(inventory.requirements.some(requirement => requirement.name === 'ADD_LANGUAGE'));
		assert.ok(inventory.requirements.find(requirement => requirement.name === 'USER_ID').regulations.some(reference => reference.id === 'us-electronic-records-access'));
		const inventoryPage = await readFile(path.join(documentation, '_site', 'requirements', 'index.html'), 'utf8');
		assert.match(inventoryPage, /<main>\s*<h1>Requirement inventory<\/h1>/);
		assert.match(inventoryPage, /<aside>\s*<nav aria-label="Documentation">\s*<ul>/);
		assert.match(inventoryPage, /<span class="navigation-group-label">Overview<\/span>[\s\S]*<span class="navigation-group-label">Product specifications<\/span>[\s\S]*<span class="navigation-group-label">Requirements and evidence<\/span>[\s\S]*<span class="navigation-group-label">Architecture<\/span>[\s\S]*<span class="navigation-group-label">Development<\/span>/);
		assert.match(inventoryPage, /<span class="navigation-group-label navigation-subgroup-label">Configurator<\/span>\s*<ul>/);
		assert.match(inventoryPage, /<a\s+aria-current="page"\s+href="\/requirements\/">Requirement inventory<\/a>/);
		assert.ok(/21 CFR Part 11 <a [^>]+>§11\.50<\/a>, <a [^>]+>§11\.200<\/a>/.test(inventoryPage), 'Expected both electronic signature clauses under one regulation label');
		assert.match(inventoryPage, new RegExp(`<span data-requirement-count="">${inventory.requirements.length}</span>`));
		assert.equal((inventoryPage.match(/<tr>/g) ?? []).length, inventory.requirements.length + 1);
		const matrixPage = await readFile(path.join(documentation, '_site', 'traceability-matrix', 'index.html'), 'utf8');
		assert.match(matrixPage, /<a\s+aria-current="page"\s+href="\/traceability-matrix\/">Traceability matrix<\/a>/);
		assert.equal((matrixPage.match(/<tr>/g) ?? []).length, inventory.requirements.length + 1);
		assert.match(matrixPage, /<th scope="row"><a href="\/technical-specifications\/#USER_ID"><code>USER_ID<\/code>/);
		assert.match(matrixPage, /<td>incomplete<\/td>/);
		assert.match(matrixPage, /<td>failed<\/td>/);
		assert.match(matrixPage, /<td>skipped<\/td>/);
		assert.match(matrixPage, /<td>no evidence<\/td>/);
		const componentStatuses = Array.from(matrixPage.matchAll(/<strong>((?:Backend|Configurator|Main frontend): [^<]+)<\/strong>/g), ([, status]) => status);
		assert.deepEqual(componentStatuses.sort(), ['Backend: incomplete', 'Backend: passed', 'Configurator: skipped', 'Main frontend: failed']);
		assert.match(matrixPage, /Checks &#34;email&#34; &#38; password/);
		assert.match(matrixPage, /Displays &#60;script&#62; &#38; statement/);
		assert.ok(!matrixPage.includes('<script>'));
		assert.match(report, /href="\/traceability-matrix\/"/);
		const sitemap = await readFile(path.join(documentation, '_site', 'sitemap.xml'), 'utf8');
		assert.equal((sitemap.match(/<loc>https:\/\/docs.rodano.ch\/requirements\/<\/loc>/g) ?? []).length, 1);
	});

	await t.test('uses page-owned articles for text and full-width diagram pages', async() => {
		await Promise.all(['vision', 'technical-specifications', 'validation-report', 'configurator/technical-specifications'].map(async page => {
			const html = await readFile(path.join(documentation, '_site', page, 'index.html'), 'utf8');
			assert.match(html, /<main>\s*<article>\s*<h1>/);
			assert.equal((html.match(/<h1>/g) ?? []).length, 1);
		}));
		await Promise.all(['configuration-class-diagram', 'domain-class-diagram'].map(async page => {
			const html = await readFile(path.join(documentation, '_site', page, 'index.html'), 'utf8');
			assert.match(html, /<main>\s*<h1>[^<]+<\/h1>\s*<mermaid-diagram/);
			assert.equal((html.match(/<h1>/g) ?? []).length, 1);
		}));
	});

	await t.test('fails when a diagram cannot be rendered', async() => {
		await writeFile(path.join(documentation, 'DomainClassDiagram.mmd'), 'classDiagram\n??? invalid syntax\n');
		const result = generate();
		assert.notEqual(result.status, 0);
		assert.match(result.stderr, /Page domain-class-diagram: Unable to render diagram: Error: Parse error/);
		const files = await readdir(path.join(documentation, '_pdf'));
		assert.ok(!files.some(name => name.startsWith('domain-class-diagram-')));
	});

	await t.test('fails when Mermaid cannot be loaded', async() => {
		await copyFile(path.join(source, 'DomainClassDiagram.mmd'), path.join(documentation, 'DomainClassDiagram.mmd'));
		const script = path.join(documentation, 'src', 'js', 'diagrams.js');
		const content = await readFile(script, 'utf8');
		await writeFile(script, content.replace('../vendor/mermaid/mermaid.esm.min.mjs', '../vendor/mermaid/missing.mjs'));
		const result = generate();
		assert.notEqual(result.status, 0);
		assert.match(result.stderr, /Unable to render diagram: TypeError: Failed to fetch dynamically imported module/);
	});
});
