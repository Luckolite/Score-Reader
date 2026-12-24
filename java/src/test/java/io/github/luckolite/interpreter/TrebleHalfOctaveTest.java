// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class TrebleHalfOctaveTest {
    private static final int W = 300, H = 300, X = 180, Y = 150;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(5, 85, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(100, 180, 20, 1, 2));
    private final byte[] gray = new byte[W * H];
    private final ScoreNoteEvent prior = new ScoreNoteEvent(0, .2f, 2, 1, 2, 160f / H, false, 0, 0)
            .withClef(ScoreNoteEvent.CLEF_BASS);
    private final ScoreNoteEvent low = new ScoreNoteEvent(0, .6f, -4, 1, 2, 220f / H, false, 0, 0,
            ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(ScoreNoteEvent.CLEF_TREBLE).withStemDirection(1);

    public TrebleHalfOctaveTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 100; y <= 180; y += 20) Arrays.fill(gray, y*W, y*W+W, (byte) 0);
        for (int y = 95; y <= 220; y++) gray[y*W + X + 13] = 0;
        for (int v = -10; v <= 10; v++) for (int u = -14; u <= 14; u++)
            if (u*u / 205. + v*v / 120. < 1 && Math.abs(u + v) > 5) gray[(Y+v)*W + X+u] = 0;
    }

    private ScorePageInterpretation page(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation page) {
        return LedgerOctaveHeads.apply(page, gray, W, H, STAFFS);
    }

    @Test public void openHeadAboveSharedShaftKeepsOriginalOwners() {
        var base = page(prior, low).withBeamSource(ScoreBeamSource.capture(0, 2, List.of(), List.of()));
        var result = apply(base);
        assertEquals(3, result.notes().size());
        assertEquals(base.notes(), result.notes().subList(0, 2));
        var added = result.notes().get(2);
        assertEquals(3, added.staffStep());
        assertEquals(1, added.staffIndex());
        assertEquals(ScoreNoteEvent.CLEF_TREBLE, added.clefBottomDiatonic());
        assertEquals(2, added.unbeamedDurationBeats(), 0);
        assertEquals(low.positionInMeasure(), added.positionInMeasure(), 0);
        assertEquals(.5f, added.pageY(), .01f);
        assertEquals(3, result.clockContextSource().noteCount());
        assertEquals(base.beamSource().noteOrigins(), result.beamSource().noteOrigins().subList(0, 2));
        assertTrue(result.beamSource().noteOrigins().get(2).isEmpty());
        assertSame(result, apply(result));
    }

    @Test public void bassWithoutPrintedChangeIsInsufficient() {
        var base = page(prior, low.withClef(ScoreNoteEvent.CLEF_BASS));
        assertSame(base, apply(base));
        base = page(prior.withClef(ScoreNoteEvent.CLEF_TREBLE), low);
        assertSame(base, apply(base));
    }

    @Test public void brokenStemDoesNotJoinIndependentVoices() {
        for (int y = 163; y <= 177; y++) gray[y*W + X+13] = -1;
        var base = page(prior, low);
        assertSame(base, apply(base));
    }

    @Test public void darkCenterIsNotAnOpenCounter() {
        for (int v = -8; v <= 8; v++) Arrays.fill(gray, (Y+v)*W+X-9, (Y+v)*W+X+9, (byte) 0);
        var base = page(prior, low);
        assertSame(base, apply(base));
    }

    @Test public void bareShaftAndStaffRulesDoNotCreateAnOctave() {
        for (int v = -9; v <= 9; v++) Arrays.fill(gray, (Y+v)*W+X-15, (Y+v)*W+X+13, (byte) 255);
        var base = page(prior, low);
        assertSame(base, apply(base));
    }

    @Test public void doNotGuessAlteredOrCrossStaffPitches() {
        var base = page(prior, low.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
        assertSame(base, apply(base));
        base = page(prior, low.withCrossStaffBeam());
        assertSame(base, apply(base));
    }
}
