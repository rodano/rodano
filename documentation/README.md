# Rodano documentation

The documentation website is built with [Eleventy](https://www.11ty.dev/) from the pages in `src`. Run these commands from this directory:

```sh
npm ci              # install dependencies (including the browser used to generate PDFs)
npm start           # preview the website at http://localhost:8080
npm run build       # build the website in _site
npm run lint        # lint the pages and scripts
npm run pdf         # generate one PDF per page in _pdf
npm test            # test requirement processing, matrix aggregation and PDF generation
```

Building or previewing the documentation and generating PDFs requires the three component JUnit reports. Generate them first:

| Component directory | Commands | Report relative to the repository root |
| --- | --- | --- |
| `backend/` | `mvn test`, then `java ../.github/actions/junit-report-merger/Reporter.java` | `backend/test-output/results.xml` |
| `frontends/configurator/` | `npm test` (see its [test setup](../frontends/configurator/README.md)) | `frontends/configurator/test-output/results.xml` |
| `frontends/main/` | `npm run test:ci` | `frontends/main/test-output/results.xml` |

Use the component READMEs for database, study configuration and dependency setup. A missing report stops the build with its component, path and instructions. Malformed reports and unknown requirement tags also fail the build. Documentation tests create their own reports in temporary fixtures.

## Website deployment

The [Deploy documentation website workflow](../.github/workflows/deploy-documentation-website.yml) publishes the website to https://docs.rodano.ch. It runs only manually, so patch releases do not automatically replace the published documentation.

After the GitHub release has been created, open **Actions > Deploy documentation website > Run workflow**, select the default branch and enter the release tag (e.g. `vX.Y.Z`). The workflow downloads the `documentation-website-<tag>.tar.gz` asset of that release and deploys it unchanged to GitHub Pages. The published website is therefore the one built from the test reports of the release.

### GitHub Pages setup

Configure GitHub Pages for `docs.rodano.ch` as follows:

1. In the `rodano` organization's **Settings > Pages**, verify ownership of `docs.rodano.ch` using GitHub's DNS TXT record to protect it against domain takeover.
2. In `rodano/rodano`'s **Settings > Pages**, select **GitHub Actions** as the publishing source and save `docs.rodano.ch` as the **Custom domain**.
3. At the DNS provider, ensure the `docs.rodano.ch` CNAME points to `rodano.github.io` (without a repository path). If it already does, no DNS change is needed.
4. Enable **Enforce HTTPS** when the certificate is ready; DNS and certificate provisioning can take up to 24 hours.
5. Ensure the `github-pages` environment permits deployments from the default branch used to run the workflow.

The custom domain is configured in the repository settings, not in a `CNAME` file when deploying through GitHub Actions. See [GitHub's custom-domain setup](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site/managing-a-custom-domain-for-your-github-pages-site).

## Pages and links

Each page is published in its own folder (e.g. `/vision/`), using a `permalink` ending with `/` in its JSON file. Link to other pages and resources with root-relative paths (e.g. `/technical-specifications/`, `/images/...`), never with `.html` paths.

The shared layout provides the header, side navigation, main area and footer. Each page supplies its `<h1>{{ title }}</h1>`. Text pages wrap their heading and content in `<article>` for a centered, readable width. Diagram, inventory and matrix pages place their content directly in the main area to use its full available width.

## Requirements

Each requirement has a name in UPPER_SNAKE_CASE (e.g. `USER_LOGIN_TRAIL`). Tests that verify a requirement use the same name as a tag, linking the specification to the test results.

Define a requirement by adding the `data-requirement-id` attribute to the element that contains its statement. Use the element that matches the statement exactly: a `<p>` or a `<li>`, or a `<span>` around the relevant sentences of a paragraph. The statement describes the behavior, and does not mention the tests:

```html
<li data-requirement-id="ADD_LANGUAGE">A new language is added in the configuration.</li>
```

At build time, Eleventy sets the `id` of the element to the requirement name and inserts a label linking to it before the statement. The statement is highlighted when its label is hovered or keyboard-focused, or when its anchor is targeted in the URL. Do not set an `id` on the element yourself. Reference a requirement with a plain link, e.g. `<a href="/technical-specifications/#USER_LOGIN_TRAIL">USER_LOGIN_TRAIL</a>`.

Once all pages are built, the build fails if a requirement name is not in UPPER_SNAKE_CASE, is defined twice, has an empty statement or is the same as another `id` of its page. It also fails if an internal link targets an anchor that does not exist.

A requirement name is never reused, even after the requirement is removed, so that the test reports of older versions remain unambiguous. Changes to the requirements follow the change control of the project: the `main` branch is protected, every change is reviewed in a pull request, and the documentation and test reports of each version are attached to its release.

### Regulatory references

Attach regulatory references to the requirement statement with `data-regulation`, separating reference IDs with spaces:

```html
<p data-requirement-id="AUDIT_TRAIL" data-regulation="us-electronic-records-audit-trail eu-gmp-audit-trail">Audit trails track modifications to these entities.</p>
```

Each ID is defined in [regulations.json](./regulations.json), which stores the regulation's display name and each reference's clause, title and official URL. The build checks the IDs and groups linked clauses by regulation after the statement, including in the PDF. Update the catalogue when a name or citation changes without changing the provision's meaning. For a substantive revision, add a new ID and review the associated requirement mappings. An association means that the requirement contributes to addressing the provision; compliance is assessed for the regulated user's intended use.

The validation report uses `data-regulation-citations` to display linked citations and `data-regulation-requirements` to list product requirements associated with any of the given IDs. Each matched requirement is listed once. Authored explanations describe applicability, procedural evidence and user responsibilities.

### Inventory and traceability matrix

The build generates the searchable inventory at `/requirements/`, using the shared documentation layout, and an internal JSON file at `test-output/requirements.json`. The page groups clause links by regulation. The inventory JSON and the traceability matrix preserve the reference IDs and their resolved citation details.

The test PDF reports identify skipped tests separately. A requirement with both passing and skipped tests is marked incomplete; one with only skipped tests is marked skipped. Requirements with failing tests are marked failed.
The report and test-class headers show their XML timestamps before the duration when available; the report falls back to the earliest test-class timestamp if it has no timestamp of its own.

Eleventy generates the HTML traceability matrix at `/traceability-matrix/` during `build`, `watch`, `start` and PDF generation. It joins the requirement definitions directly with the backend, Configurator and main frontend JUnit reports, parsed with `saxes`. The page uses the shared navigation and displays each requirement's statement, specification link, regulatory references, linked tests by component and execution status. Each row lists only components that report linked tests. Requirements without linked tests in any report are marked no evidence; mixed passed and skipped tests are incomplete. Test names and descriptions are escaped when rendered as HTML.

The reports are watched alongside the source pages. Run the tests again after changing the implementation or test tags. Local builds use the reports at the paths above; their existence establishes availability, while in CI the documentation job of the Test workflow downloads the reports of its own run and commit. Passing linked tests demonstrate execution results; verification adequacy is assessed separately.

## PDF generation

The documentation job of the [Test workflow](../.github/workflows/test.yml) downloads the component reports of its run, then runs `npm run pdf` and stores `_site` and `_pdf` as the `documentation` artifact. At each release, once all tests pass, the [Release workflow](../.github/workflows/release.yml) attaches these PDFs, an archive of the website and the test reports to the GitHub release, without rebuilding the documentation. The script builds the website in `_site`, renders each page with Puppeteer and prints it to `_pdf/<page>-v<version>.pdf`, where the version comes from `backend/pom.xml`. The traceability matrix is included as a landscape PDF.

Mermaid diagrams use the `<mermaid-diagram>` custom element with a source path and label, for example `<mermaid-diagram src="/DomainClassDiagram.mmd" label="Domain class diagram"></mermaid-diagram>`. The `.mmd` files are static assets, and Mermaid with its ELK layout is served locally with the website. The page shows a loading indicator until each diagram renders or reports an error. A rendered diagram fits the width of the page and shows a fullscreen button to display it, with its title, on the whole screen. PDF generation waits for each diagram to render and reports rendering failures.

## Validation report

The validation report of each release (`src/validation-report.html`) is attached as a PDF to each release. It is also built with the website, but is not listed in its menu or sitemap. It prints the version of the release.
