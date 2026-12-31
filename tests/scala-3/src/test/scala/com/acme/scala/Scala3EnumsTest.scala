package com.acme.scala

import io.github.sugarcubes.cloner.{Cloners, CloningMode}
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

enum Planet {

  case Mercury, Venus

}

enum Shape {

  case Point

  case Circle(radius: Box)

}

/** An enum of Java, whose constants with a body are of classes extending it. */
enum Level(val weight: Int) extends java.lang.Enum[Level] {

  case Low extends Level(1)

  case High extends Level(2)

}

final class Drawing(val planet: Planet, val shapes: List[Shape])

class Scala3EnumsTest {

  @ParameterizedTest
  @EnumSource(classOf[CloningMode])
  def enumCasesMatch(mode: CloningMode): Unit = {
    val original = Drawing(Planet.Venus, List(Shape.Point, Shape.Circle(Box(3))))

    val clone = Cloners.builder().mode(mode).build().clone(original)

    val planet = clone.planet match {
      case Planet.Mercury => "mercury"
      case Planet.Venus => "venus"
    }
    val shapes = clone.shapes.map {
      case Shape.Point => "point"
      case Shape.Circle(radius) => s"circle ${radius.value}"
    }
    assertEquals("venus", planet)
    assertEquals(List("point", "circle 3"), shapes)
    assertSame(Planet.Venus, clone.planet)
    assertNotSame(original.shapes(1), clone.shapes(1))
  }

  @Test
  def constantsOfJavaEnumsAreSharedAndSkipped(): Unit = {
    for (level <- Level.values) {
      assertSame(level, Cloners.clone(level))
      assertTrue(ToolsRules.neverCopied(level.getClass).isPresent)
    }
  }

  @Test
  def casesWithoutParametersAreSharedAndSkipped(): Unit = {
    for (value <- Seq[AnyRef](Planet.Mercury, Shape.Point)) {
      assertSame(value, Cloners.clone(value))
      assertTrue(ToolsRules.neverCopied(value.getClass).map[Boolean](_.contains("singleton")).orElse(false))
    }
    val circle = Shape.Circle(Box(1))
    assertNotSame(circle, Cloners.clone(circle))
    assertFalse(ToolsRules.neverCopied(circle.getClass).isPresent)
  }

}
