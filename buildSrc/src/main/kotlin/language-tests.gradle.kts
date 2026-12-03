// A module in tests/: tests of the cloner and its build tools with the classes of a version of a JVM language, not
// published. The sources shared by the versions of a language are in tests/<language>. The tests run also with the
// cloner agent, which gives the classes of the tests copy constructors when they are loaded: by ASM on JDK 17, by the
// ClassFile API on JDK 25; tests/language-agent checks that the agent changes the classes which the build tools change.

plugins {
    id("java-conventions")
}

val languageTests = extensions.create<LanguageTestsExtension>("languageTests")
languageTests.minimumJdk.convention(8)

// the multi-release jar, as users get it, also the agent
val clonerJar = configurations.create("clonerJar") {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

sourceSets.named("test") {
    java.srcDir(rootProject.file("tests/language-agent/src/test/java"))
    resources.srcDir(rootProject.file("tests/language-agent/src/test/resources"))
}

dependencies {
    "clonerJar"(project(":sugar-cubes-cloner"))
    // the multi-release jar, as users get it
    "testImplementation"(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    // the rules of the build tools are compared with the rules of the cloner
    "testImplementation"(project(":sugar-cubes-cloner-tools"))
    // generated copiers on JDK 17
    "testImplementation"(catalogLibrary("asm"))
}

java {
    // the compilers run on JDK 17, the classes target the oldest JDK of the language version
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

tasks.named<Test>("test") {
    val testJdk = (findProperty("testJdk") as String?)?.toInt()
    val minimumJdk = languageTests.minimumJdk
    onlyIf("the classes need a newer JDK than -PtestJdk") { testJdk == null || testJdk >= minimumJdk.get() }
}

fun Test.agentTest(jdk: Int) {
    group = "verification"
    useJUnitPlatform()
    maxHeapSize = "1g"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(jdk)) })
    val agent: FileCollection = clonerJar
    inputs.files(agent).withPropertyName("agent").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${agent.singleFile}") })
    systemProperty("cloner.agent", "true")
}

val agentTest = tasks.register<Test>("agentTest") {
    description = "Runs the tests with the cloner agent on JDK 17, which changes the classes by ASM."
    agentTest(17)
}

val agentClassFileTest = tasks.register<Test>("agentClassFileTest") {
    description = "Runs the tests with the cloner agent on JDK 25, which changes the classes by the ClassFile API."
    agentTest(25)
}

tasks.named("check") {
    dependsOn(agentTest, agentClassFileTest)
}
