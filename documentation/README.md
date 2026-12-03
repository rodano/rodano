# Rodano documentation

The documentation website is built with [Eleventy](https://www.11ty.dev/) from the pages in `src`. Run these commands from this directory:

```sh
npm ci --ignore-scripts # install dependencies
npm start               # preview the website at http://localhost:8080
npm run build           # build the website in _site
npm run lint            # lint the pages and scripts
```

The class diagrams are Mermaid sources in this directory, embedded with the `mermaid` shortcode. Mermaid and its ELK layout are served locally with the website; no external diagram service or desktop application is needed. Use the zoom controls and scroll within a diagram to explore it.
