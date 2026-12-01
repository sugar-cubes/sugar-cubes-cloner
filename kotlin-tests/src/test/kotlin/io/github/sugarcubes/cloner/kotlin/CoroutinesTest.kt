package io.github.sugarcubes.cloner.kotlin

import io.github.sugarcubes.cloner.Cloners
import io.github.sugarcubes.cloner.CopyAction
import io.github.sugarcubes.cloner.Predicates
import io.github.sugarcubes.cloner.UncopyableObjectException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CoroutinesTest {

    class Service(val scope: CoroutineScope) {
        val names = mutableListOf("a")
    }

    @Test
    fun scopeFailsUntilAnActionIsChosen() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val original = Service(scope)

            assertThrows(UncopyableObjectException::class.java) { Cloners.clone(original) }

            val clone = Cloners.builder()
                .typeAction(Predicates.subclass(CoroutineScope::class.java), CopyAction.ORIGINAL)
                .build()
                .clone(original)
            assertSame(scope, clone.scope)
        }
        finally {
            scope.cancel()
        }
    }

}
