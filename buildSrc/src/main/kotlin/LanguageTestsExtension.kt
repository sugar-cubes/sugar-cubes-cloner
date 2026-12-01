import org.gradle.api.provider.Property

/**
 * Settings of a module in tests/, see the plugin language-tests.
 */
interface LanguageTestsExtension {

    /**
     * The oldest JDK which runs the classes of the module: the tests on an older JDK (-PtestJdk) are skipped.
     */
    val minimumJdk: Property<Int>

}
