package unfold.shared

import munit.FunSuite
import upickle.default.*

class CodecSuite extends FunSuite {
  test("domain codecs use the API field names") {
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

    val json = ujson.read(write(book))
    assertEquals(json("publication_year").num, 1974.0)
    assertEquals(json("bisac_category").str, "Fiction / Science Fiction")
    assertEquals(json("bisac_main_category").str, "FICTION")
    assertEquals(json("latest_status").str, "Completed")
    assertEquals(json("reading_count").num, 1.0)
    assertEquals(json("current_reading")("start_date").str, "2024-03-01")
    assertEquals(json("readings")(0)("book_id").num, 2.0)
    assertEquals(json("readings")(0)("end_date").str, "2024-03-20")
    assertEquals(read[Book](write(book)), book)
  }

  test("author parts codec uses the API field names") {
    val parts = AuthorParts(Some("Ludwig"), Some("van Beethoven"))
    val json  = ujson.read(write(parts))
    assertEquals(json("given_names").str, "Ludwig")
    assertEquals(json("family_name").str, "van Beethoven")
    assertEquals(read[AuthorParts](write(parts)), parts)
  }
}
