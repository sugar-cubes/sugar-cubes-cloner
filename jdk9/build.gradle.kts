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
    testImplementation(libs.slf4j.api)

    jmh(libs.kryo)
    jmh(libs.cloning)
    jmh(libs.fory)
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

// ./gradlew :jdk9:jmh runs the benchmarks of src/jmh on JDK 25 (MechanismsBenchmark needs JDK 21+ for
// --enable-native-access), -PjmhJdk=21 on another JDK; --jmhArgs passes options to JMH, e.g.
// --jmhArgs="ClonersBenchmark -p sample=orders" runs one benchmark with one sample (the plugin keeps the last -p only);
// the results are in build/results/jmh
val jmhJdk = providers.gradleProperty("jmhJdk").orElse("25")

jmh {
    jvmArgs.addAll(utils.modulesJvmArgs("--add-opens"))
}

// on the task: the plugin sets the toolchain of the module on the task, the launcher of the extension does not reach it
tasks.named<me.champeau.jmh.JMHTask>("jmh") {
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(jmhJdk.map { JavaLanguageVersion.of(it.toInt()) }) })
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

// the multi-release jar loads the next layer from JDK 15 on
platformLayer {
    nextLayerJdk.set(15)
}
