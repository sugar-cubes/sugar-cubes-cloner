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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlaylistsTest {

    @Test
    void snapshotDoesNotChangeWithThePlaylist() {
        List<Track> tracks = new ArrayList<>(List.of(new Track("Intro"), new Track("Outro")));
        int[] ratings = {4, 5};
        Playlist playlist = new Playlist("Morning", tracks, ratings);

        Playlist snapshot = Playlists.snapshot(playlist);
        // whoever made the playlist changes what it holds
        tracks.add(new Track("Bonus"));
        ratings[0] = 1;
        playlist.tracks().get(0).play();

        Assertions.assertEquals(3, playlist.tracks().size());
        Assertions.assertEquals(2, snapshot.tracks().size());
        Assertions.assertArrayEquals(new int[] {4, 5}, snapshot.ratings());
        Assertions.assertEquals(0, snapshot.tracks().get(0).getPlays());
        Assertions.assertEquals("Morning", snapshot.name());
    }

    @Test
    void snapshotIsARecordOfTheSameKind() {
        Playlist playlist = new Playlist("Morning", new ArrayList<>(List.of(new Track("Intro"))), new int[] {3});

        Playlist snapshot = Playlists.snapshot(playlist);

        Assertions.assertNotSame(playlist, snapshot);
        Assertions.assertNotSame(playlist.ratings(), snapshot.ratings());
        Assertions.assertNotSame(playlist.tracks().get(0), snapshot.tracks().get(0));
        Assertions.assertEquals("Intro", snapshot.tracks().get(0).getTitle());
        // the view of the copy cannot be changed either
        Assertions.assertThrows(UnsupportedOperationException.class, () -> snapshot.tracks().add(new Track("Bonus")));
    }

}
