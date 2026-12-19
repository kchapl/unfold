package unfold.shared

import scala.util.matching.Regex

case class Category(
    category: Option[String] = None,
    main: Option[String] = None,
    sub: Option[String] = None
)

object Category {
  val Unknown: String = "Unknown"

  private val StableCategories: Map[String, String] = Map(
    "fiction"                   -> "FICTION",
    "history"                   -> "HISTORY",
    "biography & autobiography" -> "BIOGRAPHY & AUTOBIOGRAPHY",
    "biography"                 -> "BIOGRAPHY & AUTOBIOGRAPHY",
    "autobiography"             -> "BIOGRAPHY & AUTOBIOGRAPHY",
    "science"                   -> "SCIENCE",
    "political science"         -> "POLITICAL SCIENCE",
    "literary criticism"        -> "LITERARY CRITICISM",
    "social science"            -> "SOCIAL SCIENCE",
    "computers"                 -> "COMPUTERS",
    "philosophy"                -> "PHILOSOPHY",
    "religion"                  -> "RELIGION",
    "art"                       -> "ART",
    "poetry"                    -> "POETRY",
    "drama"                     -> "DRAMA",
    "business & economics"      -> "BUSINESS & ECONOMICS",
    "business"                  -> "BUSINESS & ECONOMICS",
    "economics"                 -> "BUSINESS & ECONOMICS",
    "self-help"                 -> "SELF-HELP",
    "psychology"                -> "PSYCHOLOGY",
    "education"                 -> "EDUCATION",
    "juvenile fiction"          -> "JUVENILE FICTION",
    "juvenile nonfiction"       -> "JUVENILE NONFICTION"
  )

  private val NonCategoryValues: Set[String] = Set(
    "book",
    "books",
    "ebook",
    "e-book",
    "print",
    "audio",
    "unknown",
    "paperback",
    "hardcover"
  )

  private val LanguageCode: Regex = "^[a-zA-Z]{2,3}(?:[-_][a-zA-Z]{2})?$".r

  def parseBisacCategory(bisac: Option[String]): (Option[String], Option[String]) = {
    def splitAt(text: String, index: Int, length: Int): (Option[String], Option[String]) =
      (
        Some(Text.trimWhitespace(text.substring(0, index))),
        Some(Text.trimWhitespace(text.substring(index + length)))
      )

    Text.trimmed(bisac) match {
      case None       => (None, None)
      case Some(text) =>
        val slashSpaced = text.indexOf(" / ")
        val slash       = text.indexOf('/')
        val comma       = text.indexOf(',')
        if slashSpaced >= 0 then splitAt(text, slashSpaced, 3)
        else if slash >= 0 then splitAt(text, slash, 1)
        else if comma >= 0 then splitAt(text, comma, 1)
        else (Some(text), None)
    }
  }

  def isDeweyCategory(value: Option[String]): Boolean =
    value.exists { raw =>
      val text = Text.trimWhitespace(raw)
      text.nonEmpty && text.exists(_.isDigit) && text.forall(ch => ch.isDigit || ch == '.' || ch == '/' || ch == ' ')
    }

  def isLanguageCode(value: Option[String]): Boolean =
    value.exists { raw =>
      val text = Text.trimWhitespace(raw)
      text.nonEmpty && LanguageCode.matches(text)
    }

  def normaliseMajorBisac(value: Option[String]): Option[String] =
    value.flatMap { raw =>
      val text = Text.trimWhitespace(raw)
      if text.isEmpty then {
        None
      } else {
        val mainCat = parseBisacCategory(Some(text))._1.map(Text.trimWhitespace).filter(_.nonEmpty)
        mainCat.flatMap { main =>
          val lowerMain = Text.lower(main)
          if isDeweyCategory(Some(main)) || Text.isAllDigits(main) then {
            None
          } else if NonCategoryValues.contains(lowerMain) then {
            None
          } else {
            StableCategories.get(lowerMain) match {
              case Some(stable) => Some(stable)
              case None         => if isLanguageCode(Some(main)) then None else Some(Text.upper(main))
            }
          }
        }
      }
    }

  def normaliseBisacCategory(category: Option[String]): (Option[String], Option[String], Option[String]) =
    Text.trimmed(category) match {
      case None        => (None, None, None)
      case Some(value) =>
        val (rawMajor, rawSub) = parseBisacCategory(Some(value))
        normaliseMajorBisac(rawMajor) match {
          case None        => (None, None, None)
          case Some(major) =>
            val sub = Text
              .trimmed(rawSub)
              .filterNot(subValue =>
                isDeweyCategory(Some(subValue)) || isLanguageCode(Some(subValue)) || Text.isAllDigits(subValue)
              )
            val full = sub.fold(major)(subValue => s"$major / $subValue")
            (Some(full), Some(major), sub)
        }
    }

  def normaliseSubject(raw: Option[String]): Option[Subject] = {
    val (full, main, sub) = normaliseBisacCategory(raw)
    for {
      fullValue <- full
      mainValue <- main
    } yield Subject(Some(fullValue), Some(mainValue), sub)
  }

  def normaliseSubject(subject: Subject): Option[Subject] = {
    val raw = Text
      .trimmed(subject.category)
      .orElse(
        Text.trimmed(subject.main).map(main => Text.trimmed(subject.sub).fold(main)(sub => s"$main / $sub"))
      )
    normaliseSubject(raw).map(normalised =>
      if subject.label.isDefined then normalised.copy(label = subject.label) else normalised
    )
  }

  def normaliseSubjects(values: List[String | Subject]): List[Subject] = {
    val normalised = values.flatMap {
      case text: String     => normaliseSubject(Some(text))
      case subject: Subject => normaliseSubject(subject)
    }
    normalised.distinctBy(subject => Text.caseFold(subject.main.getOrElse("")))
  }

  def mergeSubjects(stored: List[String | Subject], incoming: List[String | Subject]): List[Subject] =
    normaliseSubjects(stored ++ incoming)

  def subjectsForBook(book: Book): List[Subject] = {
    val stored = normaliseSubjects(book.subjects)
    if stored.nonEmpty then {
      stored
    } else {
      List(book.bisacCategory, book.bisacMainCategory).flatMap(raw => normaliseSubject(raw)).headOption.toList
    }
  }

  def resolveSubjects(
      storedBook: Book,
      subjects: List[String | Subject],
      incomingCategory: Category,
      merge: Boolean = false,
      categoryIsAuthoritative: Boolean = false
  ): (List[Subject], Category) = {
    val stored          = subjectsForBook(storedBook)
    val initialIncoming = normaliseSubjects(subjects)
    val currentCategory =
      initialIncoming.headOption
        .map(first => Category(first.category, first.main, first.sub))
        .getOrElse(incomingCategory)
    val incoming =
      if initialIncoming.nonEmpty then initialIncoming
      else if merge then normaliseSubject(currentCategory.category).toList
      else Nil
    val baseList =
      if merge then mergeSubjects(stored, incoming)
      else if incoming.nonEmpty then incoming
      else stored

    val authoritativeList =
      if categoryIsAuthoritative && incoming.isEmpty then {
        normaliseSubject(currentCategory.category) match {
          case Some(submitted)
              if Text.caseFold(submitted.category.getOrElse("")) !=
                Text.caseFold(baseList.headOption.flatMap(_.category).getOrElse("")) =>
            List(submitted)
          case _ => baseList
        }
      } else {
        baseList
      }

    val resolved    = resolveCategory(currentCategory, fromBook(storedBook))
    val subjectList =
      if authoritativeList.isEmpty && resolved.main.exists(_.nonEmpty) then List(
        Subject(resolved.category, resolved.main, resolved.sub)
      )
      else authoritativeList
    val legacy = subjectList.headOption.map(first => Category(first.category, first.main, first.sub))
    (subjectList, legacy.getOrElse(resolved))
  }

  def categoryLabel(value: Option[String]): String =
    normaliseMajorBisac(value) match {
      case None        => Unknown
      case Some(major) =>
        if major.length > 3 then Text.titleCase(Text.lower(major)) else Text.upper(major)
    }

  def categoryEntriesForBook(book: Book): List[(String, Option[String])] = {
    val entries = subjectsForBook(book)
      .map(subject => categoryLabel(subject.main) -> subject.sub)
      .distinctBy(_._1)
    if entries.isEmpty then List((Unknown, None)) else entries
  }

  def categoryLabelsForBook(book: Book): List[String] = categoryEntriesForBook(book).map(_._1)

  def categoryLabelForBook(book: Book): String = categoryLabelsForBook(book).headOption.getOrElse(Unknown)

  def fromBook(book: Book): Category =
    Category(book.bisacCategory, book.bisacMainCategory, book.bisacSubCategory)

  def resolveCategory(incoming: Category, existing: Category): Category = {
    val winner = Text.trimWhitespace(incoming.category.getOrElse(""))
    if winner.isEmpty then {
      Category(
        existing.category,
        existing.main.orElse(incoming.main),
        existing.sub.orElse(incoming.sub)
      )
    } else if isDeweyCategory(Some(winner)) && existing.category.exists(_.nonEmpty) then {
      existing
    } else {
      val (_, derivedMain, derivedSub) = normaliseBisacCategory(Some(winner))
      Category(Some(winner), incoming.main.orElse(derivedMain), incoming.sub.orElse(derivedSub))
    }
  }
}
