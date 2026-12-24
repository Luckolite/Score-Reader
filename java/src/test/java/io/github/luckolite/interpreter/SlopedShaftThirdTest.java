// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlopedShaftThirdTest {
    private static final int W = 320, H = 520;
    private static final List<PlayingTechniqueDetector.Staff> LINES = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(200, 280, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(440, 520, 20, 2, 3));

    private static ScoreNoteEvent note(int staff, int step, int direction, int drift) {
        return new ScoreNoteEvent(0, .5f + (staff == 1 ? drift/(float)W : 0), step, staff, 3, (LINES.get(staff).bottom()-10*step)/H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                .withClef(staff == 2 ? ScoreNoteEvent.CLEF_UNKNOWN : ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(direction);
    }

    private static ScorePageInterpretation chord(int sign, int drift) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(note(1, 0, sign, drift), note(1, -2, sign, drift),
                        note(2, 7, sign, drift), note(2, 5, sign, drift)));
    }

    private static byte[] shaft(int sign, int drift, int radius) {
        byte[] g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y = 300; y <= 450; y++) {
            int x = 160 + sign*11 + Math.round(drift*(450-y)/150f);
            Arrays.fill(g, y*W+x-radius, y*W+x+radius+1, (byte)0);
        }
        return g;
    }

    @Test public void continuousTiltFollowsBothHeadsAndPreservesPitch() {
        for (int sign : new int[]{-1, 1}) {
            for (int drift : new int[]{-5, 5}) {
                var page = chord(sign, drift);
                var g = shaft(sign, drift, 1);
                var read = EnsembleLedgerInk.apply(page, g, W, H, LINES);
                for (int i = 2; i <= 3; i++) {
                    var n = read.notes().get(i);
                    assertEquals(1, n.staffIndex());
                    assertEquals(ScoreNoteEvent.CLEF_BASS + page.notes().get(i).staffStep(),
                            n.clefBottomDiatonic()+n.staffStep());
                    assertEquals(page.notes().get(i).pageY(), n.pageY(), 0);
                }
                assertSame(read, EnsembleLedgerInk.apply(read, g, W, H, LINES));
            }
        }
    }

    @Test public void rejectsDisconnectedThickAndUnanchoredInk() {
        var page = chord(1, 5);
        var broken = shaft(1, 5, 1);
        Arrays.fill(broken, 340*W, 355*W, (byte)255);
        for (byte[] g : List.of(broken, shaft(1, 5, 6), shaft(1, -5, 1), shaft(-1, 5, 1))) {
            assertSame(page, EnsembleLedgerInk.apply(page, g, W, H, LINES));
        }
        var wide = chord(1, 10);
        assertSame(wide, EnsembleLedgerInk.apply(wide, shaft(1, 10, 1), W, H, LINES));
    }

    private static ScoreClockContextSource.PrintedValue observation(int i, boolean selected) {
        return new ScoreClockContextSource.PrintedValue(i, 0, 2, 3,
                ScoreClockContextSource.ValueKind.UNKNOWN, 1, 0, 0,
                ScoreClockContextSource.ValueRoute.OPAQUE_DEFAULT, "OPAQUE_DEFAULT_QUARTER",
                1, selected ? 1 : 0, selected ? 1 : 0, 0, 0, "", "",
                ScoreClockContextSource.Model.NONE, ScoreClockContextSource.Status.OBSERVATION);
    }

    @Test public void preservesSourceStaffAndBeamOriginsAndProtectsOwnedNotes() {
        var chord = chord(1, 5);
        var notes = new java.util.ArrayList<>(chord.notes());
        for (float x : new float[]{.2f, .35f})
            notes.add(new ScoreNoteEvent(0, x, 2, 0, 3, 100f/H,
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
        var columns = List.of(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 4))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 5))));
        var group = new ScoreBeamSource.Group("pair", columns, List.of(1), List.of());
        var beams = ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of());
        var page = new ScorePageInterpretation(chord.measures(), notes).withBeamSource(beams);
        var origin = new ScoreClockContextSource.Origin("", 0, 1, W, H, "", "");
        var voice = new ScoreClockContextSource.VoiceGroup(0, 2, 3, "lower", 0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(2, 3), List.of(),
                "", "print", ScoreClockContextSource.Status.OBSERVATION);
        for (int mode = 0; mode < 3; mode++) {
            var clock = new ScoreClockContextSource(origin, notes.size(), 1, 0,
                    List.of(), List.of(), List.of(), List.of(observation(2, false), observation(3, mode == 1)),
                    List.of(), List.of(), mode == 2 ? List.of(voice) : List.of(), List.of(), List.of());
            var input = page.withClockContextSource(clock);
            var read = EnsembleLedgerInk.apply(input, shaft(1, 5, 1), W, H, LINES);
            if (mode == 0) {
                // Physical source staff survives a move to the other part.
                assertEquals(1, read.notes().get(2).staffIndex());
                assertEquals(2, read.clockContextSource().printedValues().get(0).staff());
            } else {
                assertSame(input, read);
            }
            assertEquals(clock, read.clockContextSource());
            assertEquals(beams, read.beamSource());
        }
    }
}
