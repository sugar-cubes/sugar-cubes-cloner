plugins {
    id("java-conventions")
    id("optional-dependencies")
    id("checkstyle-conventions")
    id("build-utils")
}

// the packages are described by package-info.java of the base module jdk8
checkstyle {
    configProperties["javadocPackageSeverity"] = "ignore"
}

dependencies {

    implementation(project(":jdk8"))
    implementation(project(":jdk9"))

    testImplementation(testFixtures(project(":jdk8")))
    testImplementation("org.hamcrest:hamcrest:2.2")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.0")

}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(15))
    }
}
