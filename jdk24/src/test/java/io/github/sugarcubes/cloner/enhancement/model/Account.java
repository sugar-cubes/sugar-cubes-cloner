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
package io.github.sugarcubes.cloner.enhancement.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Classes which get copy constructors in the tests of the enhancement, and whose serial versions are computed.
 */
public class Account implements Serializable, Comparable<Account> {

    static final List<String> REGISTRY = new ArrayList<>();

    private static int counter;

    static {
        counter = 1;
    }

    protected final String owner;

    long balance;

    private transient int cached;

    public volatile boolean active = true;

    final int[] history = {1, 2};

    final List<Object> notes = new ArrayList<>();

    public Account(String owner) {
        this.owner = owner;
    }

    Account() {
        this("nobody");
    }

    private Account(int unused) {
        this("private");
    }

    public String getOwner() {
        return owner;
    }

    public long getBalance() {
        return balance;
    }

    public synchronized void deposit(long amount) {
        balance += amount;
    }

    protected static Supplier<String> supplier() {
        return () -> "lambda";
    }

    private void hidden() {
        cached++;
    }

    @Override
    public int compareTo(Account other) {
        return owner.compareTo(other.owner);
    }

    /**
     * Protected nested class: its class file says public, InnerClasses says protected.
     */
    protected static class Savings extends Account {

        double rate = 0.5;

        public Savings(String owner) {
            super(owner);
        }

    }

    /**
     * Inner class, holds the outer instance.
     */
    public class Statement implements Serializable {

        final String text;

        public Statement(String text) {
            this.text = text;
        }

        public Account getAccount() {
            return Account.this;
        }

    }

    /**
     * Abstract class with an abstract method.
     */
    abstract static class Abstract implements Serializable {

        abstract void run();

    }

}
