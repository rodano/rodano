# Rodano documentation

The documentation website is built with [Eleventy](https://www.11ty.dev/) from the pages in `src`. Run these commands from this directory:

```sh
npm ci              # install dependencies (including the browser used to generate PDFs)
npm start           # preview the website at http://localhost:8080
npm run build       # build the website in _site
npm run lint        # lint the pages and scripts
npm run pdf         # generate one PDF per page in _pdf
npm test            # test PDF generation and diagram error handling
```

## PDF generation

At each release, the [Release workflow](../.github/workflows/release.yml) runs `npm run pdf` and attaches the PDFs to the GitHub release. The script builds the website in `_site`, renders each page with Puppeteer and prints it to `_pdf/<page>-v<version>.pdf`, where the version comes from `backend/pom.xml`.

The class diagrams are Mermaid sources in this directory, embedded with the `mermaid` shortcode. Mermaid and its ELK layout are served locally with the website; no external diagram service or desktop application is needed. Use the zoom controls and scroll within a diagram to explore it. PDF generation waits for each diagram to render and fits it on the page.
