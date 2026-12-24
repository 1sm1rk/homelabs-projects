# homelabs-projects

Project-management backend for the homelab: projects, work packages, tasks, labels,
comments, activity and attachments behind a REST API. Backend only — a web UI is a
separate project that will consume this API.

Java 25, Spring Boot 4.1, PostgreSQL 17, Flyway, OAuth 2.0 resource server (JWT with
issuer and audience validation). Apache-2.0.

Maven multi-module build: `app/` is the runnable REST service; `projects-mcp/` is the
MCP adapter — tool definitions plus the typed client that binds them to this REST API.
The adapter is a library: an external MCP gateway composes it, and it never touches the
database (it forwards the caller's token and talks HTTP only).

## Domain in one minute

- **project** — `short_code` (`HP`), name, sanitized HTML content, lifecycle
  `active → deactivated | archived`. `archived` makes the whole subtree read-only.
- **work package** / **task** — always inside a project; a task may be grouped into
  one of that project's work packages. Both draw their reference number
  (`HP-12`) from ONE per-project counter, so references are unique per project.
  Statuses: `todo`, `in_progress`, `blocked`, `done`, `cancelled`.
- **label** — created on demand at the first assignment, names unique
  case-insensitively, attached to all three levels with full-replacement semantics.
- **comment** — plain text on all three levels.
- **activity** — append-only log of every mutation (`created`, `updated`,
  `status_changed`, `labeled`, `unlabeled`, `commented`, `attached`, `detached`).
- **attachment** — metadata in the database, bytes on a filesystem volume under a
  RELATIVE storage key.

Content is canonical HTML, always sanitized against a server-side allowlist; the plain
text for search and list excerpts is derived from it. Writers may submit either plain
text (`description`) or markup (`description_html`).

## API

`GET /health` is open (container liveness). Everything under `/api/**` requires a
Bearer token. The full contract is the OpenAPI document
[`app/openapi/openapi.yaml`](app/openapi/openapi.yaml), generated from the code and
attached to every release. It is guarded by `OpenApiDocumentIT`: after changing an
endpoint or a record, run `mvn verify -Dopenapi.update=true` and commit the diff.

| Method | Path | Notes |
|---|---|---|
| POST | `/api/projects` | `short_code` optional → derived from the name; 409 + `suggestions` on collision |
| GET | `/api/projects` | filters `status?`, `label?`, `q?`, `limit?`; default hides deactivated/archived |
| GET | `/api/projects/{idOrCode}` | full record |
| PATCH | `/api/projects/{idOrCode}` | `name`, `description`/`description_html`, `labels` |
| POST | `/api/projects/{idOrCode}/deactivate` \| `/activate` \| `/archive` | explicit transitions |
| POST | `/api/projects/{idOrCode}/work-packages` | create inside the project |
| GET | `/api/work-packages` | filters `project?`, `status?`, `assignee?`, `q?`, `include_inactive_projects?`, `limit?` |
| GET / PATCH | `/api/work-packages/{idOrRef}` | |
| POST | `/api/tasks` | body carries `project` and optional `work_package_id` |
| GET | `/api/tasks` | filters `project?`, `wp?`, `status?`, `assignee?`, `due_before?`, `q?`, `limit?` |
| GET / PATCH | `/api/tasks/{idOrRef}` | |
| POST | `/api/comments` | `parent` + `text` |
| GET | `/api/comments?parent=…` | newest first |
| GET | `/api/activities?parent=…&limit=…` | newest first |
| POST | `/api/attachments` | multipart: `parent` + `file` |
| GET | `/api/attachments?parent=…` | metadata only |
| GET | `/api/attachments/{id}` | metadata |
| GET | `/api/attachments/{id}/content` | bytes with content type and a SHA-256 `ETag` |
| DELETE | `/api/attachments/{id}` | the one hard delete of the domain |
| GET | `/api/labels` | known labels, for the label filters |

Identifiers accept the UUID, a project short code (`HP`) or a reference (`HP-12`)
interchangeably. Parents of comments, activity and attachments are written as
`{entity_type}:{id-or-reference}` (`task:HP-12`); a bare `HP-12` resolves tasks first
and then work packages.

Lists return LEAN summaries — reference, title, status, `sort_order`, assignee with
display name, due date and ~200 characters of the derived text; full content comes
from the single resource read. Work packages and tasks are listed in plan order:
`sort_order` first, then `created_at` — the position is a first-class, PATCH-mutable
field that creates assign server-side (max + 1 per project, tasks and work packages
counting their own sequences). JSON field names are snake_case (`short_code`,
`due_date`, `description_html`) on every layer.

Errors answer one shape, `{"error": "..."}`: 400 validation with the offending field,
401 missing/invalid token, 404 unknown (a foreign identifier answers like an absent
one), 409 archived project or short-code collision (the collision body also carries
`suggestions`), 413 upload above the attachment cap.

## Configuration

All knobs have localhost defaults in `app/src/main/resources/application.yml`.

| Env var | Meaning |
|---|---|
| `PROJECTS_ISSUER_URI` | JWT issuer (default `http://localhost:8091/realms/homelabs`) |
| `PROJECTS_RESOURCE` | accepted token audience — a comma-separated list maps to `projects.api.audiences` |
| `PROJECTS_DB_PASSWORD` | database password |
| `PROJECTS_ATTACHMENT_ROOT` | volume root for attachment bytes |

## Build and run

```bash
mvn verify                 # unit tests (surefire) + *IT integration tests (failsafe, needs Docker)
mvn package -DskipTests
java -jar app/target/homelabs-projects-0.0.1-SNAPSHOT.jar
```

`mvn spring-boot:run` works here as well (no native code in this service). The service
needs a PostgreSQL 17 database; Flyway migrates it on startup (`pg_trgm` is a trusted
extension, so the database owner can create it).

## CI/CD

`.github/workflows/ci.yml` runs on every pull request to `main`, on every push to
`main`, on `v*` tags and on manual dispatch:

| Job | Runs on | What it does |
|---|---|---|
| `verify` | every pull request, every push, every tag | `mvn -B -ntp verify` — unit tests plus the Testcontainers integration tests; a red run blocks every publish |
| `publish-image` | pushes (and manual runs) on `main` | builds and pushes the container image |
| `publish-adapter` | `v*` tag pushes | releases `de.homelabs:projects-mcp` to GitHub Packages |
| `publish-openapi` | `v*` tag pushes | attaches `openapi-vX.Y.Z.yaml` to the GitHub release (created if absent) |

Flow: feature branch → pull request (`verify`) → merge to `main` (verify + image).
The image is `ghcr.io/1sm1rk/homelabs-projects` tagged `latest` and `sha-<commit>`,
amd64 only, built from this repo's `Dockerfile` with the parent `projects/`
directory as build context (the layout the deployment compose files use; the image
packs this repo's `app` module alone). It runs the fat jar as non-root (uid 1000) on
`eclipse-temurin:25-jre-noble` and expects the attachment volume at `/srv/attachments`
(`PROJECTS_ATTACHMENT_ROOT`). Deployment hosts pull instead of building:

```bash
docker compose pull && docker compose up -d
```

Branch protection for `main` requires the status check **`verify`** — nothing is
built or released from unverified code.

The pom versions stay `0.0.1-SNAPSHOT` for local and dev builds; a tag is the version
of record (`git tag v0.1.0 && git push origin v0.1.0`): the pipeline strips the `v`,
applies the version to its ephemeral checkout (`mvn versions:set`) and deploys the
adapter together with the parent pom it inherits from. A consumer then bumps its
`projects-mcp` version — for the MCP gateway that is a normal pull request.

## License

Apache License 2.0 — see [LICENSE](LICENSE).

## Access and views

Admins may do and see everything; everybody else sees the projects they or one of their
groups were granted, with `read` or `write`. People are identified by the token subject and
can be granted once they have called the service. `PROJECTS_ADMIN_SUBS` (comma-separated
subjects) names the admins that exist by configuration.

The service also renders its own micro frontend for
[homelabs-app](https://github.com/1sm1rk/homelabs-app): HTML fragments with htmx attributes
under `/ui/**` (token required), a descriptor and one stylesheet under `/mfe/**`.
