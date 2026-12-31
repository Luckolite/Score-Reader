// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedStemTest {
    private static final int SIZE = 200;

    static ScorePageInterpretation score() {
        var bar = new MeasureRegion(0, 1, .09f, .91f);
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < 3; i++) {
            notes.add(new ScoreNoteEvent(0, .25f + .25f * i, 4 - i, 0, 1, .5f + .05f * i,
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
            var owner = new ScoreBeamSource.Anchor(0, i);
            origins.add(Optional.of(owner));
            columns.add(new ScoreBeamSource.Column(List.of(owner)));
        }
        var source = new ScoreBeamSource(List.of(new ScoreBeamSource.Group(
                "descending", columns, List.of(1, 1), List.of())), List.of(), origins);
        return new ScorePageInterpretation(List.of(bar), notes).withBeamSource(source);
    }

    private static byte[] image() {
        byte[] ink = new byte[SIZE * SIZE];
        Arrays.fill(ink, (byte) 255);
        for (int y = 44; y <= 100; y++) ink[y * SIZE + 61] = 0;
        for (int y = 100; y <= 160; y++) ink[y * SIZE + 39] = 0;
        for (int y = 49; y <= 94; y++) {
            int x = Math.min(76, 63 + (y - 49) / 2);
            Arrays.fill(ink, y * SIZE + x - 2, y * SIZE + x + 3, (byte) 0);
        }
        for (int y = 93; y <= 107; y++) Arrays.fill(ink, y * SIZE + 39, y * SIZE + 62, (byte) 0);
        return ink;
    }

    @Test public void returnsOneMarkWithoutNewAttacks() {
        var score = score();
        var result = ScoreOpposedStem.capture(score, image(), image(), SIZE, SIZE);
        assertEquals(score.notes(), result.notes());
        assertEquals(score.beamSource(), result.beamSource());
        assertEquals(1, result.expressiveEvents().size());
        assertEquals(0, ScoreOpposedStem.owner(result.expressiveEvents().get(0), result.notes()));
        assertEquals(result, ScoreOpposedStem.capture(result, image(), image(), SIZE, SIZE));
    }

    @Test public void rejectsSeparateUpperRailAndMissingDownShaft() {
        var score = score();
        var rail = image();
        for (int y = 20; y < 44; y++) rail[y * SIZE + 61] = 0;
        assertSame(score, ScoreOpposedStem.capture(score, rail, image(), SIZE, SIZE));
        var plain = image();
        Arrays.fill(plain, 110 * SIZE, 160 * SIZE, (byte) 255);
        assertSame(score, ScoreOpposedStem.capture(score, image(), plain, SIZE, SIZE));
        var missing = image();
        Arrays.fill(missing, 40 * SIZE, 80 * SIZE, (byte) 255);
        assertSame(score, ScoreOpposedStem.capture(score, missing, missing.clone(), SIZE, SIZE));
    }
}
