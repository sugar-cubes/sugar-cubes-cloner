// The documentation site: the pages of src/markdown and the files of src/resources built by Zensical, with the Javadoc
// of the cloner in api/. Zensical runs in a Python virtual environment of the build, python3 must be installed
// (-Ppython=... for another command). Placeholders in the sources: ${cloner.version} is the version of the last
// release, ${gradle.version} the Gradle of this build, which the tests of the Gradle plugin run as the current one,
// ${versions.<alias>} a version of gradle/libs.versions.toml with dots for dashes, e.g. ${versions.maven.oldest}.
//
// site    builds build/site, which the CI publishes to GitHub Pages
// check   builds the pages in the strict mode: a broken link fails the build

import javax.inject.Inject

plugins {
    base
}

description = "Documentation site, not published to Maven"

val isWindows = System.getProperty("os.name").startsWith("Windows")
val pythonCommand = providers.gradleProperty("python").orElse(if (isWindows) "python" else "python3")
val venv = layout.buildDirectory.dir("venv")
val zensical = venv.map { it.file(if (isWindows) "Scripts/zensical.exe" else "bin/zensical") }

// the Javadoc jar of the cloner
val javadoc = configurations.create("javadoc") {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.DOCUMENTATION))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType.JAVADOC))
    }
}

dependencies {
    javadoc(project(":sugar-cubes-cloner"))
}

/**
 * Creates a Python virtual environment with the packages of a requirements file.
 */
abstract class PythonEnvironment @Inject constructor(private val exec: ExecOperations) : DefaultTask() {

    @get:Input
    abstract val python: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val requirements: RegularFileProperty

    @get:OutputDirectory
    abstract val directory: DirectoryProperty

    @TaskAction
    fun create() {
        val dir = directory.get().asFile
        exec.exec { commandLine(python.get(), "-m", "venv", "--clear", dir) }
        // Python 3.14 adds a link named with the Greek letter pi ("pi-thon"): a JVM without a UTF-8 locale
        // (sun.jnu.encoding) cannot read the name, Gradle could not snapshot the output and clean could not delete
        // it; Python removes such names itself
        val bin = dir.resolve("bin")
        if (bin.isDirectory) {
            exec.exec {
                commandLine(python.get(), "-c", "import os, sys; d = sys.argv[1]; " +
                    "[os.remove(os.path.join(d, n)) for n in os.listdir(d) if not n.isascii()]", bin)
            }
        }
        val pip = dir.resolve(if (System.getProperty("os.name").startsWith("Windows")) "Scripts/pip.exe" else "bin/pip")
        exec.exec { commandLine(pip, "install", "--quiet", "--disable-pip-version-check", "-r", requirements.get()) }
    }
}

val pythonEnvironment = tasks.register<PythonEnvironment>("pythonEnvironment") {
    description = "Installs Zensical into a Python virtual environment."
    python.set(pythonCommand)
    requirements.set(layout.projectDirectory.file("requirements.txt"))
    directory.set(venv)
}

// the input of Zensical, zensical.toml refers to it: the pages and the files with the versions filled in
val zensicalSources = layout.buildDirectory.dir("zensical/docs")
val zensicalSite = layout.buildDirectory.dir("zensical/site")

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val placeholders: Map<String, String> = mapOf(
    "cloner.version" to project.extra["releaseVersion"].toString(),
    "gradle.version" to gradle.gradleVersion,
) + catalog.versionAliases.associate { "versions.$it" to catalog.findVersion(it).get().requiredVersion }

val prepareSources = tasks.register<Sync>("prepareSources") {
    description = "Collects the sources of the site with the versions filled in."
    inputs.property("placeholders", placeholders)
    from("src/markdown")
    from("src/resources")
    filesMatching(listOf("**/*.md", "**/*.txt")) {
        val file = path
        filter { line: String ->
            Regex("""\$\{((?:cloner|gradle|versions)\.[a-z0-9.]+)}""").replace(line) {
                placeholders[it.groupValues[1]] ?: throw GradleException("Unknown placeholder ${it.value} in $file")
            }
        }
    }
    into(zensicalSources)
}

val buildPages = tasks.register<Exec>("buildPages") {
    description = "Builds the pages by Zensical in the strict mode."
    dependsOn(pythonEnvironment)
    inputs.files(prepareSources).withPropertyName("sources")
    inputs.file("zensical.toml").withPropertyName("configuration")
    inputs.dir("src/overrides").withPropertyName("overrides")
    inputs.file("requirements.txt").withPropertyName("requirements")
    outputs.dir(zensicalSite).withPropertyName("site")
    // Zensical does not remove the pages of deleted sources
    doFirst { delete(zensicalSite) }
    executable(zensical.get().asFile)
    // Zensical keeps its cache in .cache next to the configuration
    workingDir(layout.projectDirectory)
    args("build", "--clean", "--strict", "--config-file", "zensical.toml")
}

tasks.register<Sync>("site") {
    group = "documentation"
    description = "Builds the documentation site with the Javadoc into build/site."
    from(buildPages)
    into("api") {
        from(javadoc.elements.map { jars -> jars.map { zipTree(it) } })
        exclude("META-INF/**")
    }
    into(layout.buildDirectory.dir("site"))
}

tasks.named("check") {
    dependsOn(buildPages)
}
