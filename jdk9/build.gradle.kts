plugins {
    id("java-conventions")
    id("optional-dependencies")
    id("checkstyle-conventions")
    id("stress-tests")
    id("build-utils")
    alias(libs.plugins.jmh)
}

// the packages are described by package-info.java of the base module jdk8
checkstyle {
    configProperties["javadocPackageSeverity"] = "ignore"
}

dependencies {

    implementation(project(":jdk8"))

    testImplementation(testFixtures(project(":jdk8")))
    testImplementation(libs.hamcrest)

    jmh(libs.kryo)
    jmh(libs.cloning)
    jmh(libs.asm)
    jmh(libs.narcissus)
    // the multi-release jar: benchmarks run the platform of the running JDK, not the one of this module
    jmh(project(":sugar-cubes-cloner"))

}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(9))
    }
}

jmh {
    jvmArgs.addAll(utils.modulesJvmArgs("--add-opens"))
}

tasks.named<Jar>("jmhJar") {
    manifest.attributes("Multi-Release" to true)
}

// identity hash codes of all objects are equal: lookups must compare the objects, not only the hash codes
val hashCollisionTest = tasks.register<Test>("hashCollisionTest") {
    description = "Runs IdentityHashCollisionTest with equal identity hash codes of all objects (HotSpot only)."
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter.includeTestsMatching("*.IdentityHashCollisionTest")
    jvmArgs("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2")
    systemProperty("cloner.test.hashCollisions", "true")
}

tasks.named("check") {
    dependsOn(hashCollisionTest)
}
