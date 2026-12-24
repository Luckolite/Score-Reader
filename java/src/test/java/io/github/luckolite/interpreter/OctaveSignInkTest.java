// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OctaveSignInkTest {
    private static final int W=960, H=400, X=380, Y=120, Z=190;

    private static ScoreNoteEvent note(int step, int accidental, int direction) {
        return new ScoreNoteEvent(0, (float)X/W, step, 0, 2, (Y+(2-step)*10f)/H, false,
                0, 1, accidental, 0).withStemDirection(direction);
    }

    private static byte[] blank() {
        byte[] g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        return g;
    }

    private static void natural(byte[] g, int y, boolean broken) {
        for (int j=-25; j<=25; j++) {
            if (j<=12) Arrays.fill(g,(y+j)*W+343,(y+j)*W+346,(byte)0);
            if (j>=-12 && (j<=12 || !broken)) Arrays.fill(g,(y+j)*W+351,(y+j)*W+354,(byte)0);
            if (Math.abs(Math.abs(j)-10)<3) Arrays.fill(g,(y+j)*W+344,(y+j)*W+355,(byte)0);
        }
    }

    private static void flat(byte[] g, int y) {
        for (int j=-28; j<=12; j++) {
            Arrays.fill(g,(y+j)*W+343,(y+j)*W+346,(byte)0);
            if (j>=-10 && j<=3) Arrays.fill(g,(y+j)*W+357,(y+j)*W+360,(byte)0);
            if (j==-10 || j==10) Arrays.fill(g,(y+j)*W+344,(y+j)*W+359,(byte)0);
        }
    }

    @Test public void partialNaturalRequiresCompleteCompanion() {
        var g = blank();
        natural(g,Y,true);
        natural(g,Z,true);
        assertFalse(OctaveSignInk.paired(g,W,X,Y,Z,20,false));
        natural(g,Y,false);
        assertTrue(OctaveSignInk.paired(g,W,X,Y,Z,20,false));
    }

    @Test public void independentFlatProofPreservesAlteredOctave() {
        var g = blank();
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),
                List.of(note(2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1),note(-5,ScoreNoteEvent.ACCIDENTAL_FLAT,1)));
        flat(g,Z);
        assertSame(score, OctaveSignInk.apply(score,g,W,H));
        flat(g,Y);
        var fixed = OctaveSignInk.apply(score,g,W,H);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, fixed.notes().get(0).writtenAccidental());
    }

    @Test public void isolatedVoiceShaftCannotSubstituteForSharpInk() {
        var g = blank();
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),
                List.of(note(2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1), note(-2,0,-1),
                        note(-5,ScoreNoteEvent.ACCIDENTAL_SHARP,1)));
        assertSame(score, OctaveSignInk.apply(score,g,W,H));
        for (int y=Y; y<=Z+20; y++) g[y*W+X-20]=0;
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                OctaveSignInk.apply(score,g,W,H).notes().get(2).writtenAccidental());
        for (int y=Z-10; y<=Z+10; y++) Arrays.fill(g,y*W+X-36,y*W+X-18,(byte)0);
        assertSame(score, OctaveSignInk.apply(score,g,W,H));
    }
}
