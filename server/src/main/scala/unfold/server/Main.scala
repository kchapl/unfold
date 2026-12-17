package unfold.server

import sttp.tapir.*
import sttp.tapir.server.netty.sync.NettySyncServer
import unfold.shared.AppInfo

import java.nio.charset.StandardCharsets

object Main:
  private def resourceBytes(path: String): Option[Array[Byte]] =
    Option(getClass.getResourceAsStream(path)).map { in =>
      try in.readAllBytes()
      finally in.close()
    }

  private def resourceText(path: String): Option[String] =
    resourceBytes(path).map(bytes => String(bytes, StandardCharsets.UTF_8))

  private val indexHtml: String =
    resourceText("/public/index.html").getOrElse(
      s"""<!doctype html><html><head><title>${AppInfo.name}</title></head><body><div id="app"><h1>${AppInfo.name}</h1></div></body></html>"""
    )

  private val indexEndpoint =
    endpoint.get.in("").out(htmlBodyUtf8).handleSuccess(_ => indexHtml)

  private val javaScriptBody =
    stringBodyUtf8AnyFormat(Codec.string.format(CodecFormat.TextJavascript()))

  private val bundleEndpoint =
    endpoint.get
      .in("assets" / "main.js")
      .out(javaScriptBody)
      .handleSuccess { _ =>
        resourceText("/public/assets/main.js").getOrElse("")
      }

  private def stubsEnabled(environment: String): Boolean =
    environment.trim.toLowerCase == "development"

  private[server] def appEnvironment(env: Map[String, String]): String =
    env.getOrElse("APP_ENV", "production")

  private[server] def buildServer(host: String, port: Int, environment: String): NettySyncServer =
    val baseServer = NettySyncServer()
      .host(host)
      .port(port)
      .addEndpoint(indexEndpoint)
      .addEndpoint(bundleEndpoint)
    // Step 3 API stubs are placeholders; do not expose them in production.
    if stubsEnabled(environment) then baseServer.addEndpoints(ApiEndpoints.serverEndpoints)
    else baseServer

  def main(args: Array[String]): Unit =
    val host = sys.env.getOrElse("HOST", "127.0.0.1")
    val port = sys.env.get("PORT").flatMap(_.toIntOption).getOrElse(5055)
    val appEnv = appEnvironment(sys.env)
    buildServer(host, port, appEnv).startAndWait()
