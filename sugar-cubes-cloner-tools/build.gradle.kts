import org.apache.tools.ant.filters.ReplaceTokens

plugins {
    id("java-conventions")
    id("java-library")
    id("checkstyle-conventions")
    id("pmd-conventions")
    id("errorprone-conventions")
    id("publishing-conventions")
}

description = "Build tools of the cloner: copy constructors by an annotation processor, a Maven or a Gradle plugin"

// the processor runs in javac 8+, the Maven goals on JDK 8+: compiled by JDK 8, which checks the API
val jdk8 = javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(8)) }

// The packages bytecode and enhancement of the cloner, which add copy constructors, are compiled into the build tools
// from the sources of the cloner, renamed to io.github.sugarcubes.cloner.tools.bytecode and ...tools.enhancement; they
// depend only on the JDK and ASM. No dependency on the cloner: some Gradle versions cannot read the classes of new Java
// versions in its multi-release jar on the classpath of the Gradle plugin. Under the names of the cloner the build
// tools and the cloner could not be modules of one module path, and the first jar on a classpath would decide the
// version of both.
val clonerPackages = listOf("bytecode", "enhancement")

val clonerSources = tasks.register<Sync>("clonerSources") {
    description = "Copies the sources of the cloner which the build tools use, in the packages of the build tools."
    from(rootProject.layout.projectDirectory.dir("jdk8/src/main/java/io/github/sugarcubes/cloner")) {
        include(clonerPackages.map { "$it/**" })
    }
    into(layout.buildDirectory.dir("generated/sources/cloner/java/io/github/sugarcubes/cloner/tools"))
    val clonerPackage = Regex("""io\.github\.sugarcubes\.cloner\.(${clonerPackages.joinToString("|")})\b""")
    filter { line -> line.replace(clonerPackage, "io.github.sugarcubes.cloner.tools.$1") }
}

sourceSets.main {
    java.srcDir(clonerSources.map { layout.buildDirectory.dir("generated/sources/cloner/java") })
}

// Checkstyle and PMD check the sources of the cloner in jdk8
tasks.withType<Checkstyle>().configureEach {
    exclude(clonerPackages.map { "io/github/sugarcubes/cloner/tools/$it/**" })
}

tasks.withType<Pmd>().configureEach {
    exclude(clonerPackages.map { "io/github/sugarcubes/cloner/tools/$it/**" })
}

// Lombok, compiles the sources of a test together with the processor; not on the classpath of the tests, where javac of
// the other tests would find it
val lombok = configurations.create("lombok")

dependencies {
    "lombok"(libs.lombok)
    implementation(libs.asm)
    compileOnly(libs.maven.plugin.api)
    // javac API (com.sun.source) of JDK 8
    compileOnly(files(jdk8.map { it.metadata.installationPath.file("lib/tools.jar") }))
    // API of Gradle 4.9, the oldest supported version, compiled for Java 8 unlike the API of Gradle 9
    compileOnly(libs.gradle.api)

    // the multi-release jar: the classes variant of the aggregating project is empty
    testImplementation(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    testImplementation(libs.maven.plugin.api)
    testImplementation(gradleTestKit())
    testImplementation(libs.archunit)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
    withJavadocJar()
    withSourcesJar()
}

// tests: records among the samples, Gradle TestKit of Gradle 9 needs JDK 17
val jdk17 = JavaLanguageVersion.of(17)

// what the builds of the tests download, kept between the builds of the project and cached by CI, unlike build/:
// the Gradle user home of the TestKit builds (Gradle distributions, plugins) and the local repository of Maven
val testCaches = rootProject.layout.projectDirectory.dir(".gradle/test-caches")

tasks.named<JavaCompile>("compileTestJava") {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(jdk17) })
}

tasks.named<ProcessResources>("processResources") {
    val version = project.version.toString()
    inputs.property("version", version)
    filesMatching("META-INF/maven/plugin.xml") {
        filter<ReplaceTokens>("tokens" to mapOf("version" to version))
    }
}

fun Test.toolsTest() {
    // the classes of the build tools, among them the ones compiled from the sources of the cloner
    val toolsClasses = sourceSets.main.get().java.classesDirectory
    systemProperty("tools.classes", toolsClasses.get().asFile.absolutePath)
    val samples = file("src/test/java")
    val processorPath = files(tasks.named("jar"), configurations.runtimeClasspath)
    inputs.files(processorPath).withPropertyName("processorPath").withNormalizer(ClasspathNormalizer::class)
    systemProperty("samples.sources", samples.absolutePath)
    // the jar of the cloner for the projects of the TestKit tests which need it on the compile classpath
    val clonerJar = configurations.testRuntimeClasspath.get().incoming.artifactView {
        componentFilter { it is ProjectComponentIdentifier && it.projectPath == ":sugar-cubes-cloner" }
    }.files
    inputs.files(clonerJar).withPropertyName("clonerJar").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dcloner.jar=${clonerJar.singleFile}") })
    inputs.files(lombok).withPropertyName("lombok").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dlombok.jar=${lombok.singleFile}") })
    // the Tooling API loads classes of the oldest Gradle into the JVM of the tests, they need java.lang open
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    systemProperty("org.gradle.testkit.dir", testCaches.dir("testkit").asFile.absolutePath)
    // the oldest Gradle runs on JDK 8
    val jdk8Home = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(8)) }
        .map { it.metadata.installationPath.asFile.absolutePath }
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dcloner.jdk8=${jdk8Home.get()}") })
    // versions of the projects which the TestKit tests build
    for (alias in listOf("gradle-api", "gradle-kotlin1", "gradle-scala-groovy", "kotlin1", "kotlin2", "scala2",
        "groovy4")) {
        systemProperty("versions.$alias", catalogVersion(alias))
    }
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dprocessor.classpath=${processorPath.asPath}")
    })
}

tasks.named<Test>("test") {
    toolsTest()
    // JDK 17 unless -PtestJdk is given, see java-conventions
    if (findProperty("testJdk") == null) {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(jdk17) })
    }
}

// the engine on the ClassFile API of the cloner, which the build tools use on JDK 24+
val jvmEngineTest = tasks.register<Test>("jvmEngineTest") {
    description = "Tests the build tools on JDK 25, where they use the ClassFile API of the cloner on the classpath."
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    toolsTest()
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    filter {
        includeTestsMatching("*.BuildBytecodeTest")
        includeTestsMatching("*.ClassesDirectoryEnhancerTest")
        includeTestsMatching("*.CopyConstructorProcessorTest")
        includeTestsMatching("*.EnhanceMojoTest")
        includeTestsMatching("*.OtherProcessorsTest")
        // the plugin in the current Gradle, which runs on the JDK of the tests
        includeTestsMatching("*.ClonerBuildPluginTest.pluginEnhancesClasses")
    }
}

tasks.named("check") {
    dependsOn(jvmEngineTest)
}

tasks.named<Jar>("jar") {
    manifest.attributes(mapOf("Automatic-Module-Name" to "io.github.sugarcubes.cloner.tools"))
}

tasks.withType<Javadoc> {
    // disabled by java-conventions
    enabled = true
    // the javadoc of JDK 8 does not resolve {@value} of the classes of other packages
    javadocTool.set(javaToolchains.javadocToolFor { languageVersion.set(jdk17) })
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
}

val gradlePluginId = "io.github.sugar-cubes.cloner"

publishing {
    publications {
        register<MavenPublication>("library") {
            from(components["java"])
            pom {
                name.set("Java deep cloning library: build tools")
                description.set(project.description)
            }
        }
        // the marker of the Gradle plugin: plugins { id("io.github.sugar-cubes.cloner") version "..." } finds the
        // plugin in Maven Central by it
        register<MavenPublication>("pluginMarker") {
            groupId = gradlePluginId
            artifactId = "$gradlePluginId.gradle.plugin"
            pom {
                packaging = "pom"
                name.set("Java deep cloning library: Gradle plugin marker")
                description.set("Marker of the Gradle plugin $gradlePluginId in ${project.name}")
                withXml {
                    val dependency = asNode().appendNode("dependencies").appendNode("dependency")
                    dependency.appendNode("groupId", project.group.toString())
                    dependency.appendNode("artifactId", project.name)
                    dependency.appendNode("version", project.version.toString())
                }
            }
        }
    }
}

// functional tests: the Maven plugin in Maven builds of sample projects, with the cloner and the build tools of the
// current version from the test repository and Maven from the version catalog
val functionalTestSourceSet = sourceSets.create("functionalTest")

configurations {
    // the dependencies of the build tools come with the ones of the tests
    named("functionalTestImplementation") { extendsFrom(configurations.testImplementation.get()) }
    named("functionalTestRuntimeOnly") { extendsFrom(configurations.testRuntimeOnly.get()) }
}

val mavenVersions = listOf(libs.versions.maven.oldest, libs.versions.maven.latest, libs.versions.maven.next)
    .map { it.get() }

// one configuration per version: in one configuration the versions of the module would be resolved to the newest
val mavenDistributions = mavenVersions.map { version ->
    configurations.create("mavenDistribution$version") {
        dependencies.add(project.dependencies.create("${libs.maven.distribution.get().module}:$version:bin@tar.gz"))
    }
}

dependencies {
    // the classes of the build tools read the enhanced classes of the sample projects
    "functionalTestImplementation"(sourceSets.main.get().output)
}

tasks.named<JavaCompile>(functionalTestSourceSet.compileJavaTaskName) {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(jdk17) })
}

val unpackMaven = tasks.register<Sync>("unpackMaven") {
    from({ mavenDistributions.map { tarTree(it.singleFile) } })
    into(layout.buildDirectory.dir("maven"))
}

val functionalTest = tasks.register<Test>("functionalTest") {
    group = "verification"
    description = "Runs the Maven plugin in Maven builds of sample projects."
    testClassesDirs = functionalTestSourceSet.output.classesDirs
    classpath = functionalTestSourceSet.runtimeClasspath
    useJUnitPlatform()
    // Maven runs on the JDK of the tests: JDK 17 unless -PtestJdk is given, see java-conventions
    if (findProperty("testJdk") == null) {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(jdk17) })
    }
    dependsOn(unpackMaven)
    dependsOn(":sugar-cubes-cloner:publishAllPublicationsToTestRepoRepository",
        "publishAllPublicationsToTestRepoRepository")
    val mavenDirectory = layout.buildDirectory.dir("maven")
    val localRepository = testCaches.dir("maven-repository")
    val testRepository = rootProject.layout.buildDirectory.dir("test-repo")
    val version = project.version.toString()
    inputs.property("version", version)
    doFirst {
        // the cloner and the build tools of the build come from the test repository, not from an earlier build
        localRepository.dir("io/github/sugar-cubes").asFile.deleteRecursively()
        systemProperty("cloner.mavenDirectory", mavenDirectory.get().asFile.absolutePath)
        systemProperty("cloner.mavenVersions", mavenVersions.joinToString(","))
        systemProperty("cloner.mavenLocalRepository", localRepository.asFile.absolutePath)
        systemProperty("cloner.testRepository", testRepository.get().asFile.absolutePath)
        systemProperty("cloner.version", version)
    }
}

tasks.named("check") {
    dependsOn(functionalTest)
}
