package com.acme.groovy

import groovy.transform.CompileStatic
import groovy.transform.EqualsAndHashCode
import groovy.transform.Immutable

@EqualsAndHashCode
class Box {

    int value

}

/**
 * A dynamic class: the first dynamic call sets the field metaClass.
 */
@EqualsAndHashCode
class Customer {

    String name

    List<Box> boxes = []

    Map<String, Box> named = [:]

    GString greeting

    IntRange range = 1..5

    def describe() {
        "$name: ${boxes*.value}"
    }

}

@CompileStatic
@EqualsAndHashCode
class Order {

    String id

    List<Box> lines = []

    int total() {
        (int) lines.sum { Box it -> it.value } ?: 0
    }

}

@Immutable
class Point {

    int x

    int y

}

class Counter {

    Box box = new Box(value: 1)

    Closure<Integer> next = { -> ++box.value }

}

class Holder {

    Box box = new Box(value: 5)

    Closure<Integer> read

    Holder() {
        Box captured = box
        read = { -> captured.value }
    }

}

enum Operation {

    PLUS {

        int apply(int a, int b) {
            a + b
        }

    }

    abstract int apply(int a, int b)

}

trait Named {

    String nickname

}

class Person implements Named {

    int age

}
