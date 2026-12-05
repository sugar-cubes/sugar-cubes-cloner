plugins {
    id("java")
    id("checkstyle")
}

checkstyle {
    toolVersion = catalogVersion("checkstyle")
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    sourceSets = listOf(project.java.sourceSets["main"])
    // JavadocPackage in the config; the modules of the newer JDK versions set ignore
    configProperties["javadocPackageSeverity"] = "error"
}

tasks.withType<Checkstyle>().configureEach {
    // Checkstyle 11+ runs on JDK 21+, the sources themselves target older JDKs
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
}
