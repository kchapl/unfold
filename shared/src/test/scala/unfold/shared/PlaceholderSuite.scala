package unfold.shared

import io.circe.Codec
import io.circe.derivation.ConfiguredCodec
import io.circe.parser.parse
import io.circe.syntax.*
import munit.FunSuite

case class SharedPing(name: String)

object SharedPing {
  given Codec.AsObject[SharedPing] = ConfiguredCodec.derived[SharedPing](using JsonCodecs.config)
}

class PlaceholderSuite extends FunSuite {
  test("shared test harness runs with Circe") {
    val json = SharedPing(AppInfo.name).asJson.noSpaces
    assertEquals(parse(json).flatMap(_.as[SharedPing]), Right(SharedPing("unfold")))
  }
}
