plugins {
    id("java")
}

class BuildUtils {

    fun modulesJvmArgs(option: String): List<String> = openedPackagesArgs(option)

}

val utils = BuildUtils()

extensions.add("utils", utils)

tasks.withType<JavaCompile> {
    options.compilerArgs.addAll(utils.modulesJvmArgs("--add-exports"))
}

tasks.withType<Test> {
    jvmArgs = (jvmArgs ?: listOf()) + utils.modulesJvmArgs("--add-opens")
}
