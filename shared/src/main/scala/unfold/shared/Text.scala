package unfold.shared

private[shared] object Text {
  def lower(value: String): String = {
    val out   = new StringBuilder(value.length)
    var index = 0
    while index < value.length do {
      val ch = value.charAt(index)
      if ch == '\u0130' then {
        out.append("i\u0307")
      } else if ch == '\u03a3' then {
        val before = hasCased(value, index - 1, -1)
        val after  = hasCased(value, index + 1, 1)
        if before && !after then out.append('\u03c2') else out.append('\u03c3')
      } else {
        out.append(Character.toLowerCase(ch))
      }
      index += 1
    }
    out.toString
  }

  private def isCased(ch: Char): Boolean = ch.isLetter

  private def isCaseIgnorable(ch: Char): Boolean = {
    val kind = Character.getType(ch)
    ch == '\'' || ch == '\u2019' || kind == Character.NON_SPACING_MARK || kind == Character.ENCLOSING_MARK ||
    kind == Character.FORMAT || kind == Character.MODIFIER_LETTER || kind == Character.MODIFIER_SYMBOL
  }

  private def hasCased(value: String, from: Int, step: Int): Boolean = {
    var index = from
    while index >= 0 && index < value.length && isCaseIgnorable(value.charAt(index)) do index += step
    index >= 0 && index < value.length && isCased(value.charAt(index))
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
