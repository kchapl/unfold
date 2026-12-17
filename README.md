# unfold

A Scala 3 port of [book-lamp](https://github.com/kchapl/book-lamp).

See [docs/porting-plan.md](docs/porting-plan.md) for the step-by-step porting plan.
The domain language is in [docs/glossary.md](docs/glossary.md), and the visual
language is in [docs/design-language.md](docs/design-language.md).
The decisions are in [docs/decisions/](docs/decisions/README.md).

## Build

Requirements: Java 21 or later, sbt, and Node.js (for the Scala.js tests).

```bash
sbt compile
sbt test
sbt web/fullLinkJS
sbt server/assembly
./scripts/smoke-server.sh
```

Run the server locally with the web bundle:

```bash
sbt serve
```

The server listens on `127.0.0.1:5055` by default. Set `HOST` and `PORT` to
change it.

Check the dependency policy:

```bash
sbt dependencyAudit
```

## Formatting

Format all Scala and sbt files, or check them without changing files:

```bash
sbt scalafmtAll scalafmtSbt
sbt scalafmtCheckAll scalafmtSbtCheck
```

The formatting commit is listed in `.git-blame-ignore-revs`. To make local
`git blame` skip it, run once per clone:

```bash
git config blame.ignoreRevsFile .git-blame-ignore-revs
```

GitHub reads `.git-blame-ignore-revs` automatically.

CI runs `sbt scalafmtCheckAll scalafmtSbtCheck` before
`sbt dependencyAudit test server/assembly`, then `./scripts/smoke-server.sh`,
and the contract check described in
[contract/README.md](contract/README.md).

## API contract

The API contract lives in [contract/README.md](contract/README.md). That file
has the OpenAPI snapshot, fixtures, comparison commands, and regeneration
steps.

## End-to-end tests

The Playwright suite in `e2e/` runs against a configurable server URL. Start a
server with the `TEST_MODE` harness, then run:

```bash
npm install
npx playwright install chromium
E2E_BASE_URL=http://127.0.0.1:5057 npm run test:e2e
```

The default URL is `http://127.0.0.1:5055`.
