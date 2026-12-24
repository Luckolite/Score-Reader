// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CroppedEntranceTest {
    private static final int W = 800, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(8, 88, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(230, 310, 20, 1, 2));

    private static ScorePageInterpretation page(boolean tied, boolean incomplete) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .89f, 4, 0, 2, .12f, tied, 0, 1, 2, 0)
                .withStemDirection(1).withLeadingRest(.5f));
        for (int i = 0; i < (incomplete ? 3 : 4); i++)
            notes.add(new ScoreNoteEvent(0, .12f + .22f * i, 3, 1, 2, .7f, false, 0, 1, 2, 0)
                    .withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .56f, .12f, .07f, 0, 2, .5)));
    }

    private static ScorePageInterpretation read(ScorePageInterpretation score, boolean tail) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 34; y <= 42; y++) {
            Arrays.fill(gray, y * W + 616, y * W + 636, (byte) 0);
            Arrays.fill(gray, (y + 20) * W + 611, (y + 20) * W + 631, (byte) 0);
            if (tail) Arrays.fill(gray, (y + 40) * W + 623, (y + 40) * W + 627, (byte) 0);
        }
        return RestBeforeEntrance.apply(score, null, gray, W, H, STAFFS);
    }

    @Test public void restAndFullAccompanimentCloseTheLastBeat() {
        var result = read(page(false, false), true);
        assertEquals(2, result.notes().get(0).beamCount());
        assertEquals(1.75, result.notes().get(0).leadingRestBeats(), 0);
        assertEquals(.25, result.rests().get(1).durationBeats(), 0);
        assertSame(result, read(result, true));
    }

    @Test public void preserveTiesAndRequireBothSourcesOfEvidence() {
        var tied = page(true, false);
        var shortLine = page(false, true);
        var plain = page(false, false);
        assertSame(tied, read(tied, true));
        assertSame(shortLine, read(shortLine, true));
        assertSame(plain, read(plain, false));
    }

    private ScorePageInterpretation withQuarter(float at, float leading, boolean duplicate) {
        var s = page(false, false);
        var notes = new ArrayList<>(s.notes());
        notes.set(0, notes.get(0).withLeadingRest(leading));
        var r = new ScoreRestEvent(0, at, .12f, .13f, 0, 2, 1);
        var rests = new ArrayList<>(s.rests());
        rests.add(r);
        if (duplicate) rests.add(r);
        return new ScorePageInterpretation(s.measures(), notes).withMeterChanges(s.meterChanges()).withRests(rests);
    }

    @Test public void countsAnAlignedOpeningQuarterOnce() {
        var page = withQuarter(.12f, 1.5f, false);
        var result = read(page, true);
        assertEquals(1.75, result.notes().get(0).leadingRestBeats(), 0);
        assertEquals(2, result.notes().get(0).beamCount());
        assertEquals(3, result.rests().size());
        assertSame(result, read(result, true));
    }

    @Test public void requiresConsistentRestEvidence() {
        for (var page : List.of(withQuarter(.34f, 1.5f, false), withQuarter(.12f, .5f, false),
                withQuarter(.12f, 1.5f, true)))
            assertSame(page, read(page, true));
        var normal = withQuarter(.12f, 1.5f, false);
        assertSame(normal, read(normal, false));
    }
}
