package unfold.shared

case class SearchHit(book: Book, readings: List[Reading], relevanceScore: Double)

object Search {
  private val Literal: Double      = 1.0
  private val Prefix: Double       = 0.6
  private val Corrected: Double    = 0.3
  private val PartialField: Double = 0.5
  private val MinCorrectableLength = 4

  private val FieldWeights: List[(String, Double)] = List(
    "title"            -> 10.0,
    "subtitle"         -> 9.0,
    "author"           -> 8.0,
    "isbn13"           -> 7.0,
    "series"           -> 6.0,
    "publisher"        -> 4.0,
    "description"      -> 2.0,
    "bisac_category"   -> 7.0,
    "publication_year" -> 3.0,
    "id"               -> 10.0,
    "created_at"       -> 1.0
  )

  private def words(text: String): List[String] = {
    var result  = List.empty[String]
    val current = new StringBuilder
    var index   = 0
    while index < text.length do {
      val ch = text.charAt(index)
      if Text.isWordChar(ch) then {
        current.append(ch)
      } else if current.nonEmpty then {
        result = current.toString :: result
        current.clear()
      }
      index += 1
    }
    if current.nonEmpty then {
      result = current.toString :: result
    }
    result.reverse
  }

  private def isSubtitleSeparatorToken(token: String): Boolean =
    token.nonEmpty && token.forall(ch => ch == ':' || ch == '-' || ch == '\u2013' || ch == '\u2014')

  private def queryTokens(loweredQuery: String): List[String] =
    Text
      .splitWhitespace(loweredQuery)
      .flatMap(token =>
        if isSubtitleSeparatorToken(token) then {
          Nil
        } else {
          val stripped = Text.rstrip(token, ':')
          List(if stripped.nonEmpty then stripped else token)
        }
      )

  private def typoBudget(word: String): Int =
    if word.length < MinCorrectableLength then 0
    else if word.length <= 7 then 1
    else 2

  private def withinOneEdit(a: String, b: String): Boolean = {
    var first = 0
    while first < a.length && first < b.length && a.charAt(first) == b.charAt(first) do first += 1

    if a.length == b.length then {
      if Text.safeSlice(a, first + 1, a.length) == Text.safeSlice(b, first + 1, b.length) then {
        true
      } else {
        first + 1 < a.length &&
        a.charAt(first) == b.charAt(first + 1) &&
        a.charAt(first + 1) == b.charAt(first) &&
        Text.safeSlice(a, first + 2, a.length) == Text.safeSlice(b, first + 2, b.length)
      }
    } else if math.abs(a.length - b.length) != 1 then {
      false
    } else {
      val longer  = if a.length > b.length then a else b
      val shorter = if a.length > b.length then b else a
      Text.safeSlice(longer, first + 1, longer.length) == Text.safeSlice(shorter, first, shorter.length)
    }
  }

  private def withinEdits(a: String, b: String, limit: Int): Boolean =
    if a == b then {
      true
    } else if limit == 1 then {
      withinOneEdit(a, b)
    } else if math.abs(a.length - b.length) > limit then {
      false
    } else {
      var previousPrevious = Array.emptyIntArray
      var previous         = Array.tabulate(b.length + 1)(identity)
      var i                = 1
      while i <= a.length do {
        val charA   = a.charAt(i - 1)
        val current = new Array[Int](b.length + 1)
        current(0) = i
        var j = 1
        while j <= b.length do {
          val charB       = b.charAt(j - 1)
          val removeValue = previous(j) + 1
          val addValue    = current(j - 1) + 1
          val changeValue = previous(j - 1) + (if charA != charB then 1 else 0)
          var best        = math.min(math.min(removeValue, addValue), changeValue)
          if i > 1 && j > 1 && charA == b.charAt(j - 2) && a.charAt(i - 2) == charB then {
            best = math.min(best, previousPrevious(j - 2) + 1)
          }
          current(j) = best
          j += 1
        }
        previousPrevious = previous
        previous = current
        i += 1
      }
      previous(b.length) <= limit
    }

  private def startsAWord(token: String, text: String): Boolean =
    if token.isEmpty || !token.charAt(0).isLetterOrDigit then {
      false
    } else {
      var found = false
      var index = text.indexOf(token)
      while index >= 0 && !found do if index == 0 || !Text.isWordChar(text.charAt(index - 1)) then {
        found = true
      } else {
        index = text.indexOf(token, index + 1)
      }
      found
    }

  private def containsWholeWord(token: String, text: String): Boolean =
    if token.isEmpty then {
      false
    } else {
      var found = false
      var index = text.indexOf(token)
      while index >= 0 && !found do {
        val afterIndex = index + token.length
        val beforeOk   = index == 0 || !Text.isWordChar(text.charAt(index - 1))
        val afterOk    = afterIndex >= text.length || !Text.isWordChar(text.charAt(afterIndex))
        if beforeOk && afterOk then {
          found = true
        } else {
          index = text.indexOf(token, index + 1)
        }
      }
      found
    }

  private def fieldScore(
      tokens: List[String],
      text: String,
      weight: Double,
      query: String,
      correct: Boolean = true
  ): (Double, Set[Int]) = {
    lazy val textWords = words(text)
    val factors        = tokens.map(token =>
      if token.isEmpty || text.isEmpty then {
        0.0
      } else if containsWholeWord(token, text) then {
        Literal
      } else if startsAWord(token, text) then {
        Prefix
      } else if text.contains(token) then {
        Literal
      } else {
        val budget = if correct && Text.isAllLetters(token) then typoBudget(token) else 0
        if budget == 0 then {
          0.0
        } else if textWords.exists(word => withinEdits(token, word, budget)) then {
          Corrected
        } else {
          0.0
        }
      }
    )
    val matched = factors.zipWithIndex.collect { case (factor, index) if factor > 0.0 => index }.toSet
    if matched.isEmpty then {
      (0.0, matched)
    } else {
      var score = weight * (factors.sum / tokens.length)
      if matched.size < tokens.length then {
        score *= PartialField
      } else if text == query then {
        score += weight * 0.5
      }
      (score, matched)
    }
  }

  private def fieldValue(book: Book, field: String): Option[String] = field match {
    case "title"            => Text.nonEmpty(Some(book.title))
    case "subtitle"         => Text.nonEmpty(book.subtitle)
    case "isbn13"           => Text.nonEmpty(Some(book.isbn13))
    case "series"           => Text.nonEmpty(book.series)
    case "publisher"        => Text.nonEmpty(book.publisher)
    case "description"      => Text.nonEmpty(book.description)
    case "bisac_category"   => Text.nonEmpty(book.bisacCategory)
    case "publication_year" => book.publicationYear.filter(_ != 0).map(_.toString)
    case "id"               => if book.id != 0 then Some(book.id.toString) else None
    case "created_at"       => Text.nonEmpty(book.createdAt)
    case _                  => None
  }

  def calculateRelevanceScore(book: Book, readings: List[Reading], query: String): Double = {
    val loweredQuery = Text.lower(query)
    val tokens       = queryTokens(loweredQuery)
    if tokens.isEmpty then {
      0.0
    } else {
      var score           = 0.0
      var matchedAnywhere = Set.empty[Int]

      FieldWeights.foreach { case (field, weight) =>
        if field == "author" then {
          book.authors.foreach(author =>
            if author.nonEmpty then {
              val (authorScore, matched) =
                fieldScore(tokens, Text.lower(author), weight, loweredQuery)
              score += authorScore
              matchedAnywhere = matchedAnywhere union matched
            }
          )
        } else {
          fieldValue(book, field).foreach { value =>
            val (fieldRelevance, matched) = fieldScore(
              tokens,
              Text.lower(value),
              weight,
              loweredQuery,
              correct = field != "description"
            )
            score += fieldRelevance
            matchedAnywhere = matchedAnywhere union matched
          }
        }
      }

      readings.foreach { reading =>
        val readingValues: List[(Option[String], Double)] = List(
          Text.nonEmpty(Some(reading.status))           -> 5.0,
          reading.rating.filter(_ != 0).map(_.toString) -> 4.0,
          Text.nonEmpty(reading.startDate)              -> 3.0,
          Text.nonEmpty(reading.endDate)                -> 3.0
        )
        readingValues.foreach { case (value, weight) =>
          value.foreach { text =>
            val (fieldRelevance, matched) = fieldScore(tokens, Text.lower(text), weight, loweredQuery)
            score += fieldRelevance
            matchedAnywhere = matchedAnywhere union matched
          }
        }
      }

      if matchedAnywhere.size < tokens.length then 0.0 else score
    }
  }

  def searchBooks(allBooks: List[Book], allReadings: List[Reading], query: String): List[SearchHit] = {
    val trimmed = Text.trimWhitespace(query)
    if trimmed.isEmpty then {
      Nil
    } else {
      val hits = allBooks.flatMap { book =>
        val bookReadings = allReadings.filter(_.bookId == book.id)
        val score        = calculateRelevanceScore(book, bookReadings, trimmed)
        if score > 0.0 then Some(SearchHit(book, bookReadings, score)) else None
      }
      hits.zipWithIndex
        .sortWith { case ((left, leftIndex), (right, rightIndex)) =>
          if left.relevanceScore != right.relevanceScore then left.relevanceScore > right.relevanceScore
          else leftIndex < rightIndex
        }
        .map(_._1)
    }
  }
}
