package unfold.shared

object Isbn {
  def normalize(isbn: String): String =
    if isbn.isEmpty then {
      ""
    } else {
      val clean = isbn.filterNot(ch => ch == '-' || Text.isWhitespace(ch))
      val hasX  =
        clean.nonEmpty && (clean.charAt(clean.length - 1) == 'x' || clean.charAt(clean.length - 1) == 'X')
      val digits = clean.filter(_.isDigit)
      if hasX then digits + "X" else digits
    }

  private def isbn13CheckDigit(twelveDigits: String): Int = {
    var checksum = 0
    var index    = 0
    while index < twelveDigits.length do {
      val digit  = twelveDigits.charAt(index) - '0'
      val weight = if index % 2 == 0 then 1 else 3
      checksum += digit * weight
      index += 1
    }
    (10 - (checksum % 10)) % 10
  }

  def isValidIsbn13(isbn: String): Boolean =
    if isbn.length != 13 || !isbn.forall(_.isDigit) then {
      false
    } else {
      isbn13CheckDigit(isbn.substring(0, 12)) == (isbn.charAt(12) - '0')
    }

  def isbn10ToIsbn13(isbn10: String): Option[String] = {
    val clean = normalize(isbn10)
    if clean.length != 10 then {
      None
    } else {
      val core = "978" + clean.substring(0, 9)
      Some(core + isbn13CheckDigit(core).toString)
    }
  }

  def isbn13ToIsbn10(isbn13: String): Option[String] = {
    val clean = normalize(isbn13)
    if clean.length != 13 then {
      None
    } else if clean.startsWith("978") then {
      val core  = clean.substring(3, 12)
      var total = 0
      var index = 0
      while index < core.length do {
        total += (core.charAt(index) - '0') * (10 - index)
        index += 1
      }
      val checkDigit = 11 - (total % 11)
      val checkChar  =
        if checkDigit == 10 then "X"
        else if checkDigit == 11 then "0"
        else checkDigit.toString
      Some(core + checkChar)
    } else if clean.startsWith("9798") then {
      Some(clean.substring(3, 13))
    } else {
      None
    }
  }

  def parsePublicationYear(publishDate: Option[String]): Option[Int] =
    publishDate.flatMap(value =>
      if value.isEmpty then {
        None
      } else {
        val spaced = value.replace("-", " ").replace("/", " ").replace(",", " ")
        Text.splitWhitespace(spaced).collectFirst {
          case token if token.length == 4 && token.forall(_.isDigit) => token.toInt
        }
      }
    )
}
