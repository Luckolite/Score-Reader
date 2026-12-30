// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class EnsemblePulseTest {
    private static ScoreNoteEvent note(int m, float x, int staff, int step, int beams, int flags) {
        return new ScoreNoteEvent(m, x, step, staff, 3, .2f + .1f * staff, false,
                0, beams, 0, beams == 0 ? 1 : 0, 1, 0, flags, 30, false,
                0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation page(int contradictory, boolean silent, boolean shift,
            boolean oneSystem, boolean grace) {
        var measures = new ArrayList<MeasureRegion>();
        var rests = new ArrayList<ScoreRestEvent>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 8; m++) {
            float x = .03f + (m % 4) * .23f, y = .06f + (m / 4) * .42f;
            measures.add(new MeasureRegion(x, x + .22f, y, y + .36f));
            for (int j = 0; j < 4; j++) {
                float pos = .1f + j * .23f;
                int beams = m == contradictory ? 0 : 1;
                notes.add(note(m, pos, 0, 2, beams, 0));
                notes.add(note(m, pos, 0, 4, beams, 0));
                if (oneSystem && m >= 4) continue;
                if (silent && (j & 1) == 1) {
                    rests.add(new ScoreRestEvent(m, pos, .4f, .01f, 2, 3, beams == 1 ? .5 : 1));
                } else {
                    notes.add(note(m, pos + (shift ? .07f : .005f), 2, 3, beams, 0));
                }
            }
            if (grace) notes.add(note(m, .04f, 0, 6, 1, NoteOrnament.GRACE));
            notes.add(note(m, .1f, 1, 1, 0, 0));
        }
        return new ScorePageInterpretation(measures, notes, 0, List.of(), List.of(), List.of(), rests);
    }

    private static void check(ScorePageInterpretation score, int initial, int expected) {
        float[] spans = new float[score.measures().size()];
        Arrays.fill(spans, initial);
        byte[] image = new byte[400 * 500];
        Arrays.fill(image, (byte) 255);
        WrittenTwoBeatSpans.apply(score, new ScoreMeterChange(0, initial, 4),
                image, image.clone(), 400, 500, spans);
        for (float span : spans) assertEquals(expected, span, 0);
    }

    @Test public void corroboratedRestAndChordColumnsCountOnce() {
        check(page(-1, true, false, false, false), 4, 2);
        check(page(-1, true, false, false, true), 4, 2);
    }

    @Test public void contradictoryLongerBarOrUnconfirmedSystemRejects() {
        check(page(6, true, false, false, false), 4, 4);
        check(page(-1, true, false, true, false), 4, 4);
    }

    @Test public void shiftedOrUnsupportedAttacksAreInsufficient() {
        check(page(-1, true, true, false, false), 4, 4);
        check(page(-1, false, false, false, false), 4, 4);
    }

    @Test public void suppliedAndPrintedMetersKeepPriority() {
        var page = page(-1, true, false, false, false);
        check(page, 3, 3);
        check(page.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4))), 4, 4);
    }
}
