// A layer of the multi-release jar (jdk8, jdk9, jdk15, jdk16, jdk24): the jar loads its classes on the JDKs from the
// version of its toolchain up to the version of the next layer (platformLayer.nextLayerJdk).
//
// - The suites of the module (test, stressTest, ...) test the classes of the layer with the classes of the older
//   layers. With -PtestJdk out of the range of the layer they are skipped: that combination is never loaded there.
// - The task jarTest runs the tests of the module against the assembled multi-release jar instead, as users load it:
//   on JDK 17 by default, on -PtestJdk if given (any JDK from the version of the layer on).

plugins {
    id("java-conventions")
}

interface PlatformLayerExtension {
    /**
     * Version of the JDK from which the jar loads the next layer instead, none for the newest layer.
     */
    val nextLayerJdk: Property<Int>
}

val layer = extensions.create<PlatformLayerExtension>("platformLayer")

val testJdk = (findProperty("testJdk") as String?)?.toInt()

// the suites of the own classes of the module, not the tasks which choose their JDK themselves
val ownClassesSuites = setOf("test", "stressTest", "hashCollisionTest")

if (testJdk != null) {
    tasks.withType<Test>().matching { it.name in ownClassesSuites }.configureEach {
        val layerJdk = java.toolchain.languageVersion.map { it.asInt() }
        val nextJdk = layer.nextLayerJdk
        onlyIf("the multi-release jar loads the classes of this layer on JDK $testJdk") {
            testJdk >= layerJdk.get() && (!nextJdk.isPresent || testJdk < nextJdk.get())
        }
    }
}

// the multi-release jar and its dependencies, without the classes of the layers
val multiReleaseJar = configurations.create("multiReleaseJar") {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

// ASM, an optional dependency, as in the default configuration of the users: generated copiers on JDK 15-23
val multiReleaseJarRuntime = configurations.create("multiReleaseJarRuntime") {
    isCanBeConsumed = false
}

dependencies {
    multiReleaseJar(project(":sugar-cubes-cloner"))
    multiReleaseJarRuntime(catalogLibrary("asm"))
}

val layerProjects = listOf(":jdk8", ":jdk9", ":jdk9-module", ":jdk15", ":jdk16", ":jdk24")

val jarTest = tasks.register<Test>("jarTest") {
    description = "Runs the tests of the module against the multi-release jar."
    group = "verification"
    val test = sourceSets.test.get()
    val main = sourceSets.main.get()
    testClassesDirs = test.output.classesDirs
    // the jars of the layers, not their test fixtures
    val layerLibs = layerProjects.map { path -> project(path).layout.buildDirectory.dir("libs").get().asFile }
    // the test classes and the other dependencies, the jar instead of the classes of the layers
    classpath = files(multiReleaseJar, multiReleaseJarRuntime) + test.runtimeClasspath.filter { file ->
        file !in main.output && !(file.parentFile in layerLibs && !file.name.endsWith("-test-fixtures.jar"))
    }
    useJUnitPlatform {
        excludeTags("stress")
    }
    maxHeapSize = "1g"
    systemProperty("cloner.test.multiReleaseJar", "true")
    // JDK 17, or the JDK of the layer if newer; -PtestJdk sets the launcher of every test task, see java-conventions
    val layerJdk = java.toolchain.languageVersion.map { it.asInt() }
    if (testJdk == null) {
        javaLauncher.set(javaToolchains.launcherFor {
            languageVersion.set(layerJdk.map { JavaLanguageVersion.of(maxOf(it, 17)) })
        })
    }
    shouldRunAfter(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(jarTest)
}
