plugins {
    id("java-conventions")
    id("platform-layer")
    id("optional-dependencies")
    id("checkstyle-conventions")
    id("pmd-conventions")
    id("errorprone-conventions")
    id("coverage")
    id("stress-tests")
    id("build-utils")
}

// the packages are described by package-info.java of the base module jdk8
checkstyle {
    configProperties["javadocPackageSeverity"] = "ignore"
}

dependencies {

    implementation(project(":jdk8"))
    implementation(project(":jdk9"))
    implementation(project(":jdk15"))
    implementation(project(":jdk16"))

    testImplementation(testFixtures(project(":jdk8")))
    testImplementation(libs.asm)
    testImplementation(libs.archunit)

}

tasks.withType<Test>().configureEach {
    // AWT and Swing of JdkZooTest without a display; downcall handles without the warning on restricted methods
    systemProperty("java.awt.headless", "true")
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

java {
    toolchain {
        // the ClassFile API is final since JDK 24
        languageVersion.set(JavaLanguageVersion.of(24))
    }
}
