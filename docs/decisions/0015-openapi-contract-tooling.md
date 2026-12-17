# ADR-0015: OpenAPI generation and contract tooling

- Status: Accepted
- Date: 2026-12-16
- Revised: 2026-12-17 by [ADR-0016](0016-circe-for-json.md) (OpenAPI JSON rendered with Circe)

## Context

Step 3 freezes the API contract before Scala endpoints exist. The contract has
three parts: an OpenAPI snapshot generated from the reference Flask app,
recorded request/response fixtures, and tooling that compares the snapshot and
live responses with the new Tapir server.

Flask does not emit OpenAPI directly. The snapshot is derived from Flask's route
table plus schemas written in `scripts/generate_flask_openapi.py`; the script
fails when the route table and schema table disagree. The snapshot is
`contract/openapi.yaml` (OpenAPI 3.1.0). SPA shell and static asset routes are
outside the contract. [contract/README.md](../../contract/README.md) holds the
current counts and commands.

## Decision

- **Snapshot and fixture capture:** `scripts/generate_flask_openapi.py` and
  `scripts/capture_contract_fixtures.py` run with the reference checkout's
  Python virtualenv so they can import the Flask app. Fixtures in
  `contract/fixtures/` hold one file per operation with setup steps, request,
  response, field ignores, and a `parity` flag for cases that need stubbed
  providers, background jobs, or a session the `TEST_MODE` harness cannot
  reproduce.
- **Tapir OpenAPI:** `tapir-openapi-docs` 1.14.3 is added to `server`. It is
  part of the Tapir family already used for endpoints.
- **JSON output with Circe:** `openapi-circe` 0.12.1 (from sttp-apispec)
  renders Tapir's OpenAPI model as JSON with `Printer.spaces2`. It replaces the
  hand-written `OpenApiJson` walker, which existed only to keep Circe out of
  `server`. Output stays JSON, so `openapi_diff.py` (PyYAML) and the CI check
  are unchanged. [ADR-0016](0016-circe-for-json.md) supersedes the earlier ban
  on Circe outside `mcp`. The switch lands after Step 4; Step 3's snapshot and
  fixtures are unchanged.
- **Stubs at Step 3:** `ApiEndpoints` defines the first eight Tapir endpoints:
  `GET /api/app-info`, `GET /api/csrf-token`, `GET /api/auth/status`,
  `POST /api/auth/logout`, `GET /api/sync/diagnostics`, `GET /api/stats`,
  `GET /logout`, and `GET /connect`. The behavior is intentionally a stub;
  sessions, CSRF, storage, and the other endpoints arrive in later steps. The
  stubs are registered only when `APP_ENV` is `development` after trimming and
  lower-casing. An unset `APP_ENV` defaults to `production`, so stubs stay off.
  The CSRF stub returns a random token. The OpenAPI generator marks optional
  fields as nullable.
- **CI check:** CI runs the OpenAPI diff described in
  [contract/README.md](../../contract/README.md). It compares parameter names,
  locations, required flags, resolved request and response schemas, request and
  response media types, response headers, security requirements and referenced
  schemes, request body required flags, and response codes for shared
  operations. Redirect responses document their `text/html` body, and the stubs
  return it. Extra operations and shared-operation differences fail the build.
- **Response comparison:** `scripts/compare_responses.py` replays each fixture
  against both servers over HTTP and compares status, recorded headers, media
  types, JSON bodies, and CSV bodies. The CSRF `Set-Cookie` cookie is captured
  with its token masked so its name and attributes are still checked. Ignored
  fields must still exist with the recorded JSON type. Replay stops immediately
  and reports the case as blocked when a setup step fails. Missing operations
  are reported separately from other differences. It is expected to fail until
  the endpoints and test harness are ported. See
  [contract/README.md](../../contract/README.md) for usage.

System Python 3.13 with PyYAML 6 runs the diff and parity scripts. No Node
dependency is needed for the contract scripts.

## Consequences

- The contract snapshot and fixtures are the reference for later endpoint
  implementation.
- The temporary missing-operation allowance is removed when all operations
  exist.
- Regenerating the snapshot or fixtures requires the reference virtualenv; CI
  only needs PyYAML for the diff check.
