organization := "io.github.gitbucket"
name := "gitbucket-gist-plugin"
version := "4.27.0"
scalaVersion := "2.13.18"
gitbucketVersion := "4.49.0"

scalacOptions := Seq("-deprecation", "-feature", "-language:postfixOps")
Compile / javacOptions ++= Seq("-target", "11", "-source", "11")

libraryDependencies += "org.scalatest" %% "scalatest-funsuite" % "3.2.20" % Test

// Tests use their own GitBucket home (repositories, gists, H2 database) under target/
Test / fork := true
Test / javaOptions += s"-Dgitbucket.home=${(target.value / "test-gitbucket-home").getAbsolutePath}"
