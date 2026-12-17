package unfold.shared

import munit.FunSuite
import upickle.default.*

case class SharedPing(name: String) derives ReadWriter

class PlaceholderSuite extends FunSuite {
  test("shared test harness runs with uPickle") {
    val json = write(SharedPing(AppInfo.name))
    assertEquals(read[SharedPing](json), SharedPing("unfold"))
  }
}
