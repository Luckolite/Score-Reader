// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OuterStaffAccentsTest {
    private static final int W = 400, H = 360;

    private static byte[] paper() {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        return p;
    }

    private static void wedge(byte[] ink, int x, int y, int length) {
        for (int i = 0; i <= length; i++) {
            int d = Math.round(i * .26f);
            for (int j = -1; j <= 1; j++) {
                ink[(y + d + j) * W + x - i] = 0;
                ink[(y - d + j) * W + x - i] = 0;
            }
        }
    }

    private static ScoreNoteEvent note(int x, int y, int step, int staff, int count, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, staff, count, y / (float) H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1, stem);
    }

    private static List<ScoreNoteEvent> recognize(byte[] gray, byte[] raw) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {100, 224}) {
            notes.add(note(x, 100, 8, 0, 2, 1));
            notes.add(note(x, 120, 6, 0, 2, 1));
            notes.add(note(x, 280, 0, 1, 2, 1));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 0, List.of(), List.of(), List.of(), List.of());
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(200, 280, 20, 1, 2));
        return NoteArticulationDetector.restorePairedStaffAccents(score, gray, raw, W, H, staffs).notes();
    }

    @Test public void repeatsOutsideEitherStaffRemainWithTheirChord() {
        for (int y : new int[] {40, 310}) {
            var ink = paper();
            wedge(ink, 120, y, 36);
            wedge(ink, 244, y, 36);
            for (var n : recognize(ink, ink.clone()))
                assertEquals(n.staffIndex() == (y == 40 ? 0 : 1), (n.articulations() & NoteArticulation.ACCENT) != 0);
        }
    }

    @Test public void oneOuterMarkCannotAccentBothVoices() {
        var ink = paper();
        wedge(ink, 120, 40, 36);
        wedge(ink, 244, 40, 36);
        var notes = List.of(note(100, 100, 8, 0, 2, 1), note(100, 100, 8, 0, 2, -1),
                note(101, 120, 6, 0, 2, -1), note(224, 100, 8, 0, 2, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 0, List.of(), List.of(), List.of(), List.of());
        var staff = new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2);
        var result = NoteArticulationDetector.restorePairedStaffAccents(
                score, ink, ink.clone(), W, H, List.of(staff)).notes();
        assertEquals(NoteArticulation.ACCENT, result.get(0).articulations());
        assertEquals(0, result.get(1).articulations());
        assertEquals(0, result.get(2).articulations());
        assertEquals(NoteArticulation.ACCENT, result.get(3).articulations());
    }

    @Test public void declinesUnconfirmedAndExtendedHairpins() {
        var ink = paper();
        wedge(ink, 120, 40, 36);
        var single = ink.clone();
        wedge(ink, 244, 40, 36);
        assertTrue(recognize(ink, single).stream().allMatch(n -> n.articulations() == 0));
        wedge(ink, 120, 40, 68);
        wedge(ink, 244, 40, 68);
        assertTrue(recognize(ink, ink.clone()).stream().allMatch(n -> n.articulations() == 0));
    }

    @Test public void separatesAJoinedDotFromTheTipOfAnUpBow() {
        var ink = paper();
        for (int row = 0; row < 32; row++) {
            int d = Math.round(6 * (1 - row / 31f));
            for (int i = -1; i <= 1; i++) {
                ink[(50 + row) * W + 140 - d + i] = 0;
                ink[(50 + row) * W + 140 + d + i] = 0;
            }
        }
        for (int y = 82; y < 88; y++) Arrays.fill(ink, y * W + 137, y * W + 143, (byte) 0);
        var anchor = new NoteArticulationDetector.Anchor(140, 102, 16, 0, null, 96, 160, 0, 1);
        var events = List.of(note(140, 102, 7, 0, 1, -1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(96, 160, 16, 0, 1));
        var labels = new byte[W * H];
        var result = NoteArticulationDetector.bowMarks(labels, ink, W, H,
                List.of(anchor), events, staffs, List.of(), ink.clone());
        assertEquals(1, result.size());
        assertEquals(ScoreTechniqueChange.UP_BOW, result.get(0).technique());
        assertTrue(NoteArticulationDetector.bowMarks(labels, ink, W, H,
                List.of(anchor), events, staffs, List.of(), paper()).isEmpty());
    }
}
