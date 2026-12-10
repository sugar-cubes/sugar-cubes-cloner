plugins {
    id("java-conventions")
    id("java-library")
    id("publishing-conventions")
    id("api-compatibility")
}

// the packages exported by the module descriptor
apiCompatibility {
    packages.addAll("io.github.sugarcubes.cloner", "io.github.sugarcubes.cloner.spi")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
    withJavadocJar()
    withSourcesJar()
}

// the layers of the multi-release jar: the base of Java 8 and the versions, as in META-INF/versions/<version>
val layers = mapOf(
    0 to listOf(project(":jdk8")),
    9 to listOf(project(":jdk9"), project(":jdk9-module")),
    15 to listOf(project(":jdk15")),
    16 to listOf(project(":jdk16")),
    24 to listOf(project(":jdk24")),
)

val clonerModules = layers.values.flatten()

/**
 * Puts the files of the layer into the directory of its version.
 */
fun CopySpec.layer(version: Int, files: CopySpec.() -> Unit) {
    if (version == 0) files() else into("META-INF/versions/$version", files)
}

tasks.named<Jar>("jar") {

    manifest.attributes(
        mapOf(
            "Multi-Release" to true,
            "Automatic-Module-Name" to "io.github.sugarcubes.cloner",
        )
    )

    layers.forEach { (version, modules) ->
        layer(version) {
            modules.forEach { module ->
                from(module.sourceSets.main.get().output) {
                    // the module descriptor only, the rest of jdk9-module is a copy of the base for its compilation
                    if (module.name == "jdk9-module") {
                        include("module-info.class")
                    }
                }
            }
        }
    }

    clonerModules.forEach {
        dependsOn(it.tasks.named<Jar>("jar"))
        // the agent: Premain-Class, Agent-Class
        manifest {
            attributes(it.tasks.jar.get().manifest.attributes)
        }
    }

}

tasks.withType<Javadoc> {
    javadocTool.set(
        javaToolchains.javadocToolFor {
            languageVersion.set(JavaLanguageVersion.of(17))
        }
    )
    enabled = true
    val opts = options as StandardJavadocDocletOptions
    opts.links(
        "https://docs.oracle.com/en/java/javase/17/docs/api/",
    )

    val modulePaths = mutableSetOf<File>()
    clonerModules.forEach { module ->
        source(module.sourceSets.main.get().allJava)
        modulePaths.addAll(module.configurations.compileClasspath.get())
    }
    modulePaths.removeIf { file ->
        file.path.startsWith(project.rootDir.path)
    }
    opts.modulePath(modulePaths.toCollection(mutableListOf()))

//    opts.addBooleanOption("J--add-exports=java.base/jdk.internal.misc=io.github.sugarcubes.cloner", true)

    // exclude placeholder
    exclude("**/$$$.*")

    exclude("**/JdkInternalMiscUnsafeBridge*")
    // only the packages exported by module-info.java of jdk9-module are documented, the others are only read to resolve
    // references: a new internal package stays out of the documentation
    opts.addPathOption("sourcepath").value = clonerModules.flatMap { it.sourceSets.main.get().java.srcDirs }
    include("io/github/sugarcubes/cloner/*.java")
    include("io/github/sugarcubes/cloner/spi/*.java")
}

// the sources in the layout of the classes: the base in the root, the versions in META-INF/versions/<version>
tasks.named<Jar>("sourcesJar") {
    layers.forEach { (version, modules) ->
        layer(version) {
            modules.forEach { module ->
                from(module.sourceSets.main.get().allSource) {
                    if (module.name == "jdk9-module") {
                        include("module-info.java")
                    }
                }
            }
        }
    }

    // exclude placeholder
    exclude("**/$$$.*")
}

publishing {
    publications {
        register<MavenPublication>("library") {
            from(components["java"])
            pom {
                name.set("Java deep cloning library")
                description.set("Deep cloning of Java object graphs: shared references and cycles, records, JDK collections, your "
                    + "classes without any code in them. Fast, thread safe, Java 8 to 28.")
            }
        }
    }
}

// strict repackagers and verifiers reject a multi-release jar which jar --validate rejects: a public class in a version
// and not in the base, a public API which differs between the versions
val validateJar = tasks.register<JavaExec>("validateJar") {
    description = "Checks the multi-release jar by jar --validate."
    group = "verification"
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    inputs.file(jar).withPropertyName("jar")
    // the JDK of the newest version of the jar reads its classes
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    mainModule.set("jdk.jartool")
    mainClass.set("sun.tools.jar.Main")
    argumentProviders.add(CommandLineArgumentProvider { listOf("--validate", "--file", jar.get().asFile.path) })
    val done = layout.buildDirectory.file("validate-jar/done")
    outputs.file(done).withPropertyName("done")
    doLast { done.get().asFile.writeText("") }
}

tasks.named("check") {
    dependsOn(validateJar)
}
