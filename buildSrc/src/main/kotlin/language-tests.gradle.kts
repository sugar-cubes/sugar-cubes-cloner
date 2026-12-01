// A module in tests/: tests of the cloner and its build tools with the classes of a version of a JVM language, not
// published. The sources shared by the versions of a language are in tests/<language>.

plugins {
    id("java-conventions")
}

val languageTests = extensions.create<LanguageTestsExtension>("languageTests")
languageTests.minimumJdk.convention(8)

dependencies {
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
