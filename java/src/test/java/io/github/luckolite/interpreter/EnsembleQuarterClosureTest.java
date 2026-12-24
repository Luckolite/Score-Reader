// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleQuarterClosureTest {
    private static final int W = 400, H = 720;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 4),
            new PlayingTechniqueDetector.Staff(210, 290, 20, 1, 4),
            new PlayingTechniqueDetector.Staff(380, 460, 20, 2, 4),
            new PlayingTechniqueDetector.Staff(550, 630, 20, 3, 4));

    private static ScorePageInterpretation example(boolean shaft, boolean dot, boolean matched) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        if (shaft) for (int y = 80; y < 145; y++) Arrays.fill(ink, W*y + 28, W*y + 32, (byte) 0);
        if (dot) for (int y = 407; y <= 413; y++) Arrays.fill(ink, W*y + 263, W*y + 270, (byte) 0);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int s = 0; s < 4; s++) for (int i = 0; i < 4; i++) {
            int beam = i == 0 && s == 0 || i == 3 && s != 1 ? 1 : 0;
            float x = new float[]{.1f, .3f, .6f, .9f}[i];
            if (!matched && i == 1 && (s == 0 || s == 1)) x += s == 1 ? .1f : -.09f;
            notes.add(new ScoreNoteEvent(0, x, 4, s, 4, (80f + 170 * s) / H, false,
                    i == 2 && s != 2 ? 1 : 0, beam, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    beam == 0 ? 1 : 0).withStemDirection(-1));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        return UnisonPhraseInk.apply(score, null, ink, W, H, STAFFS);
    }

    @Test public void underfilledPartsNeedOpticalEvidence() {
        var score = example(true, true, true);
        assertEquals(0, score.notes().get(0).beamCount());
        assertEquals(1, score.notes().get(10).augmentationDots());
        var blank = example(false, false, true);
        assertEquals(1, blank.notes().get(0).beamCount());
        assertEquals(0, blank.notes().get(10).augmentationDots());
        assertEquals(1, example(true, true, false).notes().get(0).beamCount());
    }

    @Test public void parallelDottedPhraseClosesAtTheBarline() {
        for (boolean matched : new boolean[] {false, true}) {
            var score = example(true, true, matched);
            var results = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            EnsemblePhrasePulse.place(score.notes(), List.of(), results);
            var entry = results.get(score.notes().get(7));
            if (matched) assertEquals(.5, entry.duration(), 0);
            else assertNull(entry);
        }
    }
}
