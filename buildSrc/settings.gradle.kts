// The version catalog of the project, so that buildSrc declares its dependencies and the conventions declare their
// libraries from one file.
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
