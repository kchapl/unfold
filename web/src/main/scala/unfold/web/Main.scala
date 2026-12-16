package unfold.web

import com.raquo.laminar.api.L.*
import org.scalajs.dom
import unfold.shared.AppInfo

object Main:
  def main(args: Array[String]): Unit =
    val container = dom.document.getElementById("app")
    if container != null then
      val _ = render(
        container,
        div(
          h1(AppInfo.name),
          p(AppInfo.tagline)
        )
      )
