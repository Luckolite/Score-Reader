// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InterruptedCompoundBeamTest {
    private static final int W = 320, H = 500;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public InterruptedCompoundBeamTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int top = 62 + i * 110;
            lines.add(new PlayingTechniqueDetector.Staff(top, top + 48, 12, i, 4));
            if (i > 0) block(53, 78 + i * 110, 59, 82 + i * 110);
        }
        block(34, 78, 46, 83);
        block(45, 40, 48, 81);
        block(44, 38, 169, 46);
        block(121, 66, 126, 81);
        block(153, 49, 162, 54);
    }

    private void block(int x, int y, int end, int bottom) {
        for (int j = y; j <= bottom; j++) Arrays.fill(ink, j * W + x, j * W + end, (byte) 0);
    }

    private ScoreNoteEvent note(int staff, int x, int flags, int dots) {
        return new ScoreNoteEvent(0, x / (float) W, 5, staff, 4, (80 + staff * 110f) / H, false,
                dots, flags, 2, flags == 0 ? 1 : 0).withStemDirection(1);
    }

    private ScorePageInterpretation score(boolean chord) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int s = 1; s < 4; s++) notes.add(note(s, 40, 0, 0));
        notes.add(note(0, 86, 1, 0));
        notes.add(note(0, 160, 2, 0));
        if (chord) notes.add(new ScoreNoteEvent(0, .5f, 7, 0, 4, 68f / H, false, 0, 2, 2, 0));
        notes.add(note(0, 190, 0, 1));
        for (int s = 1; s < 4; s++) notes.add(note(s, 190, 0, 0));
        for (int s = 1; s < 4; s++) notes.add(note(s, 277, 1, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return InterruptedCompoundBeam.apply(s, ink, W, H, lines);
    }

    @Test public void visibleShaftAndDotsCloseBothPulses() {
        var result = read(score(false));
        assertEquals(13, result.notes().size());
        assertEquals(1, result.rests().size());
        assertEquals(.25, result.rests().get(0).durationBeats(), 0);
        assertEquals(13, result.clockContextSource().noteCount());
        assertEquals(1, result.clockContextSource().restCount());
        for (int s = 0; s < 4; s++) {
            double duration = s == 0 ? .25 : 0;
            for (var n : result.notes()) if (n.staffIndex() == s) duration += ScoreNoteTiming.writtenDurationBeats(n);
            assertEquals(3, duration, 0);
        }
        assertSame(result, read(result));
    }

    @Test public void absentShaftPreventsInsertedAttack() {
        Arrays.fill(ink, W * 48, W * 74, (byte) 255);
        var page = score(false);
        assertSame(page, read(page));
    }

    @Test public void missingDotPreventsBorrowedDuration() {
        Arrays.fill(ink, W * 180, W * 200, (byte) 255);
        var page = score(false);
        assertSame(page, read(page));
    }

    @Test public void chordMemberBelowBeamIsPreserved() {
        var page = score(true);
        assertSame(page, read(page));
    }

    @Test public void lonePartRequiresBothDotAndHook() {
        var notes = List.of(note(0, 40, 1, 0), note(0, 86, 2, 0), note(0, 160, 1, 0), note(0, 190, 0, 0));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(203, 78, 209, 82);
        var result = read(page);
        assertEquals(1, result.notes().get(1).beamCount());
        assertEquals(2, result.notes().get(2).beamCount());
        assertEquals(1, result.notes().get(3).augmentationDots());
        assertEquals(1, result.rests().size());
        Arrays.fill(ink, 49 * W, 55 * W, (byte) 255);
        assertSame(page, read(page));
    }

    @Test public void terminalQuarterRequiresBothPrintedDotAndBareStem() {
        var notes = new ArrayList<>(score(false).notes());
        notes.set(3, note(0, 86, 1, 1));
        notes.set(5, note(0, 190, 1, 0));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(203, 78, 209, 82);
        assertSame(page, read(page));
        block(195, 40, 197, 81);
        var repaired = read(page);
        assertEquals(13, repaired.notes().size());
        for (var n : repaired.notes()) if (n.staffIndex() == 0) {
            assertEquals(n.positionInMeasure() > .55f ? 1 : 0, n.augmentationDots());
        }
        block(199, 42, 205, 65);
        assertSame(page, read(page));
    }
}
