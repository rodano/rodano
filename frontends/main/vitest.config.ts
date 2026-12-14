import {defineConfig} from 'vitest/config';
import JUnitRequirementsReporter from './junit-requirements-reporter';

export default defineConfig({
	test: {
		globals: true,
		environment: 'jsdom',
		//requirement names are checked against the specifications when the traceability matrix is generated
		strictTags: false,
		reporters: [
			'verbose',
			new JUnitRequirementsReporter({suiteName: 'UI tests', outputFile: './test-output/results.xml'})
		]
	}
});
