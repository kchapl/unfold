package unfold.shared

import io.circe.Codec
import io.circe.derivation.ConfiguredCodec

case class Subject(
    category: Option[String] = None,
    main: Option[String] = None,
    sub: Option[String] = None,
    label: Option[String] = None
)

object Subject {
  private val baseCodec: Codec.AsObject[Subject] = ConfiguredCodec.derived[Subject](using JsonCodecs.config)

  given Codec.AsObject[Subject] =
    JsonCodecs.omitWhenAbsent(baseCodec, subject => List("label" -> subject.label.isEmpty))
}

case class AuthorParts(
    givenNames: Option[String] = None,
    familyName: Option[String] = None
)

object AuthorParts {
  given Codec.AsObject[AuthorParts] = ConfiguredCodec.derived[AuthorParts](using JsonCodecs.config)
}

case class CurrentReading(
    id: Int,
    status: String,
    startDate: Option[String] = None,
    endDate: Option[String] = None,
    rating: Option[Int] = None
)

object CurrentReading {
  given Codec.AsObject[CurrentReading] = ConfiguredCodec.derived[CurrentReading](using JsonCodecs.config)
}

case class Reading(
    id: Int = 0,
    bookId: Int = 0,
    status: String = "",
    startDate: Option[String] = None,
    endDate: Option[String] = None,
    rating: Option[Int] = None,
    createdAt: Option[String] = None
)

object Reading {
  given Codec.AsObject[Reading] = ConfiguredCodec.derived[Reading](using JsonCodecs.config)
}

case class Book(
    id: Int = 0,
    isbn13: String = "",
    title: String = "",
    subtitle: Option[String] = None,
    author: String = "",
    authors: List[String] = Nil,
    publicationYear: Option[Int] = None,
    thumbnailUrl: Option[String] = None,
    coverUrl: Option[String] = None,
    publisher: Option[String] = None,
    description: Option[String] = None,
    series: Option[String] = None,
    bisacCategory: Option[String] = None,
    bisacMainCategory: Option[String] = None,
    bisacSubCategory: Option[String] = None,
    subjects: List[Subject] = Nil,
    language: Option[String] = None,
    pageCount: Option[Int] = None,
    physicalFormat: Option[String] = None,
    edition: Option[String] = None,
    createdAt: Option[String] = None,
    latestStatus: Option[String] = None,
    currentReading: Option[CurrentReading] = None,
    readingCount: Int = 0,
    readings: List[Reading] = Nil,
    isPlanned: Boolean = false,
    isOwned: Boolean = false,
    inReadingList: Boolean = false,
    bisacCategoryLabel: Option[String] = None,
    physicalFormatLabel: Option[String] = None,
    publisherSlug: Option[String] = None
)

object Book {
  private val baseCodec: Codec.AsObject[Book] = ConfiguredCodec.derived[Book](using JsonCodecs.config)

  given Codec.AsObject[Book] = JsonCodecs.omitWhenAbsent(
    baseCodec,
    book =>
      List(
        "bisac_category_label" -> book.bisacCategoryLabel.isEmpty,
        "publisher_slug"       -> book.publisherSlug.isEmpty
      )
  )
}

case class ReadingListItem(
    userId: Int,
    bookId: Int,
    position: Int = 0,
    createdAt: Option[String] = None
)

object ReadingListItem {
  given Codec.AsObject[ReadingListItem] = ConfiguredCodec.derived[ReadingListItem](using JsonCodecs.config)
}

case class JobInfo(
    id: String,
    userId: Option[Int] = None,
    functionName: String = "",
    status: String = "pending",
    progress: Int = 0,
    result: Option[String] = None,
    error: Option[String] = None,
    createdAt: Option[String] = None,
    startedAt: Option[String] = None,
    completedAt: Option[String] = None
)

object JobInfo {
  given Codec.AsObject[JobInfo] = ConfiguredCodec.derived[JobInfo](using JsonCodecs.config)
}

case class Recommendation(
    id: Option[Int] = None,
    userId: Option[Int] = None,
    title: String = "",
    author: String = "",
    isbn13: Option[String] = None,
    justification: String = "",
    createdAt: Option[String] = None
)

object Recommendation {
  given Codec.AsObject[Recommendation] = ConfiguredCodec.derived[Recommendation](using JsonCodecs.config)
}
