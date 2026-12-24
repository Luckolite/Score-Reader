// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleAttackColumnsTest {
    private static final int W = 400, H = 480;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public EnsembleAttackColumnsTest() {
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 4; i++)
            lines.add(new PlayingTechniqueDetector.Staff(28 + 120*i, 92 + 120*i, 16, i, 4));
    }

    private ScorePageInterpretation page(int beats, int dots, int peers) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float y = (60 + 120*i) / (float) H;
            int flags = i == 0 && beats == 4 ? 1 : 0;
            boolean half = beats == 4 && i > 0 && i <= peers;
            notes.add(new ScoreNoteEvent(0, .25f, 4, i, 4, y, false, half ? dots : 0, flags, 2,
                    half ? 2 : flags == 1 ? 0 : 1).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(0, .75f, 4, i, 4, y, false, 0, 0, 2,
                    beats == 4 ? 2 - dots : 1).withStemDirection(-1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,beats,4)));
    }

    private void rest(int x, int middle) {
        int[][] bands = {{-26,-2,2},{-21,1,4},{-12,2,6},{-6,-2,6},{5,-2,5},
                {9,-4,8},{21,-6,3}};
        for (int[] b : bands)
            for (int v = b[0]-3; v <= b[0]+3; v++)
                for (int u = b[1]-b[2]; u <= b[1]+b[2]; u++)
                    gray[(middle + v) * W + x + u] = 0;
    }

    @Test public void requireEveryPrintedMiddleHookWithoutSeedRest() {
        var p = page(3,0,0);
        var labels = new byte[W * H];
        for (int i = 0; i < 3; i++) rest(200,60 + 120*i);
        assertEquals(p,RepeatedQuarterRests.apply(p,labels,gray,W,H,lines));
        rest(200,420);
        var fixed = RepeatedQuarterRests.apply(p,labels,gray,W,H,lines);
        assertEquals(4,fixed.rests().size());
        for (int i = 0; i < 4; i++) assertEquals(1,fixed.notes().get(2*i).followingRestBeats(),0);
        assertEquals(fixed,RepeatedQuarterRests.apply(fixed,labels,gray,W,H,lines));
    }

    private ScorePageInterpretation recover(ScorePageInterpretation p, byte[] original) {
        return EnsembleMeterMargins.apply(p,null,gray,original,W,H,lines);
    }

    @Test public void bothOpenRimsAndTwoClosingPeersRequired() {
        var p = page(4,0,2);
        byte[] blank = gray.clone();
        for (int j = -2; j <= 2; j++) gray[56*W+96+j] = gray[64*W+104+j] = 0;
        assertEquals(p,recover(p,blank));
        var lone = page(4,0,1);
        assertEquals(lone,recover(lone,gray.clone()));
        var fixed = recover(p,gray.clone());
        assertEquals(2,fixed.notes().get(0).unbeamedDurationBeats(),0);
        assertEquals(0,fixed.notes().get(0).beamCount());
    }

    @Test public void dottedSpanRequiresItsOwnPrintedDot() {
        var p = page(4,1,2);
        for (int j = -2; j <= 2; j++) gray[56*W+96+j] = gray[64*W+104+j] = 0;
        assertEquals(p,recover(p,gray.clone()));
        for (int v = 48; v <= 52; v++) Arrays.fill(gray,v*W+117,v*W+122,(byte) 0);
        var fixed = recover(p,gray.clone());
        assertEquals(2,fixed.notes().get(0).unbeamedDurationBeats(),0);
        assertEquals(1,fixed.notes().get(0).augmentationDots());
    }
}
