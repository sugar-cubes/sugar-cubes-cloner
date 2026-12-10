/**
 * The packages of the JDK which the tests open to the cloner (in the unnamed module and in the module of the cloner)
 * and the sources export to it, given as options of the JVM or of javac.
 *
 * @param option `--add-opens` or `--add-exports`
 */
fun openedPackagesArgs(option: String): List<String> =
    listOf(
        "java.base/java.lang",
        "java.base/java.lang.reflect",
        "java.base/java.lang.invoke",
        "java.base/java.util",
        "java.base/java.util.concurrent",
        "java.base/jdk.internal.misc",
    ).flatMap { listOf(option, "$it=ALL-UNNAMED", option, "$it=io.github.sugarcubes.cloner") }
