plugins {
    id("java-conventions")
    id("optional-dependencies")
    id("checkstyle-conventions")
    id("pmd-conventions")
    id("errorprone-conventions")
    id("coverage")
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
    testImplementation(libs.hamcrest)

}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(15))
    }
}
