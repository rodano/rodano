import {readFile, writeFile} from 'node:fs/promises';
import path from 'node:path';
import puppeteer from 'puppeteer';
import {Xslt, XmlParser} from 'xslt-processor';

//share the font of the documentation, embedded so that the PDF does not depend on the network
const FONTS_PATH = path.resolve(import.meta.dirname, '../../../documentation/src/fonts');
const FONTS = [
	{weight: 400, file: 'roboto-v47-latin-regular.woff2'},
	{weight: 700, file: 'roboto-v47-latin-700.woff2'}
];

async function font_faces() {
	const faces = await Promise.all(FONTS.map(async font => {
		const data = await readFile(path.join(FONTS_PATH, font.file), 'base64');
		return `@font-face { font-family: 'Roboto'; font-weight: ${font.weight}; src: url(data:font/woff2;base64,${data}) format('woff2'); }`;
	}));
	return faces.join('\n');
}

//header and footer are rendered separately from the page, so they need their own font declaration
function margin_box(fonts, content) {
	return `<style>${fonts}</style><p style="font-family: 'Roboto', sans-serif; font-size: 8px; color: black; margin: auto; text-align: center;">${content}</p>`;
}

function header(fonts, date) {
	const timestamp = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(date) ? ` - ${date}` : '';
	return margin_box(fonts, `<span class="title"></span>${timestamp}`);
}

function footer(fonts) {
	return margin_box(fonts, '<span class="pageNumber"></span> of <span class="totalPages"></span>');
}

export default async function generate_pdf(report_path, pdf_path, version = '') {
	console.log(`Generating PDF report from ${report_path}...`);
	const [report, stylesheet, fonts] = await Promise.all([
		readFile(report_path, 'utf8'),
		readFile(path.join(import.meta.dirname, 'junit.xsl'), 'utf8'),
		font_faces()
	]);

	console.log('Transforming report to HTML...');
	const parser = new XmlParser();
	const transformed = await new Xslt({parameters: [{name: 'version', value: version}]}).xsltProcess(parser.xmlParse(report), parser.xmlParse(stylesheet));
	//keep the rendered HTML next to the PDF, with its fonts, so that the rendering can be checked and improved in a browser
	const html = transformed.replace('</head>', `<style>${fonts}</style></head>`);
	const html_path = path.join(path.dirname(pdf_path), `${path.basename(pdf_path, path.extname(pdf_path))}.html`);
	await writeFile(html_path, html);
	console.log(`HTML report generated: ${path.resolve(html_path)}`);

	console.log('Launching browser...');
	//the sandbox cannot start on runners that restrict unprivileged user namespaces
	const browser = await puppeteer.launch({args: ['--no-sandbox']});
	try {
		const page = await browser.newPage();
		await page.setContent(html);
		await page.evaluate('document.fonts.ready');
		const runDate = await page.$$eval('#run-date', elements => elements[0]?.getAttribute('datetime') ?? '');

		console.log(`Exporting PDF report ${pdf_path}...`);
		await page.pdf({
			path: pdf_path,
			displayHeaderFooter: true,
			format: 'A4',
			landscape: true,
			margin: {top: '1.5cm', bottom: '1.5cm', left: '0.5cm', right: '0.5cm'},
			headerTemplate: header(fonts, runDate),
			footerTemplate: footer(fonts)
		});
	}
	finally {
		await browser.close();
	}
	console.log(`PDF report generated: ${path.resolve(pdf_path)}`);
}
