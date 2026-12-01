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
package io.github.sugarcubes.cloner.generated.model;

/**
 * A doubly linked list with an index: links reference each other by non-final fields.
 */
public class Chain {

    /**
     * Link of the chain.
     */
    public static class Link {

        private final String key;

        private Link earlier;

        private Link later;

        Link(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }

        public Link getEarlier() {
            return earlier;
        }

        public Link getLater() {
            return later;
        }

    }

    private Link first;

    private Link last;

    private final Link[] index = new Link[8];

    /**
     * Appends a link.
     *
     * @param key key of the link
     */
    public void add(String key) {
        Link link = new Link(key);
        if (last == null) {
            first = link;
        }
        else {
            last.later = link;
            link.earlier = last;
        }
        last = link;
        index[Math.floorMod(key.hashCode(), index.length)] = link;
    }

    public Link getFirst() {
        return first;
    }

    public Link getLast() {
        return last;
    }

    public Link[] getIndex() {
        return index;
    }

}
