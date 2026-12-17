package unfold.shared

import upickle.default.{ReadWriter, macroRW}
import upickle.implicits.key

case class Subject(
    category: Option[String] = None,
    main: Option[String] = None,
    sub: Option[String] = None
)

object Subject {
  given ReadWriter[Subject] = macroRW
}

case class AuthorParts(
    @key("given_names") givenNames: Option[String] = None,
    @key("family_name") familyName: Option[String] = None
)

object AuthorParts {
  given ReadWriter[AuthorParts] = macroRW
}

case class CurrentReading(
    id: Int,
    status: String,
    @key("start_date") startDate: Option[String] = None,
    @key("end_date") endDate: Option[String] = None,
    rating: Option[Int] = None
)

object CurrentReading {
  given ReadWriter[CurrentReading] = macroRW
}

case class Reading(
    id: Int = 0,
    @key("book_id") bookId: Int = 0,
    status: String = "",
    @key("start_date") startDate: Option[String] = None,
    @key("end_date") endDate: Option[String] = None,
    rating: Option[Int] = None,
    @key("created_at") createdAt: Option[String] = None
)

object Reading {
  given ReadWriter[Reading] = macroRW
}

case class Book(
    id: Int = 0,
    isbn13: String = "",
    title: String = "",
    subtitle: Option[String] = None,
    author: String = "",
    authors: List[String] = Nil,
    @key("publication_year") publicationYear: Option[Int] = None,
    @key("thumbnail_url") thumbnailUrl: Option[String] = None,
    @key("cover_url") coverUrl: Option[String] = None,
    publisher: Option[String] = None,
    description: Option[String] = None,
    series: Option[String] = None,
    @key("bisac_category") bisacCategory: Option[String] = None,
    @key("bisac_main_category") bisacMainCategory: Option[String] = None,
    @key("bisac_sub_category") bisacSubCategory: Option[String] = None,
    subjects: List[Subject] = Nil,
    language: Option[String] = None,
    @key("page_count") pageCount: Option[Int] = None,
    @key("physical_format") physicalFormat: Option[String] = None,
    edition: Option[String] = None,
    @key("created_at") createdAt: Option[String] = None,
    @key("latest_status") latestStatus: Option[String] = None,
    @key("current_reading") currentReading: Option[CurrentReading] = None,
    @key("reading_count") readingCount: Int = 0,
    readings: List[Reading] = Nil,
    @key("is_planned") isPlanned: Boolean = false,
    @key("is_owned") isOwned: Boolean = false,
    @key("in_reading_list") inReadingList: Boolean = false
)

object Book {
  given ReadWriter[Book] = macroRW
}

case class ReadingListItem(
    @key("user_id") userId: Int,
    @key("book_id") bookId: Int,
    position: Int = 0,
    @key("created_at") createdAt: Option[String] = None
)

object ReadingListItem {
  given ReadWriter[ReadingListItem] = macroRW
}

case class JobInfo(
    id: String,
    @key("user_id") userId: Option[Int] = None,
    @key("function_name") functionName: String = "",
    status: String = "pending",
    progress: Int = 0,
    result: Option[String] = None,
    error: Option[String] = None,
    @key("created_at") createdAt: Option[String] = None,
    @key("started_at") startedAt: Option[String] = None,
    @key("completed_at") completedAt: Option[String] = None
)

object JobInfo {
  given ReadWriter[JobInfo] = macroRW
}

case class Recommendation(
    id: Option[Int] = None,
    @key("user_id") userId: Option[Int] = None,
    title: String = "",
    author: String = "",
    isbn13: Option[String] = None,
    reason: String = "",
    @key("created_at") createdAt: Option[String] = None
)

object Recommendation {
  given ReadWriter[Recommendation] = macroRW
}
