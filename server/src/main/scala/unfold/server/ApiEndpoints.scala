package unfold.server

import sttp.apispec.openapi.OpenAPI
import sttp.model.StatusCode
import sttp.shared.Identity
import sttp.tapir.*
import sttp.tapir.docs.openapi.OpenAPIDocsInterpreter
import sttp.tapir.docs.openapi.OpenAPIDocsOptions
import sttp.tapir.json.upickle.jsonBody
import sttp.tapir.server.ServerEndpoint
import upickle.default.{ReadWriter, macroRW}

import java.security.SecureRandom
import java.util.HexFormat

private[server] object ApiEndpoints {
  private case class AppInfoResponse(version: String)
  private object AppInfoResponse {
    given ReadWriter[AppInfoResponse] = macroRW
    given Schema[AppInfoResponse]     = Schema.derived
  }

  private case class CsrfTokenResponse(csrf_token: String)
  private object CsrfTokenResponse {
    given ReadWriter[CsrfTokenResponse] = macroRW
    given Schema[CsrfTokenResponse]     = Schema.derived
  }

  private case class AuthUserResponse(id: String, email: String, name: String)
  private object AuthUserResponse {
    given ReadWriter[AuthUserResponse] = macroRW
    given Schema[AuthUserResponse]     = Schema.derived
  }

  private case class AuthStatusResponse(
      is_authenticated: Boolean,
      user: Option[AuthUserResponse],
      google_client_id: String
  )
  private object AuthStatusResponse {
    given ReadWriter[AuthStatusResponse] = macroRW
    // upickle always writes the user key (null when absent), matching Flask.
    given Schema[AuthStatusResponse] = Schema.derived[AuthStatusResponse].requireFields("user")
  }

  private case class SyncDiagnosticsResponse(status: String, storage: String)
  private object SyncDiagnosticsResponse {
    given ReadWriter[SyncDiagnosticsResponse] = macroRW
    given Schema[SyncDiagnosticsResponse]     = Schema.derived
  }

  private case class OkResponse(ok: Boolean)
  private object OkResponse {
    given ReadWriter[OkResponse] = macroRW
    given Schema[OkResponse]     = Schema.derived
  }

  extension [A](schema: Schema[A]) {
    private def requireFields(names: String*): Schema[A] =
      schema.schemaType match {
        case product: SchemaType.SProduct[A] =>
          val wanted = names.toSet
          val fields = product.fields.map(field =>
            if wanted.contains(field.name.name) then SchemaType.SProductField(
              field.name,
              field.schema.copy(isOptional = false),
              field.get
            )
            else field
          )
          schema.copy(schemaType = SchemaType.SProduct(fields))
        case _ => schema
      }
  }

  private val tokenRandom = new SecureRandom()

  private val setCookieHeaderCodec: Codec[List[String], String, CodecFormat.TextPlain] =
    Codec.listHead(Codec.string)

  private[server] def generateCsrfToken(): String = {
    val bytes = new Array[Byte](32)
    tokenRandom.nextBytes(bytes)
    HexFormat.of().formatHex(bytes)
  }

  private val appInfoEndpoint =
    endpoint.get
      .in("api" / "app-info")
      .out(jsonBody[AppInfoResponse])
      .tag("app-info")

  private val csrfTokenEndpoint =
    endpoint.get
      .in("api" / "csrf-token")
      .out(header[String]("Set-Cookie")(using setCookieHeaderCodec))
      .out(jsonBody[CsrfTokenResponse])
      .tag("auth")

  private val authStatusEndpoint =
    endpoint.get
      .in("api" / "auth" / "status")
      .out(jsonBody[AuthStatusResponse])
      .tag("auth")

  private val authLogoutEndpoint =
    endpoint.post
      .in("api" / "auth" / "logout")
      .out(jsonBody[OkResponse])
      .tag("auth")

  private val syncDiagnosticsEndpoint =
    endpoint.get
      .in("api" / "sync" / "diagnostics")
      .out(jsonBody[SyncDiagnosticsResponse])
      .tag("stats")

  private def redirectHtml(location: String): String =
    "<!doctype html>\n<html lang=en>\n<title>Redirecting...</title>\n<h1>Redirecting...</h1>\n" +
      s"""<p>You should be redirected automatically to the target URL: <a href="$location">$location</a>. """ +
      "If not, click the link.\n"

  private val statsRedirectEndpoint =
    endpoint.get
      .in("api" / "stats")
      .out(statusCode(StatusCode.MovedPermanently))
      .out(header("Location", "/api/dashboard"))
      .out(htmlBodyUtf8)
      .tag("stats")

  private val logoutRedirectEndpoint =
    endpoint.get
      .in("logout")
      .out(statusCode(StatusCode.Found))
      .out(header("Location", "/"))
      .out(htmlBodyUtf8)
      .tag("auth")

  private val connectRedirectEndpoint =
    endpoint.get
      .in("connect")
      .out(statusCode(StatusCode.Found))
      .out(header("Location", "/"))
      .out(htmlBodyUtf8)
      .tag("spa")

  val serverEndpoints: List[ServerEndpoint[Any, Identity]] =
    List(
      appInfoEndpoint.handleSuccess(_ => AppInfoResponse(sys.env.getOrElse("APP_VERSION", "dev"))),
      csrfTokenEndpoint.handleSuccess { _ =>
        val token = generateCsrfToken()
        (s"csrf_token=$token; Path=/; SameSite=Lax", CsrfTokenResponse(token))
      },
      authStatusEndpoint.handleSuccess(_ =>
        AuthStatusResponse(
          is_authenticated = false,
          user = None,
          google_client_id = sys.env.getOrElse("GOOGLE_CLIENT_ID", "")
        )
      ),
      authLogoutEndpoint.handleSuccess(_ => OkResponse(ok = true)),
      syncDiagnosticsEndpoint.handleSuccess(_ =>
        SyncDiagnosticsResponse(status = "unauthenticated", storage = "unauthenticated")
      ),
      statsRedirectEndpoint.handleSuccess(_ => redirectHtml("/api/dashboard")),
      logoutRedirectEndpoint.handleSuccess(_ => redirectHtml("/")),
      connectRedirectEndpoint.handleSuccess(_ => redirectHtml("/"))
    )

  def document: OpenAPI =
    OpenAPIDocsInterpreter(
      OpenAPIDocsOptions.default.copy(markOptionsAsNullable = true)
    ).toOpenAPI(serverEndpoints.map(_.endpoint), "unfold API", "0.1.0")
}
