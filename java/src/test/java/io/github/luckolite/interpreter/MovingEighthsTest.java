// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MovingEighthsTest {
    private static final int W = 640, H = 320, G = 16;
    private final byte[] ink = new byte[W * H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<Integer> owners = new ArrayList<>();

    private void rect(byte[] plane, int x, int y, int width, int height, int value) {
        for (int v = y; v < y + height; v++)
            Arrays.fill(plane, v * W + x, v * W + x + width, (byte) value);
    }

    private void head(int x, int y, int beam, int stem) {
        rect(ink, x - 10, y - 6, 20, 12, 0);
        owners.add(notes.size());
        notes.add(new ScoreNoteEvent(0, (float)x / W, (224 - y) / 8, 1, 2, (float)y / H, false, 0, beam)
                .withBeamAndStem(beam, stem, beam == 1 ? 0 : 1));
    }

    public MovingEighthsTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 8; i++) {
            int x = 40 + i * 80;
            int y = i % 2 == 0 ? 152 : 160;
            head(x, y, i % 2, i % 2);
            rect(ink, x + 9, 100, 2, y - 100, 0);
            if (i % 4 == 0) rect(ink, x + 9, 98, 242, 9, 0);
            if (i % 2 == 1) continue;
            int tail = y + (i == 0 ? 16 : i == 2 ? 32 : 0);
            if (i < 4) head(x, tail, 0, -1);
            rect(ink, x - 10, y, 2, tail + 51 - y, 0);
        }
    }

    private List<ScoreNoteEvent> read(byte[] source) {
        return UnisonPhraseInk.opposedBeamValues(notes, owners, List.of(),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(160, 224, G, 1, 2)), ink, source, W, H);
    }

    @Test public void preservesDistinctAttacksAndReusesOnlyProvedOwners() {
        var result = read(ink.clone());
        assertEquals(13, result.size());
        assertEquals(List.of(3, 6, 8), owners.subList(10, 13));
        assertEquals(8, result.stream().filter(n -> n.beamCount() == 1 && n.stemDirection() == 1).count());
        assertEquals(5, result.stream().filter(n -> n.beamCount() == 0 && n.stemDirection() == -1).count());
        for (int i = 10; i < 13; i++) {
            assertEquals(notes.get(owners.get(i)).pageY(), result.get(i).pageY(), 0);
            assertEquals(1, result.get(i).unbeamedDurationBeats(), 0);
        }
    }

    @Test public void brokenOrBranchedBeamsCannotCreateVoices() {
        for (int[] box : new int[][] {{78, 96, 9, 15, 255}, {84, 113, 37, 6, 0},
                {449, 116, 120, 5, 0}, {183, 162, 16, 12, 255}, {506, 169, 24, 7, 0}}) {
            var source = ink.clone();
            rect(source, box[0], box[1], box[2], box[3], box[4]);
            assertTrue(Arrays.toString(box), notes == read(source));
            assertEquals(notes.size(), owners.size());
        }
    }

    @Test public void abstainsOnAnIncompleteOrConflictingPulse() {
        assertSame(notes, read(ink));
        var lower = notes.get(4);
        notes.set(4, lower.withBeamAndStem(2, -1, 0));
        assertSame(notes, read(ink.clone()));
        notes.set(4, lower);
        owners.remove(7);
        notes.remove(7);
        assertSame(notes, read(ink.clone()));
    }
}
