const sum_callback = (previous, current) => previous + current;

function contribute(report, suite) {
	const test_suite = report.createFullElement('testsuite', {
		name: suite.name,
		hostname: window.navigator.userAgent,
		failures: suite.getFailsNumber(),
		tests: suite.getSpecifications().length,
		time: suite.getDuration() / 1000,
		timestamp: suite.beginTime.toISOString()
	});
	report.documentElement.appendChild(test_suite);
	//add properties
	const properties = report.createElement('properties');
	test_suite.appendChild(properties);
	properties.appendChild(report.createFullElement('property', {name: 'platform', value: window.navigator.platform}));
	properties.appendChild(report.createFullElement('property', {name: 'os.name', value: window.navigator.userAgent}));
	//add test cases
	suite.bundles.flatMap(bundle => bundle.features).forEach(feature => {
		feature.specifications.forEach(specification => {
			const test_case = report.createFullElement('testcase', {name: feature.name, description: specification.message});
			specification.requirements.forEach(name => test_case.appendChild(report.createFullElement('requirement', {name: name})));
			if(!specification.success) {
				test_case.appendChild(report.createFullElement('failure', {message: specification.error}));
			}
			test_suite.appendChild(test_case);
		});
	});
}

export default function(name, suites) {
	//generate report from bundle asserts
	const report = document.implementation.createDocument(null, 'testsuites', null);
	//add information
	report.documentElement.setAttribute('name', name);
	report.documentElement.setAttribute('failures', suites.map(s => s.getFailsNumber()).reduce(sum_callback));
	report.documentElement.setAttribute('tests', suites.map(s => s.getSpecifications().length).reduce(sum_callback));
	report.documentElement.setAttribute('time', (suites.map(s => s.getDuration()).reduce(sum_callback) / 1000).toString());
	suites.map(s => contribute(report, s));
	return report;
}
