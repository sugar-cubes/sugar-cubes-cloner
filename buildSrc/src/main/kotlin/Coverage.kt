import org.gradle.api.attributes.Attribute

/**
 * Variants of the coverage of the tests by JaCoCo, which the modules of the cloner give to the report of the root
 * project, see coverage.gradle.kts and coverage-report.gradle.kts.
 */
object Coverage {

    /**
     * Kind of the variant: [DATA], [CLASSES] or [SOURCES].
     */
    val KIND: Attribute<String> = Attribute.of("io.github.sugarcubes.coverage", String::class.java)

    /**
     * Execution data of all test tasks of the module.
     */
    const val DATA = "data"

    /**
     * Main classes of the module.
     */
    const val CLASSES = "classes"

    /**
     * Main sources of the module.
     */
    const val SOURCES = "sources"

}
