// Examples of the cloner in typical tasks, built and tested with every build, so they keep working: snapshots and
// undo, a new entity from a template, a graph with shared services, defensive copies from a cache. See README.md.

plugins {
    id("java-conventions")
}

description = "Examples of the cloner, not published"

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
