
plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    // publishing to Maven Central through the Central Portal
    implementation(libs.nmcp)
}
