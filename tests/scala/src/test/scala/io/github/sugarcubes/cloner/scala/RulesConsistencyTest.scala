package io.github.sugarcubes.cloner.scala

import io.github.sugarcubes.cloner.{Cloners, UncopyableObjectException}
import org.junit.jupiter.api.Assertions._
import org.junit.jupiter.api.Test

import scala.concurrent.Promise

/** The cloner at runtime (by reflection) and the build tools (by bytecode) recognize the same Scala classes. */
class RulesConsistencyTest {

  @Test
  def singletonsAreSharedAndSkipped(): Unit = {
    for (singleton <- Seq[AnyRef](Nil, None, Active, Settings, Config, Color, Map.empty, Vector.empty)) {
      assertSame(singleton, Cloners.clone(singleton), singleton.getClass.getName)
      assertTrue(ToolsRules.neverCopied(singleton.getClass).map[Boolean](_.contains("singleton")).orElse(false),
        singleton.getClass.getName)
    }
  }

  @Test
  def ordinaryClassesAreCopied(): Unit = {
    val customer = Customer("Ann", Address("Minsk", None), Nil, Active, Nil, Map.empty, Set.empty, Vector.empty, None)
    for (value <- Seq[AnyRef](new Box(1), customer, customer.address, new Config("c"), List(1), Some(1),
      new Functions(new Box(1)), Color.Red)) {
      assertNotSame(value, Cloners.clone(value), value.getClass.getName)
      assertFalse(ToolsRules.neverCopied(value.getClass).isPresent, value.getClass.getName)
    }
  }

  @Test
  def futuresAreNeverCopied(): Unit = {
    val future = Promise[Int]().future

    assertThrows(classOf[UncopyableObjectException], () => Cloners.clone(future))
    assertTrue(ToolsRules.neverCopied(future.getClass).isPresent)
  }

}
