package unfold.shared

object Sorting {
  val sortOptions: List[(String, String)] = List(
    "reading_date" -> "Most recently read",
    "date_added"   -> "Date added",
    "author"       -> "Author (A-Z)",
    "title"        -> "Title (A-Z)",
    "year"         -> "Publication year",
    "category"     -> "Category (A-Z)"
  )

  def normaliseTitleForSort(title: String): String =
    if title.isEmpty then {
      ""
    } else {
      val lowered = Text.trimWhitespace(Text.lower(title))
      if lowered.startsWith("the ") then lowered.substring(4)
      else if lowered.startsWith("a ") then lowered.substring(2)
      else if lowered.startsWith("an ") then lowered.substring(3)
      else lowered
    }

  private val descendingByDefault: Set[String] = Set("reading_date", "date_added", "year")

  private def stableSort[A, K](items: List[A], key: A => K, reverse: Boolean)(using
      ordering: Ordering[K]
  ): List[A] =
    items.zipWithIndex
      .sortWith { case ((left, leftIndex), (right, rightIndex)) =>
        val comparison = ordering.compare(key(left), key(right))
        if comparison != 0 then {
          if reverse then comparison > 0 else comparison < 0
        } else {
          leftIndex < rightIndex
        }
      }
      .map(_._1)

  def sortByAuthor(
      books: List[Book],
      reverse: Boolean = false,
      authorParts: Map[Int, List[AuthorParts]] = Map.empty
  ): List[Book] =
    stableSort(
      books,
      (book: Book) => {
        val author =
          if book.authors.nonEmpty then book.authors.head
          else book.author
        val parts         = authorParts.get(book.id).flatMap(_.headOption)
        val givenNames    = parts.flatMap(_.givenNames)
        val familyName    = parts.flatMap(_.familyName)
        val (last, first) = Authors.sortKey(author, givenNames, familyName)
        (last, first, normaliseTitleForSort(book.title))
      },
      reverse
    )

  def sortByTitle(books: List[Book], reverse: Boolean = false): List[Book] =
    stableSort(
      books,
      (book: Book) => {
        val title         = normaliseTitleForSort(book.title)
        val subtitle      = normaliseTitleForSort(book.subtitle.getOrElse(""))
        val (last, first) = Authors.sortKey(book.author)
        (title, subtitle, last, first)
      },
      reverse
    )

  def sortByYear(books: List[Book], reverse: Boolean = false): List[Book] =
    stableSort(
      books,
      (book: Book) => (book.publicationYear.getOrElse(0), normaliseTitleForSort(book.title)),
      reverse
    )

  def sortByCategory(books: List[Book], reverse: Boolean = false): List[Book] =
    stableSort(
      books,
      (book: Book) => (Text.lower(book.bisacCategory.getOrElse("")), normaliseTitleForSort(book.title)),
      reverse
    )

  def sortByDateAdded(books: List[Book], reverse: Boolean = true): List[Book] =
    stableSort(books, (book: Book) => book.createdAt.getOrElse(""), reverse)

  def sortByReadingDate(
      books: List[Book],
      readings: List[Reading],
      reverse: Boolean = true
  ): List[Book] = {
    val recordsByBook = ReadingStatusRules.latestReadingByBook(readings)
    stableSort(
      books,
      (book: Book) => {
        val start = recordsByBook.get(book.id).flatMap(reading => Text.nonEmpty(reading.startDate))
        start.getOrElse(book.createdAt.getOrElse(""))
      },
      reverse
    )
  }

  def sortBooks(
      books: List[Book],
      sortBy: String = "reading_date",
      readings: List[Reading] = Nil,
      reverse: Option[Boolean] = None,
      authorParts: Map[Int, List[AuthorParts]] = Map.empty
  ): List[Book] = {
    val resolvedSort =
      if sortOptions.exists { case (key, _) => key == sortBy } then sortBy else "reading_date"
    val resolvedReverse = reverse.getOrElse(descendingByDefault.contains(resolvedSort))
    resolvedSort match {
      case "author"       => sortByAuthor(books, resolvedReverse, authorParts)
      case "reading_date" => sortByReadingDate(books, readings, resolvedReverse)
      case "title"        => sortByTitle(books, resolvedReverse)
      case "year"         => sortByYear(books, resolvedReverse)
      case "category"     => sortByCategory(books, resolvedReverse)
      case "date_added"   => sortByDateAdded(books, resolvedReverse)
      case _              => sortByReadingDate(books, readings, resolvedReverse)
    }
  }
}
