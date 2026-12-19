package unfold.shared

import munit.FunSuite

class ReadingStatusSuite extends FunSuite {
  private def record(
      readingId: Int,
      bookId: Int,
      startDate: String,
      status: String = "Completed"
  ): Reading =
    Reading(id = readingId, bookId = bookId, startDate = Some(startDate), status = status)

  private def book(bookId: Int, title: String = "A Book"): Book =
    Book(id = bookId, title = title)

  private def picked(records: List[Reading]): Map[Int, Int] =
    ReadingStatusRules.latestReadingByBook(records).map { case (bookId, reading) =>
      bookId -> reading.id
    }

  private val foldCases: List[(String, List[Reading], Map[Int, Int])] = List(
    ("no-records", Nil, Map.empty),
    ("single-record", List(record(1, 7, "2024-01-01")), Map(7 -> 1)),
    (
      "later-start-date-wins",
      List(record(1, 7, "2024-01-01"), record(2, 7, "2024-05-01")),
      Map(7 -> 2)
    ),
    (
      "later-start-date-wins-when-it-arrives-first",
      List(record(2, 7, "2024-05-01"), record(1, 7, "2024-01-01")),
      Map(7 -> 2)
    ),
    (
      "same-day-tie-goes-to-the-later-record",
      List(record(1, 7, "2024-01-01"), record(2, 7, "2024-01-01")),
      Map(7 -> 2)
    ),
    (
      "same-day-tie-goes-to-the-later-record-when-it-arrives-first",
      List(record(2, 7, "2024-01-01"), record(1, 7, "2024-01-01")),
      Map(7 -> 2)
    ),
    (
      "books-are-folded-independently",
      List(record(1, 7, "2024-01-01"), record(2, 8, "2024-02-01"), record(3, 7, "2024-03-01")),
      Map(7 -> 3, 8 -> 2)
    ),
    (
      "fold-does-not-filter-by-status",
      List(record(1, 7, "2024-01-01"), record(2, 7, "2024-05-01", "Plan to read")),
      Map(7 -> 2)
    ),
    (
      "unusable-book-id-is-skipped",
      List(record(1, 0, "2024-01-01"), record(2, 7, "2024-01-01")),
      Map(7 -> 2)
    ),
    (
      "unusable-record-id-is-skipped",
      List(record(0, 7, "2024-01-01"), record(2, 7, "2024-01-01")),
      Map(7 -> 2)
    ),
    ("zero-book-id-is-skipped", List(record(1, 0, "2024-01-01")), Map.empty),
    ("zero-record-id-is-skipped", List(record(0, 7, "2024-01-01")), Map.empty)
  )

  test("latest reading by book picks the current record") {
    foldCases.foreach { case (name, records, expected) =>
      assertEquals(picked(records), expected, name)
    }
    assertEquals(ReadingStatusRules.parseIdentifier("1"), Some(1))
    assertEquals(ReadingStatusRules.parseIdentifier("7"), Some(7))
    assertEquals(ReadingStatusRules.parseIdentifier("not-a-number"), None)
    assertEquals(picked(List(record(1, 7, "2024-01-01"))), Map(7 -> 1))
  }

  test("latest reading by book ignores iteration order")(
    foldCases.foreach { case (name, records, expected) =>
      assertEquals(picked(records.reverse), expected, name)
    }
  )

  test("the fold keeps the whole record") {
    val record = Reading(id = 1, bookId = 7, startDate = Some("2024-01-01"), status = "Completed")
    assertEquals(ReadingStatusRules.latestReadingByBook(List(record))(7).status, "Completed")
  }

  test("reading statuses are the three readings")(
    assertEquals(ReadingStatusRules.statuses, List("In Progress", "Completed", "Abandoned"))
  )

  test("with reading status attaches the current status") {
    val records = List(
      record(1, 7, "2024-01-01", "In Progress"),
      record(2, 7, "2024-02-01", "Completed")
    )
    assertEquals(
      ReadingStatusRules.withReadingStatus(List(book(7)), records),
      List(book(7).copy(latestStatus = Some("Completed")))
    )
  }

  test("with reading status omits books without a record")(
    assertEquals(
      ReadingStatusRules.withReadingStatus(
        List(book(7), book(8)),
        List(record(1, 7, "2024-01-01"))
      ),
      List(book(7).copy(latestStatus = Some("Completed")))
    )
  )

  test("with reading status omits books whose current record is not a reading") {
    val records = List(record(1, 7, "2024-01-01", "Plan to read"))
    assertEquals(ReadingStatusRules.withReadingStatus(List(book(7)), records), Nil)
  }

  test("with reading status omits books with an unusable id")(
    assertEquals(
      ReadingStatusRules.withReadingStatus(List(Book(id = 0, title = "A Book")), List(record(1, 7, "2024-01-01"))),
      Nil
    )
  )

  test("with reading status keeps the given order") {
    val records = List(record(1, 8, "2024-01-01"), record(2, 7, "2024-02-01"))
    val result  = ReadingStatusRules.withReadingStatus(List(book(8, "First"), book(7, "Second")), records)
    assertEquals(result.map(_.title), List("First", "Second"))
  }

  test("with current reading attaches the current record and the count") {
    val records = List(
      record(1, 7, "2024-01-01", "Abandoned"),
      record(2, 7, "2024-02-01", "Completed")
    )
    val result = ReadingStatusRules.withCurrentReading(List(book(7)), records)
    assertEquals(
      result.head.currentReading,
      Some(CurrentReading(2, "Completed", Some("2024-02-01"), None, None))
    )
    assertEquals(result.head.readingCount, 2)
  }

  test("with current reading keeps a book that has none")(
    assertEquals(
      ReadingStatusRules.withCurrentReading(List(book(8)), List(record(1, 7, "2024-01-01"))),
      List(book(8).copy(currentReading = None, readingCount = 0))
    )
  )

  test("with current reading leaves the given books untouched") {
    val original = book(7)
    ReadingStatusRules.withCurrentReading(List(original), List(record(1, 7, "2024-01-01")))
    assertEquals(original.currentReading, None)
  }

  test("with reading status returns copies") {
    val books  = List(book(7))
    val result = ReadingStatusRules.withReadingStatus(books, List(record(1, 7, "2024-01-01")))
    assert(result.head ne books.head)
    assertEquals(books, List(book(7)))
  }

  test("with reading status leaves the given books untouched") {
    val original = book(7)
    ReadingStatusRules.withReadingStatus(List(original), List(record(1, 7, "2024-01-01")))
    assertEquals(original.latestStatus, None)
  }

  test("sort by reading date uses the current record") {
    val books   = List(book(1), book(2))
    val records = List(record(1, 1, "2024-01-01"), record(2, 1, "2024-05-01"), record(3, 2, "2024-03-01"))
    val ordered = Sorting.sortByReadingDate(books, records)
    assertEquals(ordered.map(_.id), List(1, 2))
  }
}
