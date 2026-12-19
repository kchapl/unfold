package unfold.server

import io.circe.Json
import io.circe.parser.parse
import munit.FunSuite
import sttp.apispec.openapi.ResponsesCodeKey

class OpenApiDocSuite extends FunSuite:
  private def renderedDocument: Json =
    parse(GenerateOpenApi.render(ApiEndpoints.document)) match
      case Right(json) => json
      case Left(error) => fail(s"OpenAPI document is not valid JSON: ${error.message}")

  private def jsonObject(value: Json): Map[String, Json] =
    value.asObject.map(_.toMap).getOrElse(fail(s"Expected a JSON object, got: $value"))

  private def pathItems(json: Json): Map[String, Json] =
    json.hcursor.downField("paths").focus.map(jsonObject).getOrElse(fail("OpenAPI document has no paths object"))

  test("OpenAPI document lists the stubbed operations") {
    val paths = ApiEndpoints.document.paths.pathItems
    assertEquals(
      paths.keySet,
      Set(
        "/api/app-info",
        "/api/csrf-token",
        "/api/auth/status",
        "/api/auth/logout",
        "/api/sync/diagnostics",
        "/api/stats",
        "/logout",
        "/connect"
      )
    )
  }

  test("redirect stubs document their response codes") {
    val paths = ApiEndpoints.document.paths.pathItems

    def statusCodes(path: String): Set[Int] =
      paths(path).get.toList
        .flatMap(_.responses.responses.keys.collect { case ResponsesCodeKey(code) => code })
        .toSet

    assertEquals(statusCodes("/api/stats"), Set(301))
    assertEquals(statusCodes("/logout"), Set(302))
    assertEquals(statusCodes("/connect"), Set(302))
  }

  test("JSON output parses and contains the stubbed paths and responses") {
    val json  = renderedDocument
    val paths = pathItems(json)
    assertEquals(json.hcursor.downField("openapi").as[String], Right("3.1.0"))
    assertEquals(
      paths.keySet,
      Set(
        "/api/app-info",
        "/api/csrf-token",
        "/api/auth/status",
        "/api/auth/logout",
        "/api/sync/diagnostics",
        "/api/stats",
        "/logout",
        "/connect"
      )
    )
    def responseKeys(path: String): Set[String] =
      jsonObject(jsonObject(jsonObject(paths(path))("get"))("responses")).keySet
    assertEquals(responseKeys("/api/stats"), Set("301"))
    assertEquals(responseKeys("/logout"), Set("302"))
    assertEquals(responseKeys("/connect"), Set("302"))
  }

  test("served endpoints match the documented operations") {
    val json       = renderedDocument
    val methods    = Set("get", "put", "post", "delete", "options", "head", "patch", "trace")
    val documented = pathItems(json).flatMap { case (path, item) =>
      jsonObject(item).keySet
        .filter(methods.contains)
        .map(method => s"${method.toUpperCase} $path")
    }.toSet
    val served = ApiEndpoints.serverEndpoints.map { endpoint =>
      val method = endpoint.method.map(_.method).getOrElse("")
      s"$method ${endpoint.showPathTemplate()}"
    }.toSet
    assertEquals(served, documented)
  }

  test("CSRF stub tokens are random and non-empty") {
    val first  = ApiEndpoints.generateCsrfToken()
    val second = ApiEndpoints.generateCsrfToken()
    assertEquals(first.length, 64)
    assertEquals(second.length, 64)
    assertNotEquals(first, second)
  }

  test("server registers stubs only in development") {
    def paths(environment: String): Set[String] =
      Main
        .buildServer("127.0.0.1", 0, environment)
        .serverEndpoints
        .map(_.endpoint.showPathTemplate())
        .toSet

    val staticPaths = Set("/", "/assets/main.js")
    val apiPaths    = ApiEndpoints.serverEndpoints.map(_.endpoint.showPathTemplate()).toSet
    for disabled <- List("production", "Production", "prod", "", " test ") do
      assertEquals(
        paths(disabled),
        staticPaths,
        s"stubs should be disabled for APP_ENV=$disabled"
      )
    assertEquals(paths("development"), staticPaths ++ apiPaths)
    assertEquals(paths(" Development "), staticPaths ++ apiPaths)
  }
