plugins {
    id("java-conventions")
    id("platform-layer")
    id("optional-dependencies")
    id("checkstyle-conventions")
    id("pmd-conventions")
    id("errorprone-conventions")
    id("coverage")
    id("stress-tests")
    id("java-test-fixtures")
}

dependencies {

    testFixturesImplementation(libs.hamcrest)
    testFixturesImplementation(platform(libs.junit.bom))
    testFixturesImplementation(libs.junit.jupiter)

    testImplementation(libs.hamcrest)
    testImplementation(libs.asm)

}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
}

tasks.named<Jar>("jar") {
    manifest.attributes(
        mapOf(
            "Premain-Class" to "io.github.sugarcubes.cloner.agent.ClonerAgent",
            "Agent-Class" to "io.github.sugarcubes.cloner.agent.ClonerAgent",
        )
    )
}

// the multi-release jar loads the next layer from JDK 9 on
platformLayer {
    nextLayerJdk.set(9)
}

// the tests of the jar run on a newer JDK: the packages opened as for the tests of the newer layers (build-utils)
tasks.named<Test>("jarTest") {
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        if (javaLauncher.get().metadata.languageVersion.asInt() >= 9) openedPackagesArgs("--add-opens") else listOf()
    })
}
