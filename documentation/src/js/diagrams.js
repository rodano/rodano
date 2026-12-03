const diagrams = Array.from(document.querySelectorAll('.mermaid'));

function reportError(diagram, error) {
	diagram.textContent = `Unable to render diagram: ${error}`;
	diagram.dataset.renderStatus = 'error';
	console.error('Unable to render diagram:', error);
}

function initializeZoom(diagram, svg) {
	const viewer = diagram.closest('.diagram-viewer');
	const viewport = viewer.querySelector('.diagram');
	const {width, height} = svg.viewBox.baseVal;
	svg.style.maxWidth = 'none';
	svg.style.setProperty('--diagram-width', `${width}px`);

	let scale;
	function setZoom(value) {
		scale = Math.max(Number.EPSILON, Math.min(3, value));
		svg.style.width = `${width * scale}px`;
		svg.style.height = `${height * scale}px`;
	}
	function fitWidth() {
		setZoom(Math.min(1, viewport.clientWidth / width));
	}

	fitWidth();
	viewer.querySelector('[data-zoom="out"]').addEventListener('click', () => setZoom(scale / 1.25));
	viewer.querySelector('[data-zoom="in"]').addEventListener('click', () => setZoom(scale * 1.25));
	viewer.querySelector('[data-zoom="fit"]').addEventListener('click', fitWidth);
	viewer.querySelectorAll('[data-zoom]').forEach(button => {
		button.disabled = false;
	});
}

try {
	const {default: mermaid} = await import('../vendor/mermaid/mermaid.esm.min.mjs');
	mermaid.initialize({startOnLoad: false, layout: 'elk'});
	await Promise.all(diagrams.map(async(diagram, index) => {
		try {
			const {svg} = await mermaid.render(`mermaid-${index}`, diagram.textContent);
			const template = document.createElement('template');
			template.innerHTML = svg;
			const element = template.content.querySelector('svg');
			if(!element || !element.viewBox.baseVal.width || !element.viewBox.baseVal.height) {
				throw new Error('The rendered diagram has no dimensions');
			}
			element.setAttribute('width', element.viewBox.baseVal.width);
			element.setAttribute('height', element.viewBox.baseVal.height);
			diagram.replaceChildren(element);
			initializeZoom(diagram, element);
			diagram.dataset.renderStatus = 'ready';
		}
		catch(error) {
			reportError(diagram, error);
		}
	}));
}
catch(error) {
	diagrams.forEach(diagram => reportError(diagram, error));
}
