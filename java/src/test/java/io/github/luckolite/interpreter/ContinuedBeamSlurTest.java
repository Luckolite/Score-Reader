// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ContinuedBeamSlurTest {
    private static final int WIDTH = 400, HEIGHT = 240;
    private static final int[] ATTACKS = {145, 173, 200, 230, 260, 291, 322};
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(134, 198, 16, 0, 1));

    @Test public void readsTheDetachedArcOverTheWrittenTail() {
        var score = score(List.of(3, 3, 7, 7, 7, 3));
        byte[] raster = ink(true);
        var result = decode(score, raster, raster.clone(), labels(raster));
        var candidates = result.slurSource().candidates();
        assertEquals(1, candidates.size());
        var span = candidates.get(0);
        assertEquals(new ScoreSlurPages.Anchor(0, 2), span.start());
        assertEquals(new ScoreSlurPages.Anchor(0, 6), span.end());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
        assertSame(score.beamSource(), result.beamSource());
        assertEquals(score.notes(), result.notes());
    }

    @Test public void requiresBothDetachedInkAndTheContinuedBeam() {
        var score = score(List.of(3, 3, 7, 7, 7, 3));
        byte[] rails = ink(false), arc = ink(true);
        assertSame(score, decode(score, rails, rails.clone(), labels(rails)));
        assertSame(score, decode(score, arc, rails, labels(arc)));
        var uniform = score(List.of(3, 3, 3, 3, 3, 3));
        assertSame(uniform, decode(uniform, arc, arc.clone(), labels(arc)));
    }

    private static ScorePageInterpretation score(List<Integer> bridges) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < ATTACKS.length; i++) {
            int y = i == ATTACKS.length - 1 ? 183 : 142 + i;
            notes.add(new ScoreNoteEvent(0, ATTACKS[i] / (float) WIDTH, 5, 0, 1,
                    y / (float) HEIGHT, false, 0, i >= 2 && i <= 5 ? 3 : 2,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, i))));
        }
        var group = new ScoreBeamSource.Group("original-continued-beam", columns, bridges, List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes).withBeamSource(
                ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of()));
    }

    private static byte[] ink(boolean arc) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = 150; x <= 330; x++) {
            for (int y = 77; y <= 85; y++) raster[y * WIDTH + x] = 25;
            for (int y = 91; y <= 99; y++) raster[y * WIDTH + x] = 25;
        }
        if (arc) for (int x = 210; x <= 327; x++) {
            double t = (x - 210) / 117.0;
            int y = (int) Math.round(72 - 15 * 4 * t * (1 - t));
            raster[y * WIDTH + x] = 25;
            raster[(y + 1) * WIDTH + x] = 25;
        }
        return raster;
    }

    private static byte[] labels(byte[] raster) {
        byte[] labels = new byte[raster.length];
        for (int i = 0; i < labels.length; i++)
            if ((raster[i] & 255) < 145) labels[i] = OmrMeasurePostProcessor.SYMBOL;
        return labels;
    }

    private static ScorePageInterpretation decode(ScorePageInterpretation score,
            byte[] raw, byte[] gray, byte[] labels) {
        return PairedBeamQuartetSlurs.appendAfterBeams(score, 0, labels, gray, raw, WIDTH, HEIGHT, STAFFS);
    }
}
