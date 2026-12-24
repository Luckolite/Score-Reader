// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScaleAccidentalTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(140, 220, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScoreNoteEvent note(int step, float pos, int beam) {
        return new ScoreNoteEvent(1, pos, step, 1, 2, (420 - 10f * step) / H, false, 0, beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beam == 0 ? 1 : 0).withStemDirection(beam);
    }

    private static ScorePageInterpretation score(int last) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .45f, .16f, .77f),
                new MeasureRegion(.5f, .9f, .16f, .77f)),
                List.of(note(5, .05f, 0), note(6, .1f, 1), note(5, .25f, 1), note(4, .4f, 1),
                        note(3, .6f, 1), note(last, .8f, 1)), 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void requiresForkCrossbarsAndCompleteScale() {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        var score = score(2);
        for (int y : new int[]{350, 370})
            for (int j = -3; j <= 3; j++) Arrays.fill(g, (y+j)*W + 771, (y+j)*W + 790, (byte) 0);
        assertSame(score, ScaleAccidental.apply(score, g, W, H, STAFFS));
        for (int y = 336; y <= 384; y++) for (int x : new int[]{776, 784})
            Arrays.fill(g, y*W+x-2, y*W+x+3, (byte) 0);
        var irregular = score(3);
        assertSame(irregular, ScaleAccidental.apply(irregular, g, W, H, STAFFS));
        var origin = new ScoreClockContextSource.Origin("", 0, 1, W, H, "", "");
        var last = new ScoreClockContextSource.VoiceGroup(1, 1, 2, "line", 0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(5), List.of(), "", "test",
                ScoreClockContextSource.Status.OBSERVATION);
        var context = new ScoreClockContextSource(origin, 6, score.measures().size(), 0,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(last), List.of(), List.of());
        var fixed = ScaleAccidental.apply(score.withClockContextSource(context), g, W, H, STAFFS);
        assertEquals(origin, fixed.clockContextSource().origin());
        assertEquals(5, fixed.clockContextSource().noteCount());
        assertEquals(List.of(4), fixed.clockContextSource().voiceGroups().get(0).noteIndices());
        var owned = new ScoreClockContextSource.VoiceGroup(1, 1, 2, "line", 0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(0), List.of(), "", "test",
                ScoreClockContextSource.Status.OBSERVATION);
        var protectedPage = score.withClockContextSource(new ScoreClockContextSource(origin, 6, 2, 0,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(owned), List.of(), List.of()));
        assertSame(protectedPage, ScaleAccidental.apply(protectedPage, g, W, H, STAFFS));
        assertEquals(5, fixed.notes().size());
        assertEquals(6, fixed.notes().get(0).staffStep());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, fixed.notes().get(0).writtenAccidental());
    }

    @Test public void invalidCandidateOnOtherStaffDoesNotMaskSharp() {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y : new int[]{350, 370})
            for (int j = -3; j <= 3; j++) Arrays.fill(g, (y+j)*W + 771, (y+j)*W + 790, (byte) 0);
        for (int y = 336; y <= 384; y++) for (int x : new int[]{776, 784})
            Arrays.fill(g, y*W+x-2, y*W+x+3, (byte) 0);
        var prior = score(2);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.02f, .04f})
            notes.add(new ScoreNoteEvent(1, x, 4, 0, 2, .3f, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        notes.addAll(prior.notes());
        var both = new ScorePageInterpretation(prior.measures(), notes);
        var fixed = ScaleAccidental.apply(both, g, W, H, STAFFS);
        assertEquals(7, fixed.notes().size());
        assertEquals(notes.subList(0, 2), fixed.notes().subList(0, 2));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, fixed.notes().get(2).writtenAccidental());
    }
}
