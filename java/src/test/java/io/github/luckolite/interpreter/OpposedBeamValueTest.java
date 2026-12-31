// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpposedBeamValueTest {
    private static final int W = 480, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> STAVES = List.of(
            new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 3),
            new PlayingTechniqueDetector.Staff(236, 300, 16, 1, 3),
            new PlayingTechniqueDetector.Staff(396, 460, 16, 2, 3));

    private static ScoreNoteEvent head(int x, int step, int beam, int dir, boolean tied) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 3, (300 - step * 8f) / H, tied, 0, beam)
                .withBeamAndStem(beam, dir, beam == 0 ? 1 : 0);
    }

    private static ScorePageInterpretation page(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withBeamSource(ScoreBeamSource.capture(0, notes.length, List.of(), List.of()));
    }

    private static void box(byte[] ink, int x, int y, int width, int height) {
        for (int i = y; i < y + height; i++) Arrays.fill(ink, i * W + x, i * W + x + width, (byte) 0);
    }

    private static byte[] paper() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    @Test public void splitDyadsDoNotInterruptAnIndependentUpperBeam() {
        var source = page(head(80, 2, 1, 1, false), head(80, -1, 0, -1, false), head(80, -3, 0, -1, false),
                head(170, 2, 1, 1, false), head(260, 2, 0, 1, false), head(260, -1, 0, -1, false),
                head(260, -3, 0, -1, false), head(350, 2, 1, 1, false));
        var ink = paper();
        for (int x : new int[]{80, 170, 260, 350}) box(ink, x + 9, 224, 3, 61);
        for (int x : new int[]{80, 260}) box(ink, x - 11, 307, 3, 71);
        box(ink, 89, 224, 273, 8);
        var result = PrintedBeamCompletion.secondary(source, ink, ink.clone(), W, H, STAVES);
        assertEquals(1, result.notes().get(4).beamCount());
        assertEquals(0, result.notes().get(5).beamCount());
        assertEquals(4, result.beamSource().groups().get(0).columns().size());
        var partial = ink.clone();
        for (int y = 224; y <= 231; y++) Arrays.fill(partial, y * W + 200, y * W + 240, (byte) 255);
        assertEquals(0, PrintedBeamCompletion.secondary(source, ink, partial, W, H, STAVES).notes().get(4).beamCount());
    }

    @Test public void tiedUpperQuarterNeedsBareTipOnBothExposures() {
        var source = page(head(320, 2, 1, 1, true), head(320, -1, 1, -1, true), head(320, -3, 1, -1, true),
                head(400, -1, 1, -1, false), head(400, -3, 1, -1, false));
        var ink = paper();
        for (int y = 235; y <= 299; y += 16) box(ink, 0, y, W, 3);
        box(ink, 329, 231, 3, 54);
        for (int x : new int[]{320, 400}) box(ink, x - 11, 307, 3, 71);
        box(ink, 309, 370, 83, 8);
        var result = PrintedBeamCompletion.secondary(source, ink, ink.clone(), W, H, STAVES);
        assertEquals(0, result.notes().get(0).beamCount());
        assertEquals(1, result.notes().get(0).unbeamedDurationBeats(), 0);
        assertEquals(1, result.notes().get(1).beamCount());
        var flagged = ink.clone();
        box(flagged, 330, 231, 15, 14);
        assertEquals(1, PrintedBeamCompletion.secondary(source, ink, flagged, W, H, STAVES).notes().get(0).beamCount());
    }
}
