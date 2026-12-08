const diagrams = Array.from(document.querySelectorAll('.mermaid'));

function reportError(diagram, error) {
	diagram.hidden = false;
	diagram.textContent = `Unable to render diagram: ${error}`;
	diagram.dataset.renderStatus = 'error';
	diagram.closest('.diagram')?.removeAttribute('aria-busy');
	console.error('Unable to render diagram:', error);
}

function initializeFullscreen(viewer, button, errorStatus) {
	function updateLabel() {
		const fullscreen = document.fullscreenElement === viewer;
		button.textContent = fullscreen ? 'Exit fullscreen' : 'Fullscreen';
		button.setAttribute('aria-pressed', fullscreen.toString());
	}

	button.addEventListener('click', async() => {
		try {
			if(document.fullscreenElement === viewer) {
				await document.exitFullscreen();
			}
			else {
				await viewer.requestFullscreen();
			}
			errorStatus.textContent = '';
		}
		catch(error) {
			console.error('Unable to change fullscreen mode:', error);
			errorStatus.textContent = `Fullscreen unavailable: ${error}`;
		}
	});
	document.addEventListener('fullscreenchange', updateLabel);
	button.disabled = false;
	updateLabel();
}

//the diagram is sized by the stylesheet, filling the available width inline and the whole screen in fullscreen
function initializeDiagram(diagram, svg) {
	const viewer = diagram.closest('.diagram-viewer');
	svg.style.removeProperty('max-width');
	svg.style.setProperty('--diagram-width', `${svg.viewBox.baseVal.width}px`);
	const fullscreenButton = viewer.querySelector('[data-fullscreen]');
	if(document.fullscreenEnabled && fullscreenButton) {
		initializeFullscreen(viewer, fullscreenButton, viewer.querySelector('[data-fullscreen-error]'));
	}
}

diagrams.forEach(diagram => {
	diagram.hidden = true;
});

try {
	const {default: mermaid} = await import('../vendor/mermaid/mermaid.esm.min.mjs');
	const renderContainer = document.createElement('div');
	renderContainer.setAttribute('aria-hidden', 'true');
	renderContainer.style.position = 'fixed';
	renderContainer.style.inset = '0';
	renderContainer.style.visibility = 'hidden';
	renderContainer.style.pointerEvents = 'none';
	renderContainer.style.overflow = 'hidden';
	document.body.append(renderContainer);
	mermaid.initialize({startOnLoad: false, layout: 'elk'});
	try {
		await Promise.all(diagrams.map(async(diagram, index) => {
			try {
				const {svg} = await mermaid.render(`mermaid-${index}`, diagram.textContent, renderContainer);
				const template = document.createElement('template');
				template.innerHTML = svg;
				const element = template.content.querySelector('svg');
				if(!element || !element.viewBox.baseVal.width || !element.viewBox.baseVal.height) {
					throw new Error('The rendered diagram has no dimensions');
				}
				element.setAttribute('width', element.viewBox.baseVal.width);
				element.setAttribute('height', element.viewBox.baseVal.height);
				diagram.replaceChildren(element);
				diagram.hidden = false;
				initializeDiagram(diagram, element);
				diagram.dataset.renderStatus = 'ready';
				diagram.closest('.diagram')?.removeAttribute('aria-busy');
			}
			catch(error) {
				reportError(diagram, error);
			}
		}));
	}
	finally {
		renderContainer.remove();
	}
}
catch(error) {
	diagrams.forEach(diagram => reportError(diagram, error));
}
