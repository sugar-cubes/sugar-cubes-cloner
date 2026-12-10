plugins {
    id("java-conventions")
    id("platform-layer")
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

// the multi-release jar loads the next layer from JDK 16 on
platformLayer {
    nextLayerJdk.set(16)
}
