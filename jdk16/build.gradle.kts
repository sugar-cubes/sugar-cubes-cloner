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

    testImplementation(testFixtures(project(":jdk8")))
    testImplementation(libs.hamcrest)

    testImplementation(libs.bundles.easy.random)
    testImplementation(libs.asm)
    // the migration from the library cloning (com.rits.cloning), see docs/src/markdown/migration.md
    testImplementation(libs.cloning.java11)


}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(16))
    }
}

// cloning must work without any --add-opens option
val noOpensCheck = tasks.register<JavaExec>("noOpensCheck") {
    description = "Clones common JDK types and own classes on JDK 17 without --add-opens."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("io.github.sugarcubes.cloner.check.NoOpensCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
}

tasks.named("check") {
    dependsOn(noOpensCheck)
}

// module opening and field access mechanisms, tested on JDK 17 without any --add-opens option
val moduleOpeningTest = sourceSets.create("moduleOpeningTest") {
    val main = sourceSets.main.get()
    // own classes first: they replace the version-specific aliases of the dependencies
    compileClasspath = main.output + configurations[compileClasspathConfigurationName]
    runtimeClasspath = output + main.output + configurations[runtimeClasspathConfigurationName]
}

configurations[moduleOpeningTest.implementationConfigurationName].extendsFrom(configurations.implementation.get())

// the cloner jar with the agent manifest
val agent = configurations.create("agent") {
    isTransitive = false
}

dependencies {
    agent(project(":jdk8"))
    "moduleOpeningTestImplementation"(platform(libs.junit.bom))
    "moduleOpeningTestImplementation"(libs.junit.jupiter)
    "moduleOpeningTestRuntimeOnly"(libs.junit.platform.launcher)
    "moduleOpeningTestImplementation"(libs.narcissus)
}

fun Test.moduleOpeningTest() {
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = moduleOpeningTest.output.classesDirs
    classpath = moduleOpeningTest.runtimeClasspath
    // JDK 17 unless -PtestJdk is given, see java-conventions
    if (findProperty("testJdk") == null) {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
    }
    // build-utils adds --add-opens to every test task
    jvmArgs = listOf()
    // module opening is global: a fresh JVM for every test class
    setForkEvery(1)
}

val noOpensTest = tasks.register<Test>("noOpensTest") {
    description = "Tests module opening mechanisms on JDK 17 without --add-opens."
    moduleOpeningTest()
    filter.excludeTestsMatching("*.AgentTest")
    filter.excludeTestsMatching("*.ChildLoaderCopierTest")
    filter.excludeTestsMatching("*.RestrictedJvmTest")
    filter.excludeTestsMatching("*.FinalFieldMutationTest")
}

// ASM, which generates copiers on JDK 17: the other tests without opened packages check that nothing is generated
val asmRuntime = configurations.create("asmRuntime") {
    isCanBeConsumed = false
}

dependencies {
    asmRuntime(libs.asm)
}

val childLoaderTest = tasks.register<Test>("childLoaderTest") {
    description = "Tests generated copiers of the classes of another class loader on JDK 17 without --add-opens."
    moduleOpeningTest()
    classpath += asmRuntime
    filter.includeTestsMatching("*.ChildLoaderCopierTest")
}

fun Test.withAgent() {
    inputs.files(agent).withPropertyName("agent").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${agent.singleFile}") })
}

val agentTest = tasks.register<Test>("agentTest") {
    description = "Tests module opening by the cloner agent on JDK 17 without --add-opens."
    moduleOpeningTest()
    filter.includeTestsMatching("*.AgentTest")
    withAgent()
}

fun Test.restrictedJvmTest(expectedOpening: String, vararg denials: String) {
    moduleOpeningTest()
    // the JVM options denying the mechanisms appeared in JDK 23 and 24
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    filter.includeTestsMatching("*.RestrictedJvmTest")
    systemProperty("expectedOpening", expectedOpening)
    systemProperty("expectedFieldAccess", "REFLECTION")
    jvmArgs(denials.toList())
}

val unsafeDeniedTest = tasks.register<Test>("unsafeDeniedTest") {
    description = "Tests the default toolset on JDK 25 which denies Unsafe memory access."
    restrictedJvmTest("NARCISSUS", "--sun-misc-unsafe-memory-access=deny")
}

val unsafeAndNativeDeniedTest = tasks.register<Test>("unsafeAndNativeDeniedTest") {
    description = "Tests the default toolset on JDK 25 which denies Unsafe memory access and native access."
    restrictedJvmTest("NONE", "--sun-misc-unsafe-memory-access=deny", "--illegal-native-access=deny")
}

fun Test.finalMutationDeniedTest(vararg options: String) {
    moduleOpeningTest()
    // JEP 500 appeared in JDK 26
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(27)) })
    filter.includeTestsMatching("*.FinalFieldMutationTest")
    jvmArgs(listOf("--illegal-final-field-mutation=deny") + options)
}

val finalMutationDeniedTest = tasks.register<Test>("finalMutationDeniedTest") {
    description = "Tests the cloner on JDK 27 which denies the mutation of final fields."
    finalMutationDeniedTest()
}

fun Test.restrictedJvmWithAgentTest(vararg denials: String) {
    restrictedJvmTest("INSTRUMENTATION", *denials)
    // the trusted lookup, which the agent opens
    systemProperty("expectedFieldAccess", "REFLECTION, VAR_HANDLE")
    // since JDK 26 reflection does not write the final fields of the packages opened by the agent
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(27)) })
    withAgent()
}

val unsafeDeniedWithAgentTest = tasks.register<Test>("unsafeDeniedWithAgentTest") {
    description = "Tests the default toolset with the agent on JDK 27 which denies Unsafe memory access."
    restrictedJvmWithAgentTest("--sun-misc-unsafe-memory-access=deny")
}

val allDeniedWithAgentTest = tasks.register<Test>("allDeniedWithAgentTest") {
    description = "Tests the default toolset with the agent on JDK 27 which denies all it can deny."
    restrictedJvmWithAgentTest("--sun-misc-unsafe-memory-access=deny", "--illegal-native-access=deny",
        "--illegal-final-field-mutation=deny")
}

val varHandleTest = tasks.register<Test>("varHandleTest") {
    description = "Tests the default toolset on JDK 27 which denies Unsafe memory access and the mutation of final " +
        "fields, with the package of the trusted lookup opened."
    finalMutationDeniedTest("--sun-misc-unsafe-memory-access=deny", "--add-opens",
        "java.base/java.lang.invoke=ALL-UNNAMED")
}

val unsafeAndFinalMutationDeniedTest = tasks.register<Test>("unsafeAndFinalMutationDeniedTest") {
    description = "Tests the cloner on JDK 27 which denies Unsafe memory access and the mutation of final fields, " +
        "enabled for the cloner."
    finalMutationDeniedTest("--sun-misc-unsafe-memory-access=deny", "--enable-final-field-mutation=ALL-UNNAMED")
}

tasks.named("check") {
    dependsOn(noOpensTest, childLoaderTest, agentTest, unsafeDeniedTest, unsafeAndNativeDeniedTest, finalMutationDeniedTest,
        unsafeAndFinalMutationDeniedTest, unsafeDeniedWithAgentTest, allDeniedWithAgentTest, varHandleTest)
}

// the multi-release jar loads the next layer from JDK 24 on
platformLayer {
    nextLayerJdk.set(24)
}
