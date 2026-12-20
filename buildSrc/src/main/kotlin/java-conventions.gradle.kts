import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.kotlin.dsl.withType

plugins {
    id("java")
}

repositories {
    mavenCentral()
}

dependencies {
    "testImplementation"(platform(catalogLibrary("junit-bom")))
    "testImplementation"(catalogLibrary("junit-jupiter"))
    // Gradle 9 does not provide the launcher
    "testRuntimeOnly"(catalogLibrary("junit-platform-launcher"))
}

tasks.withType<JavaCompile> {
    options.encoding = "utf-8"
}

// the version and the commit in the manifests and in the descriptor of the Maven plugin change with every commit, the
// classes do not: the tests with the jars on their classpath are taken from the build cache; the functional tests of
// the Maven plugin have the version as their input
normalization {
    runtimeClasspath {
        ignore("META-INF/maven/plugin.xml")
        metaInf {
            ignoreAttribute("Implementation-Version")
            ignoreAttribute("Implementation-Build")
        }
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    maxHeapSize = "1g"
}

// tests on another JDK: -PtestJdk=21, another vendor: -PtestJdkVendor=ibm (IBM Semeru, OpenJ9)
val testJdk = (findProperty("testJdk") as String?)?.toInt()
val testJdkVendor = findProperty("testJdkVendor") as String?

if (testJdk != null) {
    tasks.withType<Test>().configureEach {
        javaLauncher.set(javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(testJdk))
            if (testJdkVendor != null) {
                vendor.set(if (testJdkVendor.equals("ibm", true)) JvmVendorSpec.IBM else JvmVendorSpec.matching(testJdkVendor))
            }
        })
    }
}

// the exact build of the JVM of the tests is an input: the toolchain gives only its language version, so the results of
// one early access build were reused for the next one, up to date or from the build cache
tasks.withType<Test>().configureEach {
    inputs.property("jvmVersion", javaLauncher.map { it.metadata.javaRuntimeVersion })
}

// a JVM older than the test classes cannot load them, e.g. -PtestJdk=11 and the tests compiled for JDK 17: skipped
val testClassesJdk = tasks.named<JavaCompile>("compileTestJava").flatMap { task ->
    task.options.release.orElse(task.javaCompiler.map { it.metadata.languageVersion.asInt() })
}

tasks.withType<Test>().configureEach {
    val launcherJdk = javaLauncher.map { it.metadata.languageVersion.asInt() }
    onlyIf("the test classes need a newer JDK than the JVM of the tests") {
        launcherJdk.get() >= testClassesJdk.get()
    }
}

// options of the JVM of the tests, separated by spaces: -PtestJvmArgs="--illegal-final-field-mutation=deny"
val testJvmArgs = (findProperty("testJvmArgs") as String?)?.split(" ")?.filter { it.isNotBlank() }

if (testJvmArgs != null) {
    tasks.withType<Test>().configureEach {
        jvmArgs(testJvmArgs)
    }
}

tasks.withType<Javadoc> {
    enabled = false
}
