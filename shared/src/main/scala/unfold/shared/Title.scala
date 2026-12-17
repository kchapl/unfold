package unfold.shared

import scala.util.matching.Regex

object Title {
  private val SpacedDashes: List[String] = List(" - ", " \u2013 ", " \u2014 ")

  private val DottedAbbreviation: Regex        = "^(?:[A-Za-z]\\.){2,}[A-Za-z]?\\.?$".r
  private val BreakBeforeCharacters: Set[Char] = Set('\u201c', '"', '\'', '(', '[')
  private val BreakAfterCharacters: Set[Char]  = Set(':', '\u2014', '\u2013', '(', '[')

  private val SmallWords: Set[String] = Set(
    "a",
    "an",
    "the",
    "and",
    "but",
    "or",
    "nor",
    "for",
    "so",
    "yet",
    "as",
    "at",
    "by",
    "from",
    "in",
    "into",
    "of",
    "off",
    "on",
    "onto",
    "out",
    "over",
    "per",
    "to",
    "up",
    "via",
    "with",
    "vs"
  )

  private val TitleAbbreviations: Set[String] = Set(
    "al",
    "approx",
    "co",
    "corp",
    "dr",
    "ed",
    "eds",
    "etc",
    "fig",
    "figs",
    "inc",
    "jr",
    "ltd",
    "mr",
    "mrs",
    "ms",
    "no",
    "p",
    "pp",
    "prof",
    "rev",
    "sr",
    "st",
    "vol",
    "vs"
  )

  private val TitleInitialisms: Set[String] = Set(
    "AI",
    "API",
    "BBC",
    "CIA",
    "DNA",
    "FBI",
    "HTML",
    "ISBN",
    "NASA",
    "NATO",
    "NHS",
    "TV",
    "UK",
    "USA"
  )

  private val RomanNumerals: Set[String] = Set(
    "I",
    "II",
    "III",
    "IV",
    "V",
    "VI",
    "VII",
    "VIII",
    "IX",
    "X",
    "XI",
    "XII",
    "XIII",
    "XIV",
    "XV",
    "XVI",
    "XVII",
    "XVIII",
    "XIX",
    "XX",
    "XXI"
  )

  private val NamedEntities: Map[String, String] = Map(
    "amp"    -> "&",
    "lt"     -> "<",
    "gt"     -> ">",
    "quot"   -> "\"",
    "apos"   -> "'",
    "nbsp"   -> "\u00a0",
    "ndash"  -> "\u2013",
    "mdash"  -> "\u2014",
    "lsquo"  -> "\u2018",
    "rsquo"  -> "\u2019",
    "ldquo"  -> "\u201c",
    "rdquo"  -> "\u201d",
    "hellip" -> "\u2026",
    "copy"   -> "\u00a9",
    "reg"    -> "\u00ae",
    "trade"  -> "\u2122"
  )

  private def separatorSpan(text: String): Option[(Int, Int)] = {
    val colon = text.indexOf(':')
    val dash  = SpacedDashes.map(text.indexOf).filter(_ >= 0).minOption.getOrElse(-1)
    if colon < 0 && dash < 0 then {
      None
    } else if dash < 0 || (colon >= 0 && colon < dash) then {
      Some((colon, colon + 1))
    } else {
      Some((dash, dash + 3))
    }
  }

  def splitTitleParts(title: Option[String], subtitle: Option[String] = None): (String, Option[String]) = {
    val main      = Text.collapseWhitespace(title.getOrElse(""))
    val givenPart = Text.collapseWhitespace(subtitle.getOrElse(""))
    if givenPart.nonEmpty then {
      (main, Some(givenPart))
    } else {
      separatorSpan(main) match {
        case None               => (main, None)
        case Some((start, end)) =>
          val head = Text.trimWhitespace(main.substring(0, start))
          val tail = Text.trimWhitespace(main.substring(end))
          if head.length <= 3 || tail.isEmpty then {
            (main, None)
          } else {
            (head, Some(tail))
          }
      }
    }
  }

  private def dropRepeatedSubtitle(main: String, second: Option[String]): (String, Option[String]) =
    if main.isEmpty then {
      (main, second)
    } else {
      second.filter(_.nonEmpty) match {
        case Some(subtitleValue) =>
          val (head, tail) = splitTitleParts(Some(main), None)
          if tail.exists(part => Text.caseFold(part) == Text.caseFold(subtitleValue)) then {
            (head, second)
          } else {
            (main, second)
          }
        case None => (main, second)
      }
    }

  def normaliseTitlePair(
      title: Option[String],
      subtitle: Option[String] = None,
      inferSubtitle: Boolean = true
  ): (String, Option[String]) =
    if inferSubtitle then {
      val (main, second) = splitTitleParts(title, subtitle)
      dropRepeatedSubtitle(main, second)
    } else {
      val main   = Text.collapseWhitespace(title.getOrElse(""))
      val second = Text.nonEmptyString(Text.collapseWhitespace(subtitle.getOrElse("")))
      dropRepeatedSubtitle(main, second)
    }

  def fullTitle(title: Option[String], subtitle: Option[String] = None): String = {
    val main   = Text.trimWhitespace(title.getOrElse(""))
    val second = Text.trimWhitespace(subtitle.getOrElse(""))
    if main.nonEmpty && second.nonEmpty then s"$main: $second" else main
  }

  private def htmlUnescape(text: String): String = {
    val out   = new StringBuilder
    var index = 0
    while index < text.length do {
      val ch = text.charAt(index)
      if ch == '&' then {
        val semi = text.indexOf(';', index + 1)
        if semi > index + 1 && semi - index <= 12 then {
          val body = text.substring(index + 1, semi)
          decodeEntity(body) match {
            case Some(decoded) =>
              out.append(decoded)
              index = semi + 1
            case None =>
              out.append(ch)
              index += 1
          }
        } else {
          out.append(ch)
          index += 1
        }
      } else {
        out.append(ch)
        index += 1
      }
    }
    out.toString
  }

  private def decodeEntity(body: String): Option[String] =
    if body.startsWith("#x") || body.startsWith("#X") then {
      val hex = body.substring(2)
      if hex.nonEmpty && hex.forall(ch => Character.digit(ch, 16) >= 0) then {
        Some(new String(Character.toChars(Integer.parseInt(hex, 16))))
      } else {
        None
      }
    } else if body.startsWith("#") then {
      val dec = body.substring(1)
      if dec.nonEmpty && dec.forall(_.isDigit) then {
        Some(new String(Character.toChars(dec.toInt)))
      } else {
        None
      }
    } else {
      NamedEntities.get(body)
    }

  private def isDottedAbbreviation(word: String): Boolean = DottedAbbreviation.matches(word)

  private def isAsciiLetter(ch: Char): Boolean =
    (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')

  private def asciiLetters(word: String): String =
    word.filter(isAsciiLetter)

  private def dropTrailingFullStop(text: String): String =
    if !text.endsWith(".") || text.endsWith("..") then {
      text
    } else {
      val words    = Text.splitWhitespace(text)
      val lastWord = words.lastOption.getOrElse("")
      if isDottedAbbreviation(lastWord) then {
        text
      } else {
        val head = Text.trimWhitespace(text.substring(0, text.length - 1))
        if head.isEmpty then {
          text
        } else {
          val lastHeadWord = Text.splitWhitespace(head).lastOption.getOrElse("")
          if TitleAbbreviations.contains(Text.lower(asciiLetters(lastHeadWord))) then text else head
        }
      }
    }

  private def needsTitleCase(text: String): Boolean = {
    val letters = text.filter(_.isLetter)
    if letters.length < 2 then {
      false
    } else if letters.forall(_.isUpper) then {
      true
    } else {
      letters.drop(1).forall(_.isLower)
    }
  }

  private def lowerAsciiLetters(word: String): String =
    word.map(ch => if ch >= 'A' && ch <= 'Z' then ch.toLower else ch)

  private def stripNonLettersAndApostrophes(word: String): String =
    word.filter(ch => isAsciiLetter(ch) || ch == '\'')

  private def readsAsAcronym(word: String): Boolean = {
    val hasLetter = word.exists(_.isLetter)
    if !hasLetter || !word.filter(_.isLetter).forall(_.isUpper) then {
      false
    } else {
      val bare = asciiLetters(word)
      TitleInitialisms.contains(bare) || RomanNumerals.contains(bare)
    }
  }

  private def caseWord(word: String, force: Boolean): String =
    if word.isEmpty || isDottedAbbreviation(word) then {
      word
    } else if word.contains("-") then {
      Text.splitLiteral(word, "-").map(part => caseWord(part, force = true)).mkString("-")
    } else if !word.exists(_.isLetter) then {
      word
    } else if !force && SmallWords.contains(Text.lower(stripNonLettersAndApostrophes(word))) then {
      lowerAsciiLetters(word)
    } else if readsAsAcronym(word) then {
      word
    } else {
      val out        = new StringBuilder
      var seenLetter = false
      var index      = 0
      while index < word.length do {
        val ch = word.charAt(index)
        if !ch.isLetter then {
          out.append(ch)
        } else {
          out.append(if seenLetter then ch.toLower else ch.toUpper)
          seenLetter = true
        }
        index += 1
      }
      out.toString
    }

  private def titleCaseTitle(text: String): String = {
    val words = Text.splitLiteral(text, " ")
    val cased = words.zipWithIndex.map { case (word, index) =>
      val last      = index == words.length - 1
      val opensPart = index == 0 || BreakBeforeCharacters.contains(word.charAt(0)) || {
        val previous = words(index - 1)
        BreakAfterCharacters.contains(previous.charAt(previous.length - 1))
      }
      caseWord(word, force = opensPart || last)
    }
    cased.mkString(" ")
  }

  def normaliseProviderTitle(title: Option[String]): Option[String] =
    title.map { raw =>
      val text = Text.collapseWhitespace(htmlUnescape(raw))
      if text.isEmpty then {
        text
      } else {
        val withoutStop = dropTrailingFullStop(text)
        if needsTitleCase(withoutStop) then titleCaseTitle(withoutStop) else withoutStop
      }
    }
}
