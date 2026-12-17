package unfold.server

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

object GenerateOpenApi {
  def main(args: Array[String]): Unit = {
    val target = args.headOption.map(Paths.get(_)).getOrElse(Paths.get("server/target/openapi.json"))
    write(target)
  }

  private def write(target: Path): Unit = {
    val parent = target.toAbsolutePath.getParent
    if parent != null then {
      val _ = Files.createDirectories(parent)
    }
    val json = OpenApiJson.render(ApiEndpoints.document)
    Files.writeString(target, json, StandardCharsets.UTF_8)
    println(s"Wrote $target")
  }
}
