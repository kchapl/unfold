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

CI runs `sbt dependencyAudit test server/assembly`,
`./scripts/smoke-server.sh`, and the contract check below.

## API contract

The API contract lives in [contract/](contract/README.md): `openapi.yaml` is the
Flask snapshot, and `contract/fixtures/` holds recorded request/response pairs.
Generate the Tapir OpenAPI document and compare it with the snapshot:

```bash
sbt generateOpenApi
python3 scripts/openapi_diff.py --allow-missing
```

`--allow-missing` lets CI pass while operations are still missing and lists
them clearly. Extra operations and differences in shared operations fail.

Compare live responses between Flask and the new server:

```bash
python3 scripts/compare_responses.py \
  --flask-url http://127.0.0.1:5057 \
  --new-url http://127.0.0.1:5055
```

Start Flask with `TEST_MODE=1` on port 5057 and the new server on port 5055
first. The script reports missing operations separately from other response
differences. The reference virtualenv and the system Python 3 with PyYAML are
enough for the contract scripts; see [contract/README.md](contract/README.md)
for regeneration steps.

## End-to-end tests

The Playwright suite in `e2e/` runs against a configurable server URL. Start a
server with the `TEST_MODE` harness, then run:

```bash
npm install
npx playwright install chromium
E2E_BASE_URL=http://127.0.0.1:5057 npm run test:e2e
```

The default URL is `http://127.0.0.1:5055`.
