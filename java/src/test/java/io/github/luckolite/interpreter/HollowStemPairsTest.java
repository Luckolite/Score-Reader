// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HollowStemPairsTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(110, 190, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScoreNoteEvent note(int measure, int staff) {
        return new ScoreNoteEvent(measure, .25f, 4, staff, 2, .65f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                .withClef(staff == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS);
    }

    private static ScorePageInterpretation score(boolean rest, boolean voice) {
        var notes = new ArrayList<>(List.of(note(0, 0), note(1, 1), note(2, 1)));
        if (voice) notes.add(note(2, 0));
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(0, 1/3f, .1f, .9f), new MeasureRegion(1/3f, 2/3f - .002f, .1f, .9f),
                new MeasureRegion(2/3f, 1, .1f, .9f)), notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)),
                rest ? List.of(ScoreRestEvent.fullMeasure(2, .5f, .25f, .05f, 0, 2)) : List.of());
    }

    private static byte[] page(boolean stem, boolean filled, boolean omit) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{110, 340})
            for (int i = 0; i < 5; i++) Arrays.fill(g, (top+i*20)*W, (top+i*20+2)*W, (byte) 0);
        for (int x : new int[]{625, 1125}) {
            for (int y : new int[]{180, 320, 340, 380, 450}) {
                if (omit && x == 1125 && y == 320) continue;
                for (int i = -12; i <= 12; i++) for (int j = -14; j <= 14; j++) {
                    double k = j + .6 * i;
                    double ellipse = i * i / 144.0 + k * k / 100.0;
                    if (ellipse <= 1 && (filled || ellipse > .36))
                        g[(y+j)*W + x+i] = 0;
                }
            }
            if (stem) for (int y = 180; y < 340; y++) g[y*W+x+11] = 0;
            for (int y = 380; y < 510; y++) g[y*W+x-11] = 0;
        }
        return g;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink) {
        return HollowStemPairs.apply(s, ink, W, H, STAFFS);
    }

    @Test public void parallelOutlinesRestoreTwoSustainedVoices() {
        var ink = page(true, false, false);
        var fixed = apply(score(false, false), ink);
        assertEquals(11, fixed.notes().size());
        assertEquals(11, fixed.clockContextSource().noteCount());
        assertEquals(List.of(1, 10, 8, 4, -3), fixed.notes().subList(1,6).stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(List.of(1, 1, 1, -1, -1), fixed.notes().subList(1,6).stream().map(ScoreNoteEvent::stemDirection).toList());
        assertSame(fixed, apply(fixed, ink));
    }

    private static ScoreNoteEvent anchored(int m, int hand, int step, int y, boolean tie) {
        return new ScoreNoteEvent(m, tie ? .24f : .25f, step, hand, 2, y/(float)H,
                tie,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,tie ? 1 : 2)
                .withStemDirection(tie ? 0 : 1)
                .withClef(hand == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS);
    }

    @Test public void tiedFragmentNeedsBothOriginalAnchorsAndMatchingOutlines() {
        var base=score(false,false);
        var ink=page(true,false,false);
        var row=List.of(note(0,0),anchored(1,0,1,180,false),anchored(1,1,10,320,false),anchored(2,1,10,320,true));
        var p=base.withNotes(row,List.of(0,-1,1,2));
        var result=apply(p,ink);
        assertEquals(11,result.notes().size());
        assertEquals(11,result.clockContextSource().noteCount());
        assertTrue(result.notes().get(7).tiedFromPrevious());
        assertSame(result,apply(result,ink));
        assertSame(p,apply(p,page(true,false,true)));
        var wrong=new ArrayList<>(row);
        wrong.set(1,wrong.get(1).withStaffStep(0));
        var conflict=base.withNotes(wrong,List.of(0,-1,1,2));
        assertSame(conflict,apply(conflict,ink));
    }

    @Test public void doNotOverwriteSilenceOrAnExistingVoice() {
        var ink = page(true, false, false);
        var silent = score(true, false);
        var voice = score(false, true);
        assertSame(silent, apply(silent, ink));
        assertSame(voice, apply(voice, ink));
    }

    @Test public void requiresTwoShaftsOpenHeadsAndMatchingPrintedSteps() {
        var initial = score(false, false);
        assertSame(initial, apply(initial, page(false, false, false)));
        assertSame(initial, apply(initial, page(true, true, false)));
        assertSame(initial, apply(initial, page(true, false, true)));
    }
}
