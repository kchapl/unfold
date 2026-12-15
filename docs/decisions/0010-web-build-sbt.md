# ADR-0010: Build the web module with sbt alone

- Status: Accepted
- Date: 2026-12-15

## Context

The build has JVM `shared`, `server`, and `mcp` modules and a Scala.js `web`
module. The web module must use one build with `shared`.

## Decision

Use sbt alone for the whole build. Do not use Scala CLI for the `web` module.
Pin exact versions in `build.sbt` at Step 2.

## Consequences

- One build command compiles, tests, and bundles the JVM and Scala.js modules.
- CI uses the same build entry points.
- sbt tasks replace Scala CLI commands for the web build.
