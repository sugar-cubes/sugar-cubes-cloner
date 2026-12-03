// Compatibility of the public API with the last release: japicmp compares the jar of the project with the jar of the
// last release from Maven Central and fails the check on a binary or source incompatible change of the API packages.
// A breaking change since the release, a commit marked by "!" or a "BREAKING CHANGE:" footer (Conventional Commits,
// see CONTRIBUTING.md), is reported without failing. The report is build/reports/japicmp/index.html.

plugins {
    id("java")
}

val apiCompatibility = extensions.create<ApiCompatibilityExtension>("apiCompatibility")

// the last release before the commit: on a tagged commit the previous one, the tagged one is not published yet
val baselineTag = providers.exec {
    workingDir = rootDir
    commandLine("git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "--exclude", "v*-*", "HEAD^")
    isIgnoreExitValue = true
}
val baseline =
    if (baselineTag.result.get().exitValue == 0) baselineTag.standardOutput.asText.get().trim() else null

val commitsSinceBaseline = providers.exec {
    workingDir = rootDir
    commandLine("git", "log", "--format=%B", "$baseline..HEAD")
    isIgnoreExitValue = true
}
val breaking = baseline != null && Regex("""(?m)^[a-z]+(\([^)]*\))?!:|^BREAKING[ -]CHANGE:""")
    .containsMatchIn(commitsSinceBaseline.standardOutput.asText.get())

val japicmp = configurations.create("japicmp") {
    isCanBeConsumed = false
}

val apiBaseline = configurations.create("apiBaseline") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    japicmp(catalogLibrary("japicmp"))
    if (baseline != null) {
        apiBaseline("${project.group}:${project.name}:${baseline.removePrefix("v")}")
    }
}

val checkApiCompatibility = tasks.register<JavaExec>("checkApiCompatibility") {
    description = "Compares the public API with the last release ${baseline ?: "(none)"}."
    group = "verification"
    onlyIf("there is a release to compare with") { baseline != null }
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val report = layout.buildDirectory.file("reports/japicmp/index.html")
    // values, not the configuration and the extension: the arguments are computed at execution
    val baselineJar: FileCollection = apiBaseline
    val packages = apiCompatibility.packages
    inputs.file(jar)
    inputs.files(apiBaseline)
    inputs.property("packages", packages)
    inputs.property("breaking", breaking)
    outputs.file(report)
    classpath = japicmp
    mainClass.set("japicmp.JApiCmp")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "--old", baselineJar.singleFile.path,
            "--new", jar.get().asFile.path,
            "--include", packages.get().joinToString(";"),
            "--include-exclusively",
            "--only-incompatible",
            "--html-file", report.get().asFile.path,
        ) + if (breaking) listOf() else listOf("--error-on-binary-incompatibility", "--error-on-source-incompatibility")
    })
    if (breaking) {
        doFirst {
            logger.warn("A breaking change since $baseline: incompatible changes of the API are reported, not failed.")
        }
    }
}

tasks.named("check") {
    dependsOn(checkApiCompatibility)
}
