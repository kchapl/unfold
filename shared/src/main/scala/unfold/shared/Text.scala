package unfold.shared

private[shared] object Text {
  def lower(value: String): String = {
    val out   = new StringBuilder(value.length)
    var index = 0
    while index < value.length do {
      val codePoint = value.codePointAt(index)
      if codePoint == 0x0130 then {
        out.append("i\u0307")
      } else if codePoint == 0x03a3 then {
        val before = hasCasedBefore(value, index)
        val after  = hasCasedAfter(value, index + Character.charCount(codePoint))
        if before && !after then out.append('\u03c2') else out.append('\u03c3')
      } else {
        appendCodePoint(out, Character.toLowerCase(codePoint))
      }
      index += Character.charCount(codePoint)
    }
    out.toString
  }

  private def appendCodePoint(out: StringBuilder, codePoint: Int): Unit =
    if codePoint <= 0xffff then {
      out.append(codePoint.toChar)
    } else {
      val offset = codePoint - 0x10000
      out.append((0xd800 + (offset >> 10)).toChar)
      out.append((0xdc00 + (offset & 0x3ff)).toChar)
    }

  private def isCased(codePoint: Int): Boolean =
    Character.isUpperCase(codePoint) || Character.isLowerCase(codePoint) || Character.isTitleCase(codePoint)

  private def isCaseIgnorable(codePoint: Int): Boolean = {
    val kind = Character.getType(codePoint)
    codePoint == 0x0027 || codePoint == 0x00b7 || codePoint == 0x2018 || codePoint == 0x2019 ||
    kind == Character.NON_SPACING_MARK || kind == Character.ENCLOSING_MARK ||
    kind == Character.FORMAT || kind == Character.MODIFIER_LETTER || kind == Character.MODIFIER_SYMBOL
  }

  private def hasCasedBefore(value: String, from: Int): Boolean = {
    var index     = from
    var result    = false
    var searching = true
    while index > 0 && searching do {
      val codePoint = value.codePointBefore(index)
      index -= Character.charCount(codePoint)
      if !isCaseIgnorable(codePoint) then {
        result = isCased(codePoint)
        searching = false
      }
    }
    result
  }

  private def hasCasedAfter(value: String, from: Int): Boolean = {
    var index     = from
    var result    = false
    var searching = true
    while index < value.length && searching do {
      val codePoint = value.codePointAt(index)
      index += Character.charCount(codePoint)
      if !isCaseIgnorable(codePoint) then {
        result = isCased(codePoint)
        searching = false
      }
    }
    result
  }

  def upper(value: String): String = value.map(ch => Character.toUpperCase(ch))

  def caseFold(value: String): String = lower(value).replace("\u00df", "ss")

  def isWhitespace(ch: Char): Boolean =
    ch.isWhitespace || ch == '\u0085' || Character.isSpaceChar(ch)

  def trimWhitespace(value: String): String = {
    var start = 0
    while start < value.length && isWhitespace(value.charAt(start)) do start += 1
    var end = value.length
    while end > start && isWhitespace(value.charAt(end - 1)) do end -= 1
    value.substring(start, end)
  }

  def collapseWhitespace(value: String): String = {
    val out          = new StringBuilder
    var pendingSpace = false
    var started      = false
    var index        = 0
    while index < value.length do {
      val ch = value.charAt(index)
      if isWhitespace(ch) then {
        if started then {
          pendingSpace = true
        }
      } else {
        if pendingSpace then {
          out.append(' ')
          pendingSpace = false
        }
        out.append(ch)
        started = true
      }
      index += 1
    }
    out.toString
  }

  def splitWhitespace(value: String): List[String] = {
    var result  = List.empty[String]
    val current = new StringBuilder
    var index   = 0
    while index < value.length do {
      val ch = value.charAt(index)
      if isWhitespace(ch) then {
        if current.nonEmpty then {
          result = current.toString :: result
          current.clear()
        }
      } else {
        current.append(ch)
      }
      index += 1
    }
    if current.nonEmpty then {
      result = current.toString :: result
    }
    result.reverse
  }

  def splitLiteral(value: String, separator: String): List[String] =
    if separator.isEmpty then {
      List(value)
    } else {
      var result = List.empty[String]
      var start  = 0
      var found  = value.indexOf(separator, start)
      while found >= 0 do {
        result = value.substring(start, found) :: result
        start = found + separator.length
        found = value.indexOf(separator, start)
      }
      (value.substring(start) :: result).reverse
    }

  def nonEmpty(value: Option[String]): Option[String] = value.filter(_.nonEmpty)

  def trimmed(value: Option[String]): Option[String] = value.map(trimWhitespace).filter(_.nonEmpty)

  def isAllDigits(value: String): Boolean = value.nonEmpty && value.forall(_.isDigit)

  def isAllLetters(value: String): Boolean = value.nonEmpty && value.forall(_.isLetter)

  def isWordChar(ch: Char): Boolean = ch.isLetterOrDigit || ch == '_'

  def rstrip(value: String, ch: Char): String = {
    var end = value.length
    while end > 0 && value.charAt(end - 1) == ch do end -= 1
    value.substring(0, end)
  }

  def safeSlice(value: String, start: Int, end: Int): String = {
    val boundedStart = math.max(0, math.min(start, value.length))
    val boundedEnd   = math.max(boundedStart, math.min(end, value.length))
    value.substring(boundedStart, boundedEnd)
  }

  def titleCase(value: String): String = {
    val out        = new StringBuilder
    var startsWord = true
    var index      = 0
    while index < value.length do {
      val ch = value.charAt(index)
      if ch.isLetter then {
        if startsWord then {
          out.append(ch.toUpper)
          startsWord = false
        } else {
          out.append(ch.toLower)
        }
      } else {
        out.append(ch)
        startsWord = true
      }
      index += 1
    }
    out.toString
  }
}
