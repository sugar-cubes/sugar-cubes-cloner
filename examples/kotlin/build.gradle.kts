// An example of the cloner with data classes of Kotlin, built and tested with every build, so it keeps working. See
// ../README.md.

plugins {
    id("java-conventions")
    alias(libs.plugins.kotlin2.jvm)
}

description = "An example of the cloner with Kotlin, not published"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

dependencies {
    // the multi-release jar, as users get it: io.github.sugar-cubes:sugar-cubes-cloner
    implementation(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
}
