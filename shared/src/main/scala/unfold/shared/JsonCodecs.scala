package unfold.shared

import io.circe.derivation.{Configuration, renaming}

object JsonCodecs {
  // Scala 3 Circe 0.14.17 has no JsonKey annotation. A field whose wire name
  // is not the snake_case form of its camelCase field name gets a local
  // Configuration from configWithRenames. The frozen API contract currently
  // needs no exceptions.
  val config: Configuration =
    Configuration.default.withSnakeCaseMemberNames.withDefaults

  def configWithRenames(renames: (String, String)*): Configuration = {
    val overrides = renames.toMap
    config.withTransformMemberNames(name => overrides.getOrElse(name, renaming.snakeCase(name)))
  }

  def wireName(name: String): String = renaming.snakeCase(name)
}
