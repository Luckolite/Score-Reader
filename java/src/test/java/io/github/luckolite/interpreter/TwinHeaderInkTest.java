// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TwinHeaderInkTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(140, 220, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScoreNoteEvent note(float x, int stem, int staff, int beats) {
        return new ScoreNoteEvent(0, x, 5, staff, 2, (170 + 200f * staff) / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(int stem, int beats) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.2f, .6f, .16f, .77f),
                new MeasureRegion(.62f, .875f, .16f, .77f)),
                List.of(note(.03f, stem, 0, beats), note(.15f, 1, 0, 1), note(.15f, 1, 1, 1)), 1,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)));
    }

    private static byte[] page(boolean paired, boolean head) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y : new int[]{180, 380}) {
            for (int i = -2; i <= 2; i++) Arrays.fill(g, (y+i*20)*W, (y+i*20+2)*W, (byte) 0);
            if (y == 380 && !paired) continue;
            for (int i = -15; i <= 15; i++) for (int j = -20; j <= 20; j++) {
                double r = i*i / 225.0 + j*j / (head ? 100.0 : 400.0);
                if (r <= 1 && r > .28 && (head || i <= 6 || j < -6))
                    g[(y+j)*W + 318+i] = 0;
            }
        }
        return g;
    }

    @Test public void requiresRepeatedInkOnBothStaves() {
        var score = score(0, 2);
        assertSame(score, TwinHeaderInk.apply(score, page(false, false), W, H, STAFFS));
        var fixed = TwinHeaderInk.apply(score, page(true, false), W, H, STAFFS);
        assertEquals(score.notes().subList(1, 3), fixed.notes());
    }

    @Test public void preservesStemmedAndShortWholeNoteInk() {
        var stemmed = score(1, 1);
        assertSame(stemmed, TwinHeaderInk.apply(stemmed, page(true, false), W, H, STAFFS));
        var whole = score(0, 4);
        assertSame(whole, TwinHeaderInk.apply(whole, page(true, true), W, H, STAFFS));
    }

    @Test public void twoIncompatibleWholeHeadsNeedShortMeterAndTwinInk() {
        var notes = List.of(note(.03f, 0, 0, 4).withFollowingRest(.25f),
                note(.03f, 0, 0, 4).withStaffStep(3).withFollowingRest(.25f), note(.15f, 1, 0, 1), note(.15f, 1, 1, 1));
        var bars = score(0, 2).measures();
        var shortBar = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 6, 8)));
        var fullBar = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(fullBar, TwinHeaderInk.apply(fullBar, page(true, false), W, H, STAFFS));
        assertSame(shortBar, TwinHeaderInk.apply(shortBar, page(false, false), W, H, STAFFS));
        assertSame(shortBar, TwinHeaderInk.apply(shortBar, page(true, false), W, H, STAFFS));
        var backed = shortBar.withRests(List.of(new ScoreRestEvent(0, .10f, .3f, .08f, 0, 2, .25f)));
        var repaired = TwinHeaderInk.apply(backed, page(true, false), W, H, STAFFS);
        assertEquals(List.of(notes.get(2).withLeadingRest(.25f), notes.get(3)), repaired.notes());
    }

    @Test public void requiresTwoOpenSignsBeforeRestoringMissingCommonTime() {
        var score = score(0, 2).withMeterChanges(List.of());
        assertSame(score, TwinHeaderInk.apply(score, page(false, false), W, H, STAFFS));
        assertSame(score, TwinHeaderInk.apply(score, page(true, true), W, H, STAFFS));
        var glyphs = page(true, true);
        for (int center : new int[]{180, 380}) {
            for (int j = -22; j <= 22; j++) {
                if (Math.abs(j % 20) <= 1) continue;
                for (int i = -20; i <= 20; i++) {
                    double radius = i*i / 289.0 + j*j / 441.0;
                    boolean ink = radius <= 1 && radius > .42 && (i < 0 || Math.abs(j) >= 8);
                    glyphs[(center+j)*W + 318+i] = (byte) (ink ? 0 : 255);
                }
            }
        }
        var recovered = TwinHeaderInk.apply(score, glyphs, W, H, STAFFS);
        assertEquals(List.of(new ScoreMeterChange(0, 4, 4)), recovered.meterChanges());
        assertEquals(score.notes().subList(1, 3), recovered.notes());
    }

    @Test public void acceptsDistantAttackOnlyAfterPairedSignsAndIndependentRest() {
        var notes = List.of(note(.03f, 0, 0, 1), note(.03f, 0, 1, 4), note(.64f, 1, 1, 1));
        var bars = score(0, 1).measures();
        var bare = new ScorePageInterpretation(bars, notes);
        assertSame(bare, TwinHeaderInk.apply(bare, page(true, false), W, H, STAFFS));
        var rest = new ScoreRestEvent(0, .2f, .3f, .01f, 0, 2, 2);
        var source = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(), List.of(), List.of(rest));
        assertSame(source, TwinHeaderInk.apply(source, page(false, false), W, H, STAFFS));
        assertSame(source, TwinHeaderInk.apply(source, page(true, true), W, H, STAFFS));
        var fixed = TwinHeaderInk.apply(source, page(true, false), W, H, STAFFS);
        assertEquals(List.of(notes.get(2)), fixed.notes());
        assertEquals(List.of(rest), fixed.rests());
        assertEquals(1, fixed.clockContextSource().noteCount());
    }
}
