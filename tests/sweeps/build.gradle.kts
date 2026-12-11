// Differential sweeps over the types of the JDK and a random graph stress test, written by the reviewers of the
// project: the same operations run on a clone and on its original and must tell the same. The programs are kept as
// they were written, each has a main method; the test runs them for the toolsets and the modes and reads their
// reports. The multi-release jar is cloned with, as users get it.

plugins {
    id("java-conventions")
}

description = "Sweeps over the types of the JDK and a stress test of random graphs, not published"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

// the sweeps of collections and of other types run on JDK 11 too
tasks.compileJava {
    options.release.set(11)
}
tasks.compileTestJava {
    options.release.set(11)
}

// loaded by the test in class loaders of their own, on JDK 17+: records, and the graphs of the stress test twice, as
// they are and with the copy constructors of the annotation processor
val records = sourceSets.create("records")
val stress = sourceSets.create("stress")
val stressEnhanced = sourceSets.create("stressEnhanced") {
    java.setSrcDirs(stress.java.srcDirs)
}

val cloner = configurations.create("cloner") {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    cloner(project(":sugar-cubes-cloner"))
    implementation(files(cloner))
    "recordsImplementation"(files(cloner))
    "stressImplementation"(files(cloner))
    "stressEnhancedImplementation"(files(cloner))
    "stressEnhancedAnnotationProcessor"(project(":sugar-cubes-cloner-tools"))
    // the copiers of the classes are generated on the JDKs without the ClassFile API too
    testRuntimeOnly(libs.asm)
}

tasks.named<JavaCompile>(stress.compileJavaTaskName) {
    options.compilerArgs.add("-proc:none")
}
tasks.named<JavaCompile>(stressEnhanced.compileJavaTaskName) {
    options.compilerArgs.add("-Asugarcubes.cloner.targets=com.acme.sweeps.graph.**")
}

fun Test.sweeps() {
    maxHeapSize = "2g"
    // the message of a failure is the report of the program: the build shows it
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    val classes = mapOf("records" to records, "stress" to stress, "stressEnhanced" to stressEnhanced)
    classes.forEach { (name, sourceSet) ->
        inputs.files(sourceSet.output).withPropertyName(name).withNormalizer(ClasspathNormalizer::class)
    }
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        classes.map { (name, sourceSet) -> "-Dsweeps.$name=${sourceSet.output.classesDirs.asPath}" }
    })
}

tasks.named<Test>("test") {
    description = "Runs the sweeps on JDK 17, or on the JDK of -PtestJdk."
    sweeps()
}

val jdk25Test = tasks.register<Test>("jdk25Test") {
    description = "Runs the sweeps on JDK 25."
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    sweeps()
    if (findProperty("testJdk") == null) {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    }
}

// the workflow runs the tasks of this name on the JDKs between the JDKs of the layers, with -PtestJdk
tasks.register("jarTest") {
    description = "Runs the sweeps on the JDK of -PtestJdk."
    group = "verification"
    dependsOn(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(jdk25Test)
}
