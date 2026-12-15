# ADR-0011: Database library is ScalikeJDBC

- Status: Accepted
- Date: 2026-12-15

## Context

The server must read and write the existing PostgreSQL schema. The library
policy requires direct style and forbids Cats Effect. Skunk and doobie need
Cats Effect.

## Decision

Use ScalikeJDBC with HikariCP and the PostgreSQL driver. Use Flyway for one
schema-only baseline from the live database. Keep the PostgreSQL schema,
table names, column names, and constraint names.

## Consequences

- Storage code runs in direct style on JDBC.
- One storage interface has a PostgreSQL adapter and an in-memory adapter for
  `TEST_MODE`.
- Flyway runs at server startup.
