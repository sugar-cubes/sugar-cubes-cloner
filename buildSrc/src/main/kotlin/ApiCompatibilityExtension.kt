import org.gradle.api.provider.ListProperty

/**
 * Settings of the convention api-compatibility.
 */
interface ApiCompatibilityExtension {

    /**
     * Packages of the public API, without their subpackages.
     */
    val packages: ListProperty<String>

}
