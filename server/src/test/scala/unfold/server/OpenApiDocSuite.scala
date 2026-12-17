package unfold.server

import munit.FunSuite
import sttp.apispec.openapi.ResponsesCodeKey

class OpenApiDocSuite extends FunSuite:
  test("OpenAPI document lists the stubbed operations"):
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

  test("redirect stubs document their response codes"):
    val paths = ApiEndpoints.document.paths.pathItems

    def statusCodes(path: String): Set[Int] =
      paths(path).get.toList
        .flatMap(_.responses.responses.keys.collect { case ResponsesCodeKey(code) => code })
        .toSet

    assertEquals(statusCodes("/api/stats"), Set(301))
    assertEquals(statusCodes("/logout"), Set(302))
    assertEquals(statusCodes("/connect"), Set(302))

  test("JSON output parses and contains the stubbed paths and responses"):
    val json = ujson.read(OpenApiJson.render(ApiEndpoints.document))
    assertEquals(json("openapi").str, "3.1.0")
    val paths = json("paths").obj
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
    assertEquals(paths("/api/stats")("get")("responses").obj.keySet, Set("301"))
    assertEquals(paths("/logout")("get")("responses").obj.keySet, Set("302"))
    assertEquals(paths("/connect")("get")("responses").obj.keySet, Set("302"))

  test("served endpoints match the documented operations"):
    val json = ujson.read(OpenApiJson.render(ApiEndpoints.document))
    val methods = Set("get", "put", "post", "delete", "options", "head", "patch", "trace")
    val documented = json("paths").obj.flatMap { case (path, item) =>
      item.obj.keys
        .filter(methods.contains)
        .map(method => s"${method.toUpperCase} $path")
    }.toSet
    val served = ApiEndpoints.serverEndpoints.map { endpoint =>
      val method = endpoint.method.map(_.method).getOrElse("")
      s"$method ${endpoint.showPathTemplate()}"
    }.toSet
    assertEquals(served, documented)

  test("CSRF stub tokens are random and non-empty"):
    val first = ApiEndpoints.generateCsrfToken()
    val second = ApiEndpoints.generateCsrfToken()
    assertEquals(first.length, 64)
    assertEquals(second.length, 64)
    assertNotEquals(first, second)

  test("server registers stubs only outside production"):
    def paths(environment: String): Set[String] =
      Main.buildServer("127.0.0.1", 0, environment).serverEndpoints
        .map(_.endpoint.showPathTemplate())
        .toSet

    val staticPaths = Set("/", "/assets/main.js")
    val apiPaths = ApiEndpoints.serverEndpoints.map(_.endpoint.showPathTemplate()).toSet
    for disabled <- List("production", "Production", "prod", "", " test ") do
      assertEquals(paths(disabled), staticPaths, s"stubs should be disabled for APP_ENV=$disabled")
    assertEquals(paths("development"), staticPaths ++ apiPaths)
    assertEquals(paths(" Development "), staticPaths ++ apiPaths)

  test("unset APP_ENV disables stubs"):
    assertEquals(Main.appEnvironment(Map.empty), "production")
