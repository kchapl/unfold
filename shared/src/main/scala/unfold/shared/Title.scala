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

  private val Windows1252: Map[Int, Char] = Map(
    0x80 -> '\u20ac',
    0x82 -> '\u201a',
    0x83 -> '\u0192',
    0x84 -> '\u201e',
    0x85 -> '\u2026',
    0x86 -> '\u2020',
    0x87 -> '\u2021',
    0x88 -> '\u02c6',
    0x89 -> '\u2030',
    0x8a -> '\u0160',
    0x8b -> '\u2039',
    0x8c -> '\u0152',
    0x8e -> '\u017d',
    0x91 -> '\u2018',
    0x92 -> '\u2019',
    0x93 -> '\u201c',
    0x94 -> '\u201d',
    0x95 -> '\u2022',
    0x96 -> '\u2013',
    0x97 -> '\u2014',
    0x98 -> '\u02dc',
    0x99 -> '\u2122',
    0x9a -> '\u0161',
    0x9b -> '\u203a',
    0x9c -> '\u0153',
    0x9e -> '\u017e',
    0x9f -> '\u0178'
  )

  private def parseEntityCodePoint(digits: String, radix: Int): Option[Int] =
    if digits.isEmpty then {
      None
    } else {
      var value    = 0
      var valid    = true
      var index    = 0
      var tooLarge = false
      while index < digits.length && valid do {
        val digit = Character.digit(digits.charAt(index), radix)
        if digit < 0 then {
          valid = false
        } else if !tooLarge then {
          value = value * radix + digit
          if value > 0x10ffff then tooLarge = true
        }
        index += 1
      }
      if !valid then None else if tooLarge then Some(0xfffd) else Some(value)
    }

  private def decodeCodePoint(codePoint: Int): String =
    if codePoint == 0 || codePoint > 0x10ffff || (codePoint >= 0xd800 && codePoint <= 0xdfff) then {
      "\ufffd"
    } else {
      Windows1252.get(codePoint) match {
        case Some(ch) => ch.toString
        case None     => new String(Character.toChars(codePoint))
      }
    }

  private def decodeEntity(body: String): Option[String] =
    if body.startsWith("#x") || body.startsWith("#X") then {
      parseEntityCodePoint(body.substring(2), 16).map(decodeCodePoint)
    } else if body.startsWith("#") then {
      parseEntityCodePoint(body.substring(1), 10).map(decodeCodePoint)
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
