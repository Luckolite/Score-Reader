// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleSharpInkTest {
    private static final int W = 512, H = 400, S = 16;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public EnsembleSharpInkTest() {
        Arrays.fill(gray, (byte)255);
        sharp(96, true);
        sharp(352, true);
    }

    private void sharp(int x, boolean dark) {
        for (int v = -23; v <= 23; v++) for (int u = -9; u <= 9; u++) {
            if (Math.abs(Math.abs(u)-4) > 1 && Math.abs(Math.abs(v+.3*u)-7) > 3) continue;
            int at = (112+v)*W+x+u;
            gray[at] = (byte)(dark ? 0 : 255);
            labels[at] = dark ? OmrMeasurePostProcessor.CLEF_OR_KEY : 0;
        }
    }

    private static ScoreNoteEvent note(int x, int step, int stem) {
        return new ScoreNoteEvent(0, (float)x/W, step, 0, 3, (128f-8*step)/H, false, 0, 1)
                .withStemDirection(stem);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return EnsembleSharpInk.apply(p, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(64, 128, S, 0, 3),
                new PlayingTechniqueDetector.Staff(180, 244, S, 1, 3),
                new PlayingTechniqueDetector.Staff(280, 344, S, 2, 3)));
    }

    private static ScorePageInterpretation page(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes));
    }

    private static ScoreNoteEvent example() {
        return note(376, 2, 1).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
    }

    @Test public void restoreAndCarrySharp() {
        var result = apply(page(note(96, 3, 0), note(120, 2, 1), note(240, 2, 1), example()));
        assertEquals(3, result.clockContextSource().noteCount());
        assertEquals(List.of(1,1,1), result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
        assertSame(result, apply(result));
    }

    @Test public void removeBothCrossbarsButKeepCancellation() {
        var result = apply(page(note(96, 3, -1), note(96, 1, -1), note(120, 2, 1),
                note(240, 2, 1).withWrittenAccidental(0), example()));
        assertEquals(List.of(1,0,1), result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
    }

    @Test public void requireIndependentExample() {
        var p = page(note(96, 3, 0), note(120, 2, 1));
        assertSame(p, apply(p));
    }

    @Test public void twoStemmedNotesAreNotAnAlias() {
        var p = page(note(96, 3, -1), note(120, 2, 1), example());
        assertSame(p, apply(p));
    }

    @Test public void mismatchedInkKeepsOriginalNotes() {
        sharp(96, false);
        var p = page(note(96, 3, 0), note(120, 2, 1), example());
        assertSame(p, apply(p));
    }

    @Test public void stopCarryAtAnotherSign() {
        sharp(216, true);
        var result = apply(page(note(96, 3, 0), note(120, 2, 1), note(240, 2, 1), example()));
        assertEquals(List.of(1,2,1), result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
    }

    @Test public void requireAccidentalMaskToRemoveGrace() {
        var grace = note(96, 3, -1).withBeamCount(3)
                .withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        var p = page(grace, note(120, 2, 1), example());
        assertEquals(2, apply(p).notes().size());
        for (int v = 80; v < 144; v++) Arrays.fill(labels, v*W+80, v*W+112, (byte) 0);
        assertSame(p, apply(p));
    }
}
