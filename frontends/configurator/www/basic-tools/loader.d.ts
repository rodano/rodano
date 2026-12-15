export declare class Loader {
    document: Document;
    url: any;
    nocache: boolean;
    /**
     * Create a Loader instance
     * @param {Document} [doc] - The document where scripts must be loaded (defaults to global document)
     * @param {Record<string, unknown>} [parameters] - Optional parameters to bind to the instance
     */
    constructor(doc?: Document, parameters?: Record<string, unknown>);
    /**
     * Build a full URL by combining base URL with the given path
     * @param {string} url - The URL path to build
     * @returns {string} The full URL with optional cache-busting timestamp
     */
    buildUrl(url: string): string;
    /**
     * Load a JavaScript file dynamically
     * @param {string} js - The URL of the JavaScript file to load
     * @param {string} type - The type attribute for the script element (e.g., "text/javascript" or "module")
     * @returns {Promise<HTMLScriptElement>} The added script, or the existing matching script
     */
    loadJavascript(js: string, type: string): Promise<HTMLScriptElement>;
    /**
     * Load a library (JavaScript file)
     * @param {string} library - The URL of the library to load
     * @returns {Promise<HTMLScriptElement>} The added or existing script
     */
    loadLibrary(library: string): Promise<HTMLScriptElement>;
    /**
     * Load a module (JavaScript module file)
     * @param {string} mod - The URL of the module to load
     * @returns {Promise<HTMLScriptElement>} The added or existing module script
     */
    loadModule(mod: string): Promise<HTMLScriptElement>;
    /**
     * Load multiple libraries sequentially
     * @param {string[]} libraries - The URLs of the libraries to load
     * @returns {Promise<HTMLScriptElement[]>} The script elements in input order
     */
    loadQueuedLibraries(libraries: string[]): Promise<HTMLScriptElement[]>;
    /**
     * Load multiple libraries concurrently
     * @param {string[]} libraries - The URLs of the libraries to load
     * @returns {Promise<HTMLScriptElement[]>} The script elements in input order once all libraries are loaded
     */
    loadConcurrentLibraries(libraries: string[]): Promise<HTMLScriptElement[]>;
    /**
     * Load a CSS file dynamically
     * @param {string} css - The URL of the CSS file to load
     * @returns {Promise<HTMLLinkElement>} The added stylesheet link, or the existing matching link
     */
    loadCSS(css: string): Promise<HTMLLinkElement>;
    /**
     * Load an HTML file dynamically
     * @param {string} html - The URL of the HTML file to load
     * @param {Node} container - The container to append the loaded HTML to
     * @returns {Promise<Element>} The first body element imported and appended to the container
     */
    loadHTML(html: string, container: Node): Promise<Element>;
    /**
     * Load an HTML template dynamically
     * Import the first element from the loaded document's head into the container.
     * @param {string} html - The URL of the HTML template to load
     * @param {Node} container - The container to append the template to
     * @returns {Promise<Element>} The first head element imported and appended to the container
     */
    loadHTMLTemplate(html: string, container: Node): Promise<Element>;
}
