import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("java-conventions")
    // the version is in settings.gradle.kts, -PkotlinVersion changes it
    id("org.jetbrains.kotlin.jvm")
}

description = "Tests of the cloner with Kotlin classes, not published"

dependencies {
    // the multi-release jar, as users get it
    testImplementation(project(":sugar-cubes-cloner")) {
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    // the rules of the build tools are compared with the rules of the cloner
    testImplementation(project(":sugar-cubes-cloner-tools"))
    // generated copiers on JDK 17
    testImplementation("org.ow2.asm:asm:9.11.1")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.0")
    // coroutines compiled by a Kotlin compiler not newer than the one of the tests
    val kotlinVersion = findProperty("kotlinVersion") as String? ?: ""
    val coroutinesVersion = when {
        kotlinVersion.startsWith("1.") -> "1.8.1"
        kotlinVersion.startsWith("2.0.") -> "1.9.0"
        kotlinVersion.startsWith("2.1.") -> "1.10.2"
        else -> "1.11.0"
    }
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutinesVersion")
}

kotlin {
    jvmToolchain(17)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        // the tests run on JDK 8+ (-PtestJdk)
        jvmTarget.set(JvmTarget.JVM_1_8)
        // -PkotlinLambdas=class compiles lambdas to classes, as Kotlin 1.x does by default
        (findProperty("kotlinLambdas") as String?)?.let { freeCompilerArgs.add("-Xlambdas=$it") }
    }
}

java {
    targetCompatibility = JavaVersion.VERSION_1_8
}
