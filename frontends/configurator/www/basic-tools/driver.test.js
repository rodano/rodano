import {Driver} from './driver.js';

export default async function test(bundle, assert) {
	bundle.begin();
	const container = document.createElement('div');
	document.body.appendChild(container);
	const driver = new Driver(window, container);

	await bundle.describe('Driver#waitFor', async feature => {
		await feature.it('returns an existing element immediately', async () => {
			const element = document.createElement('span');
			container.appendChild(element);
			assert.equal(await driver.waitFor('span', 0), element, 'Existing element is returned');
		});

		await feature.it('waits for an asynchronously inserted element', async () => {
			const element = document.createElement('time');
			const pending = driver.waitFor('time');
			window.setTimeout(() => container.appendChild(element), 200);
			assert.equal(await pending, element, 'Delayed element is returned');
		});

		await feature.it('waits for an element to match the requested state', async () => {
			const element = document.createElement('button');
			element.disabled = true;
			container.appendChild(element);
			const pending = driver.waitFor('button:not(:disabled)');
			window.setTimeout(() => { element.disabled = false; }, 50);
			assert.equal(await pending, element, 'Updated element is returned');
		});

		await feature.it('rejects when the selector does not match before the timeout', async () => {
			let error;
			try {
				await driver.waitFor('.missing', 50);
			}
			catch(reason) {
				error = reason;
			}
			assert.equal(error?.message, 'Timed out waiting for selector .missing', 'Timeout identifies the missing selector');
		});
	});

	container.remove();
	bundle.end();
}
