package unfold.web

import munit.FunSuite
import unfold.shared.AppInfo

class PlaceholderSuite extends FunSuite {
  test("web test harness runs")(
    assertEquals(AppInfo.name, "unfold")
  )
}
