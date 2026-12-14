let mermaidPromise;
let diagramNumber = 0;

function getMermaid() {
	if(!mermaidPromise) {
		mermaidPromise = import('../vendor/mermaid/mermaid.esm.min.mjs').then(({default: mermaid}) => {
			mermaid.initialize({startOnLoad: false, layout: 'elk'});
			return mermaid;
		});
	}
	return mermaidPromise;
}

class MermaidDiagram extends HTMLElement {
	#diagram;
	#loadingIndicator;
	#source;
	#fullscreenButton;
	#fullscreenError;
	#renderPromise;
	#contentCreated = false;

	#onFullscreenChange = () => {
		const fullscreen = document.fullscreenElement === this;
		this.#fullscreenButton.textContent = fullscreen ? 'Exit fullscreen' : 'Fullscreen';
		this.#fullscreenButton.setAttribute('aria-pressed', fullscreen.toString());
	};

	#onFullscreenClick = async() => {
		try {
			if(document.fullscreenElement === this) {
				await document.exitFullscreen();
			}
			else {
				await this.requestFullscreen();
			}
			this.#fullscreenError.textContent = '';
		}
		catch(error) {
			console.error('Unable to change fullscreen mode:', error);
			this.#fullscreenError.textContent = `Fullscreen unavailable: ${error}`;
		}
	};

	constructor() {
		super();
	}

	connectedCallback() {
		this.classList.add('diagram-viewer');
		if(!this.#contentCreated) {
			this.#createContent();
			this.#contentCreated = true;
		}
		document.addEventListener('fullscreenchange', this.#onFullscreenChange);
		this.#fullscreenButton.addEventListener('click', this.#onFullscreenClick);
		this.#onFullscreenChange();
		this.#fullscreenButton.disabled = !document.fullscreenEnabled;
		if(!this.#renderPromise) {
			this.#renderPromise = this.#render();
		}
	}

	disconnectedCallback() {
		document.removeEventListener('fullscreenchange', this.#onFullscreenChange);
		this.#fullscreenButton.removeEventListener('click', this.#onFullscreenClick);
	}

	#createContent() {
		const label = this.getAttribute('label')?.trim() || 'Diagram';
		const title = document.createElement('p');
		title.className = 'diagram-title';
		title.textContent = label;

		this.#loadingIndicator = document.createElement('label');
		this.#loadingIndicator.className = 'diagram-loading';
		this.#loadingIndicator.textContent = 'Loading diagram...';
		this.#loadingIndicator.append(document.createElement('progress'));

		this.#diagram = document.createElement('div');
		this.#diagram.className = 'diagram';
		this.#diagram.setAttribute('role', 'region');
		this.#diagram.setAttribute('aria-label', label);
		this.#diagram.setAttribute('aria-busy', 'true');
		this.#diagram.tabIndex = 0;

		this.#source = document.createElement('pre');
		this.#source.className = 'mermaid';
		this.#source.dataset.renderStatus = 'pending';
		this.#source.hidden = true;
		this.#diagram.append(this.#source);

		const controls = document.createElement('div');
		controls.className = 'diagram-controls';
		controls.setAttribute('role', 'group');
		controls.setAttribute('aria-label', 'Diagram controls');

		this.#fullscreenButton = document.createElement('button');
		this.#fullscreenButton.type = 'button';
		this.#fullscreenButton.textContent = 'Fullscreen';
		this.#fullscreenButton.disabled = true;
		this.#fullscreenButton.hidden = true;

		this.#fullscreenError = document.createElement('span');
		this.#fullscreenError.setAttribute('role', 'status');
		this.#fullscreenError.setAttribute('aria-live', 'polite');

		controls.append(this.#fullscreenButton, this.#fullscreenError);
		this.append(title, this.#loadingIndicator, this.#diagram, controls);
	}

	async #render() {
		try {
			const src = this.getAttribute('src');
			if(!src) {
				throw new Error('Missing src attribute');
			}
			const [mermaid, response] = await Promise.all([getMermaid(), fetch(src)]);
			if(!response.ok) {
				throw new Error(`Unable to load ${src}: HTTP ${response.status}`);
			}
			const source = await response.text();
			const renderContainer = document.createElement('div');
			renderContainer.setAttribute('aria-hidden', 'true');
			renderContainer.style.position = 'fixed';
			renderContainer.style.inset = '0';
			renderContainer.style.visibility = 'hidden';
			renderContainer.style.pointerEvents = 'none';
			renderContainer.style.overflow = 'hidden';
			document.body.append(renderContainer);
			try {
				const {svg} = await mermaid.render(`mermaid-${diagramNumber++}`, source, renderContainer);
				const template = document.createElement('template');
				template.innerHTML = svg;
				const element = template.content.querySelector('svg');
				if(!element || !element.viewBox.baseVal.width || !element.viewBox.baseVal.height) {
					throw new Error('The rendered diagram has no dimensions');
				}
				element.setAttribute('width', element.viewBox.baseVal.width);
				element.setAttribute('height', element.viewBox.baseVal.height);
				element.style.removeProperty('max-width');
				element.style.setProperty('--diagram-width', `${element.viewBox.baseVal.width}px`);
				this.#source.replaceChildren(element);
				this.#source.hidden = false;
				this.#source.dataset.renderStatus = 'ready';
				this.#fullscreenButton.hidden = false;
			}
			finally {
				renderContainer.remove();
			}
		}
		catch(error) {
			this.#source.hidden = false;
			this.#source.textContent = `Unable to render diagram: ${error}`;
			this.#source.dataset.renderStatus = 'error';
			console.error('Unable to render diagram:', error);
		}
		finally {
			this.#loadingIndicator.remove();
			this.#diagram.removeAttribute('aria-busy');
		}
	}
}

if(!customElements.get('mermaid-diagram')) {
	customElements.define('mermaid-diagram', MermaidDiagram);
}
