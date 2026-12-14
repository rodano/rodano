//a requirement is defined by an element carrying this attribute, its statement is the text of the element
export const REQUIREMENT_ATTRIBUTE = 'data-requirement-id';

const NAME_PATTERN = /^[A-Z][A-Z0-9_]*$/;
const HEADING_PATTERN = /^h[1-6]$/;
const ORIGIN = 'https://documentation.invalid';

const NAMED_ENTITIES = {amp: '&', lt: '<', gt: '>', quot: '"', apos: '\'', nbsp: ' '};

function decodeEntities(text) {
	return text.replace(/&(#x[0-9a-f]+|#[0-9]+|[a-z]+);/gi, (entity, code) => {
		if(/^#x/i.test(code)) {
			return String.fromCodePoint(parseInt(code.substring(2), 16));
		}
		if(code.startsWith('#')) {
			return String.fromCodePoint(parseInt(code.substring(1), 10));
		}
		return NAMED_ENTITIES[code.toLowerCase()] ?? entity;
	});
}

function normalizeText(text) {
	return decodeEntities(text).replace(/\s+/g, ' ').trim();
}

function isElement(node) {
	return typeof node === 'object' && node !== null && typeof node.tag === 'string';
}

function getTextContent(node) {
	if(typeof node === 'string') {
		return node;
	}
	if(!isElement(node) || ['script', 'style'].includes(node.tag)) {
		return '';
	}
	return (node.content ?? []).map(getTextContent).join('');
}

function resolveLink(href, url) {
	const target = new URL(decodeEntities(href), `${ORIGIN}${url}`);
	if(target.origin !== ORIGIN || !target.hash) {
		return undefined;
	}
	return {page: target.pathname, anchor: decodeURIComponent(target.hash.substring(1))};
}

/**
 * Collects the requirements, ids and links of a page from its PostHTML tree,
 * gives each requirement an id equal to its name and prepends a label linking to it.
 */
export function processPage(tree, url) {
	const page = {url, title: '', ids: [], requirements: [], links: []};

	function walk(nodes, section) {
		for(const node of nodes ?? []) {
			if(!isElement(node)) {
				continue;
			}
			const attributes = node.attrs ?? {};
			if(attributes.id) {
				page.ids.push(attributes.id);
			}
			if(node.tag === 'h1' && !page.title) {
				page.title = normalizeText(getTextContent(node));
			}
			let currentSection = section;
			if(node.tag === 'section') {
				const heading = node.content?.find(child => isElement(child) && HEADING_PATTERN.test(child.tag));
				currentSection = {id: attributes.id, title: heading ? normalizeText(getTextContent(heading)) : ''};
			}
			if(node.tag === 'a' && attributes.href) {
				const link = resolveLink(attributes.href, url);
				if(link) {
					page.links.push(link);
				}
			}
			const name = attributes[REQUIREMENT_ATTRIBUTE];
			if(name !== undefined) {
				const requirement = {name: String(name), statement: normalizeText(getTextContent(node)), section: currentSection, id: attributes.id};
				page.requirements.push(requirement);
				if(attributes.id === undefined) {
					node.attrs = {...attributes, id: requirement.name};
					node.content = [{tag: 'a', attrs: {class: 'requirement', href: `#${requirement.name}`}, content: [requirement.name]}, ' ', ...node.content ?? []];
				}
			}
			walk(node.content, currentSection);
		}
	}

	walk(tree, undefined);
	return page;
}

/**
 * Requirements of all pages of the website, which can be checked only once all pages are rendered.
 */
export class RequirementCollection {
	#pages = new Map();

	clear() {
		this.#pages.clear();
	}

	add(page) {
		this.#pages.set(page.url, page);
	}

	get pages() {
		return Array.from(this.#pages.values()).sort((a, b) => a.url.localeCompare(b.url));
	}

	get requirements() {
		return this.pages.flatMap(page => page.requirements.map(({name, statement, section}) => ({name, statement, section, page: {url: page.url, title: page.title}})));
	}

	check() {
		const errors = [];
		const definitions = new Map();
		for(const page of this.pages) {
			for(const requirement of page.requirements) {
				if(!NAME_PATTERN.test(requirement.name)) {
					errors.push(`Invalid requirement name "${requirement.name}" in page ${page.url}, it must be written in UPPER_SNAKE_CASE`);
				}
				if(requirement.id !== undefined) {
					errors.push(`Requirement "${requirement.name}" in page ${page.url} must not have an id, it is generated from the requirement name`);
				}
				if(!requirement.statement) {
					errors.push(`Requirement "${requirement.name}" in page ${page.url} has an empty statement`);
				}
				if(page.ids.includes(requirement.name)) {
					errors.push(`Requirement "${requirement.name}" in page ${page.url} has the same name as another id of the page`);
				}
				const definition = definitions.get(requirement.name);
				if(definition !== undefined) {
					errors.push(`Requirement "${requirement.name}" is defined twice, in pages ${definition} and ${page.url}`);
				}
				definitions.set(requirement.name, page.url);
			}
		}
		for(const page of this.pages) {
			for(const link of page.links) {
				const target = this.#pages.get(link.page);
				const anchors = target ? [...target.ids, ...target.requirements.map(requirement => requirement.name)] : [];
				if(!anchors.includes(link.anchor)) {
					errors.push(`Page ${page.url} links to the missing anchor ${link.page}#${link.anchor}`);
				}
			}
		}
		if(errors.length > 0) {
			throw new Error(`Invalid requirements or links:\n${errors.join('\n')}`);
		}
	}
}
