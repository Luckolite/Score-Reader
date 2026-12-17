// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class JoinedTremoloStrokesTest {
    private static ScoreNoteEvent half(float x, int step, int stem) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .4f - step * .01f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withBeamAndStem(0, stem, 2);
    }

    static ScorePageInterpretation fixture(int direction, int strokes) {
        var notes = List.of(half(.05f, 3, -1), half(.05f, 8, 1),
                half(.64f, 2, -1), half(.68f, 10, direction), half(.82f, 0, -1));
        var a = new ScoreTremoloSource.Anchor(0, 2);
        var b = new ScoreTremoloSource.Anchor(0, 4);
        var pair = new ScoreTremoloSource.Pair("joined", List.of(a), List.of(b), strokes,
                List.of(new ScoreTremoloSource.Evidence(0, .6f, .4f, .85f, .5f)),
                ScoreTremoloSource.ClockPolicy.SHARED_DURATION);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withTremoloSource(new ScoreTremoloSource(List.of(pair), List.of(
                        Optional.empty(), Optional.empty(), Optional.of(a), Optional.empty(), Optional.of(b))));
    }

    @Test public void completeOpposedLanesShareTheThirdBeat() {
        var score = fixture(1, 2);
        var notes = score.notes();
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 2; i < 5; i++) {
                assertEquals(i == 4 ? 3 : 2, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 4), 1e-7);
                assertEquals(i == 3 ? 2 : 1, ScoreNoteTiming.advanceDurationBeats(notes.get(i)), 1e-7);
            }
        }
    }

    @Test public void anUnownedAttackStillBlocksAmbiguousPairs() {
        for (int[] settings : new int[][] {{0, 2}, {-1, 2}, {1, 3}}) {
            try (var session = ScoreNoteTiming.beginTimingSession(fixture(settings[0], settings[1]))) {
                fail("accepted an unowned attack");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().contains("Unowned attack"));
            }
        }
    }

    private static byte[] ink(boolean second) {
        byte[] image = new byte[120 * 110];
        Arrays.fill(image, (byte) 255);
        for (int y = 24; y <= 85; y++)
            for (int x : new int[] {25, 26, 75, 76}) image[y * 120 + x] = 0;
        for (int y = 68; y <= 85; y++)
            if (y >= 78 || second && y <= 75) Arrays.fill(image, y * 120 + 25, y * 120 + 77, (byte) 0);
        return image;
    }

    @Test public void requiresTwoSeparateStripsInBothImages() {
        var page = ink(true);
        assertNotNull(JoinedTremoloStrokes.detect(page, page.clone(), 120, 110, 14, 33, 24, 83, 24, -1));
        assertNull(JoinedTremoloStrokes.detect(page, ink(false), 120, 110, 14, 33, 24, 83, 24, -1));
        assertNull(JoinedTremoloStrokes.detect(page, page, 120, 110, 14, 33, 24, 83, 24, -1));
        assertFalse(JoinedTremoloStrokes.endpoint(half(.2f, 0, 1).withBeamAndStem(2, 1, 0)));
    }
}
