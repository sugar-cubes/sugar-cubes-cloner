plugins {
    // downloads JDK toolchains (8, 9, 15, 16, 17) which are not installed locally
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// not the name of the published module sugar-cubes-cloner: project names must be unique for nmcp
rootProject.name = "sugar-cubes-cloner-root"

include("jdk8")
include("jdk9")
include("jdk9-module")
include("jdk15")
include("jdk16")
include("jdk24")
include("sugar-cubes-cloner")
include("sugar-cubes-cloner-tools")
include("docs")
include("examples")
include("examples:kotlin")
// tests with the classes of other JVM languages, one module per version of a language, see tests/
include("tests:kotlin-1.9")
include("tests:kotlin-2.4")
include("tests:scala-2.13")
include("tests:scala-3.3")
include("tests:scala-3.10")
include("tests:groovy-3")
include("tests:groovy-4")
include("tests:groovy-5")
include("tests:groovy-6")
include("tests:agent")
include("tests:module-path")
include("tests:sweeps")
