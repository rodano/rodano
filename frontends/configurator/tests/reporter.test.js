import assert from 'node:assert/strict';
import test from 'node:test';

import {Feature} from '../www/tools/feature.js';
import reporter from './reporter.js';

test('records explicit requirements without interpreting the description', async() => {
	const feature = new Feature('profiles');
	const reported = [];
	feature.addEventListener('specification', (_, specification) => reported.push(specification));
	let executions = 0;
	await feature.it('adds a profile', ['ADD_PROFILE', 'ADD_PROFILE'], async() => { executions++; });
	await feature.it('leaves (DELETE_PROFILE) as ordinary text', () => { executions++; });
	await feature.it('accepts an empty requirement list', [], () => { executions++; });
	await assert.rejects(feature.it('old argument order', () => {}, ['ADD_PROFILE']), /optionally preceded by an array of requirements/);

	assert.deepEqual(reported, [
		{message: 'adds a profile', requirements: ['ADD_PROFILE'], success: true},
		{message: 'leaves (DELETE_PROFILE) as ordinary text', requirements: [], success: true},
		{message: 'accepts an empty requirement list', requirements: [], success: true}
	]);
	assert.equal(executions, 3);
	assert.deepEqual(feature.specifications, reported);
});

test('records test failures with requirements', async t => {
	t.mock.method(console, 'log', () => {});
	const feature = new Feature('profiles');
	await feature.it('deletes a profile', ['DELETE_PROFILE'], () => { throw new Error('Deletion failed'); });
	assert.deepEqual(feature.specifications, [
		{message: 'deletes a profile', requirements: ['DELETE_PROFILE'], success: false, error: 'Deletion failed'}
	]);
});

test('writes requirements separately from configurator test descriptions', () => {
	const specifications = [
		{message: 'adds a profile', requirements: ['ADD_PROFILE'], success: true},
		{message: 'deletes profile', requirements: ['DELETE_PROFILE', 'DELETE_PROFILE_UPDATES_PROFILES'], success: false, error: 'Deletion failed'},
		{message: 'keeps normal parentheses (a profile)', requirements: [], success: true},
		{message: 'keeps uppercase parentheses (DELETE_PROFILE)', requirements: [], success: true},
		{message: 'works without requirements', requirements: [], success: true}
	];
	const suite = {
		name: 'Configurator',
		beginTime: new Date('2026-12-08T10:00:00Z'),
		bundles: [{features: [{name: 'profiles', specifications: specifications}]}],
		getSpecifications: () => specifications,
		getFailsNumber: () => 1,
		getDuration: () => 1000
	};
	const report = reporter('Configurator tests', [suite]);
	const cases = Array.from(report.root().node.getElementsByTagName('testcase'));
	assert.deepEqual(cases.map(test_case => ({
		name: test_case.getAttribute('name'),
		description: test_case.getAttribute('description'),
		requirements: Array.from(test_case.getElementsByTagName('requirement')).map(requirement => requirement.getAttribute('name'))
	})), [
		{name: 'profiles', description: 'adds a profile', requirements: ['ADD_PROFILE']},
		{name: 'profiles', description: 'deletes profile', requirements: ['DELETE_PROFILE', 'DELETE_PROFILE_UPDATES_PROFILES']},
		{name: 'profiles', description: 'keeps normal parentheses (a profile)', requirements: []},
		{name: 'profiles', description: 'keeps uppercase parentheses (DELETE_PROFILE)', requirements: []},
		{name: 'profiles', description: 'works without requirements', requirements: []}
	]);
	assert.equal(cases[1].getElementsByTagName('failure')[0].getAttribute('message'), 'Deletion failed');
});
