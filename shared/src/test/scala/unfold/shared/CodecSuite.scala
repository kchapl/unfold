package unfold.shared

import io.circe.{Codec, Json}
import io.circe.derivation.ConfiguredCodec
import io.circe.syntax.*
import munit.FunSuite

private case class RenamedSample(displayName: String, legacyId: Int)

private object RenamedSample {
  // Circe 0.14.17 for Scala 3 has no JsonKey annotation. A contract field name
  // that is not snake_case gets a local Configuration with the exception.
  private val config: io.circe.derivation.Configuration =
    JsonCodecs.configWithRenames("legacyId" -> "legacy-id")

  given Codec.AsObject[RenamedSample] = ConfiguredCodec.derived[RenamedSample](using config)
}

class CodecSuite extends FunSuite {
  test("domain codecs use the API field names and round-trip") {
    val book = Book(
      id = 2,
      isbn13 = "9780060512750",
      title = "The Dispossessed",
      author = "Ursula K. Le Guin",
      authors = List("Ursula K. Le Guin"),
      publicationYear = Some(1974),
      bisacCategory = Some("Fiction / Science Fiction"),
      bisacMainCategory = Some("FICTION"),
      bisacSubCategory = Some("Science Fiction"),
      subjects = List(Subject(Some("Fiction / Science Fiction"), Some("FICTION"), Some("Science Fiction"))),
      createdAt = Some("2024-01-01T00:00:00"),
      latestStatus = Some("Completed"),
      currentReading = Some(CurrentReading(1, "Completed", Some("2024-03-01"), Some("2024-03-20"), Some(5))),
      readingCount = 1,
      readings = List(
        Reading(
          id = 1,
          bookId = 2,
          status = "Completed",
          startDate = Some("2024-03-01"),
          endDate = Some("2024-03-20"),
          rating = Some(5),
          createdAt = Some("2024-01-01T00:00:00")
        )
      )
    )

    val json = book.asJson
    assertEquals(json.hcursor.downField("publication_year").as[Int], Right(1974))
    assertEquals(json.hcursor.downField("bisac_category").as[String], Right("Fiction / Science Fiction"))
    assertEquals(json.hcursor.downField("bisac_main_category").as[String], Right("FICTION"))
    assertEquals(json.hcursor.downField("latest_status").as[String], Right("Completed"))
    assertEquals(json.hcursor.downField("reading_count").as[Int], Right(1))
    assertEquals(json.hcursor.downField("current_reading").downField("start_date").as[String], Right("2024-03-01"))
    assertEquals(json.hcursor.downField("readings").downArray.downField("book_id").as[Int], Right(2))
    assertEquals(json.hcursor.downField("readings").downArray.downField("end_date").as[String], Right("2024-03-20"))
    assert(json.hcursor.downField("publicationYear").failed, "camelCase field name must not be on the wire")
    assertEquals(json.as[Book], Right(book))
  }

  test("author parts codec uses the API field names and round-trips") {
    val parts = AuthorParts(Some("Ludwig"), Some("van Beethoven"))
    val json  = parts.asJson
    assertEquals(json.hcursor.downField("given_names").as[String], Right("Ludwig"))
    assertEquals(json.hcursor.downField("family_name").as[String], Right("van Beethoven"))
    assertEquals(json.as[AuthorParts], Right(parts))
  }

  test("None fields encode as null") {
    val parts = AuthorParts(None, None)
    val json  = parts.asJson
    assertEquals(json.hcursor.downField("given_names").focus, Some(Json.Null))
    assertEquals(json.hcursor.downField("family_name").focus, Some(Json.Null))
    assertEquals(json.as[AuthorParts], Right(parts))

    val book = Book(id = 1, isbn13 = "9780060512750")
    assertEquals(book.asJson.hcursor.downField("subtitle").focus, Some(Json.Null))
    assertEquals(book.asJson.hcursor.downField("current_reading").focus, Some(Json.Null))
  }

  test("missing fields with defaults decode to their default values") {
    val json = Json.obj("id" -> Json.fromInt(1), "isbn13" -> Json.fromString("9780060512750"))
    assertEquals(
      json.as[Book],
      Right(Book(id = 1, isbn13 = "9780060512750"))
    )
  }

  test("JsonKey-style field renames use the shared Configuration") {
    val sample = RenamedSample("Ludwig", 7)
    val json   = sample.asJson
    assertEquals(json.hcursor.downField("display_name").as[String], Right("Ludwig"))
    assertEquals(json.hcursor.downField("legacy-id").as[Int], Right(7))
    assert(json.hcursor.downField("legacyId").failed, "renamed field must not use the Scala field name")
    assertEquals(json.as[RenamedSample], Right(sample))
  }
}
