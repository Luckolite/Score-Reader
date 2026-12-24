// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpenChordColumnTest {
    private static final int W = 640, H = 460;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(300, 380, 20, 1, 2));
    private final byte[] g = new byte[W * H];

    private ScoreNoteEvent note(int step, boolean fragment) {
        return new ScoreNoteEvent(0, .5f, step, 0, 2, (180 - 10f * step) / H, false,
                0, fragment ? 2 : 0, 2, fragment ? 0 : 1).withStemDirection(fragment ? 0 : 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    private ScorePageInterpretation source(int beats) {
        Arrays.fill(g, (byte) 255);
        for (int y = 100; y <= 180; y += 20) for (int j = -1; j <= 1; j++)
            Arrays.fill(g, (y + j) * W + 20, (y + j) * W + W - 20, (byte) 0);
        for (int y : new int[]{200, 220}) for (int j = -1; j <= 1; j++)
            Arrays.fill(g, (y + j) * W + 298, (y + j) * W + 343, (byte) 0);
        for (int y : new int[]{150, 180, 200, 220}) {
            for (int j = -11; j <= 11; j++) for (int i = -13; i <= 13; i++) {
                if (i * i + j * j > 147 || Math.abs(i + j) <= 4 && Math.abs(j) < 7) continue;
                g[(y + j) * W + 320 + i] = 0;
            }
        }
        for (int j = 105; j <= 220; j++) g[j * W + 332] = 0;
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .95f)),
                List.of(note(0, true), note(-2, false), note(-4, false)), 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, beats, 4)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return OpenChordColumn.apply(score, g, W, H, STAFFS);
    }

    @Test public void continuousStemAndFourSeparateOpenHeadsOccupyOneHalfNote() {
        var fixed = read(source(2));
        assertEquals(List.of(3, 0, -2, -4), fixed.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        for (var n : fixed.notes()) {
            assertEquals(2, n.unbeamedDurationBeats(), 0);
            assertEquals(0, n.beamCount());
            assertEquals(1, n.stemDirection());
        }
        assertSame(fixed, read(fixed));
    }

    @Test public void preserveBrokenShaftOrFilledHeadAndLongerBars() {
        var p = source(2);
        for (int j = 152; j <= 166; j++) g[j * W + 332] = (byte) 255;
        assertSame(p, read(p));
        p = source(2);
        for (int j = 142; j <= 158; j++) Arrays.fill(g, j * W + 312, j * W + 329, (byte) 0);
        assertSame(p, read(p));
        p = source(4);
        assertSame(p, read(p));
    }
}
