import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("language-tests")
    alias(libs.plugins.kotlin2.jvm)
}

description = "Tests of the cloner with classes of Kotlin 2.4 (lambdas compiled by invokedynamic), not published"

kotlin {
    sourceSets.named("test") {
        kotlin.srcDir("../kotlin/src/test/kotlin")
    }
}

dependencies {
    // coroutines compiled by a Kotlin compiler not newer than the one of the tests
    testImplementation(libs.kotlinx.coroutines2)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}
