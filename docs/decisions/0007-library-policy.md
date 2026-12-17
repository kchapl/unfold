# ADR-0007: Library policy

- Status: Accepted
- Date: 2026-12-15
- Revised: 2026-12-17 by [ADR-0016](0016-circe-for-json.md) (JSON library)

## Context

The port needs one policy for choosing libraries, so the build does not drift
into several HTTP stacks, JSON libraries, or effect systems.

## Decision

Choose libraries in this order:

1. A Scala Toolkit library: sttp, OS-Lib, MUnit, or Cask.
2. The Ox direct-style stack: Ox, Tapir, sttp, and Chimp.
3. A well-used library with few dependencies.

Record each new dependency and its reason. Use direct-style Scala. Do not add
ZIO or Cats Effect. Keep Cats to `cats-core` and `cats-kernel`, which come
only with Circe. Circe is the JSON library in every module. That is a recorded
exception to the Toolkit-first order (see
[ADR-0016](0016-circe-for-json.md)).

## Consequences

- The shared module, server, web client, and MCP service use Circe for JSON.
  uPickle is not used (ADR-0016).
- Tapir on Netty Sync provides one HTTP stack for the server and MCP service.
- Chimp needs Circe; with Circe chosen for every module, there is one JSON
  library and no duplicate codecs at the MCP boundary.
- The dependency audit checks that the tree has no ZIO or Cats Effect
  artifact, that `cats-*` is limited to `cats-core` and `cats-kernel` with
  Circe, and that no uPickle artifact is present.
