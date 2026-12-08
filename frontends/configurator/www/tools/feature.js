import {UUID} from '../basic-tools/uuid.js';

export class Feature {
	constructor(name) {
		this.id = UUID.Generate();
		this.name = name;
		this.specifications = [];
		this.listeners = {
			specification: []
		};
	}
	addEventListener(event, callback) {
		this.listeners[event].push(callback);
	}
	async it(message, requirements, block) {
		const no_requirements = typeof requirements === 'function' && block === undefined;
		if(!no_requirements && (!Array.isArray(requirements) || typeof block !== 'function')) {
			throw new TypeError('Expected a test function, optionally preceded by an array of requirements');
		}
		const test = no_requirements ? requirements : block;
		const specification = {message: message, requirements: no_requirements ? [] : [...new Set(requirements)]};
		try {
			await test.call();
			specification.success = true;
		}
		catch(exception) {
			console.log(exception);
			specification.success = false;
			specification.error = exception.message;
		}
		this.specifications.push(specification);
		//callback
		this.listeners['specification'].forEach(c => c.call(undefined, this, specification));
	}
}
