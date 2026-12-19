package unfold.shared

import upickle.default.{ReadWriter, macroRW}
import upickle.implicits.{key, serializeDefaults}

case class Subject(
    @serializeDefaults(true) category: Option[String] = None,
    @serializeDefaults(true) main: Option[String] = None,
    @serializeDefaults(true) sub: Option[String] = None,
    label: Option[String] = None
)

object Subject {
  given ReadWriter[Subject] = macroRW
}

@serializeDefaults(true)
case class AuthorParts(
    @key("given_names") givenNames: Option[String] = None,
    @key("family_name") familyName: Option[String] = None
)

object AuthorParts {
  given ReadWriter[AuthorParts] = macroRW
}

@serializeDefaults(true)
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

@serializeDefaults(true)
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
    @serializeDefaults(true) id: Int = 0,
    @serializeDefaults(true) isbn13: String = "",
    @serializeDefaults(true) title: String = "",
    @serializeDefaults(true) subtitle: Option[String] = None,
    @serializeDefaults(true) author: String = "",
    @serializeDefaults(true) authors: List[String] = Nil,
    @serializeDefaults(true) @key("publication_year") publicationYear: Option[Int] = None,
    @serializeDefaults(true) @key("thumbnail_url") thumbnailUrl: Option[String] = None,
    @serializeDefaults(true) @key("cover_url") coverUrl: Option[String] = None,
    @serializeDefaults(true) publisher: Option[String] = None,
    @serializeDefaults(true) description: Option[String] = None,
    @serializeDefaults(true) series: Option[String] = None,
    @serializeDefaults(true) @key("bisac_category") bisacCategory: Option[String] = None,
    @serializeDefaults(true) @key("bisac_main_category") bisacMainCategory: Option[String] = None,
    @serializeDefaults(true) @key("bisac_sub_category") bisacSubCategory: Option[String] = None,
    @serializeDefaults(true) subjects: List[Subject] = Nil,
    @serializeDefaults(true) language: Option[String] = None,
    @serializeDefaults(true) @key("page_count") pageCount: Option[Int] = None,
    @serializeDefaults(true) @key("physical_format") physicalFormat: Option[String] = None,
    @serializeDefaults(true) edition: Option[String] = None,
    @serializeDefaults(true) @key("created_at") createdAt: Option[String] = None,
    @serializeDefaults(true) @key("latest_status") latestStatus: Option[String] = None,
    @serializeDefaults(true) @key("current_reading") currentReading: Option[CurrentReading] = None,
    @serializeDefaults(true) @key("reading_count") readingCount: Int = 0,
    @serializeDefaults(true) readings: List[Reading] = Nil,
    @serializeDefaults(true) @key("is_planned") isPlanned: Boolean = false,
    @serializeDefaults(true) @key("is_owned") isOwned: Boolean = false,
    @serializeDefaults(true) @key("in_reading_list") inReadingList: Boolean = false,
    @key("bisac_category_label") bisacCategoryLabel: Option[String] = None,
    @serializeDefaults(true) @key("physical_format_label") physicalFormatLabel: Option[String] = None,
    @key("publisher_slug") publisherSlug: Option[String] = None
)

object Book {
  given ReadWriter[Book] = macroRW
}

@serializeDefaults(true)
case class ReadingListItem(
    @key("user_id") userId: Int,
    @key("book_id") bookId: Int,
    position: Int = 0,
    @key("created_at") createdAt: Option[String] = None
)

object ReadingListItem {
  given ReadWriter[ReadingListItem] = macroRW
}

@serializeDefaults(true)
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

@serializeDefaults(true)
case class Recommendation(
    id: Option[Int] = None,
    @key("user_id") userId: Option[Int] = None,
    title: String = "",
    author: String = "",
    isbn13: Option[String] = None,
    justification: String = "",
    @key("created_at") createdAt: Option[String] = None
)

object Recommendation {
  given ReadWriter[Recommendation] = macroRW
}
