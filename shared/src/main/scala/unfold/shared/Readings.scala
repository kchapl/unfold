package unfold.shared

object ReadingRules {
  val EndingStatuses: List[String] = List(ReadingStatusRules.Completed, ReadingStatusRules.Abandoned)
  val RatedStatus: String          = ReadingStatusRules.Completed

  def endDateProblem(status: String, endDate: Option[String]): Option[String] =
    if EndingStatuses.contains(status) && endDate.forall(_.isEmpty) then {
      Some(s"an end date is required when a Reading is $status")
    } else if status == ReadingStatusRules.InProgress && endDate.exists(_.nonEmpty) then {
      Some("an In Progress Reading cannot have an end date")
    } else {
      None
    }

  def requireEndDate(status: String, endDate: Option[String]): Either[String, Unit] =
    endDateProblem(status, endDate).toLeft(())

  def isOpenReading(reading: Reading): Boolean =
    reading.status == ReadingStatusRules.InProgress && reading.endDate.forall(_.isEmpty)

  private def otherReadingDescription(reading: Reading): String = {
    val start = Text.nonEmpty(reading.startDate).getOrElse("an unknown day")
    if isOpenReading(reading) then {
      s"the Reading that started $start is still open"
    } else {
      Text.nonEmpty(reading.endDate) match {
        case Some(end) => s"the Reading that started $start ended $end"
        case None      => s"the Reading that started $start has no recorded end date"
      }
    }
  }

  private def firstOverlap(
      readings: Iterable[Reading],
      start: String,
      end: Option[String],
      readingId: Option[Int]
  ): Option[Reading] =
    readings.iterator.find { reading =>
      val sameReading = readingId.exists(id => reading.id == id)
      val inStatus    = ReadingStatusRules.statuses.contains(reading.status)
      if sameReading || !inStatus then {
        false
      } else {
        Text.nonEmpty(reading.startDate) match {
          case None             => false
          case Some(otherStart) =>
            val otherEnd =
              if isOpenReading(reading) then None else Text.nonEmpty(reading.endDate).orElse(Some(otherStart))
            val startsAfterOtherEnd  = otherEnd.exists(otherEndDay => start > otherEndDay)
            val endsBeforeOtherStart = end.exists(endDay => endDay < otherStart)
            !startsAfterOtherEnd && !endsBeforeOtherStart
        }
      }
    }

  def chronologyProblem(
      readings: Iterable[Reading],
      status: String,
      startDate: Option[String],
      endDate: Option[String],
      readingId: Option[Int] = None
  ): Option[String] =
    if !ReadingStatusRules.statuses.contains(status) then {
      None
    } else {
      Text.nonEmpty(startDate).flatMap { start =>
        val end = if status == ReadingStatusRules.InProgress then None else Text.nonEmpty(endDate)
        firstOverlap(readings, start, end, readingId).map(reading =>
          s"a Reading cannot overlap another: ${otherReadingDescription(reading)}. " +
            "End that Reading, edit it, or choose dates that do not overlap"
        )
      }
    }

  def ratingProblem(status: String, rating: Int): Option[String] =
    if status != RatedStatus && rating != 0 then {
      Some(s"a rating is only allowed once a Reading is $RatedStatus")
    } else {
      None
    }

  def ratingProblem(status: String, rating: Option[Int]): Option[String] =
    ratingProblem(status, rating.getOrElse(0))

  def requireRating(status: String, rating: Int): Either[String, Unit] =
    ratingProblem(status, rating).toLeft(())
}
