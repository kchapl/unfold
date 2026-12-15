# ADR-0008: Frontend library is Laminar

- Status: Accepted
- Date: 2026-12-15

## Context

The web client must keep the existing CSS, fonts, and Material Web elements.
The library policy forbids Cats Effect. Tyrian adds Cats Effect.

## Decision

Use Laminar for the Scala.js web client. Use Waypoint for routing, sttp for
API calls, `@material/web` for custom elements, and the existing CSS and fonts
unchanged.

## Consequences

- The web module has no Cats Effect dependency.
- Material Web wrappers and drag-and-drop code are needed.
- Playwright remains the test for DOM behaviour.
