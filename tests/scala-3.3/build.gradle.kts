plugins {
    id("language-tests")
    scala
}

description = "Tests of the cloner with classes of Scala 3.3 LTS, not published"

sourceSets.test {
    scala {
        srcDir("../scala/src/test/scala")
        srcDir("../scala-3/src/test/scala")
    }
}

dependencies {
    testImplementation(libs.scala3.lts.library)
}

tasks.withType<ScalaCompile>().configureEach {
    scalaCompileOptions.additionalParameters = listOf("-release", "8")
}
