package unfold.mcp

import chimp.server.ToolAnnotations
import munit.FunSuite
import unfold.shared.AppInfo

class PlaceholderSuite extends FunSuite {
  test("mcp test harness runs with Chimp on the classpath") {
    assert(classOf[ToolAnnotations] != null)
    assertEquals(AppInfo.name, "unfold")
  }
}
