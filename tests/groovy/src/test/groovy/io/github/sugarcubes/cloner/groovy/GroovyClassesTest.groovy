package io.github.sugarcubes.cloner.groovy

import io.github.sugarcubes.cloner.Cloners
import io.github.sugarcubes.cloner.CloningMode
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

import static org.junit.jupiter.api.Assertions.*

class GroovyClassesTest {

    private static <T> T cloneOf(T value, CloningMode mode) {
        Cloners.builder().mode(mode).build().clone(value)
    }

    private static Customer customer() {
        def name = 'Ann'
        new Customer(name: name, boxes: [new Box(value: 1), new Box(value: 2)],
            named: [a: new Box(value: 3)], greeting: "Hello, $name")
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void dynamicObjectsAreCopied(CloningMode mode) {
        Customer original = customer()
        // a dynamic call: the field metaClass is set
        assertEquals('Ann: [1, 2]', original.describe().toString())

        Customer clone = cloneOf(original, mode)

        assertNotSame(original, clone)
        assertEquals(original, clone)
        assertNotSame(original.boxes[0], clone.boxes[0])
        assertEquals('Ann: [1, 2]', clone.describe().toString())
        assertEquals('Hello, Ann', clone.greeting.toString())
        assertEquals(15, clone.range.sum())
        assertSame(original.@metaClass, clone.@metaClass)
        assertNotNull(clone.@metaClass)
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void staticObjectsAreCopied(CloningMode mode) {
        Order original = new Order(id: 'o1', lines: [new Box(value: 2), new Box(value: 3)])
        original.total()
        original.metaClass

        Order clone = cloneOf(original, mode)

        assertEquals(original, clone)
        assertEquals(5, clone.total())
        assertNotSame(original.lines[1], clone.lines[1])
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void immutableObjectsAreEqual(CloningMode mode) {
        Point original = new Point(1, 2)
        original.toString()

        assertEquals(original, cloneOf(original, mode))
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void closuresAreCopiedWithTheirOwners(CloningMode mode) {
        Counter original = new Counter()
        original.next()

        Counter clone = cloneOf(original, mode)

        assertEquals(3, clone.next())
        assertEquals(3, clone.box.value)
        assertEquals(2, original.box.value)
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void closuresCopyCapturedValues(CloningMode mode) {
        Holder original = new Holder()

        Holder clone = cloneOf(original, mode)
        original.box.value = 6

        assertEquals(6, original.read())
        assertEquals(5, clone.read())
    }

    @ParameterizedTest
    @EnumSource(CloningMode)
    void traitsAreCopied(CloningMode mode) {
        Person original = new Person(nickname: 'nick', age: 30)

        Person clone = cloneOf(original, mode)

        assertEquals('nick', clone.nickname)
        assertEquals(30, clone.age)
    }

    @Test
    void expandoIsCopied() {
        Expando original = new Expando(name: 'x', box: new Box(value: 1))
        original.twice = { -> box.value * 2 }

        Expando clone = Cloners.clone(original)
        clone.box.value = 4

        assertEquals(1, original.box.value)
        assertEquals('x', clone.name)
    }

}
