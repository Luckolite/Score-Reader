// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposingDyadsTest {
    private static final int W = 440, H = 380;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(220, 300, 20, 1, 2));

    private static ScoreNoteEvent note(int staff, int y, int step, int beats) {
        return new ScoreNoteEvent(0, .5f, step, staff, 2, y / (float) H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(staff == 0 ? 1 : -1);
    }

    private static ScorePageInterpretation score(int beats) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(0, 80, 4, beats), note(0, 100, 2, beats),
                note(1, 220, 8, 1), note(1, 260, 4, 1)));
    }

    private static byte[] ink(boolean fill, boolean shaft) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int cy : new int[]{220, 260}) {
            for (int y = cy - 6; y <= cy + 6; y++) {
                Arrays.fill(gray, y * W + 210, y * W + 231, (byte) 0);
                if (Math.abs(y - cy) > 1 && Math.abs(y - cy) < 5 && !(fill && cy == 220))
                    Arrays.fill(gray, y * W + 217 + cy - y, y * W + 224 + cy - y, (byte) 255);
            }
        }
        if (shaft) for (int y = 220; y <= 300; y++) gray[y * W + 210] = 0;
        return gray;
    }

    @Test public void requireIndependentHolesShaftAndOpposingHalfNotes() {
        var source = score(2);
        var raw = ink(false, true);
        var result = OpenChordHeads.pairedDyads(source, raw.clone(), raw, W, H, STAFFS, 0);
        for (var n : result.notes()) assertEquals(2, n.unbeamedDurationBeats(), 0);
        for (var control : List.of(ink(true, true), ink(false, false)))
            assertSame(source, OpenChordHeads.pairedDyads(source, control, raw, W, H, STAFFS, 0));
        var quarters = score(1);
        assertSame(quarters, OpenChordHeads.pairedDyads(quarters, raw.clone(), raw, W, H, STAFFS, 0));
    }

    @Test public void openingRestRequiresARecognizedDynamicAndFirstPage() {
        var source = score(2);
        byte[] raw = ink(false, true);
        var bars = List.of(new MeasureRegion(.42f, .58f, 0, 1), new MeasureRegion(.59f, .85f, 0, 1),
                new MeasureRegion(.86f, 1, 0, 1));
        var rest = new ScoreRestEvent(0, .51f, .42f, .06f, 1, 2, .5);
        for (int control = 0; control <= 2; control++) {
            var dynamic = new ScoreDynamicChange(0, control == 1 ? .7f : .5f, 0, 2, 0, .7f, 3, 0, true);
            var s = new ScorePageInterpretation(bars, source.notes(), 0, List.of(), List.of(),
                    List.of(new ScoreMeterChange(0, 2, 2)), List.of(rest), List.of(), List.of(dynamic),
                    List.of(), List.of(), source.slurSource());
            var page = OpenChordHeads.pairedDyads(s, raw.clone(), raw, W, H, STAFFS, control == 2 ? 1 : 0);
            assertEquals(control == 0, page.openingPickup());
            assertEquals(control == 0 ? 0 : 1, page.rests().size());
            assertEquals(page.rests().size(), page.clockContextSource().restCount());
        }
    }

    @Test public void openingSecondNeedsAnOpposingQuarterVoiceToLockTheClosingPulse() {
        for (int direction : new int[]{1, -1}) {
            var notes = new java.util.ArrayList<ScoreNoteEvent>();
            for (int staff = 0; staff < 2; staff++) {
                notes.add(note(staff, 80, 2, 2).withPositionInMeasure(.08f));
                notes.add(note(staff, 100, 3, 2).withPositionInMeasure(.14f));
                notes.add(note(staff, 80, 2, 2));
                notes.add(note(staff, 100, 4, 2));
            }
            var moving = note(1, 200, 7, 1).withStemDirection(direction);
            notes.add(moving);
            notes.add(note(1, 230, 6, 1).withPositionInMeasure(.74f).withStemDirection(direction));
            var out = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, out, 4);
            if (direction == 1) assertEquals(2, out.get(moving).onset(), .0001);
            else assertFalse(out.containsKey(moving));
        }
    }
}
