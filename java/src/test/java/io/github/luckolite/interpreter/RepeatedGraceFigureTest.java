// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RepeatedGraceFigureTest {
    private static ScoreNoteEvent note(int bar, int hand, float x, int step, int beams) {
        return new ScoreNoteEvent(bar, x, step, hand, 2, hand == 0 ? .3f : .7f, false,
                beams == 0 ? 1 : 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation passage(int transposition, boolean changeContour) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int shift = bar * transposition;
            for (int i = 0; i < 3; i++) {
                int step = shift + i + (changeContour && bar == 1 && i == 1 ? 1 : 0);
                var n = note(bar, 0, .31f + .04f * i, step, bar == 0 ? 2 : 1);
                notes.add(bar == 0 ? n.withArticulations(NoteOrnament.GRACE) : n);
            }
            notes.add(note(bar, 0, .45f, shift + 3, 0));
            notes.add(note(bar, 0, .78f, shift + 5, 0));
            notes.add(note(bar, 1, .78f, 2, 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .5f, .1f, .9f),
                new MeasureRegion(.5f, .9f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)));
    }

    @Test public void compactRepeatedContourCanTranspose() {
        var fixed = RepeatedGraceFigure.apply(passage(3, false));
        for (int i = 6; i < 9; i++) {
            assertTrue(ScoreNoteTiming.grace(fixed.notes().get(i)));
            assertEquals(2, fixed.notes().get(i).beamCount());
        }
        assertEquals(1.5, RepeatedGraceFigure.dottedBeat(fixed.notes().get(9), fixed.notes(), 4.5f), 0);
        assertEquals(3, RepeatedGraceFigure.dottedBeat(fixed.notes().get(10), fixed.notes(), 4.5f), 0);
        assertSame(fixed, RepeatedGraceFigure.apply(fixed));
    }

    @Test public void preserveOtherFiguresAndExplicitMeter() {
        var other = passage(-2, true);
        assertSame(other, RepeatedGraceFigure.apply(other));
        assertSame(other, PairedStaffHeader.localCompound(other, new byte[0], new byte[0], 0, 0));
        assertTrue(Double.isNaN(RepeatedGraceFigure.dottedBeat(other.notes().get(9), other.notes(), 4.5f)));
        var pickup = passage(0, false).withOpeningPickup(true);
        assertSame(pickup, RepeatedGraceFigure.apply(pickup));
    }

    // Bravura numeral silhouettes from the existing reader (Steinberg, SIL OFL 1.1).
    private static final int[] NINE = {
            0xfe0, 0x1ef8, 0x3c7c, 0x7c7c, 0x783e, 0xf83e, 0xf83e, 0xf83e,
            0xfc7e, 0x1fc7e, 0x1fefc, 0x1fff8, 0xf9e0, 0xf800, 0xf878, 0x78fc,
            0x78fc, 0x3cfc, 0x3c7c, 0xe78, 0x7f0
    };
    private static final int[] EIGHT = {
            0x0, 0xfe0, 0x3878, 0x701c, 0xe01e, 0xe01e, 0xe03e, 0xe07e,
            0x73fe, 0x3ffc, 0x3ffc, 0x7ff0, 0xfff8, 0x1ff9c, 0x1fc0e, 0x1f806,
            0x1f006, 0xf006, 0xf00e, 0x781c, 0x3ef8, 0xfe0
    };

    private static void draw(byte[] gray, int w, int x, int y, int[] rows) {
        for (int j = 0; j < rows.length; j++)
            for (int i = 0; i < 17; i++)
                if ((rows[j] & (1 << i)) != 0) gray[(y + j) * w + x + i] = 0;
    }

    @Test public void bothLocalRailSetsMustAgree() {
        int w = 480, h = 222;
        var labels = new byte[w * h];
        var gray = new byte[w * h];
        java.util.Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{40, 140}) {
            for (int y = top; y <= top + 40; y += 10) {
                java.util.Arrays.fill(labels, w * y + 40, w * (y + 1), (byte) OmrMeasurePostProcessor.STAFF);
                for (int x = 40; x < w; x++) gray[w * (y + (x < 160 ? 6 : 0)) + x] = 0;
            }
            draw(gray, w, 120, top + 6, NINE);
            draw(gray, w, 120, top + 25, EIGHT);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.25f, .62f, .05f, .95f),
                new MeasureRegion(.62f, .98f, .05f, .95f)), passage(3, false).notes());
        var read = PairedStaffHeader.localCompound(page, labels, gray, w, h);
        assertEquals(List.of(new ScoreMeterChange(0, 9, 8)), read.meterChanges());
        for (int y = 146; y <= 186; y++)
            java.util.Arrays.fill(gray, y * w + 118, y * w + 138, (byte) 255);
        assertSame(page, PairedStaffHeader.localCompound(page, labels, gray, w, h));
    }
}
