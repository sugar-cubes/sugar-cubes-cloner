plugins {
    id("language-tests")
    groovy
}

description = "Tests of the cloner with classes of Groovy 6, which needs JDK 17, not published"

languageTests {
    minimumJdk.set(17)
}

sourceSets.test {
    groovy {
        srcDir("../groovy/src/test/groovy")
    }
}

dependencies {
    testImplementation(libs.groovy6)
}

tasks.withType<GroovyCompile>().configureEach {
    sourceCompatibility = "17"
    targetCompatibility = "17"
}
