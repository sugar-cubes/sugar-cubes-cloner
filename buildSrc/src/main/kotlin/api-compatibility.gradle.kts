// Compatibility of the public API with the last release: japicmp compares the jar of the project with the jar of the
// last release from Maven Central and fails the check on a binary or source incompatible change of the API packages,
// unless the change is accepted in config/api-compatibility/<tag of the release>.txt. The packages exported by the
// module descriptor are the API packages, and no package of the release stops being exported. A release with a
// breaking change since the last one, an accepted change or a commit marked by "!" or a "BREAKING CHANGE:" footer
// (Conventional Commits, see CONTRIBUTING.md), must be a major version; the commits listed in
// config/api-compatibility/<tag of the release>-exceptions.txt are allowed in a minor one. The report is
// build/reports/japicmp/index.html.

import java.lang.module.ModuleDescriptor
import java.util.zip.ZipFile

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

// the hash and the message of every commit, after a separator which no message has
val commitSeparator = '\u001e'
val commitsSinceBaseline = providers.exec {
    workingDir = rootDir
    commandLine("git", "log", "--format=%x1e%H%n%B", "$baseline..HEAD")
    isIgnoreExitValue = true
}
val breakingMark = Regex("""(?m)^[a-z]+(\([^)]*\))?!:|^BREAKING[ -]CHANGE:""")
val markedCommits =
    if (baseline == null) listOf()
    else commitsSinceBaseline.standardOutput.asText.get().split(commitSeparator)
        .filter { breakingMark.containsMatchIn(it) }.map { it.substringBefore('\n').trim() }

fun entries(file: File?) = file?.takeIf { it.isFile }?.readLines()
    ?.map { it.substringBefore('#').trim() }?.filter { it.isNotEmpty() }.orEmpty()

// the incompatible changes accepted since the release, as exclusions of japicmp (package.Class#member), one per line,
// with comments after #; the lists of the older releases are removed when a version is released
val acceptedDirectory = rootProject.layout.projectDirectory.dir("config/api-compatibility").asFile
val acceptedFile = baseline?.let { File(acceptedDirectory, "$it.txt") }
val accepted = entries(acceptedFile)
// the full hashes of the commits marked as breaking which the owner of the project has allowed in a minor release
val exceptionsFile = baseline?.let { File(acceptedDirectory, "$it-exceptions.txt") }
val exceptions = entries(exceptionsFile)
val unknownExceptions = exceptions - markedCommits.toSet()
val breakingCommits = markedCommits - exceptions.toSet()
val staleLists = acceptedDirectory
    .listFiles { file -> file.name.endsWith(".txt") && file != acceptedFile && file != exceptionsFile }
    ?.map { it.name }.orEmpty()

val ci = providers.environmentVariable("CI").isPresent
val release = !version.toString().endsWith("-SNAPSHOT")

fun major(version: String) = version.removePrefix("v").substringBefore('.').toInt()

/**
 * Returns the packages which the module descriptor of the multi-release jar exports to all modules.
 */
fun exports(jar: File): Set<String> = ZipFile(jar).use { zip ->
    val entry = zip.getEntry("META-INF/versions/9/module-info.class") ?: zip.getEntry("module-info.class")
        ?: throw GradleException("No module descriptor in $jar")
    zip.getInputStream(entry).use { ModuleDescriptor.read(it) }.exports()
        .filter { !it.isQualified }.map { it.source() }.toSet()
}

val japicmp = configurations.create("japicmp") {
    isCanBeConsumed = false
}

// detached: a configuration of the project has the project itself as its root, a newer version of the same module, and
// Gradle would take the jar of the project for the one of the release
val apiBaseline = configurations.detachedConfiguration().apply { isTransitive = false }

dependencies {
    japicmp(catalogLibrary("japicmp"))
    if (baseline != null) {
        apiBaseline.dependencies.add(create("${project.group}:${project.name}:${baseline.removePrefix("v")}"))
    }
}

val checkApiCompatibility = tasks.register<JavaExec>("checkApiCompatibility") {
    description = "Compares the public API with the last release ${baseline ?: "(none)"}."
    group = "verification"
    // a clone without tags has no release to compare with: skipped locally, a failure in the CI
    onlyIf("there is a release to compare with or the build runs in the CI") { baseline != null || ci }
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val report = layout.buildDirectory.file("reports/japicmp/index.html")
    // values, not the configuration and the extension: the arguments are computed at execution
    val baselineJar: FileCollection = apiBaseline
    val packages = apiCompatibility.packages
    val version = project.version.toString()
    inputs.file(jar)
    inputs.files(apiBaseline)
    inputs.property("packages", packages)
    inputs.property("accepted", accepted)
    inputs.property("staleLists", staleLists)
    inputs.property("version", version)
    inputs.property("breakingCommits", breakingCommits)
    inputs.property("unknownExceptions", unknownExceptions)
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
            "--error-on-binary-incompatibility",
            "--error-on-source-incompatibility",
        ) + if (accepted.isEmpty()) listOf() else listOf("--exclude", accepted.joinToString(";"))
    })
    doFirst {
        if (baseline == null) {
            throw GradleException("No release tag v<major>.<minor>.<patch> before HEAD: fetch the tags (git fetch " +
                "--tags; actions/checkout with fetch-depth: 0)")
        }
        if (staleLists.isNotEmpty()) {
            throw GradleException("Accepted changes of older releases in config/api-compatibility: $staleLists, " +
                "remove them")
        }
        if (unknownExceptions.isNotEmpty()) {
            throw GradleException("Exceptions in config/api-compatibility which are not commits marked as breaking " +
                "since $baseline: $unknownExceptions")
        }
        val breaking = accepted.isNotEmpty() || breakingCommits.isNotEmpty()
        if (release && breaking && major(version) <= major(baseline)) {
            throw GradleException("$version has breaking changes since $baseline (accepted in " +
                "config/api-compatibility or commits marked as breaking: $breakingCommits): it must be a major version")
        }
        if (baselineJar.singleFile.name.removeSuffix(".jar").substringAfterLast('-') != baseline.removePrefix("v")) {
            throw GradleException("The jar to compare with is not the one of $baseline: ${baselineJar.singleFile}")
        }
        val exported = exports(jar.get().asFile)
        if (exported != packages.get().toSet()) {
            throw GradleException("The module descriptor exports $exported, the API packages are ${packages.get()}")
        }
        val removed = exports(baselineJar.singleFile) - exported
        if (removed.isNotEmpty()) {
            throw GradleException("Packages no longer exported since $baseline: $removed")
        }
    }
}

tasks.named("check") {
    dependsOn(checkApiCompatibility)
}
