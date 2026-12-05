plugins {
    id("java-conventions")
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
