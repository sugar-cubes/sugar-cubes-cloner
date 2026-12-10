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
package io.github.sugarcubes.cloner;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * Copy constructors nested deeper than the context allows are created later; a record needs its components complete
 * at once.
 */
class DeferredCopyConstructorTest {

    record Holder(Link link) {
    }

    /**
     * A chain longer than the depth of nested copy constructors, every even link also holds the next one in a record.
     */
    static final class Link {

        final int value;

        Link next;

        Holder holder;

        Link(int value) {
            this.value = value;
        }

        private Link(CopyConstructors marker, Link original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.value = original.value;
            this.next = (Link) CopyConstructors.copy(context, original.next, this, Link.class, "next");
            this.holder = (Holder) CopyConstructors.copy(context, original.holder, this, Link.class, "holder");
        }

        static Link chain(int length) {
            Link head = null;
            for (int k = length - 1; k >= 0; k--) {
                Link link = new Link(k);
                link.next = head;
                link.holder = head != null && k % 2 == 0 ? new Holder(head) : null;
                head = link;
            }
            return head;
        }

    }

    @Test
    void executorOfOneThreadCreatesTheDeferredObjects() {
        Link original = Link.chain(200);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();

            // the copy of the array runs the copy of the chain in the worker
            Object[] clones = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> cloner.clone(new Object[] {original}));
            Link clone = (Link) clones[0];

            int count = 0;
            for (Link link = clone; link != null; link = link.next) {
                Assertions.assertEquals(count, link.value);
                if (link.holder != null) {
                    Assertions.assertSame(link.next, link.holder.link());
                }
                count++;
            }
            Assertions.assertEquals(200, count);
        }
        finally {
            executor.shutdownNow();
        }
    }

}
