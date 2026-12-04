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
package io.github.sugarcubes.cloner.jdk8.model;

import java.util.ArrayList;
import java.util.List;

public class Account extends Party {

    private static final StringBuilder DEFAULT_MEMO = new StringBuilder("memo");

    private StringBuilder memo = DEFAULT_MEMO;

    private final long number;

    private double balance;

    private boolean active = true;

    private char currency = 'E';

    private final List<String> history = new ArrayList<>();

    private Account linked;

    private final Account parent;

    private int[] limits = {1, 2};

    public Account(long number, double balance, Account parent) {
        super("owner" + number);
        this.number = number;
        this.balance = balance;
        this.parent = parent;
        history.add("opened " + number);
    }

    public long getNumber() {
        return number;
    }

    public double getBalance() {
        return balance;
    }

    public boolean isActive() {
        return active;
    }

    public char getCurrency() {
        return currency;
    }

    public List<String> getHistory() {
        return history;
    }

    public static StringBuilder defaultMemo() {
        return DEFAULT_MEMO;
    }

    public StringBuilder getMemo() {
        return memo;
    }

    public Account getLinked() {
        return linked;
    }

    public void setLinked(Account linked) {
        this.linked = linked;
    }

    public Account getParent() {
        return parent;
    }

    public int[] getLimits() {
        return limits;
    }

}
