plugins {
    id("language-tests")
    scala
}

description = "Tests of the cloner with classes of Scala 2.13, not published"

sourceSets.test {
    scala {
        srcDir("../scala/src/test/scala")
    }
}

dependencies {
    testImplementation(libs.scala2.library)
}

tasks.withType<ScalaCompile>().configureEach {
    scalaCompileOptions.additionalParameters = listOf("-release:8")
}
