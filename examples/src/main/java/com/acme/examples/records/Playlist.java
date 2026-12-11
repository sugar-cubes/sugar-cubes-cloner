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

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A record whose components are mutable: a list, an array and the tracks in the list. The record cannot be changed
 * through its accessors, but whoever passed the list or the array to its constructor still can, and so can anyone who
 * plays a track.
 *
 * @param name name
 * @param tracks tracks
 * @param ratings rating of each track
 */
public record Playlist(String name, List<Track> tracks, int[] ratings) {

    public Playlist {
        Objects.requireNonNull(name, "name");
        if (tracks.size() != ratings.length) {
            throw new IllegalArgumentException("A rating per track");
        }
    }

    /**
     * Returns the tracks, a view which cannot be changed.
     *
     * @return tracks
     */
    @Override
    public List<Track> tracks() {
        return Collections.unmodifiableList(tracks);
    }

}
