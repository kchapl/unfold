package unfold.shared

import scala.util.matching.Regex

object Publisher {
  private val Suffixes: Regex =
    ("(?i)\\bbooks\\b|\\blimited\\b|\\bltd\\.?\\b|\\binc\\.?\\b|\\bllc\\b|\\bpublishers?\\b|\\bpublishing\\b|" +
      "\\bpress\\b|\\bgroup\\b|\\bcompany\\b|\\bco\\.?\\b").r

  def normalize(name: String): String =
    if name.isEmpty then {
      ""
    } else {
      val withoutSuffixes = Suffixes.replaceAllIn(name, "")
      val withoutPunct    = withoutSuffixes.filterNot(ch => ch == ',' || ch == '.' || ch == ';' || ch == ':')
      val cleaned         = Text.collapseWhitespace(withoutPunct)
      if cleaned.isEmpty then Text.trimWhitespace(name) else cleaned
    }

  def slug(name: String): String = Authors.slug(normalize(name))
}
