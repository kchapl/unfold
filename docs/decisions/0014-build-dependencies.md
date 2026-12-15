# ADR-0014: Step 2 build dependencies

- Status: Accepted
- Date: 2026-12-15

## Context

Step 2 pins the build and checks the dependency tree against the library policy
in [ADR-0007](0007-library-policy.md).

## Versions

Scala is 3.9.0. Tapir 1.14.3 and sttp 4.1.6 publish artifacts built with Scala
3.9.0. Chimp 0.6.0 is built with Scala 3.3.8; Scala 3.9 reads its TASTy, and the
`mcp` placeholder test loads a Chimp class to prove it.

| Dependency | Version | Policy tier | Module | Reason |
| --- | --- | --- | --- | --- |
| Scala | 3.9.0 | Language | All | Port target |
| sbt | 1.12.11 | Build | Build | Build tool |
| sbt-scalajs | 1.23.0 | Build | Build | Scala.js plugin |
| sbt-scalajs-crossproject | 1.4.0 | Build | Build | `shared` on JVM and JS |
| sbt-assembly | 2.5.0 | Build | `server` | Executable server jar |
| uPickle | 4.4.3 | 1: Toolkit | `shared`, `server`, `web` | JSON |
| sttp client4 | 4.1.6 | 1: Toolkit | `server`, `web` | HTTP client |
| OS-Lib | 0.11.10 | 1: Toolkit | `server` | File and process scripts |
| MUnit | 1.3.6 | 1: Toolkit | All | Tests |
| Tapir | 1.14.3 | 2: Ox stack | `server`, `mcp` | HTTP endpoints and OpenAPI |
| Ox | 1.1.3 | 2: Ox stack | `server`, `mcp` | Structured concurrency |
| Chimp | 0.6.0 | 2: Ox stack | `mcp` | MCP protocol |
| Circe | 0.14.17 | Exception | `mcp` only | Chimp requires Circe |
| ScalikeJDBC | 4.3.5 | 3: Few deps | `server` | Direct-style JDBC |
| HikariCP | 7.1.0 | 3: Few deps | `server` | Connection pool |
| PostgreSQL driver | 42.7.15 | 3: Few deps | `server` | Database driver |
| Flyway | 13.14.0 | 3: Few deps | `server` | Schema migrations |
| Laminar | 17.2.1 | 3: Few deps | `web` | Frontend, no Cats Effect |
| Waypoint | 9.0.0 | 3: Few deps | `web` | Browser routing |
| Scala.js DOM | 2.8.1 | 3: Few deps | `web` | DOM types |

The `mcp` module declares `tapir-json-circe` and the three Circe artifacts it
uses. Chimp 0.6.0 itself depends on Tapir 1.13.31 and Circe 0.14.16. This build
pins Tapir 1.14.3 and Circe 0.14.17.

## Consequences

- No ZIO or Cats Effect artifact is allowed.
- Circe and Cats (`cats-core`, `cats-kernel`) appear only in `mcp`, through
  Circe.
- The `dependencyAudit` sbt task checks the resolved tree. CI runs it.
