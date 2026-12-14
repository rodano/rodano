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
			page: {url: '/specifications/', title: 'Specifications'}
		}]);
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
