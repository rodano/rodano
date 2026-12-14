import {EleventyHtmlBasePlugin} from '@11ty/eleventy';
import {readFileSync} from 'fs';
import {rm, writeFile} from 'node:fs/promises';
import {join} from 'path';
import {processPage, RequirementCollection} from './requirements.js';
import {readTestReports, TEST_REPORTS, writeRequirementInventory, writeTraceabilityMatrix} from './traceability.js';

const SOURCE_FOLDER = 'src';

function formatDatePart(number) {
	return number.toString().padStart(2, '0');
}

//read the application version from the backend pom.xml so it is always in sync with the build
function readVersion() {
	const content = readFileSync(join(process.cwd(), '..', 'backend', 'pom.xml'), 'utf-8').toString();
	//match the first <version> element, which is the project version (it comes before the <parent> block)
	const match = content.match(/<version>([^<]+)<\/version>/);
	return match ? match[1] : 'unknown';
}

export default function(config) {
	config.addPlugin(EleventyHtmlBasePlugin);

	config.addPassthroughCopy(`${SOURCE_FOLDER}/css`);
	config.addPassthroughCopy(`${SOURCE_FOLDER}/fonts`);
	config.addPassthroughCopy(`${SOURCE_FOLDER}/images`);
	config.addPassthroughCopy(`${SOURCE_FOLDER}/js`);
	config.addPassthroughCopy({'*.mmd': '.'});
	config.addPassthroughCopy({
		'node_modules/mermaid/dist/mermaid.esm.min.mjs': 'vendor/mermaid/mermaid.esm.min.mjs',
		'node_modules/mermaid/dist/chunks/mermaid.esm.min/*.mjs': 'vendor/mermaid/chunks/mermaid.esm.min'
	});
	config.addWatchTarget('*.mmd');

	const fqdn = 'docs.rodano.ch';
	config.addGlobalData('fqdn', fqdn);
	config.addGlobalData('url', `https://${fqdn}`);
	config.addGlobalData('rodano', 'Rodano');
	config.addGlobalData('version', readVersion());

	config.addFilter('isoDate', date => {
		return `${date.getFullYear()}-${formatDatePart(date.getMonth() + 1)}-${formatDatePart(date.getDate())}`;
	});

	//requirements and links can only be checked once all pages are rendered
	const requirements = new RequirementCollection();
	let reports;
	Object.values(TEST_REPORTS).forEach(file => config.addWatchTarget(file));
	config.on('eleventy.before', async({dir}) => {
		requirements.clear();
		await rm(join(dir.output, 'traceability-matrix', 'index.html'), {force: true});
		reports = await readTestReports(process.cwd());
	});
	config.htmlTransformer.addPosthtmlPlugin('html', context => tree => {
		const page = processPage(tree, context.page.url);
		page.outputPath = context.page.outputPath;
		requirements.add(page);
	});
	config.on('eleventy.after', async() => {
		requirements.check();
		requirements.fillRegulatoryLists();
		await Promise.all(requirements.pages.filter(page => page.regulatoryLists.length > 0).map(page => writeFile(page.outputPath, page.tree.render(page.tree))));
		await writeRequirementInventory(requirements, process.cwd());
		await writeTraceabilityMatrix(requirements, reports);
	});

	return {
		templateFormats: [
			'njk', 'html'
		],
		dir: {
			input: SOURCE_FOLDER
		}
	};
}
