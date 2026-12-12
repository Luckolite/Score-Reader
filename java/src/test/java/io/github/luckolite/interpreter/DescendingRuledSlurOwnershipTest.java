// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Original slur and straight staff rules above two descending double-beamed notes. */
public final class DescendingRuledSlurOwnershipTest {
    private static final int W = 236, H = 210;
    private static final float GAP = 14.6f;
    private final byte[] gray = new byte[W * H];
    private final int[] rules = {80, 94, 109, 123, 138};
    private final PrintedSlurOwners.Head a = new PrintedSlurOwners.Head(0, 60, 109, 0, 1, 0, 2520, 0, 71);
    private final PrintedSlurOwners.Head b = new PrintedSlurOwners.Head(1, 160, 124, 0, 1, 0, 5040, 0, 67);
    private final StaffPitchTrack track = StaffPitchTrack.fromVerifiedSamples(List.of(
            new float[] {0, 138, GAP}, new float[] {W - 1, 138, GAP}));

    public DescendingRuledSlurOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
        for (int x=63; x<=158; x++) {
            double t = (x - 63) / 95.0;
            int y = (int) Math.round(90 + 15 * t - 20 * 4 * t * (1 - t));
            for (int off=-2; off<=2; off++) gray[(y+off)*W+x]=0;
        }
        for (int y : rules) Arrays.fill(gray, y*W+18, y*W+222, (byte) 0);
        head(60,109);
        head(160,124);
    }

    @Test
    public void fullOffRailInkBindsTheAdjacentHeads() {
        var spans = recover().spans();
        assertEquals(1, spans.size());
        assertEquals(0, spans.get(0).start().noteIndex());
        assertEquals(1, spans.get(0).end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, spans.get(0).placement());
    }

    @Test
    public void aRuleAloneCannotSupplyTheMissingFirstArm() {
        cut(64,80,84,94);
        assertTrue(recover().spans().isEmpty());
    }

    @Test
    public void aRuleAloneCannotSupplyTheMissingCrest() {
        cut(99,74,115,84);
        assertTrue(recover().spans().isEmpty());
    }

    private void cut(int left,int top,int right,int bottom) {
        for (int y=top; y<=bottom; y++) {
            int row = y;
            if (Arrays.stream(rules).noneMatch(r -> Math.abs(r-row)<=1))
                Arrays.fill(gray,y*W+left,y*W+right+1,(byte)255);
        }
    }

    private ScoreSlurSource recover() {
        var notes = List.of(note(4, 109, .25f), note(2, 124, .68f));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.08f,.94f,.33f,.70f)),
                notes, 0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        var heads = List.of(a,b);
        var frame = new PrintedSlurPageCapture.Frame<>(0,50,W-1,H-1,track,heads);
        return BeamedPairSlurs.append(ScoreSlurSource.empty(2),score,0,heads,List.of(frame),
                gray,gray.clone(),new byte[gray.length],W,H,Set.of());
    }

    private ScoreNoteEvent note(int step,int y,float position) {
        return new ScoreNoteEvent(0,position,step,0,1,y/(float)H,
                false,0,2,2,0,1,0,0,30,false,0,false,0,0,1,-1);
    }

    private void head(int cx,int cy) {
        for (int y=cy-5; y<=cy+5; y++) for (int x=cx-8; x<=cx+8; x++)
            if (Math.pow((x-cx)/8.0,2)+Math.pow((y-cy)/5.0,2)<=1) gray[y*W+x]=0;
        for (int y=cy; y<cy+29; y++) gray[y*W+cx-7]=0;
    }
}
