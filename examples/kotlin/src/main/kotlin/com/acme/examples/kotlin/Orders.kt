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

import io.github.sugarcubes.cloner.Cloners

/**
 * An order: a data class whose properties are read-only references to mutable collections and objects.
 */
data class Order(
    val id: Long,
    val customer: String,
    val lines: MutableList<Line>,
    val notes: MutableMap<String, String>,
)

/**
 * A line of an order, changed in place.
 */
data class Line(val product: String, var quantity: Int)

/**
 * New orders from existing ones ("order again"). `copy()` of a data class is shallow: the copy shares the lines and
 * the notes with the original, and a change of one changes the other. A deep clone copies them, and `copy()` of the
 * clone changes the properties.
 */
object Orders {

    /**
     * Returns a new order with copies of the lines and the notes of the given one.
     */
    fun reorder(order: Order, id: Long): Order = Cloners.clone(order).copy(id = id)

}
