# ADR-0016: Circe is the JSON library

- Status: Accepted
- Date: 2026-12-17
- Supersedes: the JSON library parts of [ADR-0007](0007-library-policy.md),
  [ADR-0014](0014-build-dependencies.md), and
  [ADR-0015](0015-openapi-contract-tooling.md)

## Context

The build uses two JSON libraries. uPickle is used in `shared`, `server`, and
`web`. Chimp needs Circe, so `mcp` uses Circe. Chimp 0.6.0 depends on
`tapir-json-circe` and `jsonschema-circe`, so Circe cannot be removed while
Chimp is the MCP library.

The split already has a visible cost. ADR-0015 kept Circe out of `server`, so
the OpenAPI generator hand-writes a JSON walker over Tapir's model instead of
using the official Circe output. ADR-0007 and ADR-0014 limit Circe and
`cats-core` to `mcp`, and the dependency audit fails if either appears anywhere
else. Step 12 would add a second set of Circe codecs in `mcp` beside the
shared uPickle codecs.

The port is at Step 4. No domain codecs exist yet; the only uPickle code is
six small API stub codecs, the OpenAPI walker, and one placeholder test.

## Decision

Use Circe in every module and remove uPickle from the build.

- **Dependencies:** Circe 0.14.17 in `shared`, `server`, `web`, and `mcp`.
  `server` and `mcp` use `tapir-json-circe`. `shared` holds the codecs used by
  `server`, `web`, and `mcp`; `mcp` does not keep a second set.
- **Derivation:** semiautomatic derivation in `shared` (Scala 3 `derives` or
  `io.circe.derivation`). Do not use `io.circe.generic.auto`. Scala fields use
  camelCase; one shared `Configuration` maps member names to snake_case on
  the wire. Circe 0.14.17 for Scala 3 has no `@JsonKey` annotation, and the
  frozen API contract needs no renamed fields. `Option` keeps Circe's default
  encoding, `None` as `null`, which matches Flask, except for the three
  fields Flask omits when absent: `Subject.label`, `Book.bisacCategoryLabel`,
  and `Book.publisherSlug`. The `JsonCodecs.omitWhenAbsent` wrapper removes
  those keys when they are `None`.
- **Library policy:** keep the Toolkit-first order for future picks. Circe is
  a recorded exception to that order for JSON. ZIO and Cats Effect stay
  banned. `cats-core` and `cats-kernel` are allowed in any module as Circe's
  dependencies; any other `cats-*` artifact is refused.
- **Dependency audit:** remove the "Circe only in `mcp`" check. Fail on any
  uPickle artifact (`upickle`, `ujson`, `upack`, `ugen`), on any ZIO or Cats
  Effect artifact, and on any `cats-*` artifact other than `cats-core` and
  `cats-kernel`.
- **OpenAPI output:** `server` adds `openapi-circe` 0.12.1 (sttp-apispec) and
  renders JSON with `Printer.spaces2`. `OpenApiJson` is deleted. Output stays
  JSON, so the OpenAPI diff script and the CI check do not change.
- **Timing:** the build and code switch lands after Step 4. Step 4 ports only
  the pure rules and their tests; it adds no JSON codecs. The switch adds the
  shared Circe codecs. This ADR and the ADR and plan updates are written now.
- **Bundle size:** there is no hard size budget for the Scala.js bundle.
  Measure it at Step 10 and record the number in the porting plan.

## Consequences

- One JSON library covers the whole build. There is no duplicate codec set at
  the MCP boundary and no hand-written OpenAPI JSON walker.
- `cats-core` and `cats-kernel` enter `shared`, `server`, and `web`, including
  the Scala.js bundle. The measured bundle size is recorded at Step 10.
- The API contract does not change. Field names and `null` handling stay as
  Flask writes them.
- The dependency audit enforces the single JSON library, so uPickle cannot
  return unnoticed.
- ADRs 0007, 0014, and 0015 are revised where they named uPickle, limited
  Circe to `mcp`, or described the no-Circe OpenAPI output.
- Issue #9 records the decision and the brief for the switch.

## Alternatives considered

- **Keep the split: uPickle in `shared`, `server`, and `web`; Circe in
  `mcp`.** Rejected: it keeps two JSON libraries, the hand-written OpenAPI
  walker, and a second codec set in `mcp`.
- **Remove Chimp to keep uPickle everywhere.** Rejected: it reopens ADR-0012
  and Step 12, and no replacement MCP library in the current Ox/Tapir stack
  was identified.
- **Fully automatic derivation (`io.circe.generic.auto`).** Rejected: slower
  builds and hidden derivation sites; semiautomatic derivation is explicit.
- **Switch the OpenAPI snapshot to YAML.** Rejected: it adds `circe-yaml` and
  script changes for no gain. JSON stays.
- **Land the switch before Step 4.** Rejected: keep Step 4 focused on the
  pure rules; the codec switch lands after it.
- **Set a hard Scala.js bundle budget now.** Rejected: the real size is not
  known until it is measured at Step 10; the recorded number makes growth
  visible.
