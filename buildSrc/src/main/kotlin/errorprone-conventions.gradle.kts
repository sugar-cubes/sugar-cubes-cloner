// Error Prone runs in javac of JDK 21+, the main sources compile for older JDKs: the task errorproneMain, a part of
// check, compiles them once more by javac of JDK 25 with Error Prone only to analyze them, its classes are not used.
// Not the Gradle plugin net.ltgt.errorprone: it puts Error Prone on the processor path of every compilation, and javac
// of JDK 8 or 15 fails to load its classes even when it is disabled.

plugins {
    id("java")
}

val errorprone = configurations.create("errorprone") {
    isCanBeConsumed = false
}

dependencies {
    errorprone(catalogLibrary("errorprone-core"))
}

val compileJava = tasks.named<JavaCompile>("compileJava")

val errorproneMain = tasks.register<JavaCompile>("errorproneMain") {
    group = "verification"
    description = "Analyzes the main sources by Error Prone."
    source(compileJava.map { it.source })
    classpath = files(compileJava.map { it.classpath })
    destinationDirectory.set(layout.buildDirectory.dir("errorprone/classes"))
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    options.encoding = "utf-8"
    // the API and the language of the JDK of the module, not of JDK 25
    val moduleJdk = javaToolchains.compilerFor(java.toolchain).map { it.metadata }
    options.compilerArgumentProviders.add(CommandLineArgumentProvider {
        val jdk = moduleJdk.get()
        val version = jdk.languageVersion.asInt()
        val home = jdk.installationPath.asFile
        listOf("-source", "$version", "-target", "$version") + if (version >= 9) {
            listOf("--system", home.path)
        }
        else {
            listOf("-bootclasspath", listOf("rt.jar", "jce.jar").joinToString(File.pathSeparator) {
                home.resolve("jre/lib/$it").path
            })
        }
    })
    options.annotationProcessorPath = errorprone
    options.compilerArgs.addAll(listOf(
        "-XDcompilePolicy=simple",
        "--should-stop=ifError=FLOW",
        "-XDaddTypeAnnotationsToSymbol=true",
        // as the rules of PMD: the cloner compares objects by identity, copies the obsolete types of the JDK, the
        // FieldAdapter of the SPI returns <T> T; @FormatMethod would need the annotations of Error Prone
        "-Xplugin:ErrorProne -Xep:ReferenceEquality:OFF -Xep:JdkObsolete:OFF -Xep:TypeParameterUnusedInFormals:OFF"
            + " -Xep:AnnotateFormatMethod:OFF",
        // a new warning of Error Prone fails the build; the obsolete -source 8 of JDK 25 is not a warning
        "-Werror",
        "-Xlint:-options",
        // the sources need no processor, Error Prone is a plugin of javac
        "-proc:none",
    ))
    // Error Prone uses the internals of javac
    options.isFork = true
    options.forkOptions.jvmArgs = listOf("api", "file", "main", "model", "parser", "processing", "tree", "util")
        .map { "--add-exports=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" } +
        listOf("code", "comp").map { "--add-opens=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" }
}

tasks.named("check") {
    dependsOn(errorproneMain)
}
