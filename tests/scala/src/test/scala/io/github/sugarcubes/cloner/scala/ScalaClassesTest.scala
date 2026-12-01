package io.github.sugarcubes.cloner.scala

import io.github.sugarcubes.cloner.{Cloners, CloningMode}
import org.junit.jupiter.api.Assertions._
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

import scala.collection.immutable.{HashMap, TreeMap}

class ScalaClassesTest {

  private def cloneOf[T](value: T, mode: CloningMode): T = Cloners.builder().mode(mode).build().clone(value)

  private def customer(): Customer = Customer("Ann", Address("Minsk", Some("Main")), List("a", "b", "c"), Active,
    List(new Box(1), new Box(2)), (1 to 10).map(k => s"k$k" -> k).toMap, (1 to 40).toSet,
    Vector.tabulate(100)(new Box(_)), Some(new Box(7)))

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def caseClassesAreCopied(mode: CloningMode): Unit = {
    val original = customer()

    val clone = cloneOf(original, mode)

    assertNotSame(original, clone)
    assertEquals(original, clone)
    assertNotSame(original.boxes.head, clone.boxes.head)
    assertNotSame(original.note.get, clone.note.get)
    assertNotSame(original.history(50), clone.history(50))
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def listsWork(mode: CloningMode): Unit = {
    val clone = cloneOf(List(new Box(1), new Box(2), new Box(3)), mode)

    assertEquals(3, clone.size)
    assertEquals(6, clone.map(_.value).sum)
    assertFalse(clone.isEmpty)
    assertTrue(clone.drop(3).isEmpty)
    assertEquals(List(1, 2, 3, 4), clone.map(_.value) :+ 4)
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def objectsAreShared(mode: CloningMode): Unit = {
    assertSame(Nil, cloneOf(Nil, mode))
    assertSame(None, cloneOf(None, mode))
    assertSame(Active, cloneOf(Active, mode))
    assertSame(Settings, cloneOf(Settings, mode))
    assertSame(Config, cloneOf(Config, mode))
    assertNotSame(Config.DEFAULT, cloneOf(Config.DEFAULT, mode))
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def patternsMatch(mode: CloningMode): Unit = {
    val clone = cloneOf(customer().copy(note = None), mode)

    val note = clone.note match {
      case None => "none"
      case Some(_) => "some"
    }
    val status = clone.status match {
      case Active => "active"
      case Blocked => "blocked"
    }
    assertEquals("none", note)
    assertEquals("active", status)
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def immutableCollectionsWork(mode: CloningMode): Unit = {
    val map = HashMap((1 to 100).map(k => k -> new Box(k)): _*)
    val tree = TreeMap((1 to 100).map(k => k -> s"v$k"): _*)
    val vector = Vector.tabulate(2000)(k => k)

    val (mapClone, treeClone, vectorClone) = cloneOf((map, tree, vector), mode)

    assertEquals(map, mapClone)
    assertEquals(new Box(50), mapClone(50))
    assertEquals(101, (mapClone + (101 -> new Box(101))).size)
    assertEquals(99, (mapClone - 1).size)
    assertEquals(tree, treeClone)
    assertEquals("v1", treeClone.head._2)
    assertEquals(Some("v77"), (treeClone + (0 -> "v0")).get(77))
    assertEquals(vector, vectorClone)
    assertEquals(2001, (vectorClone :+ 1).size)
    assertEquals(1999, vectorClone.updated(5, 0).last)
    assertTrue(Vector.empty[Int] == cloneOf(Vector.empty[Int], mode))
    assertTrue(cloneOf(Map.empty[Int, Int], mode).isEmpty)
    assertEquals(Set(1), cloneOf(Set.empty[Int], mode) + 1)
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def mutableCollectionsAreIndependent(mode: CloningMode): Unit = {
    val original = new Mutables

    val clone = cloneOf(original, mode)
    clone.buffer += new Box(3)
    clone.map("a").value = 10
    clone.set += "z"

    assertEquals(2, original.buffer.size)
    assertEquals(3, clone.buffer.size)
    assertEquals(1, original.map("a").value)
    assertEquals(Some(new Box(2)), clone.map.get("b"))
    assertEquals(List("x", "y", "z"), clone.set.toList)
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def lazyValuesWork(mode: CloningMode): Unit = {
    val fresh = new Lazy(1)
    val evaluated = new Lazy(2)
    evaluated.value

    val freshClone = cloneOf(fresh, mode)
    val evaluatedClone = cloneOf(evaluated, mode)

    assertEquals(new Box(2), freshClone.value)
    assertEquals(new Box(4), evaluatedClone.value)
    assertNotSame(evaluated.value, evaluatedClone.value)
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def functionsAreCopied(mode: CloningMode): Unit = {
    val box = new Box(5)
    val original = new Functions(box)

    val clone = cloneOf(original, mode)
    box.value = 6

    assertEquals(6, original.read())
    assertEquals(5, clone.read())
    assertEquals(6, clone.add(1))
    assertEquals(2, clone.constant(1))
  }

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def enumerationValuesMatch(mode: CloningMode): Unit = {
    val clone = cloneOf(new Painted(Color.Green, List(Color.Red, Color.Green)), mode)

    val name = clone.color match {
      case Color.Red => "red"
      case Color.Green => "green"
    }
    assertEquals("green", name)
    assertEquals(Color.Green, clone.color)
    assertEquals(List(Color.Red, Color.Green), clone.shades)
    assertEquals(Color.Green.id, clone.color.id)
    assertEquals("Green", clone.color.toString)
  }

}
