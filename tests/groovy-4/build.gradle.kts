plugins {
    id("language-tests")
    groovy
}

description = "Tests of the cloner with classes of Groovy 4, not published"

sourceSets.test {
    groovy {
        srcDir("../groovy/src/test/groovy")
    }
}

dependencies {
    testImplementation(libs.groovy4)
}

tasks.withType<GroovyCompile>().configureEach {
    sourceCompatibility = "1.8"
    targetCompatibility = "1.8"
}
