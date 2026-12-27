name := """productservice"""
organization := "com.example"

version := "1.0-SNAPSHOT"

lazy val root = (project in file(".")).enablePlugins(PlayJava)

PlayKeys.devSettings += "play.server.http.port" -> "9001"

scalaVersion := "2.13.18"

libraryDependencies ++= Seq(
  guice,
  javaJdbc,
  "com.microsoft.sqlserver" % "mssql-jdbc" % "12.6.1.jre11",
  "com.auth0" % "java-jwt" % "4.4.0"
)
