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
