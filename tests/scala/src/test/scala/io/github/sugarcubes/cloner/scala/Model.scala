package io.github.sugarcubes.cloner.scala

import scala.collection.mutable

/** A mutable value: copies must not share it. */
final class Box(var value: Int) {

  override def equals(other: Any): Boolean = other match {
    case box: Box => box.value == value
    case _ => false
  }

  override def hashCode: Int = value

}

sealed trait Status

case object Active extends Status

case object Blocked extends Status

final case class Address(city: String, street: Option[String])

final case class Customer(name: String, address: Address, tags: List[String], status: Status,
  boxes: List[Box], scores: Map[String, Int], ids: Set[Int], history: Vector[Box], note: Option[Box])

/** An object with state: shared, as the Scala code refers to it by its name. */
object Settings {

  var debug: Boolean = false

  val boxes: mutable.ArrayBuffer[Box] = mutable.ArrayBuffer(new Box(1))

}

final class Config(val name: String)

object Config {

  val DEFAULT: Config = new Config("default")

}

final class Lazy(base: Int) {

  lazy val value: Box = new Box(base * 2)

  @volatile var calls: Int = 0

}

final class Mutables {

  val buffer: mutable.ArrayBuffer[Box] = mutable.ArrayBuffer(new Box(1), new Box(2))

  val map: mutable.HashMap[String, Box] = mutable.HashMap("a" -> new Box(1), "b" -> new Box(2))

  val set: mutable.LinkedHashSet[String] = mutable.LinkedHashSet("x", "y")

}

final class Functions(box: Box) {

  val read: () => Int = () => box.value

  val add: Int => Int = x => x + box.value

  val constant: Int => Int = x => x + 1

}

object Color extends Enumeration {

  val Red, Green = Value

}

final class Painted(val color: Color.Value, val shades: List[Color.Value])
