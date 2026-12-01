plugins {
    id("language-tests")
    groovy
}

description = "Tests of the cloner with classes of Groovy 5, which needs JDK 11, not published"

languageTests {
    minimumJdk.set(11)
}

sourceSets.test {
    groovy {
        srcDir("../groovy/src/test/groovy")
    }
}

dependencies {
    testImplementation(libs.groovy5)
}

tasks.withType<GroovyCompile>().configureEach {
    sourceCompatibility = "11"
    targetCompatibility = "11"
}
