# ADR-0013: Web server is Tapir on Netty Sync

- Status: Accepted
- Date: 2026-12-15

## Context

The Toolkit web server is Cask. Cask is simpler, but it does not generate
OpenAPI. The plan freezes an OpenAPI contract and Chimp already uses Tapir.

## Decision

Use Tapir on Netty Sync (`tapir-netty-server-sync`) for the server module.
Use Ox for structured concurrency, timeouts, and retries. Do not use Cask for
the server or MCP service.

## Consequences

- One HTTP stack serves the server and MCP service.
- The server can emit the OpenAPI contract for the diff check at Step 3.
- sttp is the HTTP client for providers and the browser API client.
