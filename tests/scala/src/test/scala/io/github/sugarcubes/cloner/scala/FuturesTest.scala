package io.github.sugarcubes.cloner.scala

import io.github.sugarcubes.cloner.{Cloners, UncopyableObjectException}
import org.junit.jupiter.api.Assertions._
import org.junit.jupiter.api.Test

import scala.concurrent.{Future, Promise}

final class Pending(val future: Future[Int])

class FuturesTest {

  @Test
  def pendingFutureIsNotCopied(): Unit = {
    val promise = Promise[Int]()

    assertThrows(classOf[UncopyableObjectException], () => Cloners.clone(new Pending(promise.future)))
    promise.success(1)
  }

  @Test
  def completedFutureIsNotCopied(): Unit = {
    assertThrows(classOf[UncopyableObjectException], () => Cloners.clone(new Pending(Future.successful(1))))
  }

}
