/*
 * Copyright 2017-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.acme.examples.kotlin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class OrdersTest {

    private fun order() = Order(
        id = 1,
        customer = "Acme",
        lines = mutableListOf(Line("book", 2), Line("pen", 10)),
        notes = mutableMapOf("delivery" to "morning"),
    )

    @Test
    fun copyOfADataClassSharesTheCollections() {
        val order = order()

        val copy = order.copy(id = 2)
        copy.lines[0].quantity = 5
        copy.notes["delivery"] = "evening"

        assertSame(order.lines, copy.lines)
        assertEquals(5, order.lines[0].quantity)
        assertEquals("evening", order.notes["delivery"])
    }

    @Test
    fun reorderCopiesTheCollectionsAndTheirElements() {
        val order = order()

        val copy = Orders.reorder(order, id = 2)

        assertEquals(order.copy(id = 2), copy)
        copy.lines[0].quantity = 5
        copy.lines.add(Line("ink", 1))
        copy.notes["delivery"] = "evening"

        assertNotSame(order.lines, copy.lines)
        assertEquals(1, order.id)
        assertEquals(listOf(Line("book", 2), Line("pen", 10)), order.lines)
        assertEquals("morning", order.notes["delivery"])
        assertEquals(3, copy.lines.size)
    }

}
