package unfold.shared

import munit.FunSuite

class ReadingsSuite extends FunSuite {
  private def row(
      readingId: Int,
      start: String,
      end: Option[String] = None,
      status: String = "Completed"
  ): Reading =
    Reading(id = readingId, status = status, startDate = Some(start), endDate = end)

  test("an ended reading must say when it ended")(
    ReadingRules.EndingStatuses.foreach { status =>
      assert(ReadingRules.endDateProblem(status, None).isDefined, status)
      assert(ReadingRules.requireEndDate(status, None).isLeft, status)
    }
  )

  test("an open reading needs no end date")(
    List("In Progress", "Not begun", "", "Plan to Read").foreach { status =>
      assertEquals(ReadingRules.endDateProblem(status, None), None, status)
      assert(ReadingRules.requireEndDate(status, None).isRight, status)
    }
  )

  test("an ended reading with a date is writable")(
    ReadingRules.EndingStatuses.foreach(status =>
      assertEquals(ReadingRules.endDateProblem(status, Some("2026-10-12")), None, status)
    )
  )

  test("the message names the status that ended") {
    val message = ReadingRules.endDateProblem("Abandoned", None)
    assert(message.exists(_.contains("Abandoned")))
  }

  test("a rating is allowed only on a completed reading") {
    assertEquals(ReadingRules.ratingProblem("Completed", 5), None)
    assertEquals(ReadingRules.ratingProblem("Completed", 0), None)
    assertEquals(ReadingRules.ratingProblem("In Progress", 0), None)
    assertEquals(ReadingRules.ratingProblem("In Progress", None), None)
    assert(ReadingRules.ratingProblem("Abandoned", 3).isDefined)
    assert(ReadingRules.ratingProblem("In Progress", 4).isDefined)
    assert(ReadingRules.requireRating("Abandoned", 3).isLeft)
  }

  test("a reading may follow an ended one") {
    val readings = List(row(1, "2026-01-01", Some("2026-01-05")))
    assertEquals(ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-06"), None), None)
  }

  test("a reading may not start the day another ended") {
    val readings = List(row(1, "2026-01-01", Some("2026-01-05")))
    val problem  = ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-05"), None)
    assert(problem.exists(_.contains("2026-01-01")))
    assert(problem.exists(_.contains("2026-01-05")))
  }

  test("a reading may not overlap an open one") {
    val readings = List(row(1, "2026-02-01", None, "In Progress"))
    assert(
      ReadingRules.chronologyProblem(readings, "Completed", Some("2026-01-01"), Some("2026-02-01")).isDefined
    )
    assert(
      ReadingRules.chronologyProblem(readings, "Completed", Some("2026-02-02"), Some("2026-02-10")).isDefined
    )
  }

  test("an ended reading may sit before an open one") {
    val readings = List(row(1, "2026-02-01", None, "In Progress"))
    assertEquals(
      ReadingRules.chronologyProblem(readings, "Completed", Some("2026-01-01"), Some("2026-01-31")),
      None
    )
  }

  test("nothing may be added after an open reading") {
    val readings = List(row(1, "2026-02-01", None, "In Progress"))
    val problem  = ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-02-02"), None)
    assert(problem.exists(_.contains("still open")))
  }

  test("a second open reading is refused even when it starts first") {
    val readings = List(row(1, "2026-02-01", None, "In Progress"))
    assert(
      ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-31"), None).isDefined
    )
  }

  test("two ended readings may not overlap") {
    val readings = List(row(1, "2026-01-01", Some("2026-01-10")))
    assert(
      ReadingRules.chronologyProblem(readings, "Completed", Some("2026-01-05"), Some("2026-01-15")).isDefined
    )
    assert(
      ReadingRules.chronologyProblem(readings, "Abandoned", Some("2026-01-01"), Some("2026-01-10")).isDefined
    )
  }

  test("two ended readings may follow one another") {
    val readings = List(row(1, "2026-01-01", Some("2026-01-10")))
    assertEquals(
      ReadingRules.chronologyProblem(readings, "Completed", Some("2026-01-11"), Some("2026-01-20")),
      None
    )
  }

  test("the reading being edited is not compared with itself") {
    val readings = List(row(5, "2026-02-01", None, "In Progress"))
    assertEquals(
      ReadingRules.chronologyProblem(
        readings,
        "Completed",
        Some("2026-02-01"),
        Some("2026-02-10"),
        readingId = Some(5)
      ),
      None
    )
  }

  test("an edit that overlaps another reading is refused") {
    val readings = List(
      row(5, "2026-01-01", Some("2026-01-10")),
      row(6, "2026-01-11", Some("2026-01-20"))
    )
    assert(
      ReadingRules
        .chronologyProblem(readings, "Completed", Some("2026-01-05"), Some("2026-01-15"), readingId = Some(6))
        .isDefined
    )
  }

  test("a legacy ended reading without an end date occupies only its start") {
    val readings = List(row(1, "2026-01-01", None))
    val problem  = ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-01"), None)
    assert(problem.exists(_.contains("no recorded end date")))
    assertEquals(ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-02"), None), None)
  }

  test("a legacy in progress row with an end date is closed on it") {
    val legacy = row(1, "2026-01-01", Some("2026-01-05"), "In Progress")
    assert(!ReadingRules.isOpenReading(legacy))
    assert(
      ReadingRules.chronologyProblem(List(legacy), "In Progress", Some("2026-01-05"), None).isDefined
    )
    assertEquals(
      ReadingRules.chronologyProblem(List(legacy), "In Progress", Some("2026-01-06"), None),
      None
    )
  }

  test("a row without a reading status is outside the chronology") {
    val readings = List(row(1, "2026-01-01", None, "Plan to read"))
    assertEquals(
      ReadingRules.chronologyProblem(readings, "In Progress", Some("2026-01-01"), None),
      None
    )
    assertEquals(
      ReadingRules.chronologyProblem(readings, "Plan to read", Some("2026-01-01"), None),
      None
    )
  }

  test("an in progress reading may not carry an end date") {
    val problem = ReadingRules.endDateProblem("In Progress", Some("2026-01-01"))
    assert(problem.exists(_.contains("In Progress")))
    assert(ReadingRules.requireEndDate("In Progress", Some("2026-01-01")).isLeft)
  }
}
