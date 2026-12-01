import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.the

/**
 * The version catalog gradle/libs.versions.toml of the project which applies a convention: a precompiled script plugin
 * has no accessors for it and reads it by name.
 */
private val Project.catalog: VersionCatalog
    get() = the<VersionCatalogsExtension>().named("libs")

/**
 * Returns a version of the catalog.
 */
fun Project.catalogVersion(alias: String): String = catalog.findVersion(alias).get().requiredVersion

/**
 * Returns a library of the catalog.
 */
fun Project.catalogLibrary(alias: String): Provider<MinimalExternalModuleDependency> =
    catalog.findLibrary(alias).get()
