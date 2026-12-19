package unfold.shared

import io.circe.{Codec, Encoder}
import io.circe.derivation.{Configuration, renaming}

object JsonCodecs {
  val config: Configuration =
    Configuration.default.withSnakeCaseMemberNames.withDefaults

  def wireName(name: String): String = renaming.snakeCase(name)

  def omitWhenAbsent[A](codec: Codec.AsObject[A], fields: A => List[(String, Boolean)]): Codec.AsObject[A] =
    Codec.AsObject.from(
      codec,
      Encoder.AsObject.instance(value =>
        fields(value).foldLeft(codec.encodeObject(value)) { case (json, (name, absent)) =>
          if absent then json.remove(name) else json
        }
      )
    )
}
