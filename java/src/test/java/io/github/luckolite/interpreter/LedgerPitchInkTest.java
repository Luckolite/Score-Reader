// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerPitchInkTest {
    private static final int W = 800, H = 500, X = W / 2;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(90, 170, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(330, 410, 20, 1, 2));

    private final byte[] gray = new byte[W * H];

    private void rule(int y) {
        for (int j = y - 1; j <= y + 1; j++)
            Arrays.fill(gray, j * W + X - 22, j * W + X + 23, (byte) 0);
    }

    private ScorePageInterpretation score(int step, int y, boolean chord) {
        Arrays.fill(gray, (byte) 255);
        int stem = step < 0 ? 1 : -1;
        for (int dy = -10; dy <= 10; dy++)
            for (int dx = -14; dx <= 14; dx++)
                if (dx * dx + 2 * dy * dy < 190) gray[(y + dy) * W + X + dx] = 0;
        var n = new ScoreNoteEvent(0, .5f, step, step < 0 ? 0 : 1, 2, y / (float) H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                chord ? List.of(n, n.withStaffStep(step + stem)) : List.of(n));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return LedgerPitchInk.apply(score, gray, W, H, STAFFS);
    }

    @Test public void aFilledHeadNeedsASeparateThinRuleThroughItsCenter() {
        var source = score(-3, 198, false);
        assertSame(source, read(source));
        rule(198);
        var result = read(source);
        assertEquals(-2, result.notes().get(0).staffStep());
        assertSame(result, read(result));
        assertEquals(-3, source.notes().get(0).staffStep());
    }

    @Test public void requireEveryLedgerAndRejectAnyExtraOuterRule() {
        var source = score(13, 282, false);
        rule(282);
        assertSame(source, read(source));
        rule(305);
        assertEquals(12, read(source).notes().get(0).staffStep());
        rule(262);
        assertSame(source, read(source));
    }

    @Test public void protectRealSecondsAndSpaceNotes() {
        var chord = score(-3, 199, true);
        rule(199);
        assertSame(chord, read(chord));
        var space = score(-3, 199, false);
        rule(190);
        assertSame(space, read(space));
    }

    @Test public void theOuterSpaceNeedsAVisiblyOffsetLedger() {
        var source = score(-4, 205, false);
        rule(192);
        assertEquals(-3, read(source).notes().get(0).staffStep());
        rule(205);
        assertSame(source, read(source));
        var missing = score(14, 274, false);
        rule(285);
        assertSame(missing, read(missing));
        rule(308);
        assertEquals(13, read(missing).notes().get(0).staffStep());
    }

    @Test public void interiorStaffUsesItsOwnLedgerAndSpacing() {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(10, 70, 15, 0, 3),
                new PlayingTechniqueDetector.Staff(90, 170, 20, 1, 3),
                new PlayingTechniqueDetector.Staff(330, 410, 20, 2, 3));
        var base = score(-4, 205, false);
        var note = new ScoreNoteEvent(0, .5f, -4, 1, 3, 205f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var source = new ScorePageInterpretation(base.measures(), List.of(note));
        rule(190);
        assertEquals(-3, LedgerPitchInk.apply(source, gray, W, H, staffs).notes().get(0).staffStep());
        assertSame(source, read(source));
        rule(208);
        assertSame(source, LedgerPitchInk.apply(source, gray, W, H, staffs));
    }

    @Test public void anExtraLedgerMustBeFollowedByAFullStaffRule() {
        var source = score(-1, 187, false);
        rule(190);
        rule(170);
        assertSame(source, read(source));
        for (int j = 169; j <= 171; j++) Arrays.fill(gray, j * W + X - 70, j * W + X + 71, (byte) 0);
        assertEquals(-2, read(source).notes().get(0).staffStep());
        for (int j = 189; j <= 191; j++) Arrays.fill(gray, j * W + X - 70, j * W + X + 71, (byte) 0);
        assertSame(source, read(source));
    }

    @Test public void outerLineKeepsTheSignAndCannotConsumeASecond() {
        var base = score(11, 293, false);
        var signed = base.notes().get(0).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        rule(290);
        rule(310);
        for (int j = 329; j <= 331; j++) Arrays.fill(gray, j * W + X - 70, j * W + X + 71, (byte) 0);
        var single = new ScorePageInterpretation(base.measures(), List.of(signed));
        var fixed = read(single);
        assertEquals(12, fixed.notes().get(0).staffStep());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, fixed.notes().get(0).writtenAccidental());
        assertSame(fixed, read(fixed));
        var pair = new ScorePageInterpretation(base.measures(), List.of(signed, signed.withStaffStep(12)));
        assertSame(pair, read(pair));
    }

    @Test public void scaleThinRuleThicknessToTheRaster() {
        var source = score(12, 289, false);
        Arrays.fill(gray, (byte) 255);
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (dx * dx + 2 * dy * dy < 110) gray[(289 + dy) * W + X + dx] = 0;
        var staffs = List.of(STAFFS.get(0), new PlayingTechniqueDetector.Staff(318, 379, 15.25f, 1, 2));
        for (int j = 295; j <= 299; j++) Arrays.fill(gray, j * W + X - 17, j * W + X + 18, (byte) 0);
        var corrected = LedgerPitchInk.apply(source, gray, W, H, staffs);
        assertEquals(11, corrected.notes().get(0).staffStep());
        Arrays.fill(gray, 300 * W + X - 17, 300 * W + X + 18, (byte) 0);
        assertSame(source, LedgerPitchInk.apply(source, gray, W, H, staffs));
        Arrays.fill(gray, 300 * W + X - 17, 300 * W + X + 18, (byte) 155);
        assertEquals(11, LedgerPitchInk.apply(source, gray, W, H, staffs).notes().get(0).staffStep());
        Arrays.fill(gray, 301 * W + X - 17, 301 * W + X + 18, (byte) 155);
        assertSame(source, LedgerPitchInk.apply(source, gray, W, H, staffs));
    }

    @Test public void onlyAFullStaffRuleCanCloseTheFirstLedgerWindow() {
        for (int step : new int[]{-3, 11}) {
            int y = step < 0 ? 193 : 307;
            int edge = step < 0 ? 170 : 330;
            var source = score(step, y, false);
            rule(y);
            rule(edge);
            assertSame(source, read(source));
            for (int j = edge - 1; j <= edge + 1; j++)
                Arrays.fill(gray, j * W + X - 60, j * W + X + 61, (byte) 0);
            assertEquals(step < 0 ? -2 : 10, read(source).notes().get(0).staffStep());
            Arrays.fill(gray, y * W + X - 60, y * W + X + 61, (byte) 0);
            assertSame(source, read(source));
        }
    }
}
