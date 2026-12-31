package com.acme.groovy

import io.github.sugarcubes.cloner.Cloners
import io.github.sugarcubes.cloner.tools.BuildBytecode
import io.github.sugarcubes.cloner.tools.enhancement.ClassHierarchy
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.*

/**
 * The cloner at runtime (by reflection) and the build tools (by bytecode) recognize the same Groovy classes.
 */
class RulesConsistencyTest {

    private final ClassHierarchy hierarchy = new ClassHierarchy(ClassMasks.of(['**'])) {

        @Override
        ClassInfo find(String name) {
            InputStream resource = RulesConsistencyTest.classLoader.getResourceAsStream(name + '.class')
            resource == null ? null : resource.withCloseable { ClassInfo.read(it.bytes, BuildBytecode.ASM) }
        }

        @Override
        boolean isLocal(String name) {
            false
        }

    }

    private Optional<String> neverCopied(Class<?> type) {
        hierarchy.neverCopied(type.name.replace('.', '/'))
    }

    @Test
    void metaClassesAreSharedAndSkipped() {
        Customer customer = new Customer(name: 'Ann')
        customer.describe()
        MetaClass metaClass = customer.@metaClass

        assertSame(metaClass, Cloners.clone(metaClass))
        assertTrue(neverCopied(metaClass.getClass()).map { it.contains('meta class') }.orElse(false))
    }

    @Test
    void enumConstantsWithBodiesAreSharedAndSkipped() {
        Class<?> type = Operation.PLUS.getClass()
        assertEquals(Operation, type.superclass)
        assertSame(Operation.PLUS, Cloners.clone(Operation.PLUS))
        assertTrue(neverCopied(type).map { it.contains('enum constant') }.orElse(false))
    }

    @Test
    void ordinaryClassesAreCopied() {
        Counter counter = new Counter()
        for (Object value : [new Box(value: 1), new Customer(name: 'Ann'), new Order(id: 'o'), new Point(1, 2),
                             counter, counter.next, new Person(nickname: 'n')]) {
            assertNotSame(value, Cloners.clone(value), value.getClass().name)
            assertFalse(neverCopied(value.getClass()).isPresent(), value.getClass().name)
        }
    }

}
