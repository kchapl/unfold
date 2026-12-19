import sbtassembly.AssemblyPlugin
import sbtassembly.MergeStrategy
import sbtassembly.PathList

ThisBuild / scalaVersion := "3.9.0"
ThisBuild / organization := "unfold"
ThisBuild / version      := "0.1.0-SNAPSHOT"

val sttpVersion         = "4.1.6"
val osLibVersion        = "0.11.10"
val munitVersion        = "1.3.6"
val tapirVersion        = "1.14.3"
val oxVersion           = "1.1.3"
val chimpVersion        = "0.6.0"
val scalikejdbcVersion  = "4.3.5"
val hikariVersion       = "7.1.0"
val postgresVersion     = "42.7.15"
val flywayVersion       = "13.14.0"
val circeVersion        = "0.14.17"
val openapiCirceVersion = "0.12.1"
val laminarVersion      = "17.2.1"
val waypointVersion     = "9.0.0"
val scalajsDomVersion   = "2.8.1"

val commonSettings = Seq(
  scalacOptions ++= Seq("-deprecation", "-feature", "-unchecked", "-no-indent")
)

lazy val shared = crossProject(JVMPlatform, JSPlatform)
  .crossType(CrossType.Pure)
  .in(file("shared"))
  .settings(
    commonSettings,
    name := "unfold-shared",
    libraryDependencies ++= Seq(
      "io.circe"      %%% "circe-core"    % circeVersion,
      "io.circe"      %%% "circe-generic" % circeVersion,
      "io.circe"      %%% "circe-parser"  % circeVersion,
      "org.scalameta" %%% "munit"         % munitVersion % Test
    )
  )

lazy val web = project
  .in(file("web"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(shared.js)
  .settings(
    commonSettings,
    name                            := "unfold-web",
    scalaJSUseMainModuleInitializer := true,
    libraryDependencies ++= Seq(
      "com.raquo"                     %%% "laminar"       % laminarVersion,
      "com.raquo"                     %%% "waypoint"      % waypointVersion,
      "com.softwaremill.sttp.client4" %%% "core"          % sttpVersion,
      "io.circe"                      %%% "circe-core"    % circeVersion,
      "io.circe"                      %%% "circe-generic" % circeVersion,
      "io.circe"                      %%% "circe-parser"  % circeVersion,
      "org.scala-js"                  %%% "scalajs-dom"   % scalajsDomVersion,
      "org.scalameta"                 %%% "munit"         % munitVersion % Test
    )
  )

lazy val server = project
  .in(file("server"))
  .enablePlugins(AssemblyPlugin)
  .dependsOn(shared.jvm)
  .settings(
    commonSettings,
    name                       := "unfold-server",
    Compile / mainClass        := Some("unfold.server.Main"),
    assembly / mainClass       := Some("unfold.server.Main"),
    assembly / assemblyJarName := "unfold-server.jar",
    libraryDependencies ++= Seq(
      "com.lihaoyi"                   %% "os-lib"                     % osLibVersion,
      "com.softwaremill.sttp.client4" %% "core"                       % sttpVersion,
      "com.softwaremill.sttp.tapir"   %% "tapir-core"                 % tapirVersion,
      "com.softwaremill.sttp.tapir"   %% "tapir-netty-server-sync"    % tapirVersion,
      "com.softwaremill.sttp.tapir"   %% "tapir-json-circe"           % tapirVersion,
      "com.softwaremill.sttp.tapir"   %% "tapir-openapi-docs"         % tapirVersion,
      "com.softwaremill.sttp.apispec" %% "openapi-circe"              % openapiCirceVersion,
      "io.circe"                      %% "circe-core"                 % circeVersion,
      "io.circe"                      %% "circe-generic"              % circeVersion,
      "io.circe"                      %% "circe-parser"               % circeVersion,
      "com.softwaremill.ox"           %% "core"                       % oxVersion,
      "org.scalikejdbc"               %% "scalikejdbc"                % scalikejdbcVersion,
      "com.zaxxer"                     % "HikariCP"                   % hikariVersion,
      "org.postgresql"                 % "postgresql"                 % postgresVersion,
      "org.flywaydb"                   % "flyway-core"                % flywayVersion,
      "org.flywaydb"                   % "flyway-database-postgresql" % flywayVersion,
      "org.scalameta"                 %% "munit"                      % munitVersion % Test
    ),
    Compile / resourceGenerators += Def.task {
      val _         = (web / Compile / fullLinkJS).value
      val outputDir = (web / Compile / fullLinkJS / scalaJSLinkerOutputDirectory).value
      val targetDir = (Compile / resourceManaged).value / "public" / "assets"
      IO.delete(targetDir)
      IO.copyDirectory(outputDir, targetDir)
      (targetDir ** "*").get.filter(_.isFile).toSeq
    }.taskValue,
    assembly / assemblyMergeStrategy := {
      case PathList("META-INF", "MANIFEST.MF") => MergeStrategy.discard
      case PathList("META-INF", xs @ _*)
          if xs.lastOption.exists(f => f.endsWith(".SF") || f.endsWith(".DSA") || f.endsWith(".RSA")) =>
        MergeStrategy.discard
      case PathList("META-INF", "services", _*) => MergeStrategy.concat
      case PathList("META-INF", "versions", _*) => MergeStrategy.first
      case "module-info.class"                  => MergeStrategy.discard
      case x if x.endsWith("module-info.class") => MergeStrategy.discard
      case _                                    => MergeStrategy.first
    }
  )

lazy val mcp = project
  .in(file("mcp"))
  .dependsOn(shared.jvm)
  .settings(
    commonSettings,
    name := "unfold-mcp",
    libraryDependencies ++= Seq(
      "com.softwaremill.chimp"      %% "chimp-server"            % chimpVersion,
      "com.softwaremill.sttp.tapir" %% "tapir-core"              % tapirVersion,
      "com.softwaremill.sttp.tapir" %% "tapir-netty-server-sync" % tapirVersion,
      "com.softwaremill.sttp.tapir" %% "tapir-json-circe"        % tapirVersion,
      "com.softwaremill.ox"         %% "core"                    % oxVersion,
      "io.circe"                    %% "circe-core"              % circeVersion,
      "io.circe"                    %% "circe-generic"           % circeVersion,
      "io.circe"                    %% "circe-parser"            % circeVersion,
      "org.scalameta"               %% "munit"                   % munitVersion % Test
    )
  )

val dependencyAudit = taskKey[Unit]("Check dependencies against ADR-0007.")
val generateOpenApi = taskKey[Unit]("Generate OpenAPI JSON from the Tapir endpoint definitions.")
val openApiOutput   = settingKey[String]("Output path for the generated OpenAPI JSON.")

lazy val root = project
  .in(file("."))
  .aggregate(shared.jvm, shared.js, web, server, mcp)
  .settings(
    commonSettings,
    name            := "unfold",
    publish / skip  := true,
    openApiOutput   := ((server / Compile / target).value / "openapi.json").getAbsolutePath,
    generateOpenApi := Def
      .taskDyn(
        (server / Compile / runMain)
          .toTask(" unfold.server.GenerateOpenApi " + "\"" + openApiOutput.value + "\"")
      )
      .value,
    dependencyAudit := {
      val sharedJvmReport                  = (shared.jvm / update).value
      val sharedJsReport                   = (shared.js / update).value
      val webReport                        = (web / update).value
      val serverReport                     = (server / update).value
      val mcpReport                        = (mcp / update).value
      val modules: Seq[(String, ModuleID)] = Seq(
        "sharedJVM" -> sharedJvmReport,
        "sharedJS"  -> sharedJsReport,
        "web"       -> webReport,
        "server"    -> serverReport,
        "mcp"       -> mcpReport
      ).flatMap { case (label, report) =>
        report.configurations.flatMap(_.modules).map(m => (label, m.module))
      }.distinct

      val forbiddenEffects = modules.filter { case (_, m) =>
        val org  = m.organization.toLowerCase
        val name = m.name.toLowerCase
        org.startsWith("dev.zio") || org.startsWith("zio") || name.startsWith("zio") || name.startsWith("cats-effect")
      }
      val upickleArtifacts = modules.filter { case (_, m) =>
        val name = m.name.toLowerCase
        name.startsWith("upickle") || name.startsWith("ujson") || name.startsWith("upack") || name.startsWith("ugen")
      }
      val cats    = modules.filter { case (_, m) => m.name.toLowerCase.startsWith("cats-") }
      val badCats = cats.filterNot { case (_, m) =>
        val name = m.name.toLowerCase
        name.startsWith("cats-core") || name.startsWith("cats-kernel")
      }
      val circeModules =
        modules.collect { case (label, m) if m.name.toLowerCase.startsWith("circe-core") => label }.distinct
      val expectedCirce = Set("sharedJVM", "sharedJS", "web", "server", "mcp")
      val missingCirce  = expectedCirce -- circeModules.toSet

      val problems =
        forbiddenEffects.map { case (label, m) =>
          s"Forbidden effect artifact in $label: ${m.organization}:${m.name}:${m.revision}"
        } ++
          upickleArtifacts.map { case (label, m) =>
            s"Forbidden uPickle artifact in $label: ${m.organization}:${m.name}:${m.revision}"
          } ++
          badCats.map { case (label, m) =>
            s"Disallowed Cats artifact in $label: ${m.name} (only cats-core and cats-kernel are allowed)"
          }

      if (problems.nonEmpty) sys.error("Dependency audit failed:\n" + problems.mkString("\n"))
      if (missingCirce.nonEmpty) {
        sys.error(s"Dependency audit failed: Circe is missing from ${missingCirce.toList.sorted.mkString(", ")}")
      }

      println(s"Dependency audit passed (${modules.map(_._2.name).distinct.size} distinct artifacts).")
      println(s"cats artifacts: ${cats.map(_._2.name).distinct.sorted.mkString(", ")}")
      println("No uPickle, ZIO, or Cats Effect artifacts. Circe is present in every module.")
    }
  )

addCommandAlias("serve", ";server/run")
addCommandAlias("ci", ";dependencyAudit;generateOpenApi;test;server/assembly")
