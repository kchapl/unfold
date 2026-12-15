# unfold

A Scala 3 port of [book-lamp](https://github.com/kchapl/book-lamp).

See [docs/porting-plan.md](docs/porting-plan.md) for the step-by-step porting plan.
The domain language is in [docs/glossary.md](docs/glossary.md), and the visual
language is in [docs/design-language.md](docs/design-language.md).
The Step 1 decisions are in [docs/decisions/](docs/decisions/README.md).

## End-to-end tests

The Playwright suite in `e2e/` runs against a configurable server URL. Start a
server with the `TEST_MODE` harness, then run:

```bash
npm install
npx playwright install chromium
E2E_BASE_URL=http://127.0.0.1:5057 npm run test:e2e
```

The default URL is `http://127.0.0.1:5055`.
