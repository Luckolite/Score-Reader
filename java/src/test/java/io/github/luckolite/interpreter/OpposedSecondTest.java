// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class OpposedSecondTest {
    private static final int W = 96, H = 88;

    private static final class Voices {
        final byte[] labels = new byte[W * H], gray = new byte[W * H];
        byte[] raw;
        final Object upper, lower;
        Voices(boolean leftOpen, boolean rightOpen) throws Exception {
            Arrays.fill(gray, (byte) 255);
            for (int y = 6; y < 81; y++) {
                gray[y * W + 48] = 0;
                labels[y * W + 48] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            upper = body(42, 38, leftOpen);
            lower = body(54, 44, rightOpen);
            raw = gray.clone();
        }

        Object body(int x, int y, boolean open) throws Exception {
            for (int i = -5; i <= 5; i++)
                for (int j = -5; j <= 5; j++) {
                    int at = (y + j) * W + x + i;
                    if (Math.abs(j + .54f * i) < (open ? 2.6f : 0)) continue;
                    labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                    gray[at] = 0;
                }
            return IncomingTieGridScenes.make("Component", 95, x - 5, x + 5, y - 5, y + 5, (float) x, (float) y);
        }

        Object proof() throws Exception {
            var method = MergedHeadGroups.class.getDeclaredMethod("opposedSecond",
                    byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, float.class);
            method.setAccessible(true);
            return method.invoke(null, labels, gray, raw, W, H, List.of(upper, lower), 11f);
        }
    }

    @Test public void aSharedMaskCanCarryTwoDifferentValues() throws Exception {
        for (boolean topOpen : new boolean[]{false, true}) {
            var v = new Voices(topOpen, !topOpen);
            var proof = v.proof();
            assertNotNull(proof);
            var assign = proof.getClass().getDeclaredMethod("assign", ScoreNoteEvent.class, v.upper.getClass());
            assign.setAccessible(true);
            var note = IncomingTieGridScenes.note(0, 180, 240, 0, 2);
            var getter = note.getClass().getDeclaredMethod("event");
            getter.setAccessible(true);
            for (boolean top : new boolean[]{true, false}) {
                var event = (ScoreNoteEvent) assign.invoke(proof, getter.invoke(note), top ? v.upper : v.lower);
                assertEquals(top ? 1 : -1, event.stemDirection());
                assertEquals(top == topOpen ? 2 : 1, event.unbeamedDurationBeats(), 0f);
            }
        }
    }

    @Test public void aSingleStemOrContradictoryOriginalCannotSplitValues() throws Exception {
        var v = new Voices(true, false);
        Arrays.fill(v.labels, 0, 33 * W, (byte) 0);
        assertNull(v.proof());
        var other = new Voices(false, true);
        other.raw = new Voices(false, false).raw;
        assertNull(other.proof());
        assertNull(new Voices(false, false).proof());
        assertNull(new Voices(true, true).proof());
    }

    private List<?> aligned(boolean open, boolean original, boolean shaft) throws Exception {
        var v = new Voices(open, false);
        var end = v.body(54, 56, false);
        if (original) v.raw = v.gray.clone();
        if (!shaft) Arrays.fill(v.labels, 62 * W, H * W, (byte) 0);
        var notes = new java.util.ArrayList<>();
        int index = 0;
        for (Object head : List.of(v.upper, v.lower, end)) {
            boolean top = index == 0;
            Object n = IncomingTieGridScenes.note(0, top ? 42 : 54, new int[]{38, 44, 56}[index],
                    top ? 1 : 0, top ? 0 : 1, 5 - index++);
            var read = n.getClass().getDeclaredMethod("event");
            read.setAccessible(true);
            notes.add(IncomingTieGridScenes.make("DetectedNote", read.invoke(n), head, 11f));
        }
        var align = DisplacedChordAlignment.class.getDeclaredMethod("alignDisplacedSeconds", List.class,
                byte[].class, int.class, int.class, java.util.IdentityHashMap.class,
                byte[].class, byte[].class);
        align.setAccessible(true);
        return (List<?>) align.invoke(null, notes, v.gray, W, H, null, v.labels, v.raw);
    }

    private static ScoreNoteEvent read(Object note) throws Exception {
        var getter = note.getClass().getDeclaredMethod("event");
        getter.setAccessible(true);
        return (ScoreNoteEvent) getter.invoke(note);
    }

    @Test public void independentlySegmentedVoicesKeepTheUpperHalf() throws Exception {
        var notes = aligned(true, true, true);
        assertEquals(2, read(notes.get(0)).unbeamedDurationBeats(), 0f);
        assertEquals(0, read(notes.get(0)).beamCount());
        assertEquals(1, read(notes.get(0)).stemDirection());
        for (int i : new int[]{1, 2}) {
            assertEquals(1, read(notes.get(i)).unbeamedDurationBeats(), 0f);
            assertEquals(-1, read(notes.get(i)).stemDirection());
        }
    }

    @Test public void separateMasksStillRequireBothStemsAndOriginalBodies() throws Exception {
        assertEquals(1, read(aligned(false, true, true).get(0)).beamCount());
        assertEquals(1, read(aligned(true, false, true).get(0)).beamCount());
        assertEquals(1, read(aligned(true, true, false).get(0)).beamCount());
    }
}
