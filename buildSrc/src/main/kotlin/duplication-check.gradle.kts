// The copy-paste detector of PMD over the main sources of all modules, so it finds copies between modules too:
// ./gradlew cpdCheck, a part of check; the report is build/reports/cpd/cpd.txt.

plugins {
    id("base")
}

val cpd = configurations.create("cpd") {
    isCanBeConsumed = false
}

dependencies {
    cpd("net.sourceforge.pmd:pmd-cli:${catalogVersion("pmd")}")
    cpd("net.sourceforge.pmd:pmd-java:${catalogVersion("pmd")}")
}

val cpdSources = listOf("jdk8", "jdk9", "jdk15", "jdk16", "jdk24", "sugar-cubes-cloner-tools")
    .map { layout.projectDirectory.dir("$it/src/main/java") }

val cpdCheck = tasks.register<JavaExec>("cpdCheck") {
    group = "verification"
    description = "Finds duplicated code in the main sources of the modules."
    val report = layout.buildDirectory.file("reports/cpd/cpd.txt")
    inputs.files(cpdSources).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(report)
    classpath = cpd
    mainClass = "net.sourceforge.pmd.cli.PmdCli"
    args("cpd", "--language", "java", "--minimum-tokens", "100", "--format", "text",
        "--report-file", report.get().asFile.path)
    cpdSources.forEach { args("--dir", it.asFile.path) }
    isIgnoreExitValue = true
    doFirst { report.get().asFile.parentFile.mkdirs() }
    doLast {
        val text = report.get().asFile.readText()
        if (text.isNotBlank()) {
            logger.error(text)
            throw GradleException("Duplicated code, see ${report.get().asFile}")
        }
    }
}

tasks.named("check") {
    dependsOn(cpdCheck)
}
