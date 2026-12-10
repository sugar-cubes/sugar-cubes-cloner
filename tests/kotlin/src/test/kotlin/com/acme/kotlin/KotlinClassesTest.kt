package com.acme.kotlin

import io.github.sugarcubes.cloner.Cloner
import io.github.sugarcubes.cloner.Cloners
import io.github.sugarcubes.cloner.CloningMode
import io.github.sugarcubes.cloner.CopyAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

class KotlinClassesTest {

    companion object {
        @JvmStatic
        fun cloners(): Stream<Arguments> = Stream.of(
            Arguments.of("generated", Cloners.builder().generatedCopiers(true).build()),
            Arguments.of("by fields", Cloners.builder().generatedCopiers(false).build()),
            Arguments.of("parallel", Cloners.builder().mode(CloningMode.PARALLEL).build()),
        )
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun dataClasses(name: String, cloner: Cloner) {
        val original = Customer("Ann", Address("Minsk", 220000), mutableListOf("vip"))

        val clone = cloner.clone(original)

        assertEquals(original, clone)
        assertNotSame(original, clone)
        assertNotSame(original.address, clone.address)
        assertNotSame(original.tags, clone.tags)
        assertEquals(original.copy(), clone)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun privateSettersAndLateinit(name: String, cloner: Cloner) {
        val original = Account(7).apply {
            owner = Customer("Bob", Address("Brest", 224000), mutableListOf())
            history += "opened"
        }

        val clone = cloner.clone(original)

        assertEquals(7, clone.id)
        assertEquals(original.owner, clone.owner)
        assertNotSame(original.owner, clone.owner)
        assertEquals(listOf("opened"), clone.history)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun objectsAreShared(name: String, cloner: Cloner) {
        val clone = cloner.clone(Holder())

        assertSame(Settings, clone.settings)
        assertSame(Empty, clone.empty)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun emptyCollectionsAreShared(name: String, cloner: Cloner) {
        val original = Holder()

        val clone = cloner.clone(original)

        assertSame(original.emptyList, clone.emptyList)
        assertSame(original.emptyMap, clone.emptyMap)
        assertSame(original.emptySet, clone.emptySet)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun standardTypes(name: String, cloner: Cloner) {
        val original = Holder()

        val clone = cloner.clone(original)

        assertEquals(original.list, clone.list)
        assertEquals(original.single, clone.single)
        assertEquals(original.map, clone.map)
        assertEquals(original.set, clone.set)
        assertEquals(original.range, clone.range)
        assertEquals(original.pair, clone.pair)
        assertEquals(original.shapes, clone.shapes)
        assertNotSame(original.shapes[0], clone.shapes[0])
        assertSame(Status.DONE, clone.status)
        assertEquals(original.money, clone.money)
        assertEquals(original.optionalMoney, clone.optionalMoney)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun lambdas(name: String, cloner: Cloner) {
        val original = Counter()

        val clone = cloner.clone(original)
        clone.items += "b"

        assertEquals(2, clone.count())
        assertEquals(2, clone.bound())
        assertEquals(2, clone.classBased())
        assertEquals(1, original.count())
        assertSame(original.stateless, clone.stateless)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun lazyDelegate(name: String, cloner: Cloner) {
        val original = Counter()

        val clone = cloner.clone(original)
        clone.items += "b"

        // the initializer captures the clone
        assertEquals(2, clone.lazyCount)
        assertEquals(1, original.lazyCount)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun initializedLazyKeepsItsValue(name: String, cloner: Cloner) {
        val original = Counter()
        assertEquals(1, original.lazyCount)

        val clone = cloner.clone(original)
        clone.items += "b"

        assertEquals(1, clone.lazyCount)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun companionObjectsAreShared(name: String, cloner: Cloner) {
        val original = Usage()

        val clone = cloner.clone(original)

        assertSame(Config.Companion, clone.companion)
        assertSame(Registry.Shared, clone.named)
        assertSame(Unit, clone.unit)
    }

    /**
     * A class is not a singleton because another class, or its own companion, keeps one of its instances in a val.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun instancesOfOrdinaryClassesKeptInValsAreCopied(name: String, cloner: Cloner) {
        val format = Report.Format("custom")
        val options = Defaults.Options(5)
        val preferences = Preferences(5)

        val clone = cloner.clone(listOf(Report(format), options, preferences))

        assertNotSame(format, (clone[0] as Report).format)
        assertEquals("custom", (clone[0] as Report).format.name)
        assertNotSame(options, clone[1])
        assertEquals(5, (clone[1] as Defaults.Options).level)
        assertNotSame(preferences, clone[2])
        assertEquals(5, (clone[2] as Preferences).level)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun classWithoutConstructorForOthersAndWithInstanceIsShared(name: String, cloner: Cloner) {
        assertSame(Single.INSTANCE, cloner.clone(listOf(Single.INSTANCE))[0])
        assertSame(Defaults, cloner.clone(listOf(Defaults))[0])
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cloners")
    fun constantsOfOrdinaryClassesAreShared(name: String, cloner: Cloner) {
        val original = Usage()

        val clone = cloner.clone(original)

        // Config is an ordinary class with a default instance in its companion, kept in a static final field of
        // Config: a constant of the class
        assertSame(Config.DEFAULT, clone.config)
    }

    @org.junit.jupiter.api.Test
    fun constantsOfOrdinaryClassesAreCopiedIfNotShared() {
        val clone = Cloners.builder().sharedConstants(false).build().clone(Usage())

        assertNotSame(Config.DEFAULT, clone.config)
        assertEquals("default", clone.config.name)
    }

    @org.junit.jupiter.api.Test
    fun objectCanBeSharedExplicitly() {
        val cloner = Cloners.builder().typeAction(Settings::class.java, CopyAction.ORIGINAL).build()

        assertSame(Settings, cloner.clone(Holder()).settings)
    }

    @org.junit.jupiter.api.Test
    fun extensionFunction() {
        val original = Address("Minsk", 1)

        val clone = original.deepCopy()

        assertEquals(original, clone)
        assertNotSame(original, clone)
        assertTrue(clone is Address)
    }

    private fun <T> T.deepCopy(): T = Cloners.clone(this)
}
