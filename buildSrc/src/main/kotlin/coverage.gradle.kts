// Coverage of the tests by JaCoCo: every test task of the module records the execution data. The module gives the data,
// its main classes and sources to the report of the root project, see coverage-report.gradle.kts.

plugins {
    id("java-conventions")
    jacoco
}

jacoco {
    toolVersion = catalogVersion("jacoco")
}

// the execution data of all test tasks, also of those on other JDKs
val coverageData = tasks.register<Sync>("coverageData") {
    description = "Collects the execution data of the tests for the coverage report."
    dependsOn(tasks.withType<Test>())
    from(provider { tasks.withType<Test>().map { it.extensions.getByType<JacocoTaskExtension>().destinationFile } })
    into(layout.buildDirectory.dir("coverage-data"))
}

fun coverageElements(name: String, kind: String, artifact: Any, builtBy: Any? = null) {
    configurations.create(name) {
        isCanBeConsumed = true
        isCanBeResolved = false
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.VERIFICATION))
            attribute(Coverage.KIND, kind)
        }
        outgoing.artifact(artifact) {
            if (builtBy != null) {
                builtBy(builtBy)
            }
        }
    }
}

coverageElements("coverageDataElements", Coverage.DATA, layout.buildDirectory.dir("coverage-data"), coverageData)
coverageElements("coverageClassesElements", Coverage.CLASSES, tasks.compileJava.flatMap { it.destinationDirectory })
coverageElements("coverageSourcesElements", Coverage.SOURCES, layout.projectDirectory.dir("src/main/java"))
