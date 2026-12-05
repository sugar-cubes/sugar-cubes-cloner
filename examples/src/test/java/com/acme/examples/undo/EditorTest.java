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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EditorTest {

    @Test
    void undoReturnsToTheStateBeforeTheChange() {
        Document document = new Document("draft");
        document.getParagraphs().add(new Document.Paragraph("first", new ArrayList<>(List.of("intro"))));
        Editor editor = new Editor(document);

        editor.edit(d -> {
            d.setTitle("final");
            d.getParagraphs().get(0).tags().add("changed");
            d.getParagraphs().add(new Document.Paragraph("second", new ArrayList<>()));
        });
        Assertions.assertEquals("final", editor.getDocument().getTitle());

        editor.undo();

        Document restored = editor.getDocument();
        Assertions.assertEquals("draft", restored.getTitle());
        Assertions.assertEquals(1, restored.getParagraphs().size());
        Assertions.assertEquals(List.of("intro"), restored.getParagraphs().get(0).tags());
    }

}
