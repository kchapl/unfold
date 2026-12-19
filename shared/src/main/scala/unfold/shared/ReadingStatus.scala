package unfold.shared

import scala.math.Ordering.Implicits.*

object ReadingStatusRules {
  val InProgress: String = "In Progress"
  val Completed: String  = "Completed"
  val Abandoned: String  = "Abandoned"

  val statuses: List[String] = List(InProgress, Completed, Abandoned)

  def parseIdentifier(value: String): Option[Int] =
    Text.trimWhitespace(value).toIntOption.filter(_ > 0)

  private def usableIdentifier(value: Int): Option[Int] =
    if value > 0 then Some(value) else None

  private def orderKey(record: Reading): (String, Int) =
    (record.startDate.getOrElse(""), record.id)

  def latestReadingByBook(records: Iterable[Reading]): Map[Int, Reading] = {
    var latest = Map.empty[Int, Reading]
    records.foreach(record =>
      (usableIdentifier(record.bookId), usableIdentifier(record.id)) match {
        case (Some(bookId), Some(_)) =>
          if latest.get(bookId).forall(existing => orderKey(record) > orderKey(existing)) then {
            latest = latest.updated(bookId, record)
          }
        case _ => ()
      }
    )
    latest
  }

  def withCurrentReading(books: Iterable[Book], records: Iterable[Reading]): List[Book] = {
    val recordList = records.toList
    val latest     = latestReadingByBook(recordList)
    val counts     = recordList
      .flatMap(record => usableIdentifier(record.bookId))
      .groupBy(identity)
      .map { case (bookId, rows) => bookId -> rows.size }

    books.toList.map { book =>
      val bookId         = usableIdentifier(book.id)
      val currentReading = bookId
        .flatMap(latest.get)
        .map(reading =>
          CurrentReading(
            id = reading.id,
            status = reading.status,
            startDate = reading.startDate,
            endDate = reading.endDate,
            rating = reading.rating
          )
        )
      book.copy(
        currentReading = currentReading,
        readingCount = bookId.fold(0)(id => counts.getOrElse(id, 0))
      )
    }
  }

  def withReadingStatus(books: Iterable[Book], records: Iterable[Reading]): List[Book] = {
    val latest = latestReadingByBook(records)
    books.toList.flatMap(book =>
      for {
        bookId <- usableIdentifier(book.id)
        record <- latest.get(bookId)
        if statuses.contains(record.status)
      } yield book.copy(latestStatus = Some(record.status))
    )
  }
}
