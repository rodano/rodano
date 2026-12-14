import regulations from './regulations.json' with {type: 'json'};

//a requirement is defined by an element carrying this attribute, its statement is the text of the element
export const REQUIREMENT_ATTRIBUTE = 'data-requirement-id';

const NAME_PATTERN = /^[A-Z][A-Z0-9_]*$/;
const HEADING_PATTERN = /^h[1-6]$/;
const ORIGIN = 'https://documentation.invalid';

const NAMED_ENTITIES = {amp: '&', lt: '<', gt: '>', quot: '"', apos: '\'', nbsp: ' '};
const regulatoryReferences = new Map();

for(const [regulationId, regulation] of Object.entries(regulations)) {
	for(const [id, details] of Object.entries(regulation.references)) {
		if(regulatoryReferences.has(id)) {
			throw new Error(`Duplicate regulatory reference ID "${id}"`);
		}
		const url = details.url ?? regulation.url;
		if(!regulation.name || !details.title || !URL.canParse(url) || new URL(url).protocol !== 'https:') {
			throw new Error(`Regulatory reference "${id}" must have a regulation name, title and HTTPS URL`);
		}
		regulatoryReferences.set(id, {id, regulationId, regulation: regulation.name, ...details, url});
	}
}

export function escapeHtml(text) {
	return String(text).replace(/[&<>"']/g, character => `&#${character.charCodeAt(0)};`);
}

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

function readRegulations(value, url) {
	const text = String(value).trim();
	if(!text) {
		throw new Error(`Missing regulatory reference IDs in page ${url}`);
	}
	const ids = new Set(text.split(/\s+/));
	for(const id of ids) {
		if(!regulatoryReferences.has(id)) {
			throw new Error(`Unknown regulatory reference ID "${id}" in page ${url}`);
		}
	}
	return [...regulatoryReferences.values()].filter(reference => ids.has(reference.id));
}

function separate(nodes, separator) {
	return nodes.flatMap((node, index) => index === 0 ? [node] : [separator, node]);
}

export function renderRegulatoryReferences(references) {
	const groups = Map.groupBy(references, reference => reference.regulationId);
	return separate([...groups.values()].map(group => {
		const regulation = escapeHtml(group[0].regulation);
		const wholeDocument = group.length === 1 && !group[0].clause;
		const links = group.map(reference => {
			const label = wholeDocument ? regulation : escapeHtml(reference.clause ?? reference.title);
			return {
				tag: 'a',
				attrs: {
					href: escapeHtml(reference.url),
					class: 'regulatory-citation',
					...(wholeDocument ? {} : {'aria-label': `${regulation} ${label}`})
				},
				content: [label]
			};
		});
		return {tag: 'span', content: [...(wholeDocument ? [] : [`${regulation} `]), ...separate(links, ', ')]};
	}), '; ');
}

/**
 * Collects the requirements, ids and links of a page from its PostHTML tree,
 * gives each requirement an id equal to its name and prepends a label linking to it.
 */
export function processPage(tree, url) {
	const page = {url, title: '', ids: [], requirements: [], links: [], regulatoryLists: [], tree};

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
			if(attributes['data-regulation-requirements'] !== undefined) {
				page.regulatoryLists.push({node, references: readRegulations(attributes['data-regulation-requirements'], url)});
			}
			if(attributes['data-regulation-citations'] !== undefined) {
				node.content = renderRegulatoryReferences(readRegulations(attributes['data-regulation-citations'], url));
			}
			if(node.tag === 'a' && attributes.href) {
				const link = resolveLink(attributes.href, url);
				if(link) {
					page.links.push(link);
				}
			}
			const name = attributes[REQUIREMENT_ATTRIBUTE];
			if(attributes['data-regulation'] !== undefined && name === undefined) {
				throw new Error(`Regulatory references in page ${url} must be attached to a requirement definition`);
			}
			if(name !== undefined) {
				const references = attributes['data-regulation'] === undefined ? [] : readRegulations(attributes['data-regulation'], url);
				const requirement = {name: String(name), statement: normalizeText(getTextContent(node)), section: currentSection, id: attributes.id, regulations: references};
				page.requirements.push(requirement);
				if(attributes.id === undefined) {
					node.attrs = {...attributes, id: requirement.name};
					node.content = [{tag: 'a', attrs: {class: 'requirement', href: `#${requirement.name}`}, content: [requirement.name]}, ' ', ...node.content ?? []];
					if(references.length > 0) {
						node.content.push(' ', {
							tag: 'span',
							attrs: {class: 'regulations'},
							content: ['Regulatory references: ', ...renderRegulatoryReferences(references), '.']
						});
					}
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
		return this.pages.flatMap(page => page.requirements.map(({name, statement, section, regulations}) => ({
			name,
			statement,
			section,
			page: {url: page.url, title: page.title},
			regulations
		})));
	}

	get regulatoryMappings() {
		const requirements = this.requirements;
		return [...regulatoryReferences.values()].map(reference => ({
			...reference,
			requirements: requirements.filter(requirement => requirement.regulations.some(regulation => regulation.id === reference.id)).map(requirement => requirement.name).sort()
		}));
	}

	fillRegulatoryLists() {
		const requirements = this.requirements;
		for(const page of this.pages) {
			for(const {node, references} of page.regulatoryLists) {
				const ids = new Set(references.map(reference => reference.id));
				const matches = requirements.filter(requirement => requirement.regulations.some(reference => ids.has(reference.id)));
				node.content = matches.length > 0
					? separate(matches.sort((a, b) => a.name.localeCompare(b.name)).map(requirement => ({
						tag: 'a',
						attrs: {href: `${requirement.page.url}#${requirement.name}`},
						content: [requirement.name]
					})), ', ')
					: ['No associated product requirements'];
			}
		}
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
