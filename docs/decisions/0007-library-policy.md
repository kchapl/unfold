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
ZIO or Cats Effect. For JSON, Circe is the one library in every module; it is
the recorded exception to the Toolkit-first order. Only `cats-core` and
`cats-kernel` may come with it as Circe's dependencies; see
[ADR-0016](0016-circe-for-json.md) for the details.

## Consequences

- The shared module, server, web client, and MCP service use Circe for JSON.
  There is no uPickle and no second codec set at the MCP boundary (ADR-0016).
- Tapir on Netty Sync provides one HTTP stack for the server and MCP service.
- The dependency audit enforces this policy: no ZIO or Cats Effect artifact,
  no uPickle artifact, and only `cats-core` and `cats-kernel` from `cats-*`.
