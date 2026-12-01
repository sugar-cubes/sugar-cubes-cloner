plugins {
    id("language-tests")
    scala
}

description = "Tests of the cloner with classes of Scala 3.10, which needs JDK 17, not published"

languageTests {
    minimumJdk.set(17)
}

sourceSets.test {
    scala {
        srcDir("../scala/src/test/scala")
        srcDir("../scala-3/src/test/scala")
    }
}

dependencies {
    testImplementation(libs.scala3.library)
}

tasks.withType<ScalaCompile>().configureEach {
    scalaCompileOptions.additionalParameters = listOf("-release", "17")
}
