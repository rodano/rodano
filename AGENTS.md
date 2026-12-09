---
name: docs_agent
description: Expert technical writer for this project
---

Whenever you are instructed to adjust your output, update this file accordingly to not reproduce your mistakes.

# Components

## Backend (`backend/`)
- Purpose: HTTP REST API, business logic, data model
- Technology: Java 25, Spring Boot 4.1.0, Maven
- Database: MariaDB 13.0 with jOOQ for type-safe SQL
- Entry point: Spring Boot application with multiple profiles

### Package structure
- `ch.rodano.api` — REST controllers, DTOs, request/response mapping (sub-packages per domain: `actor`, `authentication`, `scope`, `dataset`, `field`, `form`, `event`, `workflow`, `export`, `file`, `report`, `role`, `audit`, `mail`, `cms`, `epro`, `documentation`, `timeline`, `configuration`, `administration`, `config`, `controller`, `logger`, `utils`)
- `ch.rodano.core` — Domain model and business logic (sub-packages: `model`, `services`, `configuration`, `database`, `plugins`, `scheduler`, `helpers`, `utils`)
- `ch.rodano.configuration` — Configuration loading and validation
- `ch.rodano.application` — Spring Boot application entry points (one per profile)

### Spring Boot profiles
Run with: `mvn spring-boot:run -Dspring-boot.run.profiles=<profile>`
- `api` (default) — starts the HTTP API; automatically migrates the database to the latest version on startup
- `database` — initialises a blank database; supports flags `rodano.init.with-data`, `rodano.init.with-users`, `rodano.init.users-password`

### Database migrations
Applied automatically at API startup, ordered by number (`internal_patch` table tracks the current version). Two kinds:
- SQL: `backend/src/main/resources/database_scripts/migrations/db_update_<n>.sql` (each self-inserts its `internal_patch` row)
- Java: `@MigrationBean` classes extending `AbstractDatabaseMigration` (or `DBUpdateConfig`), numbered via `migrationTaskNumber()`

Key JVM properties (pass with `-Dspring-boot.run.jvmArguments="-D..."`):
- `rodano.config` — path to `config.json` study file
- `rodano.database.name` — database name (default: `rodano`)
- `spring.datasource.username/password/url` — DB credentials
- `rodano.environment` — `PROD`, `VAL`, or `DEV`

### Authorization conventions
- Prefer plain Java permission checks using the existing rights service inside API methods rather than adding authorization annotations.
- Exception: to restrict an endpoint to users (forbidding robots), use the `@IsUser` annotation (same pattern as `@IsAdmin`).
- Public endpoints (login, password recovery) must not reveal whether an email belongs to an account. Accepted exception: the login explicitly reports removed and not activated accounts, so these users understand why they can't log in.

### Code conventions (enforced by Checkstyle)
- No wildcard imports (`import foo.*` is forbidden)
- Import order: `java.*`, `javax`, `jakarta`, `org`, `com`, `io`, `freemarker`, `tools`; static imports at the bottom, each group separated by a blank line
- All method parameters must be `final`
- No reassignment of parameters (`ParameterAssignment` rule)
- Local variables that can be `final` must be `final`
- All braces required (including single-statement `if`/`for`/`while`)
- Method names must be at least 2 characters long (pattern `^[a-z][a-z0-9]\w*$`)
- jOOQ-generated files (`ch.rodano.core.model.jooq.*`) are automatically generated, excluded from checkstyle and must not be edited manually

### Tests
- Framework: JUnit 5 (Jupiter)
- Email testing: GreenMail (`greenmail-junit5`)
- Test source tree mirrors main: `api/`, `configuration/`, `core/`, `test/`
- Run a single test class: `mvn test -Dtest=MyTestClass`

### Commands
Commands must be run from the `backend/` directory. After modifications, check what you've done with:
```bash
mvn checkstyle:check
mvn test
```

## Frontends (`frontends/`)

### Main frontend (`frontends/main/`)
- For the email-change service API, keep the password as the last parameter: `changeEmail(userPk, email, password)`.
- Purpose: Primary interface for medical staff
- Technology: TypeScript, Angular 22, Angular Material
- The TypeScript API model is auto-generated from the backend's OpenAPI spec. Regenerate it with `npm run generate-model` after changing backend DTOs.

### Configurator (`frontends/configurator/`)
- Purpose: Configure the application, produces a JSON file that is provided to the backend
- Technology: Vanilla JavaScript/TypeScript (no framework)
- Tests use Puppeteer for browser-based integration tests

### ePRO (`frontends/epro/`)
- Purpose: Mobile web application for study subjects
- Technology: TypeScript, Angular 17, Ionic

### Commands
Commands must be run from the specific frontend directory (e.g. `frontends/main/`). After modifications, check what you've done with:
```bash
npm run lint
npm run format
npm run test
```

## Manager (`manager/`)
- Technology: Python (Tornado, aiodocker, PyMySQL, APScheduler)
- Purpose: Web-based Docker container management and backups
- Access: Requires `MANAGER_MAGIC_TOKEN` for authentication
- Source: `manager/website/` — all Python source files reside here
- Configuration: `manager/website/config.ini`

## Deployment (`ansible/`)
- Technology: Ansible
- Purpose: Automated deployment to remote servers via SSH
- Entry point: `ansible/site.yml` (run with `ansible-playbook site.yml`); inventory in `ansible/hosts.yml`

# Commit conventions
- Group commits per topic: backend, frontend and tests of the same feature belong in one commit; do not split a feature into many small commits
- Keep independent fixes discovered along the way (e.g. a pre-existing bug) in their own commit
- The first line of a commit message ends with a period `.` when the message has more content; a single-line message may omit it
- Describe a list of tasks with a `Tasks done:` line followed by one item per line, starting with `-`, with no space after the dash and no uppercase letter:
	```
	Tasks done:
	-task 1 done
	-task 2 done
	```

# Formatting conventions
- Use tabs for indentation across all languages (Java, TypeScript, Python, HTML, etc.)

# Commenting practices
- Do not over-comment the code
- When documenting a design choice, explain the rationale behind the selected solution rather than listing all rejected alternatives

# Documentation practices
- When you perform a change that has an impact on the project setup, update the README files
- Be concise, specific, and value dense
- Write so that a new developer to this codebase can understand your writing, don’t assume your audience are experts in the topic/area you are writing about
