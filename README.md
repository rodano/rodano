# Rodano

This repository contains the Rodano platform and tools for managing it. Rodano is a standard modern web application, with a backend providing an HTTP API to multiple frontends.

This repository contains the following:
- `backend`: backend source code written in Java, including the model, business layers, and HTTP API
- `frontends`: the various frontends (the main frontend used by medical staff, the configurator used by data managers, and the ePRO mobile web application for study subjects)
- `manager`: a web application to manage Rodano when running inside a Dockerized environment
- `modules`: optional add-on modules extending Rodano's functionality:
  - `dm-reporter`: an R-based Shiny application for creating custom data reports
- `ansible`: an Ansible script to deploy the application to a remote server over SSH
- a Docker Compose file to run the application locally

## Start Rodano locally

To start Rodano locally, you need a study repository, which contains the study configuration and its custom code. Alternatively, to quickly test the application, you can use the test configuration embedded in this repository.

### Requirements

Make sure Docker and Docker Compose are installed and that the Docker daemon is running.

Then, edit the file `.env` at the root of this repository to configure the following variables:
- `STUDY_PATH`: the path to a folder containing a study repository (including its configuration and its custom code), either absolute or relative to the root of this repository. The folder must contain `config.json`. Compose mounts its `backend` folder to compile plugins and `backend/target/classes` to load them.
- `TAG`: the version of Rodano to use, as a Docker image tag (`dev` or a release tag `vX.Y.Z`). It must be compatible with the study configuration.
- `MANAGER_MAGIC_TOKEN`: a magic token that will allow you to access the manager container

The `.env` file is tracked by Git; do not commit your study path or secrets.

Optional settings, such as the SMTP server or the S3 backup storage, appear as commented examples in `.env`: uncomment them to override their default value. The applications define these defaults, except for the values that depend on the Docker Compose services (e.g. the bundled `smtp` service or the `backups` volume), which are defined in `docker-compose.yml`.

### Quick test with the embedded test configuration

The default values of the `.env` file run the test study embedded in this repository (`STUDY_PATH=./backend/src/main/resources/config`) with the `dev` images. No configuration is required: just follow the steps in [Use](#use).

### SMTP server

The SMTP server is configured through environment variables. By default, Docker Compose starts and uses the `smtp` service. To use an external SMTP server, set the following variables in `.env`: `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` and `SMTP_STARTTLS`. Compose will still start the bundled `smtp` service unless you change the Compose configuration.

### Use

Once the env file is configured, run from the root of this repository:

```sh
docker compose up
```

Finally, open your browser and browse [http://localhost:7586](http://localhost:7586). On a fresh database, complete the bootstrap form to create the study and its first administrator. The database and the uploaded files are kept in Docker volumes between runs.

The frontend port is exposed on all network interfaces and this setup uses development database credentials: it is intended for local use only.

To refresh the images, run:

```sh
docker compose pull
```

If you use the embedded test configuration, you can initialize the database with sample data and demo users instead of using the bootstrap form. **This command clears the existing database content.** Run it before starting the application, or stop the backend first with `docker compose stop backend`:

```sh
docker compose run --rm --entrypoint="java -Dspring.profiles.active=database -Drodano.init.with-data=true -Drodano.init.with-users=true -cp /app/rodano.jar org.springframework.boot.loader.launch.PropertiesLauncher" backend
```

The command creates the administrator `test@rodano.ch` with the password `Password1!`. See the [backend documentation](backend/README.md) for advanced configuration of the database initialization.

## Deploy Rodano instances

See the [dedicated documentation](ansible/README.md).

## Optional Modules

The `modules/` directory contains optional add-on modules that extend Rodano's functionality:

### dm-reporter

**Purpose:** Create custom data reports with R-based Shiny application.

**Documentation:** See [dm-reporter module documentation](modules/dm-reporter/readme.md) for setup and usage instructions.

## Releasing

The [Test workflow](.github/workflows/test.yml) runs for every branch and tag push, testing the tip of the pushed ref. Docker images are built and published only for the `dev` and `main` branches and release tags (`vX.Y.Z` or `vX.Y.Z-rcN`), after all required checks pass. The backend Maven package is published to GitHub Packages for release tags, and as a snapshot (`DEV-SNAPSHOT` or `X.Y.Z-SNAPSHOT`) for the `dev` and `releases/vX.Y.Z` branches. The `main` branch does not publish it, because its version is published by the release tag. Documentation is built only for release tags.

Releases follow a Git-flow process driven by the `release.py` script at the root of the repository. Pushing a version tag (`vX.Y.Z` or `vX.Y.Z-rcN`) triggers the [Test workflow](.github/workflows/test.yml): all tests must pass, then the versioned Docker images are published, then the GitHub release is created with the PDFs of the [documentation](documentation/README.md), the test reports and the OpenAPI specification (`openapi-<tag>.json`) attached. Docker images are also published for the `dev` and `main` branches once all tests pass. The release notes list the commit messages since the previous release (or since the previous release candidate for a release candidate), so write commit messages that make sense to users. If a test or Docker image publication fails, no release is created: re-run the failed jobs if the failure is transient, or fix the problem and push a new tag.

After a release, publish the documentation website manually with the [Deploy documentation website workflow](.github/workflows/deploy-documentation-website.yml), providing the release tag. Skip this step for patch releases that should not update the website. See [website deployment](documentation/README.md#website-deployment) for instructions and GitHub Pages setup.

The version strings inside `backend/pom.xml` and the frontends' `package.json` files are kept in sync with the release, as they are authoritative for the published Maven and npm artifacts (the `package-lock.json` files are updated only to keep the root package version consistent).

The script runs from a clean working tree and expects the standard `dev` and `main` branches to be up to date with `origin`. Each procedure prints a summary and asks for confirmation before making any change.

```
# 1. Cut the release branch (releases/vX.Y.Z) from dev and set the files to X.Y.Z-SNAPSHOT
./release.py branch X.Y.Z

# 2. (optional, repeatable) Publish a release candidate: bumps files to
#    X.Y.Z-rc.N, tags this commit vX.Y.Z-rcN (a CI prerelease), resets the
#    release branch files to X.Y.Z-SNAPSHOT and pushes the branch and the tag
./release.py rc X.Y.Z

# 3. Publish the final release: bumps files to X.Y.Z, merges the release
#    branch into main, pushes the tag vX.Y.Z, back-merges main into dev and
#    deletes the release branch
./release.py release X.Y.Z

# 4. (optional) Remove the release branch and RC tags for a version
./release.py cleanup X.Y.Z
```

Useful flags:
- `--dry-run`: print mutating commands instead of executing them. It still fetches remote refs and does not simulate changes that later checks may depend on.
- `--yes`: skip the interactive confirmation prompt.

## CI test reports

The [Test workflow](.github/workflows/test.yml) uses embedded [JUnit report merger](.github/actions/junit-report-merger/action.yml) and [PDF reporter](.github/actions/junit-pdf-reporter/action.yml) actions. It references them with `$/`, so they run from the same commit as the workflow. The PDF reports show the tested commit, preceded by its tag when tests run on a release tag. The PDF reporter also writes the intermediate HTML next to the PDF (e.g. `test-output/results.html`), with its fonts embedded, so the rendering can be checked and improved in a browser.

Backend tests cite the [requirements](documentation/README.md#requirements) they verify with JUnit tags in UPPER_SNAKE_CASE (e.g. `@Tag("USER_LOGIN_TRAIL")`); other tags are ignored. During the tests, the [RequirementsListener](backend/src/test/java/ch/rodano/test/RequirementsListener.java) writes the display name and the requirements of each test to `backend/target/test-requirements`. The merger adds them to the report, and the backend PDF report shows them next to each test and in a "Requirements" table, with the status of each requirement.

Configurator tests declare requirement IDs as the optional second argument of `feature.it(description, requirements, test)`, e.g. `feature.it('deletes a profile', ['DELETE_PROFILE', 'DELETE_PROFILE_UPDATES_PROFILES'], async () => { /* assertions */ })`. Tests without requirements can use `feature.it(description, test)`. Both configurator reporters write this metadata as `<requirement name="..."/>` elements without interpreting the description, so the PDF shows the same requirement badges and summary table as the backend.

After successful backend tests and Maven verification, CI stores the JaCoCo CSV summary as the `backend-coverage` artifact. Releases attach the CSV from the same test run as `backend-coverage-<tag>.csv`.
