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

val clonerModules = listOf(
    project(":jdk8"),
    project(":jdk9"),
    project(":jdk9-module"),
    project(":jdk15"),
    project(":jdk16"),
    project(":jdk24"),
)

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
    withJavadocJar()
    withSourcesJar()
}

val jarTasks = listOf(
    tasks.named<Jar>("jar"),
    tasks.named<Jar>("sourcesJar"),
)

jarTasks.forEach {
    it.configure {

        manifest.attributes(
            mapOf(
                "Implementation-Title" to project.name,
                "Implementation-Version" to project.version,
                "Implementation-Build" to project.extra["gitHash"],
                "Multi-Release" to true,
                "Automatic-Module-Name" to "io.github.sugarcubes.cloner",
                "Created-By" to
                        System.getProperty("java.version") + " " + System.getProperty("java.specification.vendor"),
            )
        )

        clonerModules.forEach {
            manifest {
                attributes(it.tasks.jar.get().manifest.attributes)
            }
        }

    }
}

tasks.named<Jar>("jar") {

    from(project(":jdk8").sourceSets.main.get().output)

    into("META-INF/versions/9") {
        from(project(":jdk9-module").sourceSets.main.get().output) {
            include("module-info.class")
        }
        from(project(":jdk9").sourceSets.main.get().output)
    }

    into("META-INF/versions/15") {
        from(project(":jdk15").sourceSets.main.get().output)
    }

    into("META-INF/versions/16") {
        from(project(":jdk16").sourceSets.main.get().output)
    }

    into("META-INF/versions/24") {
        from(project(":jdk24").sourceSets.main.get().output)
    }

    clonerModules.forEach {
        dependsOn(it.tasks.named<Jar>("jar"))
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

tasks.named<Jar>("sourcesJar") {
    clonerModules.forEach {
        from(it.sourceSets.main.get().allSource)
    }

    duplicatesStrategy = DuplicatesStrategy.INCLUDE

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
