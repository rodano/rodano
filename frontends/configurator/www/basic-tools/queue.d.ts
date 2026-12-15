import './extension.js';
/**
 * A queue for executing promises sequentially.
 * @template [T=unknown]
 */
export declare class Queue<T = unknown> {
    /**@type {(() => Promise<T>)[]} */
    promises: (() => Promise<T>)[];
    resultCallback: ((result: T) => void) | undefined;
    running: (() => Promise<T>) | undefined;
    endCallback: (() => void) | undefined;
    exceptionCallback: ((exception: unknown) => void) | undefined;
    /**
     * Create a new queue
     * @param {(result: T) => void} [result_callback] - Optional callback invoked with each promise result
     */
    constructor(result_callback?: (result: T) => void);
    /**
     * Runs the next promise in the queue.
     * @returns {void}
     */
    run(): void;
    /**
     * Adds a promise to the queue.
     * @param {() => Promise<T>} promiser - A function that returns a promise
     * @returns {Queue<T>} This queue instance for chaining
     */
    add(promiser: () => Promise<T>): Queue<T>;
    /**
     * Add multiple promises to the queue
     * @param {(() => Promise<T>)[]} promisers - An array of functions that return promises
     * @returns {Queue<T>} This queue instance for chaining
     */
    addAll(promisers: (() => Promise<T>)[]): Queue<T>;
    /**
     * Clears all promises from the queue.
     * @returns {Queue<T>} This queue instance for chaining
     */
    clear(): Queue<T>;
    /**
     * Set a callback to be invoked when all promises have completed
     * @param {() => void} callback - The callback to invoke on completion
     * @returns {Queue<T>} This queue instance for chaining
     */
    then(callback: () => void): Queue<T>;
    /**
     * Set a callback to be invoked when a promise rejects
     * @param {(exception: unknown) => void} callback - The callback to invoke on error
     * @returns {Queue<T>} This queue instance for chaining
     */
    catch(callback: (exception: unknown) => void): Queue<T>;
}
