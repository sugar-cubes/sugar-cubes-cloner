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

import io.github.sugarcubes.cloner.Cloners;

/**
 * Snapshots of playlists: a deep copy of a record copies its list, its array and the tracks, so a snapshot does not
 * change with the playlist.
 *
 * <p>A record is copied by its canonical constructor, with the copies of the values of its fields: the checks of the
 * constructor run for the copy, and an accessor which wraps the value (here an unmodifiable view) does not change the
 * copy, whose field holds its own list.</p>
 */
public final class Playlists {

    private Playlists() {
    }

    /**
     * Returns a snapshot of the playlist.
     *
     * @param playlist playlist
     * @return copy which shares no mutable object with the playlist
     */
    public static Playlist snapshot(Playlist playlist) {
        return Cloners.clone(playlist);
    }

}
