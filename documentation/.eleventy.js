import {EleventyHtmlBasePlugin} from '@11ty/eleventy';
import {readFileSync} from 'fs';
import {join} from 'path';

const SOURCE_FOLDER = 'src';

function formatDatePart(number) {
	return number.toString().padStart(2, '0');
}

function escapeHtml(text) {
	return text.replace(/[&<>"']/g, character => `&#${character.charCodeAt(0)};`);
}

function generateMermaidDiagram(filename, title) {
	const content = readFileSync(join(process.cwd(), filename), 'utf-8');
	return `<div class="diagram-viewer">
		<div class="diagram-controls" role="group" aria-label="Diagram controls">
			<button type="button" data-zoom="out" disabled>Zoom out</button>
			<button type="button" data-zoom="in" disabled>Zoom in</button>
			<button type="button" data-zoom="reset" disabled>Reset</button>
			<button type="button" data-fullscreen disabled>Fullscreen</button>
			<span data-fullscreen-error role="status" aria-live="polite"></span>
		</div>
		<div class="diagram" role="region" aria-label="${escapeHtml(title)}" aria-busy="true" tabindex="0"><pre class="mermaid" data-render-status="pending">${escapeHtml(content)}</pre></div>
	</div><script type="module" src="/js/diagrams.js"></script>`;
}

//without a page, the requirement is defined here and becomes a link target; with a page, it references the definition in that page
function generateRequirement(id, page) {
	if(!/^[A-Z][A-Z0-9_]*$/.test(id)) {
		throw new Error(`Invalid requirement identifier "${id}", it must be written in UPPER_SNAKE_CASE`);
	}
	if(page) {
		return `<a class="requirement" href="${escapeHtml(page)}#${id}">${id}</a>`;
	}
	return `<span class="requirement" id="${id}">${id}</span>`;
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

	config.addShortcode('mermaid', generateMermaidDiagram);
	config.addShortcode('requirement', generateRequirement);

	return {
		templateFormats: [
			'njk', 'html'
		],
		dir: {
			input: SOURCE_FOLDER
		}
	};
}
