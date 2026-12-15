# ADR-0012: OAuth lives in the MCP service

- Status: Accepted
- Date: 2026-12-15

## Context

Chimp covers MCP tools, JSON-RPC, and Streamable HTTP. It does not cover OAuth
discovery, client registration, a token store, or Google sign-in. The MCP
service must keep the ADR-0006 rule for an unknown client ID and survive a
deploy.

## Decision

Use one `mcp` service on Tapir and Netty Sync. It serves both the `/mcp`
endpoint and the OAuth endpoints:

- `/.well-known/oauth-protected-resource`
- `/.well-known/oauth-authorization-server`
- dynamic client registration at `/register`, with the ADR-0006 recovery rule
- the Google sign-in redirect, callback, and token exchange
- a persistent token store

Protect `/mcp` with Chimp endpoint security and Tapir bearer auth. Return `401`
with `WWW-Authenticate` for a missing or invalid token, and `403 NotTheReader`
for the wrong verified email. Pass a `Reader(email)` principal to each tool.

Do not use an external OAuth proxy. Keep the Python MCP service as a fallback
until Step 12 passes.

## Consequences

- One process serves OAuth and MCP.
- The service needs a persistent token store.
- Each tool checks the reader principal email again before reading data.
