// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnisonPhraseInkTest {
    private static final int W = 500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(420, 500, 20, 2, 3));

    private static ScorePageInterpretation phrase(boolean conflict) {
        var heads = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int[] beams = staff == 0 ? new int[]{1, 1, 1, 2, 1, 0} : new int[]{1, 1, 2, 2, 2, 0};
            for (int i = 0; i < beams.length; i++) {
                int step = conflict && i == 1 ? staff : 0;
                heads.add(new ScoreNoteEvent(0, .125f * (i+1), step, staff, 3, (180+160*staff)/(float)H,
                        false, 0, beams[i], ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i < 5 ? 0 : staff == 0 ? 4 : 1)
                        .withStemDirection(i == 5 && staff == 0 ? 0 : 1));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .05f, .95f)), heads, 1,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
    }

    private static byte[] ink(boolean filled) {
        byte[] g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y : new int[]{180,340}) {
            for (int j = -9; j <= 9; j++)
                for (int x = -13; x <= 13; x++)
                    if (Math.abs(x) >= 9 || Math.abs(j) >= 7 || filled && y == 340)
                        g[(y+j)*W+350+x] = 0;
            for (int j = 0; j < 60; j++) g[(y-j)*W+361] = 0;
        }
        return g;
    }

    @Test
    public void returningChordNeedsAContinuousUnbeamedShaft() {
        byte[] paper = new byte[W*H];
        Arrays.fill(paper, (byte)220);
        for (int y : new int[]{220,240,260,280,300}) Arrays.fill(paper,y*W,(y+2)*W,(byte)45);
        for (int y=200; y<=340; y++) paper[y*W+130] = 12;
        var bars = List.of(new MeasureRegion(0,1,.2f,.8f));
        List<ScoreNoteEvent> chords = new ArrayList<>();
        for (int x : new int[]{120,310}) for (int step : new int[]{0,2,8}) {
            int beams = x == 120 && step == 2 ? 0 : 1;
            chords.add(new ScoreNoteEvent(0, x/(float)W, step, 1, 3, (340-10*step)/(float)H,
                    false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams==0 ? 1 : 0)
                    .withStemDirection(1));
        }
        var resolved = UnisonPhraseInk.dividedBeams(chords, bars, paper, paper.clone(), W, H);
        for (int i=0; i<3; i++) assertEquals(0, resolved.get(i).beamCount());
        byte[] flagged = paper.clone();
        for (int y=200; y<212; y++) Arrays.fill(flagged, y*W+130, y*W+170, (byte)12);
        assertSame(chords, UnisonPhraseInk.dividedBeams(chords, bars, paper, flagged, W, H));
        assertSame(chords, UnisonPhraseInk.dividedBeams(chords, bars, paper, new byte[W*H], W, H));
    }


    @Test
    public void separateBeamsNeedBothShaftPairsAndBothLowerRails() {
        byte[] paper = new byte[W*H];
        Arrays.fill(paper, (byte) 220);
        for (int y = 230; y <= 300; y++) {
            paper[y*W+172] = 0;
            if (y <= 290) paper[y*W+372] = 0;
            if (y <= 242) Arrays.fill(paper, y*W+172, y*W+373, (byte) 0);
        }
        for (int y = 320; y <= 380; y++) {
            paper[y*W+148] = 0;
            if (y >= 330) paper[y*W+248] = 0;
            if (y >= 350 && y <= 361 || y >= 368) Arrays.fill(paper, y*W+148, y*W+249, (byte) 0);
        }
        List<ScoreNoteEvent> attacks = new ArrayList<>();
        int[] xs = {160, 160, 260, 360, 360};
        int[] ys = {300, 320, 330, 290, 340};
        for (int i = 0; i < xs.length; i++)
            attacks.add(new ScoreNoteEvent(0, xs[i]/(float)W, (310-ys[i])/10, 1, 3, ys[i]/(float)H,
                    false, 0, i <= 2 ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withStemDirection(i == 2 ? -1 : 1));
        var bars = List.of(new MeasureRegion(0,1,.3f,.8f));
        var resolved = UnisonPhraseInk.dividedBeams(attacks, bars, paper, paper.clone(), W, H);
        assertEquals(1, resolved.get(0).beamCount());
        assertEquals(-1, resolved.get(1).stemDirection());
        assertEquals(2, resolved.get(1).beamCount());
        byte[] missing = paper.clone();
        for (int y = 350; y <= 361; y++) Arrays.fill(missing, y*W+149, y*W+248, (byte) 220);
        assertSame(attacks, UnisonPhraseInk.dividedBeams(attacks, bars, paper, missing, W, H));
        missing = paper.clone();
        for (int y = 330; y <= 349; y++) missing[y*W+248] = (byte) 220;
        assertSame(attacks, UnisonPhraseInk.dividedBeams(attacks, bars, paper, missing, W, H));
    }

    @Test public void bothHollowHeadsAndStemsCloseTheBar() {
        var q = UnisonPhraseInk.apply(phrase(false), null, ink(false), W, H, STAFFS);
        for (int base : new int[]{0,6}) {
            assertEquals(2, q.notes().get(base+5).unbeamedDurationBeats(), 0);
            assertEquals(1, q.notes().get(base+2).beamCount());
            assertEquals(2, q.notes().get(base+4).beamCount());
        }
    }

    @Test public void independentLinesAndFilledHeadsAbstain() {
        var p = phrase(false);
        assertSame(p, UnisonPhraseInk.apply(p, null, ink(true), W, H, STAFFS));
        var q = phrase(true);
        assertSame(q, UnisonPhraseInk.apply(q, null, ink(false), W, H, STAFFS));
    }
}
