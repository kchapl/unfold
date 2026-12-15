# ADR-0009: One reader model

- Status: Accepted
- Date: 2026-12-15

## Context

The port must have the same behaviour as book-lamp. Book-lamp serves one
reader's reading log.

## Decision

Keep one reader. Keep the existing `BOOK_LAMP_USER_EMAIL` setting and the
existing data model.

## Consequences

- The port matches book-lamp behaviour.
- Multi-reader support is not part of this port. It would need a separate
  design and database change.
