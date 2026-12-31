package com.acme.kotlin

import io.github.sugarcubes.cloner.Cloners
import io.github.sugarcubes.cloner.UncopyableObjectException
import io.github.sugarcubes.cloner.tools.BuildBytecode
import io.github.sugarcubes.cloner.tools.enhancement.ClassHierarchy
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * The cloner at runtime (by reflection) and the build tools (by bytecode) recognize the same Kotlin classes.
 */
class RulesConsistencyTest {

    private val packageName = Address::class.java.`package`.name

    private val classes: Path = Paths.get(Address::class.java.protectionDomain.codeSource.location.toURI())
        .resolve(packageName.replace('.', '/'))

    /**
     * The build tools read the compiled classes of the tests.
     */
    private val hierarchy = object : ClassHierarchy(ClassMasks.of(listOf("$packageName.**"))) {

        override fun find(name: String): ClassInfo? {
            val file = classes.resolve(name.substringAfterLast('/') + ".class")
            if (name.startsWith(packageName.replace('.', '/')) && Files.exists(file)) {
                return ClassInfo.read(Files.readAllBytes(file), BuildBytecode.ASM)
            }
            val resource = javaClass.classLoader.getResourceAsStream("$name.class") ?: return null
            return resource.use { ClassInfo.read(it.readBytes(), BuildBytecode.ASM) }
        }

        override fun isLocal(name: String) = name.startsWith(packageName.replace('.', '/'))
    }

    private fun neverCopied(type: Class<*>) = hierarchy.neverCopied(type.name.replace('.', '/'))

    /**
     * Every instance held in a static final field of its own class: singletons, companion objects, and constants of
     * ordinary classes, e.g. Config.DEFAULT.
     */
    private fun constants(): Map<Class<*>, Any> {
        val result = linkedMapOf<Class<*>, Any>()
        Files.list(classes).use { files ->
            for (file in files.iterator().asSequence().filter { it.toString().endsWith(".class") }.toList()) {
                val type = Class.forName("$packageName.${file.fileName.toString().removeSuffix(".class")}")
                if (type.isEnum) {
                    // enum constants are shared as enums, and enums are not classes for the build tools
                    continue
                }
                for (holder in listOfNotNull(type, type.declaringClass)) {
                    for (field in holder.declaredFields) {
                        if (Modifier.isStatic(field.modifiers) && Modifier.isFinal(field.modifiers) && field.type == type) {
                            field.isAccessible = true
                            result[type] = field.get(null)
                        }
                    }
                }
            }
        }
        return result
    }

    @Test
    fun singletonsAreTheSame() {
        val constants = constants()
        assertTrue(constants.keys.containsAll(listOf(Settings::class.java, Empty::class.java,
            Config.Companion::class.java, Registry.Shared::class.java, Config::class.java)), constants.keys.toString())

        // the tools decide by types: the instances of a type are shared, not the constants of an ordinary class
        val byTypes = Cloners.builder().sharedConstants(false).build()
        for ((type, instance) in constants) {
            val sharedAtRuntime = byTypes.clone(instance) === instance
            val skippedByTools = neverCopied(type).map { it.contains("singleton") }.orElse(false)
            assertEquals(sharedAtRuntime, skippedByTools, type.name)
        }
        assertEquals(false, byTypes.clone(Config.DEFAULT) === Config.DEFAULT)
        // a constant is shared inside of a graph, the object given to clone() is copied
        assertEquals(true, Cloners.clone(arrayOf<Any>(Config("own"), Config.DEFAULT))[1] === Config.DEFAULT)
        assertEquals(false, Cloners.clone(Config.DEFAULT) === Config.DEFAULT)
    }

    /**
     * The class of a constant with a body extends the enum and is not marked as an enum itself.
     */
    @Test
    fun enumConstantsWithBodiesAreSharedAndSkipped() {
        for (operation in Operation.values()) {
            val type = operation.javaClass
            assertEquals(Operation::class.java, type.superclass)
            assertSame(operation, Cloners.clone(operation))
            assertTrue(neverCopied(type).map { it.contains("enum constant") }.orElse(false), type.name)
            assertEquals(false, hierarchy.targetProblem(type.name.replace('.', '/')).isPresent, type.name)
        }
    }

    @Test
    fun jobsAreNeverCopied() {
        assertThrows(UncopyableObjectException::class.java) { Cloners.clone(Task()) }
        assertTrue(neverCopied(Task::class.java).isPresent)
    }

    @Test
    fun ordinaryClassesAreCopied() {
        for (type in listOf(Address::class.java, Customer::class.java, Account::class.java, Holder::class.java,
            Config::class.java)) {
            assertEquals(false, neverCopied(type).isPresent, type.name)
        }
        assertTrue(neverCopied(Class.forName("$packageName.ModelKt")).isPresent)
    }

}
