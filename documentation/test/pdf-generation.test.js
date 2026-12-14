import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {copyFile, cp, mkdir, mkdtemp, readdir, readFile, rm, symlink, writeFile} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import test from 'node:test';

const source = process.cwd();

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
		copyFile(path.join(source, 'package.json'), path.join(documentation, 'package.json')),
		...(await readdir(source)).filter(file => file.endsWith('.mmd')).map(file => copyFile(path.join(source, file), path.join(documentation, file))),
		copyFile(path.join(source, '..', 'backend', 'pom.xml'), path.join(backend, 'pom.xml'))
	]);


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
		await Promise.all(['domain-class-diagram', 'configuration-class-diagram', 'technical-specifications', 'validation-report', 'vision'].map(async page => {
			const file = files.find(name => name.startsWith(`${page}-v`) && name.endsWith('.pdf'));
			assert.ok(file, `Missing PDF for ${page}`);
			const content = await readFile(path.join(output, file));
			assert.equal(content.subarray(0, 5).toString(), '%PDF-');
		}));
		const report = await readFile(path.join(documentation, '_site', 'validation-report', 'index.html'), 'utf8');
		assert.match(report, /data-regulation-requirements="us-electronic-records-audit-trail"><a href="\/technical-specifications\/#AUDIT_TRAIL">AUDIT_TRAIL<\/a>/);
		assert.match(report, /21 CFR Part 11 <a [^>]*>§11\.10\(i\)<\/a>, <a [^>]*>§11\.10\(j\)<\/a>/);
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
