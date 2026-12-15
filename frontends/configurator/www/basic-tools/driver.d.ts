/**
 * Drive DOM queries and synthetic user interactions in a window and query root.
 * Events are untrusted and do not reproduce all browser default actions of real user input.
 */
export declare class Driver {
    #private;
    window: Window & typeof globalThis;
    document: Document | HTMLElement | ShadowRoot;
    scripts: any[];
    /**
     * Create a driver for a window and an optional scoped query root
     * @param {Window & typeof globalThis} [win] - Window providing DOM constructors and timers; defaults to the global window
     * @param {Document | HTMLElement | ShadowRoot} [doc] - Query and keyboard-event root; defaults to the global document
     */
    constructor(win?: Window & typeof globalThis, doc?: Document | HTMLElement | ShadowRoot);
    /**
     * Throw an error created in the configured window
     * @param {string} error - Error message
     * @returns {never} This method always throws
     * @throws {Error} Always throws with the supplied message
     */
    throwError(error: string): never;
    /**
     * Find the first matching element without checking visibility, or return a supplied element
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @returns {Promise<HTMLElement>} The matching or supplied element
     * @throws {Error} Rejects for an empty selector, a missing match, or invalid CSS
     */
    find(selector: string | HTMLElement): Promise<HTMLElement>;
    /**
     * Wait until an element matches a selector in the driver's document
     * @param {string} selector - Selector of the element to wait for
     * @param {number} [timeout] - Maximum wait in milliseconds (default 5000); zero checks only once
     * @returns {Promise<Element>} The matching element, without checking visibility
     */
    waitFor(selector: string, timeout?: number): Promise<Element>;
    /**
     * Find an element and reject display:none elements unless hidden elements are allowed.
     * This check does not guarantee that the element is on screen or unobscured.
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @param {{hidden?: boolean}} [options] - Set hidden to skip the display check
     * @returns {Promise<HTMLElement>} The matching or supplied element
     * @throws {Error} Rejects if lookup fails or the display check fails
     */
    get(selector: string | HTMLElement, options?: {
        hidden?: boolean;
    }): Promise<HTMLElement>;
    /**
     * Query the open shadow root of a host element
     * @param {string | HTMLElement} selector - Host selector or element
     * @param {string} shadow_selector - CSS selector within the shadow root
     * @param {{hidden?: boolean}} [options] - Host lookup options
     * @returns {Promise<Element>} The matching shadow descendant
     * @throws {Error} Rejects if the host, open shadow root, or descendant is missing, or CSS is invalid
     */
    getShadow(selector: string | HTMLElement, shadow_selector: string, options?: {
        hidden?: boolean;
    }): Promise<Element>;
    /**
     * Find the first deepest descendant, or the root itself, with exactly matching text
     * @param {string | HTMLElement} selector - Root selector or element
     * @param {string} text - Exact textContent to match
     * @returns {Promise<Element>} The first depth-first match
     * @throws {Error} Rejects if root lookup fails or no element has the requested text
     */
    getByText(selector: string | HTMLElement, text: string): Promise<Element>;
    /**
     * Read an element's text content
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @returns {Promise<string | null>} The element's textContent
     */
    getTextContent(selector: string | HTMLElement): Promise<string | null>;
    /**
     * Read the string value of a form control
     * @param {string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} selector - Selector or form control
     * @returns {Promise<string>} The control's value
     */
    getValue(selector: string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement): Promise<string>;
    /**
     * Read the string value of a form control in an open shadow root
     * @param {string | HTMLElement} selector - Host selector or element
     * @param {string} shadow_selector - CSS selector of the shadow form control
     * @returns {Promise<string>} The control's value
     */
    getValueShadow(selector: string | HTMLElement, shadow_selector: string): Promise<string>;
    /**
     * Read an inline style property without checking element visibility
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @param {keyof CSSStyleDeclaration} style - JavaScript style property name (not a computed style)
     * @returns {Promise<CSSStyleDeclaration[keyof CSSStyleDeclaration]>} The inline property value
     */
    getStyle(selector: string | HTMLElement, style: keyof CSSStyleDeclaration): Promise<CSSStyleDeclaration[keyof CSSStyleDeclaration]>;
    /**
     * Evaluate a callback against an element with the configured window as this
     * @template T
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @param {(this: Window & typeof globalThis, element: HTMLElement) => T} evaluator - Callback to invoke
     * @param {{hidden?: boolean}} [options] - Element lookup options
     * @returns {Promise<T>} The callback result, awaiting promises
     */
    eval<T>(selector: string | HTMLElement, evaluator: (this: Window & typeof globalThis, element: HTMLElement) => T, options?: {
        hidden?: boolean;
    }): Promise<T>;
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
    evalShadow<T, O>(selector: string | HTMLElement, shadow_selector: string, evaluator: (this: Window & typeof globalThis, element: Element, options: O | undefined) => T, options?: O): Promise<T>;
    /**
     * Focus an element after the default display check
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @returns {Promise<void>}
     */
    focus(selector: string | HTMLElement): Promise<void>;
    /**
     * Dispatch a synthetic click after focusing the element
     * @param {string | HTMLElement} selector - The HTML element (or a string selector) to click
     * @param {{hidden?: boolean}} [options] - Element lookup options
     * @returns {Promise<void>}
     */
    click(selector: string | HTMLElement, options?: {
        hidden?: boolean;
    }): Promise<void>;
    /**
     * Dispatch a synthetic dblclick event without preceding click events
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @returns {Promise<void>}
     */
    doubleClick(selector: string | HTMLElement): Promise<void>;
    /**
     * Dispatch a synthetic contextmenu event
     * @param {string | HTMLElement} selector - CSS selector or existing HTML element
     * @returns {Promise<void>}
     */
    contextMenu(selector: string | HTMLElement): Promise<void>;
    /**
     * Dispatch dragstart, dragenter, drop, and dragend with a shared DataTransfer
     * Does not simulate pointer movement or intermediate dragover events.
     * @param {string | HTMLElement} draggable_selector - Source selector or element
     * @param {string | HTMLElement} droppable_selector - Drop target selector or element
     * @returns {Promise<void>}
     */
    dragAndDrop(draggable_selector: string | HTMLElement, droppable_selector: string | HTMLElement): Promise<void>;
    /**
     * Set a form control's value, then dispatch change followed by input
     * Does not simulate typing individual keys.
     * @param {string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement} selector - Selector or form control
     * @param {string} value - New control value
     * @returns {Promise<void>}
     */
    type(selector: string | HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement, value: string): Promise<void>;
    /**
     * Set a checkbox or radio control's checked state to true and dispatch change
     * @param {string | HTMLInputElement} selector - Selector or input element
     * @returns {Promise<void>}
     */
    check(selector: string | HTMLInputElement): Promise<void>;
    /**
     * Set a checkbox or radio control's checked state to false and dispatch change
     * @param {string | HTMLInputElement} selector - Selector or input element
     * @returns {Promise<void>}
     */
    uncheck(selector: string | HTMLInputElement): Promise<void>;
    /**
     * Dispatch a synthetic submit event without native validation or form submission
     * @param {string | HTMLFormElement} selector - Selector or form element
     * @returns {Promise<void>}
     */
    submit(selector: string | HTMLFormElement): Promise<void>;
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
    press(sequence: string[], selector?: string | HTMLElement): Promise<void>;
    /**
     * Wait for a specified time
     * @param {number} [time] - Time to wait in milliseconds (default 100)
     * @returns {Promise<void>} A promise that resolves after the specified time
     */
    wait(time?: number): Promise<void>;
}
