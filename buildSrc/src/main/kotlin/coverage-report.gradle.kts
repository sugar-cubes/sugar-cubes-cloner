// Coverage report of the tests by JaCoCo, applied to the root project: the execution data of all test tasks of the
// modules of the cloner (coverage.gradle.kts) against the classes of each module. A report per module, as the modules
// for different JDKs have classes with the same name (JdkPlatformImpl); JaCoCo warns that the execution data of
// JdkPlatformImpl does not match, the data of the classes of the other modules.
//
// coverageReport   runs the tests and writes build/reports/coverage: index.html of every module and summary.md with
//                  the covered lines and branches of the modules

plugins {
    base
    jacoco
}

jacoco {
    toolVersion = catalogVersion("jacoco")
}

val coverageModules = listOf("jdk8", "jdk9", "jdk15", "jdk16", "jdk24")

fun coverageConfiguration(name: String, kind: String) = configurations.create(name) {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.VERIFICATION))
        attribute(Coverage.KIND, kind)
    }
}

val coverageData = coverageConfiguration("coverageData", Coverage.DATA)
val coverageClasses = coverageConfiguration("coverageClasses", Coverage.CLASSES)
val coverageSources = coverageConfiguration("coverageSources", Coverage.SOURCES)

dependencies {
    coverageModules.forEach {
        coverageData(project(":$it"))
        coverageClasses(project(":$it"))
        coverageSources(project(":$it"))
    }
}

/**
 * Returns the files of the configuration which come from the module.
 */
fun Configuration.of(module: String): FileCollection = incoming.artifactView {
    componentFilter { it is ProjectComponentIdentifier && it.projectPath == ":$module" }
}.files

val reportsDirectory = layout.buildDirectory.dir("reports/coverage")

val moduleReports = coverageModules.map { module ->
    tasks.register<JacocoReport>("${module}CoverageReport") {
        description = "Writes the coverage of the classes of $module by all tests."
        executionData(coverageData.incoming.files.asFileTree.matching { include("*.exec") })
        classDirectories.from(coverageClasses.of(module))
        sourceDirectories.from(coverageSources.of(module))
        reports {
            html.required = true
            html.outputLocation = reportsDirectory.map { it.dir(module) }
            csv.required = true
            csv.outputLocation = reportsDirectory.map { it.file("$module.csv") }
            xml.required = false
        }
    }
}

/**
 * Sums the covered lines and branches of the CSV reports of JaCoCo, a report per module named after it.
 */
abstract class CoverageSummary : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val reports: ConfigurableFileCollection

    @get:OutputFile
    abstract val summary: RegularFileProperty

    @TaskAction
    fun summarize() {
        val rows = reports.files.sortedBy { it.name }.map { report ->
            // GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,LINE_MISSED,
            // LINE_COVERED,...
            val counters = LongArray(4)
            report.readLines().drop(1).filter { it.isNotBlank() }.forEach { line ->
                val columns = line.split(",")
                for (k in 0..3) {
                    counters[k] += columns[5 + k].toLong()
                }
            }
            report.nameWithoutExtension to counters
        }
        val total = LongArray(4)
        rows.forEach { (_, counters) -> counters.forEachIndexed { k, value -> total[k] += value } }
        fun percent(missed: Long, covered: Long) =
            if (missed + covered == 0L) "-" else String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * covered / (missed + covered))
        fun row(name: String, c: LongArray) =
            "| $name | ${percent(c[2], c[3])} | ${c[3]} of ${c[2] + c[3]} | ${percent(c[0], c[1])} | ${c[1]} of ${c[0] + c[1]} |"
        val text = (listOf(
            "| Module | Lines | | Branches | |",
            "|---|---:|---:|---:|---:|",
        ) + rows.map { (name, counters) -> row(name, counters) } + row("**total**", total)).joinToString("\n", postfix = "\n")
        summary.get().asFile.writeText(text)
        logger.lifecycle(text)
    }

}

tasks.register<CoverageSummary>("coverageReport") {
    group = "verification"
    description = "Writes the coverage of the classes of the cloner by the tests into build/reports/coverage."
    reports.from(moduleReports.map { report -> report.map { it.reports.csv.outputLocation.get() } })
    summary = reportsDirectory.map { it.file("summary.md") }
}
