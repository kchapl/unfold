package unfold.server

import munit.FunSuite
import ox.*
import unfold.shared.AppInfo

class PlaceholderSuite extends FunSuite {
  test("shared module is visible on the JVM")(
    assertEquals(AppInfo.name, "unfold")
  )

  test("ox fork runs in direct style")(
    supervised {
      val answer = fork(42)
      assertEquals(answer.join(), 42)
    }
  )
}
