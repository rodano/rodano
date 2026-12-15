/**
 * Calculate properties for mouse events based on the position of an element
 * @param {Window} window - The window object to use for creating events and accessing the document
 * @param {HTMLElement} element - The element to use for calculating mouse event properties
 * @returns {{view: Window, bubbles: boolean, cancelable: boolean, detail: number, clientX?: number, clientY?: number}} Properties used to construct a synthetic mouse event
 */
function mouse_event_properties(window, element) {
	const properties = {
		view: window,
		bubbles: true,
		cancelable: true,
		detail: 1
	};
	//try to put the event at the right position
	//this may not always been possible if the element does not appear on screen (due to a scroll for example)
	const rect = element.getBoundingClientRect();
	if(rect.x > 0) {
		properties.clientX = rect.x;
	}
	if(rect.y > 0) {
		properties.clientY = rect.y;
	}
	return properties;
}

/**
 * Drive DOM queries and synthetic user interactions in a window and query root.
 * Events are untrusted and do not reproduce all browser default actions of real user input.
 */
export class Driver {
	/**
	 * Create a driver for a window and an optional scoped query root
	 * @param {Window & typeof globalThis} [win] - Window providing DOM constructors and timers; defaults to the global window
	 * @param {Document | HTMLElement | ShadowRoot} [doc] - Query and keyboard-event root; defaults to the global document
	 */
	constructor(win, doc) {
		this.window = win || window;
		this.document = doc || document;
		this.scripts = [];
	}

	/**
	 * Throw an error created in the configured window
	 * @param {string} error - Error message
	 * @returns {never} This method always throws
	 * @throws {Error} Always throws with the supplied message
	 */
	throwError(error) {
		throw new this.window.Error(error);
	}

	/**
	 * Dispatch a bubbling, cancelable synthetic change event
	 * @param {EventTarget} element - Target receiving the event
	 * @returns {void}
	 */
	#triggerChange(element) {
		const change = new this.window.UIEvent('change', {bubbles: true, cancelable: true});
		element.dispatchEvent(change);
	}

	/**
	 * Dispatch a bubbling, cancelable synthetic input event
	 * @param {EventTarget} element - Target receiving the event
	 * @returns {void}
	 */
	#triggerInput(element) {
		const input = new this.window.InputEvent('input', {bubbles: true, cancelable: true});
		element.dispatchEvent(input);
	}

	/**
	 * Dispatch a synthetic keydown event
	 * @param {EventTarget} element - Target receiving the event
	 * @param {string} key - KeyboardEvent.key value
	 * @returns {void}
	 */
	#triggerKeydown(element, key) {
		const keydown = new this.window.KeyboardEvent('keydown', {key: key, bubbles: true, cancelable: true});
		element.dispatchEvent(keydown);
	}

	/**
	 * Dispatch a synthetic legacy keypress event
	 * @param {EventTarget} element - Target receiving the event
	 * @param {string} key - KeyboardEvent.key value
	 * @returns {void}
	 */
	#triggerKeypress(element, key) {
		const keydown = new this.window.KeyboardEvent('keypress', {key: key, bubbles: true, cancelable: true});
		element.dispatchEvent(keydown);
	}

	/**
	 * Dispatch a synthetic keyup event
	 * @param {EventTarget} element - Target receiving the event
	 * @param {string} key - KeyboardEvent.key value
	 * @returns {void}
	 */
	#triggerKeyup(element, key) {
		const keydown = new this.window.KeyboardEvent('keyup', {key: key, bubbles: true, cancelable: true});
		element.dispatchEvent(keydown);
	}

	/**
	 * Find the first matching element without checking visibility, or return a supplied element
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @returns {Promise<HTMLElement>} The matching or supplied element
	 * @throws {Error} Rejects for an empty selector, a missing match, or invalid CSS
	 */
	find(selector) {
		return new this.window.Promise((resolve, reject) => {
			//exclude empty selector
			if(!selector) {
				this.throwError('A valid selector or a HTMLElement must provided');
				reject();
			}

			//if selector is a string (as it should be), retrieve the associated element in the dom
			if(String.isString(selector)) {
				//try to find element
				const element = /**@type {HTMLElement | null} */ (this.document.querySelector(selector));
				if(!element) {
					this.throwError(`No element match selector ${selector}`);
				}
				resolve(element);
			}
			//consider that the selector is already an element
			else {
				resolve(selector);
			}
		});
	}

	/**
	 * Wait until an element matches a selector in the driver's document
	 * @param {string} selector - Selector of the element to wait for
	 * @param {number} [timeout] - Maximum wait in milliseconds (default 5000); zero checks only once
	 * @returns {Promise<Element>} The matching element, without checking visibility
	 */
	async waitFor(selector, timeout = 5000) {
		const deadline = this.window.performance.now() + timeout;
		while(true) {
			const element = this.document.querySelector(selector);
			if(element) {
				return element;
			}
			const remaining = deadline - this.window.performance.now();
			if(remaining <= 0) {
				this.throwError(`Timed out waiting for selector ${selector}`);
			}
			//polling also detects selector state changes that do not mutate the DOM.
			//eslint-disable-next-line no-await-in-loop -- Each poll must wait before querying again.
			await this.wait(Math.min(25, remaining));
		}
	}

	/**
	 * Find an element and reject display:none elements unless hidden elements are allowed.
	 * This check does not guarantee that the element is on screen or unobscured.
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @param {{hidden?: boolean}} [options] - Set hidden to skip the display check
	 * @returns {Promise<HTMLElement>} The matching or supplied element
	 * @throws {Error} Rejects if lookup fails or the display check fails
	 */
	async get(selector, options) {
		const element = await this.find(selector);
		if(!options || !options.hidden) {
			//check if element is visible
			//this is a first quick test that works most of the time, but not for fixed elements
			if(!element.offsetParent) {
				//do advanced check that takes more time but is reliable
				const style = this.window.getComputedStyle(element);
				if(style.display === 'none') {
					this.throwError(`Element is not visible ${selector}`);
				}
			}
		}
		return element;
	}

	/**
	 * Query the open shadow root of a host element
	 * @param {string | HTMLElement} selector - Host selector or element
	 * @param {string} shadow_selector - CSS selector within the shadow root
	 * @param {{hidden?: boolean}} [options] - Host lookup options
	 * @returns {Promise<Element>} The matching shadow descendant
	 * @throws {Error} Rejects if the host, open shadow root, or descendant is missing, or CSS is invalid
	 */
	async getShadow(selector, shadow_selector, options) {
		const element = await this.get(selector, options);
		if(!element.shadowRoot) {
			this.throwError(`No open shadow root for selector ${selector}`);
		}
		const match = element.shadowRoot.querySelector(shadow_selector);
		if(!match) {
			this.throwError(`No element match shadow selector ${shadow_selector} for selector ${selector}`);
		}
		return match;
	}

	/**
	 * Find the first deepest descendant, or the root itself, with exactly matching text
	 * @param {string | HTMLElement} selector - Root selector or element
	 * @param {string} text - Exact textContent to match
	 * @returns {Promise<Element>} The first depth-first match
	 * @throws {Error} Rejects if root lookup fails or no element has the requested text
	 */
	async getByText(selector, text) {
		const element = await this.get(selector);

		/**
		 * Recursively find the deepest descendant whose text content matches
		 * @param {Element} current - Subtree root to search
		 * @returns {Element | undefined} The deepest match, if any
		 */
		const find_in = current => {
			const children = Array.prototype.slice.call(current.children);
			//search in descendants first to return the most specific matching element
			for(const child of children) {
				const match = find_in(child);
				if(match) {
					return match;
				}
			}
			//fall back to the current element if its text content matches
			return current.textContent === text ? current : undefined;
		};
		const match = find_in(element);
		if(!match) {
			this.throwError(`No element match text ${text} for selector ${selector}`);
		}
		return match;
	}

	/**
	 * Read an element's text content
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @returns {Promise<string | null>} The element's textContent
	 */
	async getTextContent(selector) {
		const element = await this.get(selector);
		return element.textContent;
	}

	/**
	 * Read the string value of a form control
	 * @param {string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} selector - Selector or form control
	 * @returns {Promise<string>} The control's value
	 */
	async getValue(selector) {
		const element = /**@type {HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} */ (await this.get(selector));
		return element.value;
	}

	/**
	 * Read the string value of a form control in an open shadow root
	 * @param {string | HTMLElement} selector - Host selector or element
	 * @param {string} shadow_selector - CSS selector of the shadow form control
	 * @returns {Promise<string>} The control's value
	 */
	async getValueShadow(selector, shadow_selector) {
		const element = /**@type {HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} */ (await this.getShadow(selector, shadow_selector));
		return element.value;
	}

	/**
	 * Read an inline style property without checking element visibility
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @param {keyof CSSStyleDeclaration} style - JavaScript style property name (not a computed style)
	 * @returns {Promise<CSSStyleDeclaration[keyof CSSStyleDeclaration]>} The inline property value
	 */
	async getStyle(selector, style) {
		const element = await this.find(selector);
		return element.style[style];
	}

	/**
	 * Evaluate a callback against an element with the configured window as this
	 * @template T
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @param {(this: Window & typeof globalThis, element: HTMLElement) => T} evaluator - Callback to invoke
	 * @param {{hidden?: boolean}} [options] - Element lookup options
	 * @returns {Promise<T>} The callback result, awaiting promises
	 */
	async eval(selector, evaluator, options) {
		return evaluator.call(this.window, await this.get(selector, options));
	}

	/**
	 * Evaluate a callback against a shadow descendant with the configured window as this
	 * Options are passed to the callback, not to the host lookup.
	 * @template T, O
	 * @param {string | HTMLElement} selector - Host selector or element
	 * @param {string} shadow_selector - CSS selector within the shadow root
	 * @param {(this: Window & typeof globalThis, element: Element, options: O | undefined) => T} evaluator - Callback to invoke
	 * @param {O} [options] - Optional callback argument
	 * @returns {Promise<T>} The callback result, awaiting promises
	 */
	async evalShadow(selector, shadow_selector, evaluator, options) {
		return evaluator.call(this.window, await this.getShadow(selector, shadow_selector), options);
	}

	/**
	 * Focus an element after the default display check
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @returns {Promise<void>}
	 */
	async focus(selector) {
		const element = await this.get(selector);
		element.focus();
	}

	/**
	 * Dispatch a synthetic click after focusing the element
	 * @param {string | HTMLElement} selector - The HTML element (or a string selector) to click
	 * @param {{hidden?: boolean}} [options] - Element lookup options
	 * @returns {Promise<void>}
	 */
	async click(selector, options) {
		const element = await this.get(selector, options);
		element.focus();
		const click = new this.window.MouseEvent('click', mouse_event_properties(this.window, element));
		element.dispatchEvent(click);
	}

	/**
	 * Dispatch a synthetic dblclick event without preceding click events
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @returns {Promise<void>}
	 */
	async doubleClick(selector) {
		const element = await this.get(selector);
		const dblclick = new this.window.MouseEvent('dblclick', mouse_event_properties(this.window, element));
		element.dispatchEvent(dblclick);
	}

	/**
	 * Dispatch a synthetic contextmenu event
	 * @param {string | HTMLElement} selector - CSS selector or existing HTML element
	 * @returns {Promise<void>}
	 */
	async contextMenu(selector) {
		const element = await this.get(selector);
		const contextmenu = new this.window.MouseEvent('contextmenu', mouse_event_properties(this.window, element));
		element.dispatchEvent(contextmenu);
	}

	/**
	 * Dispatch dragstart, dragenter, drop, and dragend with a shared DataTransfer
	 * Does not simulate pointer movement or intermediate dragover events.
	 * @param {string | HTMLElement} draggable_selector - Source selector or element
	 * @param {string | HTMLElement} droppable_selector - Drop target selector or element
	 * @returns {Promise<void>}
	 */
	async dragAndDrop(draggable_selector, droppable_selector) {
		const draggable = await this.get(draggable_selector);
		const droppable = await this.get(droppable_selector);
		const data_transfer = new this.window.DataTransfer();

		const dragstart = new this.window.DragEvent('dragstart', {bubbles: true, cancelable: true, dataTransfer: data_transfer});
		draggable.dispatchEvent(dragstart);

		const dragenter = new this.window.DragEvent('dragenter', {bubbles: true, cancelable: true, dataTransfer: data_transfer});
		droppable.dispatchEvent(dragenter);

		const drop = new this.window.DragEvent('drop', {bubbles: true, cancelable: true, dataTransfer: data_transfer});
		droppable.dispatchEvent(drop);

		const dragend = new this.window.DragEvent('dragend', {bubbles: true, cancelable: true, dataTransfer: data_transfer});
		draggable.dispatchEvent(dragend);
	}

	/**
	 * Set a form control's value, then dispatch change followed by input
	 * Does not simulate typing individual keys.
	 * @param {string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} selector - Selector or form control
	 * @param {string} value - New control value
	 * @returns {Promise<void>}
	 */
	async type(selector, value) {
		const element = /**@type {HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} */ (await this.get(selector));
		element.value = value;
		//trigger change event manually because it is not fired by the browser when the value is set with js
		this.#triggerChange(element);
		this.#triggerInput(element);
	}

	/**
	 * Set a checkbox or radio control's checked state to true and dispatch change
	 * @param {string | HTMLInputElement} selector - Selector or input element
	 * @returns {Promise<void>}
	 */
	async check(selector) {
		const element = /**@type {HTMLInputElement} */ (await this.get(selector));
		element.checked = true;
		this.#triggerChange(element);
	}

	/**
	 * Set a checkbox or radio control's checked state to false and dispatch change
	 * @param {string | HTMLInputElement} selector - Selector or input element
	 * @returns {Promise<void>}
	 */
	async uncheck(selector) {
		const element = /**@type {HTMLInputElement} */ (await this.get(selector));
		element.checked = false;
		this.#triggerChange(element);
	}

	/**
	 * Dispatch a synthetic submit event without native validation or form submission
	 * @param {string | HTMLFormElement} selector - Selector or form element
	 * @returns {Promise<void>}
	 */
	async submit(selector) {
		const element = await this.get(selector);
		const submit = new this.window.SubmitEvent('submit', {bubbles: true, cancelable: true});
		element.dispatchEvent(submit);
		//submit event could throw an exception if form is not valid
	}

	/**
	 * Simulate a sequence of key presses on an element
	 * sequence must be an array of key like explained here https://developer.mozilla.org/en-US/docs/Web/API/KeyboardEvent/key
	 * that means you can send letters or digits directly such as "0", "4", "a" or "h" but not "Number0", "Number4", "KeyQ" or "KeyH"
	 * you can also send other keys such as "Escape", "F2", "PageDown"
	 * a valid sequence is ['a', 'Escape', 'q', '5', 'PageDown']
	 * this code does not manage modifier keys (such as "Ctrl", "Alt" or "Shift") and only set the key property of the event (and not the code property)
	 * @param {string[]} sequence - An array of key to press (see https://developer.mozilla.org/en-US/docs/Web/API/KeyboardEvent/key)
	 * @param {string | HTMLElement} [selector] - Target selector or element; defaults to the configured root
	 * @returns {Promise<void>}
	 */
	async press(sequence, selector) {
		//keys are usually sent on the whole document element
		const element = selector ? await this.get(selector) : this.document;
		sequence.forEach(k => {
			this.#triggerKeydown(element, k);
			this.#triggerKeypress(element, k);
			this.#triggerKeyup(element, k);
		});
	}

	/**
	 * Wait for a specified time
	 * @param {number} [time] - Time to wait in milliseconds (default 100)
	 * @returns {Promise<void>} A promise that resolves after the specified time
	 */
	wait(time = 100) {
		return new Promise(resolve => {
			const timeout = time;
			this.window.setTimeout(resolve, timeout);
		});
	}
}
