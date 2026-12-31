package com.acme.kotlin

data class Address(val city: String, val zip: Int)

data class Customer(val name: String, val address: Address, val tags: MutableList<String>)

class Account(id: Long) {
    var id: Long = id
        private set
    lateinit var owner: Customer
    val history = mutableListOf<String>()
}

object Settings {
    var level = 1
}

data object Empty

sealed interface Shape
data class Circle(val radius: Double) : Shape
data class Square(val side: Double) : Shape

enum class Status { NEW, DONE }

enum class Operation {

    PLUS {
        override fun apply(a: Int, b: Int) = a + b
    },

    MINUS {
        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int

}

@JvmInline
value class Money(val cents: Long)

class Holder(
    val settings: Settings = Settings,
    val empty: Empty = Empty,
    val emptyList: List<String> = emptyList(),
    val emptyMap: Map<String, Int> = emptyMap(),
    val emptySet: Set<String> = emptySet(),
    val list: List<String> = listOf("a", "b"),
    val single: List<String> = listOf("x"),
    val map: Map<String, Int> = mapOf("a" to 1),
    val set: Set<String> = setOf("a"),
    val range: IntRange = 1..3,
    val pair: Pair<String, Int> = "a" to 1,
    val shapes: List<Shape> = listOf(Circle(1.0), Square(2.0)),
    val status: Status = Status.DONE,
    val money: Money = Money(100),
    val optionalMoney: Money? = Money(200),
)

class Counter {
    val items = mutableListOf("a")
    // captures this
    val count: () -> Int = { items.size }
    val bound: () -> Int = items::size
    val stateless: (String) -> String = { it.trim() }
    // a class-based lambda, as Kotlin 1.x compiles them
    val classBased: () -> Int = @JvmSerializableLambda { items.size }
    val lazyCount: Int by lazy { items.size }
}

class Config(val name: String) {
    val values = mutableListOf<String>()

    companion object {
        val DEFAULT = Config("default")
        var created = 0
    }
}

class Registry {
    companion object Shared {
        val entries = mutableListOf<String>()
    }
}

/** A nested class, an instance of which the companion of the outer class keeps: an ordinary class. */
class Report(var format: Format = DEFAULT_FORMAT) {
    class Format(var name: String)

    companion object {
        val DEFAULT_FORMAT = Format("default")
    }
}

/** A class nested in an object which keeps an instance of it: an ordinary class. */
object Defaults {
    class Options(var level: Int)

    val STANDARD = Options(1)
}

/** A class with a public constructor which keeps one of its instances in INSTANCE: an ordinary class. */
class Preferences(var level: Int) {
    companion object {
        @JvmField
        val INSTANCE = Preferences(0)
    }
}

/** A class without a constructor for others and with its only instance in INSTANCE: a singleton. */
class Single private constructor() {
    val names = mutableListOf<String>()

    companion object {
        @JvmField
        val INSTANCE = Single()
    }
}

class Usage(
    val config: Config = Config.DEFAULT,
    val companion: Config.Companion = Config,
    val named: Registry.Shared = Registry.Shared,
    val unit: Unit = Unit,
)

class Task(job: kotlinx.coroutines.Job = kotlinx.coroutines.Job()) : kotlinx.coroutines.Job by job

// makes the file facade class ModelKt
fun describe(address: Address) = "${address.city} ${address.zip}"
