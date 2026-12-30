// The cloner in an application on the module path and in runtime images built by jlink: the optional modules of the
// cloner (requires static) are resolved only if the application or the JVM options add them, see
// docs/src/markdown/dependencies.md. Every check runs the application, which fails if a result differs from the
// expected one.

plugins {
    id("java-conventions")
}

description = "Tests of the cloner on the module path and in jlink images, not published"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

// a module of classes which does not require the cloner
val model = sourceSets.create("model")

val modelJar = tasks.register<Jar>("modelJar") {
    archiveBaseName.set("model")
    from(model.output)
}

dependencies {
    implementation(files(modelJar))
    // the multi-release jar, as users get it
    implementation(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    runtimeOnly(libs.asm)
    // adds copy constructors to the classes of the masks
    annotationProcessor(project(":sugar-cubes-cloner-tools"))
    "modelAnnotationProcessor"(project(":sugar-cubes-cloner-tools"))
}

tasks.compileJava {
    options.compilerArgs.add(
        "-Asugarcubes.cloner.targets=com.acme.modular.open.Invoice,com.acme.modular.exported.Document," +
            "com.acme.modular.exported.Receipt")
}

tasks.named<JavaCompile>("compileModelJava") {
    // a copy constructor in a module which does not read the cloner
    options.compilerArgs.add("-Asugarcubes.cloner.targets=com.acme.model.Stamp")
}

val appModule = "com.acme.modular"
val mainClassName = "com.acme.modular.Main"
val toolchain = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }

fun JavaExec.modulePathCheck(vararg expected: String) {
    group = "verification"
    classpath = sourceSets.main.get().runtimeClasspath
    mainModule.set(appModule)
    mainClass.set(mainClassName)
    javaLauncher.set(toolchain)
    args(expected.toList())
}

// without jdk.unsupported: no Unsafe and no ReflectionFactory, objects are created by constructors without arguments
// and by the copy constructors which the build tools add, fields are reached by reflection in open packages only;
// the module of the model cannot be made to read the cloner, so its copy constructors are not called
val withoutUnsupported = arrayOf("jdk.unsupported=false", "open=fails", "open.noArgs=true", "closed=fails",
    "exported.record=true", "open.copyConstructor=true", "agent=false", "open.generated=false",
    "model.generated=false", "model=true", "model.copyConstructor=true", "model.agent=false", "model.reads=false")
// the trusted lookup read by Unsafe or the agent makes the module of the model read the cloner
val withUnsupported = arrayOf("jdk.unsupported=true", "open=true", "open.noArgs=true", "closed=true",
    "exported.record=true", "open.copyConstructor=true", "model=true", "model.copyConstructor=true",
    "model.reads=true", "exported.copyConstructor=true", "exported.copyConstructor.unsafe=true",
    "exported.copyConstructor.conservative=true")

val modulePathCheck = tasks.register<JavaExec>("modulePathCheck") {
    description = "Runs the application on the module path: the optional modules of the cloner are not resolved."
    modulePathCheck("org.objectweb.asm=false", *withoutUnsupported)
}

val addModulesCheck = tasks.register<JavaExec>("addModulesCheck") {
    description = "Runs the application on the module path with --add-modules jdk.unsupported,org.objectweb.asm."
    // Unsafe gives the trusted lookup, ASM writes the classes: the copiers of the classes of open packages are generated
    modulePathCheck("org.objectweb.asm=true", *withUnsupported, "agent=false", "model.agent=false",
        "open.generated=true", "model.generated=true")
    jvmArgs("--add-modules", "jdk.unsupported,org.objectweb.asm")
}

// the jar of the cloner, also its agent
val clonerJar = configurations.runtimeClasspath.map { files ->
    files.single { it.name.startsWith("sugar-cubes-cloner-") }
}

val agentCheck = tasks.register<JavaExec>("agentCheck") {
    description = "Runs the application on the module path with the agent of the cloner, which is a module of it."
    // the agent adds a copy constructor to the class of its masks when the class is loaded
    modulePathCheck("org.objectweb.asm=true", *withUnsupported, "agent=true", "model.agent=true",
        "open.generated=true", "model.generated=true")
    jvmArgs("--add-modules", "jdk.unsupported,org.objectweb.asm")
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${clonerJar.get()}") })
}

val agentWithoutUnsupportedCheck = tasks.register<JavaExec>("agentWithoutUnsupportedCheck") {
    description = "Runs the application on the module path with the agent of the cloner, without jdk.unsupported."
    // no trusted lookup: the agent makes the module of the model read the cloner
    modulePathCheck("jdk.unsupported=false", "org.objectweb.asm=true", "agent=true", "model=true",
        "model.copyConstructor=true", "model.agent=true", "model.reads=true")
    jvmArgs("--add-modules", "org.objectweb.asm")
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${clonerJar.get()}") })
}

/**
 * Runs the application on the module path with ASM on the class path, as a dependency of the application which is
 * not a module: the cloner, a named module, reads the unnamed module to use it.
 */
abstract class ClassPathAsmCheck @Inject constructor(private val exec: ExecOperations) : DefaultTask() {

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    @get:Classpath
    abstract val modulePath: ConfigurableFileCollection

    @get:Classpath
    abstract val asm: ConfigurableFileCollection

    @get:Input
    abstract val options: ListProperty<String>

    @get:Input
    abstract val mainClass: Property<String>

    @get:Input
    abstract val expected: ListProperty<String>

    @TaskAction
    fun check() {
        exec.exec {
            executable = launcher.get().executablePath.asFile.path
            args(options.get() + listOf("--module-path", modulePath.asPath, "--add-modules", "jdk.unsupported",
                "--class-path", asm.asPath, "-m", mainClass.get()) + expected.get())
        }
    }

}

// ASM, as the application gets it
val asmJar = configurations.runtimeClasspath.map { files -> files.filter { it.name.startsWith("asm-") } }

fun ClassPathAsmCheck.classPathAsmCheck(vararg expected: String) {
    group = "verification"
    launcher.set(toolchain)
    modulePath.from(tasks.jar, configurations.runtimeClasspath.map { files -> files.filter { !it.name.startsWith("asm-") } })
    asm.from(asmJar)
    mainClass.set("$appModule/$mainClassName")
    this.expected.set(expected.toList())
}

val classPathAsmCheck = tasks.register<ClassPathAsmCheck>("classPathAsmCheck") {
    description = "Runs the application on the module path with ASM on the class path."
    // ASM is no module of the module path: not resolved, but the copiers are generated
    classPathAsmCheck("org.objectweb.asm=false", *withUnsupported, "agent=false", "model.agent=false",
        "open.generated=true", "model.generated=true")
}

val classPathAsmAgentCheck = tasks.register<ClassPathAsmCheck>("classPathAsmAgentCheck") {
    description = "Runs the application on the module path with ASM on the class path and the agent of the cloner."
    // the JVM did not start: the agent could not use ASM
    classPathAsmCheck("org.objectweb.asm=false", *withUnsupported, "agent=true", "model.agent=true",
        "open.generated=true", "model.generated=true")
    options.add(clonerJar.map { "-javaagent:$it" })
}

/**
 * Builds a runtime image of the application and the cloner with the modules and runs the application in it.
 */
abstract class ImageCheck @Inject constructor(private val exec: ExecOperations) : DefaultTask() {

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    @get:Classpath
    abstract val modulePath: ConfigurableFileCollection

    @get:Input
    abstract val modules: ListProperty<String>

    @get:Input
    abstract val options: ListProperty<String>

    @get:Input
    abstract val mainClass: Property<String>

    @get:Input
    abstract val expected: ListProperty<String>

    @get:OutputDirectory
    abstract val image: DirectoryProperty

    @TaskAction
    fun check() {
        val home = launcher.get().metadata.installationPath
        val output = image.get().asFile
        output.deleteRecursively()
        exec.exec {
            executable = home.file("bin/jlink").asFile.path
            args(listOf("--module-path", modulePath.asPath, "--add-modules", modules.get().joinToString(","),
                "--output", output.path) + options.get())
        }
        exec.exec {
            executable = output.resolve("bin/java").path
            args(listOf("-m", "${modules.get().first()}/${mainClass.get()}") + expected.get())
        }
    }

}

fun ImageCheck.imageCheck(name: String, modules: List<String>, options: List<String>, vararg expected: String) {
    group = "verification"
    launcher.set(toolchain)
    modulePath.from(tasks.jar, configurations.runtimeClasspath)
    this.modules.set(modules)
    this.options.set(options)
    mainClass.set(mainClassName)
    this.expected.set(expected.toList())
    image.set(layout.buildDirectory.dir("images/$name"))
}

val imageCheck = tasks.register<ImageCheck>("imageCheck") {
    description = "Runs the application in a jlink image without jdk.unsupported."
    imageCheck("minimal", listOf(appModule), listOf(), *withoutUnsupported)
}

val unresolvedImageCheck = tasks.register<ImageCheck>("unresolvedImageCheck") {
    description = "Runs the application in a jlink image with jdk.unsupported, which the application does not require."
    // the image has the module, the JVM resolves only the modules which the main module requires
    imageCheck("unresolved", listOf(appModule, "jdk.unsupported"), listOf(), *withoutUnsupported)
}

val unsupportedImageCheck = tasks.register<ImageCheck>("unsupportedImageCheck") {
    description = "Runs the application in a jlink image with jdk.unsupported added to the options of its launcher."
    // the space: jlink takes a value starting with -- for its own option
    // the image has no ASM: no generated copiers on JDK 17
    imageCheck("unsupported", listOf(appModule, "jdk.unsupported"), listOf("--add-options= --add-modules=jdk.unsupported"),
        *withUnsupported, "open.generated=false", "model.generated=false")
}

tasks.named("check") {
    dependsOn(modulePathCheck, addModulesCheck, agentCheck, agentWithoutUnsupportedCheck,
        classPathAsmCheck, classPathAsmAgentCheck, imageCheck, unresolvedImageCheck, unsupportedImageCheck)
}
