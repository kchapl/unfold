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

  test("YAML output contains the stubbed paths"):
    val yaml = OpenApiYaml.render(ApiEndpoints.document)
    assert(yaml.contains("\"/api/app-info\""))
    assert(yaml.contains("\"/api/stats\""))
    assert(yaml.contains("\"/connect\""))
