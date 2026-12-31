// Tests of the cloner agent which adds copy constructors to classes when they are loaded: the multi-release jar of the
// cloner as the agent, the engine ASM on JDK 8, the ClassFile API on JDK 25, the ASM of the class loader on JDK 17. Also
// a copy of the cloner in the class loader of an application, which opens packages by the agent, on JDK 27.

import java.time.Duration

plugins {
    id("java-conventions")
}

description = "Tests of the cloner agent, which adds copy constructors when classes are loaded, not published"

// the multi-release jar, as users get it, also the agent
val clonerJar = configurations.create("clonerJar") {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

// classes which a class loader of a test loads, not on the classpath
val loaderSamples = sourceSets.create("loaderSamples")

// ASM for the class loader of the samples
val asm = configurations.create("asm") {
    isCanBeConsumed = false
}

dependencies {
    clonerJar(project(":sugar-cubes-cloner"))
    testImplementation(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    testRuntimeOnly(libs.asm)
    asm(libs.asm)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

// the agent works on JDK 8
tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
}

fun Test.withAgent() {
    inputs.files(clonerJar).withPropertyName("agent").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${clonerJar.singleFile}") })
}

fun Test.agentTest(jdk: Int, withAsm: Boolean) {
    group = "verification"
    useJUnitPlatform()
    // a deadlock in the class loading does not let the JVM exit
    timeout.set(Duration.ofMinutes(5))
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = if (withAsm) sourceSets.test.get().runtimeClasspath
        else sourceSets.test.get().runtimeClasspath.filter { !it.name.startsWith("asm-") }
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(jdk)) })
    withAgent()
    systemProperty("engine", if (withAsm) "asm" else "jvm")
}

tasks.named<Test>("test") {
    description = "Tests the agent on JDK 8, where it changes classes by ASM."
    agentTest(8, true)
    filter.excludeTestsMatching("*.LoaderAsmTest")
    filter.excludeTestsMatching("*.ChildFirstLoaderTest")
}

val classFileTest = tasks.register<Test>("classFileTest") {
    description = "Tests the agent on JDK 25 without ASM, where it changes classes by the ClassFile API of the JVM."
    agentTest(25, false)
    filter.excludeTestsMatching("*.LoaderAsmTest")
    filter.excludeTestsMatching("*.ChildFirstLoaderTest")
}

val loaderAsmTest = tasks.register<Test>("loaderAsmTest") {
    description = "Tests the agent on JDK 17 for classes of a class loader which sees ASM, unlike the cloner."
    agentTest(17, false)
    filter.includeTestsMatching("*.LoaderAsmTest")
    val samples = loaderSamples.output
    inputs.files(samples, asm).withPropertyName("loaderClasspath")
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dloader.classpath=" + (samples.files + asm.files).joinToString(File.pathSeparator))
    })
}

// the JVM denies what hides the lack of the agent
fun Test.childFirstLoaderTest(started: Boolean) {
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(27)) })
    filter.includeTestsMatching("*.ChildFirstLoaderTest")
    systemProperty("withAgent", started)
    // build-utils adds --add-opens to every test task
    jvmArgs = listOf("--sun-misc-unsafe-memory-access=deny", "--illegal-final-field-mutation=deny")
    if (started) {
        withAgent()
    }
}

val childFirstLoaderTest = tasks.register<Test>("childFirstLoaderTest") {
    description = "Tests on JDK 27 that the cloner of a child-first class loader uses the agent of the system one."
    childFirstLoaderTest(true)
}

val childFirstLoaderWithoutAgentTest = tasks.register<Test>("childFirstLoaderWithoutAgentTest") {
    description = "Tests the cloner of a child-first class loader on JDK 27 started without the agent."
    childFirstLoaderTest(false)
}

tasks.named("check") {
    dependsOn(classFileTest, loaderAsmTest, childFirstLoaderTest, childFirstLoaderWithoutAgentTest)
}
