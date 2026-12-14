// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PianoHookAndBeamAliasesTest {
    static final int W = 400;
    static void box(byte[] ink, int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i * W + x, i * W + x + w, (byte) 40);
    }

    private static ScoreNoteEvent note(int height, int x, int y, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, y / (float) height, false, 0, beams,
                2, beams > 0 ? 0 : 1, 1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 1, List.of(), List.of());
    }

    @Test public void quarterHookNeedsTipWaistAndBilateralFork() {
        int height = 360;
        var ink = new byte[W * height];
        Arrays.fill(ink, (byte) 230);
        box(ink, 106, 165, 2, 33);
        box(ink, 102, 174, 11, 9);
        box(ink, 95, 196, 16, 5);
        box(ink, 95, 201, 6, 5);
        box(ink, 109, 201, 4, 5);
        var input = score(List.of(note(height, 100, 200, 3, 1, 1)));
        var fixed = PianoHookAndBeamAliases.apply(input, ink, ink.clone(), W, height);
        assertTrue(fixed.notes().isEmpty());
        assertEquals(1, fixed.rests().size());
        assertEquals(1, fixed.rests().get(0).durationBeats(), 0);
        assertEquals(0, fixed.clockContextSource().noteCount());
        assertEquals(1, fixed.clockContextSource().restCount());
        for (int y : new int[]{165,178,192,202}) {
            var raw = ink.clone();
            Arrays.fill(raw, y * W, (y + 1) * W, (byte) 230);
            assertTrue("erasure row " + y, input == PianoHookAndBeamAliases.apply(input, raw, ink, W, height));
        }
        var occupied = ink.clone();
        box(ink, 101, 201, 9, 4);
        assertSame(input, PianoHookAndBeamAliases.apply(input, occupied, ink, W, height));
    }

    @Test public void doubleRailsAndBothQuarterStemsMustSurvive() {
        int height = 288;
        var ink = new byte[W * height];
        Arrays.fill(ink, (byte) 230);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int step = i < 4 ? i : i + 3, y = 210 - 8 * step;
            int x = i < 4 ? 40 + 32 * i : 220 + 32 * (i - 4);
            if (i == 7) notes.add(note(height, 303, 186, 3, 1, 1));
            notes.add(note(height, x, y, step, i == 4 ? 0 : i == 5 || i == 7 ? 1 : 2, i <= 4 ? 1 : -1));
            if (i < 4) box(ink, x + 7, 143, 3, y - 142);
            else box(ink, x - 9, y, 3, 199 - y);
        }
        box(ink, 31, 210, 3, 48);
        box(ink, 227, 105, 3, 50);
        for (int y : new int[]{140,152}) box(ink, 47, y, 99, 7);
        for (int y : new int[]{183,195}) box(ink, 211, y, 99, 7);
        var input = score(notes);
        var fixed = PianoHookAndBeamAliases.apply(input, ink, ink.clone(), W, height);
        assertEquals(10, fixed.notes().size());
        assertEquals(8, fixed.notes().stream().filter(n -> n.beamCount() == 2).count());
        assertEquals(2, fixed.notes().stream().filter(n -> n.beamCount() == 0).count());
        assertEquals(10, fixed.clockContextSource().noteCount());
        for (int y : new int[]{118,140,152,183,195,222}) {
            var raw = ink.clone();
            Arrays.fill(raw, y * W, (y + 16) * W, (byte) 230);
            assertTrue("erasure row " + y, input == PianoHookAndBeamAliases.apply(input, raw, ink, W, height));
        }
    }
    private static void hook(byte[] ink, int x) {
        box(ink, x + 6, 165, 2, 33);
        box(ink, x + 2, 174, 11, 9);
        box(ink, x - 5, 196, 16, 5);
        box(ink, x - 5, 201, 6, 5);
        box(ink, x + 9, 201, 4, 5);
    }

    @Test public void splitRestAcrossAClefNeedsBothFlagsAndEarlierEighth() {
        int height = 360;
        byte[] ink = new byte[W * height];
        Arrays.fill(ink, (byte) 230);
        hook(ink, 43);
        box(ink, 294, 176, 7, 5);
        box(ink, 294, 196, 7, 5);
        box(ink, 242, 176, 7, 5);
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(height, 43, 200, 3, 1, 1).withFollowingRest(.25f));
        for (int i = 0; i < 7; i++) {
            var n = note(height, i < 4 ? 120 + i * 28 : 330 + (i - 4) * 26, 180, i, i == 3 ? 1 : 2, i < 4 ? 1 : -1);
            if (i < 4) n = n.withClef(30);
            if (i == 3) n = n.withFollowingRest(1);
            notes.add(n);
        }
        var source = score(notes).withRests(List.of(
                new ScoreRestEvent(0, .24f, 200f / height, .12f, 1, 2, .25),
                new ScoreRestEvent(0, .75f, .55f, .16f, 1, 2, 1)));
        var result = PianoHookAndBeamAliases.apply(source, ink, ink.clone(), W, height);
        assertEquals(4, result.rests().size());
        assertEquals(1.25, result.notes().get(0).leadingRestBeats(), 0);
        assertEquals(.75, result.notes().get(3).followingRestBeats(), 0);
        for (int x : new int[]{242, 294}) {
            byte[] erased = ink.clone();
            for (int y = 176; y < 181; y++) Arrays.fill(erased, y * W + x, y * W + x + 7, (byte) 230);
            assertEquals(3, PianoHookAndBeamAliases.apply(source, ink, erased, W, height).rests().size());
        }
    }

    @Test public void raisedNoteOwnsItsSharpInsteadOfAnInterveningRest() {
        int height = 360;
        byte[] ink = new byte[W * height];
        Arrays.fill(ink, (byte) 230);
        hook(ink, 358);
        box(ink, 219, 100, 2, 43);
        box(ink, 227, 100, 2, 43);
        box(ink, 216, 111, 16, 5);
        box(ink, 216, 127, 16, 5);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{102, 140, 188, 248, 270, 290, 304, 322})
            notes.add(note(height, x, 120, 4, x == 322 ? 1 : 2, -1));
        notes.set(2, notes.get(2).withFollowingRest(.25f));
        notes.set(3, notes.get(3).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
        notes.add(note(height, 358, 200, 3, 1, 1));
        var source = score(notes).withRests(List.of(
                new ScoreRestEvent(0, 224f / W, 120f / height, .12f, 1, 2, .25)));
        var result = PianoHookAndBeamAliases.apply(source, ink, ink.clone(), W, height);
        assertEquals(1, result.rests().size());
        assertEquals(0, result.notes().get(2).followingRestBeats(), 0);
        var erased = ink.clone();
        Arrays.fill(erased, 100 * W, 145 * W, (byte) 230);
        assertEquals(2, PianoHookAndBeamAliases.apply(source, ink, erased, W, height).rests().size());
    }

}
