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
package com.acme.examples.records;

/**
 * A track of a playlist, a mutable class: it counts its plays.
 */
public final class Track {

    private final String title;

    private int plays;

    public Track(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    public int getPlays() {
        return plays;
    }

    /**
     * Counts a play of the track.
     */
    public void play() {
        plays++;
    }

}
