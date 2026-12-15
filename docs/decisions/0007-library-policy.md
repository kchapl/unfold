# ADR-0007: Library policy

- Status: Accepted
- Date: 2026-12-15

## Context

The port needs one policy for choosing libraries, so the build does not drift
into several HTTP stacks, JSON libraries, or effect systems.

## Decision

Choose libraries in this order:

1. A Scala Toolkit library: uPickle, sttp, OS-Lib, MUnit, or Cask.
2. The Ox direct-style stack: Ox, Tapir, sttp, and Chimp.
3. A well-used library with few dependencies.

Record each new dependency and its reason. Use direct-style Scala. Do not add
ZIO or Cats Effect. Keep Cats to `cats-core`, which comes only with Circe in
the `mcp` module.

## Consequences

- The server and web client use uPickle for JSON.
- Tapir on Netty Sync provides one HTTP stack for the server and MCP service.
- Chimp needs Circe, so `mcp` has a second JSON library. That exception is
  recorded and limited to `mcp`.
- A dependency review at Step 2 checks that the tree has no ZIO or Cats Effect
  artifact and that `cats-core` comes only with Circe in `mcp`.
