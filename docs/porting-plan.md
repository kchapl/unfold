# Porting Plan: Book Lamp to Scala 3 and Scala.js

This repository (`unfold`) is a Scala 3 port of
[book-lamp](https://github.com/kchapl/book-lamp). The goal is identical
functionality: the same domain, the same database, the same CSS, the same API
shapes, and the same browser journeys.

The source plan is in the reference repository on the
`docs/porting-to-scala` branch, at `docs/porting-to-scala.md`. The domain
language is in `CONTEXT.md` on that same branch; this repo keeps it in
[glossary.md](glossary.md). This document turns that plan into an ordered series
of steps with a clear finish line for each step.

## Current position

Last updated: 2026-12-19.

- **Step 1:** Done on 2026-12-15.
- **Step 2:** Done on 2026-12-15. Commit `6c8dd38`. Local checks pass and the
  GitHub Actions [CI run
  49657923782](https://github.com/kchapl/unfold/actions/runs/49657923782)
  passed.
- **Step 3:** Done on 2026-12-16. The API contract snapshot, fixtures, Tapir
  OpenAPI generation, and comparison scripts are in place. See
  [contract/README.md](../contract/README.md) for current counts and commands.
- **Step 4:** Done on 2026-12-17. The pure rules and domain codecs are in
  `shared`. The translated MUnit suites pass on both the JVM and Scala.js
  (`sbt sharedJVM/test sharedJS/test`: 105 tests).
- **After Step 4:** Done on 2026-12-19. Circe 0.14.17 replaces uPickle in
  every module, the shared codecs use Circe, and the OpenAPI JSON is rendered
  with `openapi-circe` (ADR-0016, issue #9).
- **Next:** Step 5, Database baseline and storage.

## Rules that hold for every step

- **Choose libraries in this order.** Use a Scala Toolkit library first:
  sttp, OS-Lib, MUnit, or Cask. Then use the Ox direct-style stack: Ox, Tapir,
  sttp, and Chimp. For gaps, use a well-used library with few dependencies.
  Record each new dependency and its reason. Do not add ZIO or Cats Effect.
  For JSON, Circe is the one library in every module and the recorded
  exception to this order; only its `cats-core` and `cats-kernel`
  dependencies may come with it ([ADR-0016](decisions/0016-circe-for-json.md)).
- **Use direct-style Scala.** Prefer plain synchronous code, Ox for
  concurrency, and Tapir on Netty Sync.
- **Keep the domain language.** Use the canonical names: Book, Author, Reading,
  Reading List, Reading Log, Reading Status, Current Reading. Do not rename
  them in code, commits, or docs.
- **Keep the database.** Use the same PostgreSQL schema, table names, column
  names, and constraint names. Do not design a new schema. Do not replay the
  15 Alembic migrations; take one Flyway baseline from the live database.
- **Keep the CSS and fonts.** `tokens.css`, `components.css`, `pages.css`, and
  the Inter font files move across unchanged. The visual reference is
  `design-language.md` / `DESIGN.md`.
- **Keep the environment variables.** `DATABASE_URL`, `SECRET_KEY`,
  `GOOGLE_CLIENT_ID`, `GOOGLE_BOOKS_API_KEY`, `LLM_API_KEY`, and the four
  `BOOK_LAMP_MCP_*` settings.
- **The API is the contract.** Freeze an OpenAPI snapshot before writing
  endpoints. Compare old and new responses on every CI build until cutover.
- **Playwright stays.** The e2e suite gates the port. Run it against Flask on one
  port and the new server on another until the new server passes.
- **Translate tests, do not invent them.** Existing pytest cases are the
  specification for the pure rules. Port them to MUnit one-to-one.
- **Move screen by screen behind one URL.** Keep the app usable during the
  whole port. A stalled port must not leave two half-apps.

## Target layout

One sbt build with a shared module cross-compiled for the JVM and Scala.js.

```
build.sbt                     crossProject(shared, web)(JVM, JS)
shared/   domain types, JSON codecs, ISBN, title and author rules, search scoring
server/   HTTP endpoints, storage, provider clients, jobs, auth
mcp/      MCP service: Chimp tools plus the OAuth endpoints
web/      pages, components, API client, routing
db/       Flyway SQL: one baseline, then changes
e2e/      Playwright, unchanged in purpose
contract/ OpenAPI snapshot and recorded response fixtures
docs/     this plan, domain context, design reference, ADRs
```

Chosen stack, to be pinned in `build.sbt` at Step 2:

- Scala 3.9. Pin the exact patch version, 3.9.0. Tapir 1.14.3 and sttp
  4.1.6 publish artifacts built with Scala 3.9.0. Chimp 0.6.0 is built with
  Scala 3.3.8; Scala 3.9 reads its TASTy, so one version serves the whole
  build, including `shared`. See
  [ADR-0014](decisions/0014-build-dependencies.md).
- JSON: Circe 0.14.17 in every module, with the codecs in `shared`. Tapir
  uses `tapir-json-circe`; Chimp also uses Circe. uPickle is removed
  (ADR-0016).
- Server: Tapir on Netty Sync in direct style (`tapir-netty-server-sync`),
  with Ox for structured concurrency, timeouts, and retries. Cask is the
  Toolkit web server, but the plan uses Tapir because it produces the OpenAPI
  contract and Chimp already uses Tapir. This keeps one HTTP stack.
- Storage: ScalikeJDBC with HikariCP and the PostgreSQL driver. Flyway runs the
  migration baseline. These are well-used libraries with few dependencies, and
  ScalikeJDBC runs in direct style on JDBC.
- HTTP client: sttp's sync backend for the book providers, and sttp for the
  browser API client. Use OS-Lib for file and process scripts, and MUnit for
  tests.
- MCP: `com.softwaremill.chimp::chimp-server` (pin 0.6.x at Step 2). Chimp is
  in the same softwaremill family as Tapir and sttp and runs on Netty Sync in
  direct style. It covers MCP tools, JSON-RPC, and Streamable HTTP. Do not add
  `chimp-server-zio` or an effect-based streaming module; the three tools only
  need request/response.
  Chimp does not cover OAuth discovery, client registration, a token store, or
  authentication. Its HTTP endpoint is a Tapir `ServerEndpoint`, so Tapir
  endpoint security checks the bearer token and gives the reader principal to
  the tools. The OAuth endpoints live in the same `mcp` service. No separate
  auth proxy is needed.
- Web: Laminar (the default, because it does not use Cats Effect) or Tyrian
  (only if Cats Effect is acceptable), Waypoint for routing, sttp for API
  calls, `@material/web` custom elements, the existing CSS. Drag and drop uses
  HTML5 drag events or a small SortableJS facade. ISBN scan uses
  `BarcodeDetector` or a facade over `html5-qrcode`.
- Deployment: Docker image from `sbt assembly`, running the JVM jar. The jar
  serves the Scala.js bundle and the CSS.

Library and framework choices that are still open are listed at the end.

## The steps

Each step ends with a check that must pass before the next step starts.

### Step 1. Confirm decisions and set up the reference

**Goal:** Remove the open questions that change the shape of later steps, and
have a runnable reference app to compare against.

**Work:**

- Confirm the open decisions: frontend library, reader model, build tool for
  `web`, database library, web server, and the MCP auth layout. Record each
  decision as a short note in `docs/decisions/`.
- Record the library policy in `docs/decisions/`: Toolkit libraries first,
  then the Ox/sttp stack, then well-used libraries with few dependencies. Use
  direct style. No ZIO or Cats Effect. Keep Cats to `cats-core`, which comes
  only with Circe in `mcp`. That Cats rule was the rule at Step 1; ADR-0016
  now allows `cats-core` and `cats-kernel` in any module as Circe's
  dependencies.
- Run the reference Flask app locally, seeded through its `TEST_MODE` harness
  or a copy of a development database.
- Copy the reference docs into this repo: `CONTEXT.md` as `glossary.md`,
  `design-language.md` with the port's book metaphors and `unfold` motif, and
  the ADRs from `book-lamp/docs/adr/`.
- Copy the Playwright suite and its screenshot baselines from `book-lamp/e2e/`,
  and make it run against a configurable base URL.

**Done when:** the decisions are written down, the reference app runs locally,
and the Playwright suite passes against Flask while pointing at a configurable
URL.

**Status:** Done on 2026-12-15. The 26 Playwright tests pass against Flask at
`http://127.0.0.1:5057` through `E2E_BASE_URL`.

### Step 2. Scaffold the build

**Goal:** An empty but working Scala project.

**Work:**

- Create `build.sbt` with `crossProject(shared, web)(JVM, JS)` and `server`
  and `mcp` JVM modules. Pin Scala 3.9, uPickle, sttp, OS-Lib, MUnit, Tapir,
  Ox, Chimp 0.6.x, ScalikeJDBC, HikariCP, Flyway, Laminar, Waypoint, and every
  other library version. Check at this point that all chosen libraries support
  Scala 3.9, that no ZIO or Cats Effect artifact is in the dependency tree,
  and that `cats-core` comes only with Circe in `mcp`. That last check was
  the rule at Step 2; ADR-0016 now allows `cats-core` and `cats-kernel` in
  any module as Circe's dependencies. Confirm that each new dependency follows
  the library policy, or record why it does not.
- Add `shared`, `server`, and `web` source folders with one placeholder test
  each. Add `db/`, `contract/`, and `e2e/` folders.
- Add build entry points for local use and for CI: compile, test, bundle
  Scala.js, and assemble the server jar.
- Add a minimal CI workflow.
- Add an sbt task or script that serves the built `web` bundle from the
  `server` process.

**Done when:** `sbt test` is green with the placeholder tests, the CI workflow
passes, and the assembled jar starts and serves a placeholder page.

**Status:** Done on 2026-12-15. Commit `6c8dd38`. Local checks pass:
`sbt dependencyAudit test server/assembly`, `scripts/smoke-server.sh`, and a
browser check of the placeholder page. The GitHub Actions [CI run
49657923782](https://github.com/kchapl/unfold/actions/runs/49657923782)
passed.

### Step 3. Freeze the API contract

**Goal:** A written contract for every endpoint before any Scala endpoint
exists.

**Work:**

- Generate an OpenAPI document from the current Flask app. If Flask cannot emit
  one directly, derive it from the route table and schemas.
- Record at least one request/response pair per endpoint into `contract/`
  fixtures, including every error shape (`{"error": "..."}`).
- Commit the OpenAPI snapshot as `contract/openapi.yaml`.
- Build the Tapir endpoint definitions as stubs and emit the new OpenAPI
  document. Add an OpenAPI diff check to CI. At this step the diff is expected
  to report missing endpoints; make the check list them clearly.
- Add a response-comparison script that sends the same request to Flask and to
  the new server and diffs the JSON bodies.

**Done when:** the snapshot and fixtures are committed, the diff scripts run,
and their output names what is still missing.

**Status:** Done on 2026-12-16. The snapshot, fixtures, diff check, and response
comparison script are committed. CI runs the OpenAPI diff check. See
[contract/README.md](../contract/README.md) for current counts and commands and
[ADR-0015](decisions/0015-openapi-contract-tooling.md) for the design.

### Step 4. Port `shared`

**Goal:** One copy of every pure rule, tested with the translated pytest cases.

**Work:** Port these from `book_lamp/utils/` and `book_lamp/services/search.py`
first. They have dense tests and no I/O.

- ISBN-13 validation and ISBN-10 conversion (`utils/books.py`).
- The title/subtitle split rule and the merge that stops a subtitle being
  stored twice (`normalise_title_pair`, `full_title`).
- Author name parsing into given names and family name, plus the fold that
  makes `Tristan gooley` and `Tristan  Gooley` one Author (`utils/authors.py`).
- Publication year parsing, category labels, and sort keys
  (`utils/sorting.py`).
- Reading rules: an end date is required for a finished Reading, a rating is
  allowed only on a finished Reading, one open Reading per Book
  (`utils/readings.py`).
- The typo-tolerant search scorer (`services/search.py`): a query word may
  match literally, as a prefix, or as a correction with an edit budget; every
  word must match somewhere before a Book scores.
- JSON codecs are not part of this step: the switch to Circe after Step 4
  adds the shared Circe codecs (ADR-0016).

Translate the matching pytest cases to MUnit. Keep one implementation of the
author fold and use it everywhere; do not let the database and the application
disagree on case or whitespace.

**Done when:** the MUnit suites cover the same cases as the old pytest suites
and pass on both the JVM and Scala.js, and the e2e suite still passes against
Flask unchanged.

**Status:** Done on 2026-12-17. `shared` holds ISBN and publication year rules,
title split and provider title repair, Author parsing and folding, category and
subject rules, publisher slugs, Reading rules, the Reading Status fold, sorting,
the search scorer, and JSON codecs for the domain types (now Circe under
ADR-0016). MUnit suites in
`shared/src/test/scala/unfold/shared` translate the matching pure pytest cases
and pass on both the JVM and Scala.js (`sbt sharedJVM/test sharedJS/test`: 105
tests). Storage-seam tests in `test_readings.py`, route tests, provider parser
tests, and the stats agreement test need later modules and stay with Steps 5,
7, 8, and 9. The e2e suite and Flask app were not changed.

### Step 5. Database baseline and storage

**Goal:** Read and write the existing schema from Scala, with the same results.

**Work:**

- Take one schema-only baseline from the live database into
  `db/V1__baseline.sql`, keeping every table, column, index, and constraint
  name.
- Run Flyway at server startup on an empty database and diff the result
  against the live schema.
- Define the storage interface and build two adapters: PostgreSQL using
  ScalikeJDBC with HikariCP, and an in-memory adapter for `TEST_MODE`.
- Port the storage rules, not only the queries:
  - one open Reading per Book (`0014`), enforced by the storage layer;
  - an Author's identity is the folded name (`0013`), with one shared fold;
  - a Book's subtitle is stored apart from its title (`0011`);
  - Authors are links with an order (`0006`), and `books.author` is gone;
  - a Book without an ISBN is refused, including the constant `TEST_ISBN`;
  - Current Reading is the Reading that started latest, and the one added last
    on a tie.
- Add a read-only diff script that lists Books, Readings, Reading List rows,
  and Authors for one reader from both servers and compares them.

**Done when:** the Flyway schema matches the live schema, the adapter contract
tests pass for both adapters, and the read-only diff script shows no
differences for the same reader.

### Step 6. Server foundation

**Goal:** Every cross-cutting behaviour works before any feature endpoint is
built on top of it.

**Work:**

- Load all configuration from the existing environment variables. Refuse
  `TEST_MODE` in production (`APP_ENV=production`), even when `CI` is set.
- JSON encoding must match today's field names and null handling. Error bodies
  stay `{"error": "..."}` with the same user-facing wording.
- Port the middleware:
  - CSRF double-submit token: cookie `csrf_token`, header `X-CSRF-Token`,
    checked on every non-GET request.
  - Sessions live 31 days and are re-asserted on the way out.
  - Gzip on HTML, CSS, JS, and JSON, only above 1 KB, only when the client
    asks.
- Implement auth: verify the Google ID token against Google's JWKS and keep
  the reader in a signed session cookie.
- Port the test harness: `TEST_MODE`, `/test/reset`, `/test/connect`,
  `/test/disconnect`, the canned ISBN `9780000000000` lookup answer, and the
  CSRF bypass under `TEST_MODE`.
- Serve the SPA shell and static files, including the unchanged CSS and fonts.
  Add the SPA history fallback.
- Keep the client rule: a 401 sends the browser to `/unauthorised`, except
  when it is already on that page.

**Done when:** Tapir stub tests cover each middleware behaviour, the harness
works, and the Playwright auth-gate tests pass against the new server.

### Step 7. Core API: Reading, Catalogue, Reading List

**Goal:** The core loop works end to end against the new backend.

**Work:** Build these endpoint groups in this order:

1. **Reading:** `GET /api/books/<id>`, readings create/edit/delete,
   `start-reading`.
2. **Catalogue:** `GET/POST /api/books`, edit, delete, `search`.
3. **Reading List:** get, reorder, remove, add.

For each endpoint, add a Tapir stub test for success and each error shape.
Turn on the response parity check against Flask for these endpoints. Run the
matching Playwright specs against the new server, with the React SPA still on
Flask as the reference.

**Done when:** parity output is empty for these endpoints, endpoint tests
pass, and the Playwright specs for the core loop pass against the new server.

### Step 8. Discovery and provider clients

**Goal:** The most intricate code in the reference repo is ported whole.

**Work:**

- Port `services/book_lookup.py` in full, with its tests: retry with a shared
  time budget, API-key redaction in logs, cover-placeholder fingerprinting on
  the bytes (not the host), and the title-family ranking that picks the edition
  the reader meant. Use sttp for Open Library, Google Books, and iTunes.
- Port the Discovery endpoints: `lookup`, `matches`, `discover`.
- Record provider responses as fixtures so tests do not need the live network.
- Keep the rule that a Book without an ISBN is refused.

**Done when:** the translated provider tests pass against the recorded
fixtures, the Discovery parity diff is empty, and the Add a Book / search
Playwright journeys pass against the new server.

### Step 9. Remaining API groups

**Goal:** Every remaining endpoint exists and matches Flask.

**Work:** Port these groups in order. Each group gets endpoint tests, parity
coverage, and its Playwright journeys.

1. **History and stats:** `history`, `dashboard`, `settings`, and the stats
   calculator.
2. **Pages:** `author`, `publisher`, `series`.
3. **Housekeeping:** `export/csv`, `books/import`, `jobs/<id>`, `fetch-covers`.
   - CSV export starts with a UTF-8 BOM and guards against formula injection.
   - Replace the in-process `JobQueue` with Ox forks plus the `jobs` table.
4. **Recommendations:** `recommendations` and the LLM client (`LLM_API_KEY`).

**Done when:** the parity check covers every endpoint in the contract and shows
no differences, every endpoint has tests for its error shapes, and the
Playwright specs for these API groups pass against the new server.

### Step 10. Frontend shell and core screens

**Goal:** The Scala.js client renders the core screens with the existing CSS.

**Work:**

- Set up Laminar, Waypoint routing, and the sttp client with the CSRF and
  401 rules.
- Move the CSS files and Inter fonts unchanged. Build the `@material/web`
  wrappers as needed.
- Build the app shell: header, navigation, footer, and the route table.
- Build these screens first: Books, Add a Book, Book Detail. Add drag and drop
  and ISBN scanning where those screens need them.
- Keep the browser outside the app untouched for now: Playwright runs the same
  specs against the new client.
- Measure the gzipped Scala.js bundle size and record it in this plan. It
  includes `cats-core` from Circe (ADR-0016). There is no hard budget.

**Done when:** the Playwright feature journeys pass against the Scala.js
client, and screenshot baselines match, or each difference is named and
accepted in writing.

### Step 11. Remaining screens

**Goal:** The whole UI is served by the Scala.js client.

**Work:** Port the remaining screens: Reading List, History, Dashboard, Author,
Publisher, Series, Import and Export, cover jobs, Recommendations, and the
static pages (About, Privacy, Terms, Unauthorised). Reuse the same CSS and the
existing baselines. Keep the recorded bundle size in this plan up to date (the
reference SPA is about 240 KB gzipped).

**Done when:** the full Playwright suite passes against the new server and
client, and every screenshot baseline passes or has an accepted difference.

### Step 12. MCP service on Chimp

**Goal:** Gemini reads the same data through a Scala MCP service built on
Chimp, replacing the Python `fastmcp` service.

Chimp covers the MCP protocol, typed tools, JSON-RPC, and Streamable HTTP. It
runs on Tapir and sttp in direct style. It does not cover OAuth discovery,
client registration, a token store, or Google sign-in. The `mcp` service runs
on `tapir-netty-server-sync` and serves both the MCP endpoint and the OAuth
endpoints. Chimp's endpoint security validates the bearer token before any MCP
message is handled. TLS stays at the reverse proxy.

**Work:**

- Add the `mcp` module with `com.softwaremill.chimp::chimp-server` and
  `tapir-netty-server-sync` (versions pinned at Step 2). Keep it a separate
  service, as today, with the same `BOOK_LAMP_MCP_*` environment variables. Do
  not add `chimp-server-zio`; the three tools need no streaming.
- Define the three read-only tools with typed Chimp inputs and set
  `readOnlyHint` on each. Keep the same names, descriptions, argument names,
  and output fields as the Python service:
  - `search_books(query)` — up to 10 closest Books: ISBN, title, author,
    publication year, series.
  - `get_book(identifier)` — one Book plus category, page count, and every
    Reading, newest first. Refuse when a title matches several Books and return
    the ISBNs to choose from.
  - `get_reading_log(status, min_rating, year)` — optional filters, Readings
    newest first: title, author, status, start and end dates, rating.
- Read through the same storage module as the server. This keeps one copy of
  the rules: a Book is in the Reading Log only when it has a Reading with a
  status, ratings are 1-5 with 0 for unrated, and a year is the year a Reading
  ended (or started, when still open). Use `shared` for the pure logic and its
  Circe codecs. `mcp` uses the same Circe codecs for Chimp tool input and
  output; do not add a second set (ADR-0016).
- Build the OAuth endpoints in the same `mcp` service with Tapir on Netty
  Sync. They must serve:
  - `/.well-known/oauth-protected-resource` and
    `/.well-known/oauth-authorization-server` (OAuth discovery);
  - dynamic client registration (`/register`), with the ADR-0006 recovery
    rule for an unknown client ID of the UUID shape, logged once and stored;
  - the Google sign-in redirect, callback, and token exchange;
  - a persistent token store, so consent survives a deploy (ADR-0006).
- Protect `/mcp` with Chimp endpoint security (`serverSecurityLogicPure` with
  `auth.bearer[String]`). The check runs before any MCP message:
  - a missing or invalid bearer token gets `401` with a `WWW-Authenticate`
    header that points to the protected resource metadata;
  - a valid token whose verified email is not `BOOK_LAMP_USER_EMAIL` gets
    `403 NotTheReader`;
  - a valid token for the reader becomes a `Reader(email)` principal, passed
    to each tool through `handleSecured`.
  Each tool checks the principal email again before it reads data. The reader
  lookup stays read-only; the service cannot create an account by being asked
  to.
- Test each tool handler directly against a test database with a `Reader`
  principal. Run the MCP conformance harness against `/mcp`. Add one
  end-to-end test of the OAuth flow: discovery, register, sign-in, token
  exchange, `tools/list`, and a `tools/call`.
- Deploy the Scala MCP service next to the Python one. Attach it to Gemini as
  a custom app and ask one real question about the Reading Log. Keep the
  Python service as the fallback until this passes.

**Done when:** Gemini answers a Reading Log question through the Scala MCP
service against the same database, all three tools return the same fields as
before, the MCP conformance harness passes, and the OAuth flow passes its
end-to-end test.

### Step 13. Cutover and decommission

**Goal:** The Scala app serves production, with a safe rollback.

**Work:**

- Build the Docker image from `sbt assembly` and run the JVM jar. The jar
  serves the Scala.js bundle and the CSS. Keep the same environment variables.
- Deploy the new service next to Flask and switch traffic when the full parity
  and Playwright suites pass.
- Keep one release where both can serve, so a rollback is a service switch,
  not a restore.
- Keep the two-release rule for schema changes: add a column or constraint in
  one release, remove old ones in the next.
- Switch the Gemini custom app URL to the Scala MCP service when Step 12
  passes. Keep the Python MCP service until the rollback window closes.
- Delete the Flask app, Alembic migrations, pytest suite, React/Vite build, and
  the Python MCP service from the active tree. Keep the history and the domain
  docs.

**Done when:** production serves the Scala app, the rollback window has passed
with no rollback, and the Python and React code is removed.

## Progress checklist

| Step | Deliverable | Main gate | Status |
| --- | --- | --- | --- |
| 1 | Decisions and reference setup | Playwright passes against Flask | Done |
| 2 | sbt scaffold | `sbt test` and CI green | Done |
| 3 | OpenAPI snapshot and fixtures | Snapshot committed; diff scripts run | Done |
| 4 | `shared` pure rules | MUnit matches translated pytest cases | Done |
| 5 | Database baseline and storage | Schema match; storage diff is empty | Not started |
| 6 | Server foundation | Middleware tests; auth-gate e2e passes | Not started |
| 7 | Core API | Core parity empty; core Playwright passes | Not started |
| 8 | Discovery and providers | Provider tests pass; Discovery parity empty | Not started |
| 9 | Remaining API | All parity empty; API Playwright passes | Not started |
| 10 | Frontend shell and core screens | Screens/screenshots pass or accepted | Not started |
| 11 | Remaining screens | Full Playwright passes | Not started |
| 12 | MCP service on Chimp | Gemini answers through the Scala MCP service | Not started |
| 13 | Cutover | Scala serves production; old code removed | Not started |

## Testing summary

- **Unit:** MUnit for `shared` and for pure server functions. Translate the
  existing pytest cases; they are the specification.
- **Endpoint:** Tapir stub backend, with one test per endpoint per error shape.
- **MCP:** direct tool handler tests, the MCP conformance harness, and an
  OAuth end-to-end test.
- **Frontend:** Scala.js tests for pure view logic. Rely on Playwright for DOM
  behaviour, because DOM testing is the weakest part of a Laminar port.
- **Parity:** diff old and new responses for the same requests on every CI
  build until cutover.
- **End-to-end:** Playwright stays. It is the only check that covers the whole
  stack.

## Main risks

| Risk | Why it matters | Response |
| --- | --- | --- |
| API drift | The client and the e2e suite need exact shapes | OpenAPI diff, then response parity on every build |
| CSS drift | A UI rewrite can drift from the design language | Reuse the stylesheets; review with screenshots |
| Provider behaviour | Five providers, each with its own failure modes | Port whole, with its tests and fixtures |
| Scala.js bundle size | The current SPA is about 240 KB gzipped; Circe adds `cats-core` | Measure at Step 10 and record the size in this plan; no hard budget |
| Two languages at once | A stalled port leaves two half-apps | Port screen by screen behind one URL |
| MCP auth parity | Chimp covers MCP tools and Streamable HTTP, but not OAuth discovery, client registration, or tokens | Serve the OAuth endpoints in the same `mcp` service; use Chimp endpoint security; test the Gemini flow; keep Python as fallback until it passes |
| Dependency drift | It is easy to add a library that brings an effect system or a second JSON stack | Review the dependency tree on every dependency change against the library policy and ADR-0016 |
| Scope | About 17,000 lines of app code and 16,000 lines of tests | Finish one step before starting the next |

## Step 1 decisions

All six decisions were confirmed on 2026-12-15. Steps above follow these
choices. The library policy is in
[ADR-0007](decisions/0007-library-policy.md), and the index is in
[docs/decisions/](decisions/README.md).

1. **Frontend library:** Laminar. See
   [ADR-0008](decisions/0008-frontend-laminar.md).
2. **Reader model:** one reader. See
   [ADR-0009](decisions/0009-one-reader.md).
3. **Web build tool:** sbt alone. See
   [ADR-0010](decisions/0010-web-build-sbt.md).
4. **Database library:** ScalikeJDBC with HikariCP. See
   [ADR-0011](decisions/0011-database-scalikejdbc.md).
5. **MCP auth layout:** OAuth endpoints in the same `mcp` service, with Tapir
   and Chimp endpoint security. See
   [ADR-0012](decisions/0012-mcp-oauth-in-service.md).
6. **Web server:** Tapir on Netty Sync. See
   [ADR-0013](decisions/0013-server-tapir-netty-sync.md).
