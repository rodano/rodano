import assert from 'node:assert/strict';
import test from 'node:test';

import {processPage, RequirementCollection} from '../requirements.js';

function section(id, title, ...content) {
	return {tag: 'section', attrs: {id}, content: ['\n', {tag: 'h2', content: [title]}, ...content]};
}

function definition(name, ...content) {
	return {tag: 'li', attrs: {'data-requirement-id': name}, content};
}

function link(href, text) {
	return {tag: 'a', attrs: {href}, content: [text]};
}

function check(...pages) {
	const requirements = new RequirementCollection();
	pages.forEach(([url, tree]) => requirements.add(processPage(tree, url)));
	requirements.check();
	return requirements;
}

test('requirements', async t => {
	await t.test('adds an id and a leading label to a requirement and collects it', () => {
		const element = definition('ADD_LANGUAGE', 'A new language is ', {tag: 'em', content: ['added']}, ' &amp; saved.');
		const tree = [{tag: 'h1', content: ['Specifications']}, section('languages', 'Languages', {tag: 'ul', content: [element]})];
		const page = processPage(tree, '/specifications/');
		assert.deepEqual(element.attrs, {'data-requirement-id': 'ADD_LANGUAGE', 'id': 'ADD_LANGUAGE'});
		assert.deepEqual(element.content.slice(0, 2), [{tag: 'a', attrs: {class: 'requirement', href: '#ADD_LANGUAGE'}, content: ['ADD_LANGUAGE']}, ' ']);
		const requirements = new RequirementCollection();
		requirements.add(page);
		requirements.check();
		assert.deepEqual(requirements.requirements, [{
			name: 'ADD_LANGUAGE',
			statement: 'A new language is added & saved.',
			section: {id: 'languages', title: 'Languages'},
			page: {url: '/specifications/', title: 'Specifications'},
			regulations: []
		}]);
	});

	await t.test('collects regulatory references from definitions and renders reverse links across pages', () => {
		const element = definition('AUDIT_TRAIL', 'Changes are recorded.');
		element.attrs['data-regulation'] = ' eu-gmp-audit-trail  us-electronic-records-audit-trail\nus-electronic-records-protection us-electronic-records-audit-trail ich-good-clinical-practice-principles-and-annex-1 ';
		const list = {tag: 'span', attrs: {'data-regulation-requirements': 'eu-gmp-audit-trail us-electronic-records-audit-trail'}};
		const requirements = check(
			['/report/', [list]],
			['/specifications/', [element, definition('ADD_LANGUAGE', 'A language is added.')]]
		);
		const [requirement] = requirements.requirements;
		assert.deepEqual(requirement.regulations.map(({id}) => id), [
			'us-electronic-records-protection', 'us-electronic-records-audit-trail', 'eu-gmp-audit-trail', 'ich-good-clinical-practice-principles-and-annex-1'
		]);
		assert.equal(requirement.statement, 'Changes are recorded.');
		const citations = element.content.at(-1).content;
		assert.equal(citations.at(-1), '.');
		const groups = citations.filter(node => node.tag === 'span');
		assert.equal(groups.length, 3);
		const [us, eu, ich] = groups;
		assert.equal(us.content[0], '21 CFR Part 11 ');
		assert.deepEqual(us.content.filter(node => node.tag === 'a').map(node => [node.content[0], node.attrs['aria-label'], new URL(node.attrs.href).hash]), [
			['§11.10(c)', '21 CFR Part 11 §11.10(c)', '#p-11.10(c)'],
			['§11.10(e)', '21 CFR Part 11 §11.10(e)', '#p-11.10(e)']
		]);
		assert.equal(eu.content[0], 'EU GMP Annex 11 ');
		assert.equal(eu.content[1].content[0], '§9');
		assert.equal(ich.content[0].content[0], 'ICH E6(R3)');
		assert.deepEqual(requirements.regulatoryMappings.find(mapping => mapping.id === 'eu-gmp-audit-trail').requirements, ['AUDIT_TRAIL']);
		requirements.fillRegulatoryLists();
		assert.deepEqual(list.content, [link('/specifications/#AUDIT_TRAIL', 'AUDIT_TRAIL')]);
	});

	await t.test('rejects unknown and empty regulatory references', () => {
		const element = definition('AUDIT_TRAIL', 'Changes are recorded.');
		element.attrs['data-regulation'] = 'us-electronic-records-audit-trail unknown-clause';
		assert.throws(() => check(['/specifications/', [element]]), /Unknown regulatory reference ID "unknown-clause" in page \/specifications\//);
		element.attrs['data-regulation'] = ' ';
		assert.throws(() => check(['/specifications/', [element]]), /Missing regulatory reference IDs in page \/specifications\//);
	});

	await t.test('checks references used to generate requirement lists', () => {
		assert.throws(() => check(['/report/', [{tag: 'span', attrs: {'data-regulation-requirements': 'unknown-clause'}}]]), /Unknown regulatory reference ID "unknown-clause"/);
		const list = {tag: 'span', attrs: {'data-regulation-requirements': 'eu-gmp-audit-trail'}};
		const requirements = check(['/report/', [list]]);
		requirements.fillRegulatoryLists();
		assert.deepEqual(list.content, ['No associated product requirements']);
	});

	await t.test('requires regulatory associations to belong to a requirement definition', () => {
		assert.throws(() => check(['/specifications/', [{tag: 'p', attrs: {'data-regulation': 'eu-gmp-audit-trail'}}]]), /must be attached to a requirement definition/);
	});

	await t.test('accepts links to requirements and ids of other pages', () => {
		assert.doesNotThrow(() => check(
			['/specifications/', [section('languages', 'Languages', definition('ADD_LANGUAGE', 'A language is added.'))]],
			['/report/', [link('/specifications/#ADD_LANGUAGE', 'ADD_LANGUAGE'), link('../specifications/#languages', 'Languages'), link('https://example.org/#missing', 'External')]]
		));
	});

	await t.test('rejects a link to a missing anchor', () => {
		assert.throws(() => check(
			['/specifications/', [definition('ADD_LANGUAGE', 'A language is added.')]],
			['/report/', [link('/specifications/#REMOVED_LANGUAGE', 'REMOVED_LANGUAGE')]]
		), /Page \/report\/ links to the missing anchor \/specifications\/#REMOVED_LANGUAGE/);
	});

	await t.test('rejects a requirement defined twice', () => {
		assert.throws(() => check(
			['/configurator/', [definition('ADD_LANGUAGE', 'A language is added.')]],
			['/specifications/', [definition('ADD_LANGUAGE', 'A language is created.')]]
		), /Requirement "ADD_LANGUAGE" is defined twice, in pages \/configurator\/ and \/specifications\//);
	});

	await t.test('rejects a name that is not in upper snake case', () => {
		assert.throws(() => check(['/specifications/', [definition('add-language', 'A language is added.')]]), /Invalid requirement name "add-language"/);
	});

	await t.test('rejects a requirement without a statement', () => {
		assert.throws(() => check(['/specifications/', [definition('ADD_LANGUAGE', ' ')]]), /Requirement "ADD_LANGUAGE" in page \/specifications\/ has an empty statement/);
	});

	await t.test('rejects a requirement with an explicit id', () => {
		const tree = [{tag: 'li', attrs: {'data-requirement-id': 'ADD_LANGUAGE', 'id': 'add-language'}, content: ['A language is added.']}];
		assert.throws(() => check(['/specifications/', tree]), /Requirement "ADD_LANGUAGE" in page \/specifications\/ must not have an id/);
	});

	await t.test('rejects a requirement named like another id of the page', () => {
		const tree = [section('ADD_LANGUAGE', 'Languages', definition('ADD_LANGUAGE', 'A language is added.'))];
		assert.throws(() => check(['/specifications/', tree]), /Requirement "ADD_LANGUAGE" in page \/specifications\/ has the same name as another id of the page/);
	});
});
