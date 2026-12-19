package unfold.server

import io.circe.Codec as JsonCodec
import io.circe.derivation.ConfiguredCodec
import sttp.apispec.openapi.OpenAPI
import sttp.model.StatusCode
import sttp.shared.Identity
import sttp.tapir.*
import sttp.tapir.docs.openapi.OpenAPIDocsInterpreter
import sttp.tapir.docs.openapi.OpenAPIDocsOptions
import sttp.tapir.json.circe.jsonBody
import sttp.tapir.server.ServerEndpoint
import unfold.shared.JsonCodecs

import java.security.SecureRandom
import java.util.HexFormat

private[server] object ApiEndpoints {
  private case class AppInfoResponse(version: String)
  private object AppInfoResponse {
    given JsonCodec.AsObject[AppInfoResponse] = ConfiguredCodec.derived[AppInfoResponse](using JsonCodecs.config)
    given Schema[AppInfoResponse]             = snakeSchema(Schema.derived[AppInfoResponse])
  }

  private case class CsrfTokenResponse(csrfToken: String)
  private object CsrfTokenResponse {
    given JsonCodec.AsObject[CsrfTokenResponse] = ConfiguredCodec.derived[CsrfTokenResponse](using JsonCodecs.config)
    given Schema[CsrfTokenResponse]             = snakeSchema(Schema.derived[CsrfTokenResponse])
  }

  private case class AuthUserResponse(id: String, email: String, name: String)
  private object AuthUserResponse {
    given JsonCodec.AsObject[AuthUserResponse] = ConfiguredCodec.derived[AuthUserResponse](using JsonCodecs.config)
    given Schema[AuthUserResponse]             = snakeSchema(Schema.derived[AuthUserResponse])
  }

  private case class AuthStatusResponse(
      isAuthenticated: Boolean,
      user: Option[AuthUserResponse],
      googleClientId: String
  )
  private object AuthStatusResponse {
    given JsonCodec.AsObject[AuthStatusResponse] = ConfiguredCodec.derived[AuthStatusResponse](using JsonCodecs.config)
    // Circe writes the user key (null when absent), matching Flask.
    given Schema[AuthStatusResponse] = snakeSchema(Schema.derived[AuthStatusResponse]).requireFields("user")
  }

  private case class SyncDiagnosticsResponse(status: String, storage: String)
  private object SyncDiagnosticsResponse {
    given JsonCodec.AsObject[SyncDiagnosticsResponse] =
      ConfiguredCodec.derived[SyncDiagnosticsResponse](using JsonCodecs.config)
    given Schema[SyncDiagnosticsResponse] = snakeSchema(Schema.derived[SyncDiagnosticsResponse])
  }

  private case class OkResponse(ok: Boolean)
  private object OkResponse {
    given JsonCodec.AsObject[OkResponse] = ConfiguredCodec.derived[OkResponse](using JsonCodecs.config)
    given Schema[OkResponse]             = snakeSchema(Schema.derived[OkResponse])
  }

  private def snakeSchema[A](schema: Schema[A]): Schema[A] =
    schema.schemaType match {
      case product: SchemaType.SProduct[A] =>
        val fields = product.fields.map(field =>
          SchemaType.SProductField(
            FieldName(JsonCodecs.wireName(field.name.name)),
            field.schema,
            field.get
          )
        )
        schema.copy(schemaType = SchemaType.SProduct(fields))
      case _ => schema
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
          isAuthenticated = false,
          user = None,
          googleClientId = sys.env.getOrElse("GOOGLE_CLIENT_ID", "")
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
