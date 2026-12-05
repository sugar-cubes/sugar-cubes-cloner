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
package com.acme.examples.undo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

import io.github.sugarcubes.cloner.Cloners;

/**
 * Edits a document with undo: a deep copy of the document before every change is the state to return to. No code in
 * {@link Document} is needed for it, neither {@code Cloneable} nor a copy constructor.
 */
public class Editor {

    private Document document;

    private final Deque<Document> history = new ArrayDeque<>();

    public Editor(Document document) {
        this.document = document;
    }

    public Document getDocument() {
        return document;
    }

    /**
     * Changes the document, keeps the state before the change.
     *
     * @param change change
     */
    public void edit(Consumer<Document> change) {
        history.push(Cloners.clone(document));
        change.accept(document);
    }

    /**
     * Returns to the state before the last change.
     */
    public void undo() {
        document = history.pop();
    }

}
