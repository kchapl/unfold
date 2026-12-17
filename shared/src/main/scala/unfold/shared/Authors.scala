package unfold.shared

object Authors {
  def parse(text: String): List[String] =
    if text.isEmpty || Text.trimWhitespace(text).isEmpty then {
      Nil
    } else if text.contains(";") then {
      Text.splitLiteral(text, ";").map(Text.trimWhitespace).filter(_.nonEmpty)
    } else {
      val joined = text.replace(" and ", " || ").replace(" & ", " || ")
      Text.splitLiteral(joined, " || ").flatMap { rawPart =>
        val part = Text.trimWhitespace(rawPart)
        if part.isEmpty then {
          Nil
        } else if part.count(_ == ',') > 1 then {
          Text.splitLiteral(part, ",").map(Text.trimWhitespace).filter(_.nonEmpty)
        } else {
          List(part)
        }
      }
    }

  def display(names: Iterable[String]): String =
    names.map(Text.trimWhitespace).filter(_.nonEmpty).mkString(", ")

  def identity(name: String): String = Text.lower(Text.collapseWhitespace(name))

  def oneAuthorPerName(names: Iterable[String]): List[String] =
    foldAuthorNames(names.toList).map(_._1)

  def slug(name: String): String =
    if name.isEmpty then {
      ""
    } else {
      Text.lower(Text.collapseWhitespace(name)).replace(" ", "-").replace(".", "")
    }

  private def collapseHyphens(value: String): String = {
    val out   = new StringBuilder
    var index = 0
    while index < value.length do {
      val ch = value.charAt(index)
      if ch == '-' then {
        if out.isEmpty || out.charAt(out.length - 1) != '-' then {
          out.append('-')
        }
      } else {
        out.append(ch)
      }
      index += 1
    }
    out.toString
  }

  def matches(name: String, authorSlug: String): Boolean =
    if authorSlug.isEmpty then {
      false
    } else {
      collapseHyphens(slug(name)) == collapseHyphens(Text.lower(Text.trimWhitespace(authorSlug)))
    }

  def nameParts(name: String): Option[(String, String)] = {
    val cleaned = Text.collapseWhitespace(name)
    if cleaned.isEmpty || cleaned.contains('&') || cleaned.contains('(') || cleaned.contains(')') then {
      None
    } else if cleaned.count(_ == ',') == 1 then {
      val comma     = cleaned.indexOf(',')
      val family    = Text.trimWhitespace(cleaned.substring(0, comma))
      val givenName = Text.trimWhitespace(cleaned.substring(comma + 1))
      if family.isEmpty || givenName.isEmpty || Text.caseFold(family) == Text.caseFold(givenName) then {
        None
      } else {
        Some((givenName, family))
      }
    } else if cleaned.contains(',') then {
      None
    } else {
      val space = cleaned.lastIndexOf(' ')
      if space > 0 && space < cleaned.length - 1 then {
        Some((cleaned.substring(0, space), cleaned.substring(space + 1)))
      } else {
        None
      }
    }
  }

  def statedNameParts(
      name: String,
      givenNames: Option[String],
      familyName: Option[String]
  ): Either[String, (String, String)] =
    if givenNames.isEmpty && familyName.isEmpty then {
      Left("no name parts were stated")
    } else if givenNames.isEmpty || familyName.isEmpty then {
      Left("given names and family name must be written together")
    } else {
      val givenName = Text.trimWhitespace(givenNames.get)
      val family    = Text.trimWhitespace(familyName.get)
      if givenName.isEmpty || family.isEmpty || !partsMatch(name, givenName, family) then {
        Left(s"the name parts do not read the Author's name '$name'")
      } else {
        Right((givenName, family))
      }
    }

  def resolveNameParts(
      name: String,
      givenNames: Option[String] = None,
      familyName: Option[String] = None
  ): Either[String, (Option[String], Option[String])] =
    (givenNames, familyName) match {
      case (None, None) =>
        Right(
          nameParts(name).map { case (givenName, family) => (Some(givenName), Some(family)) }.getOrElse((None, None))
        )
      case _ =>
        statedNameParts(name, givenNames, familyName).map { case (givenName, family) =>
          (Some(givenName), Some(family))
        }
    }

  def foldAuthorNames(
      names: Iterable[String],
      authorParts: List[Option[AuthorParts]] = Nil
  ): List[(String, Option[String], Option[String])] = {
    var kept      = List.empty[(String, Option[String], Option[String])]
    var seen      = Set.empty[String]
    val namesList = names.toList
    var index     = 0
    while index < namesList.length do {
      val name = Text.trimWhitespace(namesList(index))
      val key  = identity(name)
      if key.nonEmpty && !seen.contains(key) then {
        seen += key
        val part      = authorParts.lift(index).flatten
        val givenName = Text.trimmed(part.flatMap(_.givenNames))
        val family    = Text.trimmed(part.flatMap(_.familyName))
        kept = (name, givenName, family) :: kept
      }
      index += 1
    }
    kept.reverse
  }

  def partsMatch(name: String, givenNames: String, familyName: String): Boolean = {
    val cleaned  = Text.collapseWhitespace(name)
    val composed = List(
      Text.collapseWhitespace(s"$givenNames $familyName"),
      Text.collapseWhitespace(s"$familyName, $givenNames")
    )
    composed.exists(candidate => Text.caseFold(candidate) == Text.caseFold(cleaned))
  }

  def sortKey(
      name: String,
      givenNames: Option[String] = None,
      familyName: Option[String] = None
  ): (String, String) =
    if Text.trimWhitespace(name).isEmpty then {
      ("", "")
    } else {
      Text.trimmed(familyName) match {
        case Some(family) =>
          (Text.lower(family), Text.lower(Text.trimWhitespace(givenNames.getOrElse(""))))
        case None =>
          val cleaned = Text.trimWhitespace(name)
          if cleaned.contains(",") then {
            val comma     = cleaned.indexOf(',')
            val family    = Text.trimWhitespace(cleaned.substring(0, comma))
            val givenName = Text.trimWhitespace(cleaned.substring(comma + 1))
            (Text.lower(family), Text.lower(givenName))
          } else {
            val space = cleaned.lastIndexOf(' ')
            if space > 0 then {
              (Text.lower(cleaned.substring(space + 1)), Text.lower(cleaned.substring(0, space)))
            } else {
              (Text.lower(cleaned), "")
            }
          }
      }
    }
}
