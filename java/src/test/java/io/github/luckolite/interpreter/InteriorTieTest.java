// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class InteriorTieTest {
    @Test public void bothShouldersMustBeDistinctFromAStaffRule() {
        byte[] gray = new byte[120*100];
        Arrays.fill(gray,(byte)255);
        Arrays.fill(gray,56*120,57*120,(byte)70);
        assertFalse(TieContinuationAnalysis.innerChordBow(gray,gray.clone(),120,100,20,40,100,16));
        for (int x : new int[]{46,74}) {
            for (int y=53;y<=56;y++) Arrays.fill(gray,y*120+x,y*120+x+3,(byte)80);
        }
        assertTrue(TieContinuationAnalysis.innerChordBow(gray,gray.clone(),120,100,20,40,100,16));
        var raw = gray.clone();
        Arrays.fill(raw,53*120+74,53*120+77,(byte)255);
        assertFalse(TieContinuationAnalysis.innerChordBow(gray,raw,120,100,20,40,100,16));
    }

    @Test public void survivingBowInkBlocksTheFlatVeto() {
        byte[] gray = new byte[120*100];
        Arrays.fill(gray,(byte)255);
        assertTrue(TieContinuationAnalysis.flatBreak(gray,gray.clone(),120,100,20,40,80,16));
        var raw = gray.clone();
        for (int y=46;y<49;y++) Arrays.fill(raw,y*120+34,y*120+45,(byte)80);
        assertFalse(TieContinuationAnalysis.flatBreak(gray,raw,120,100,20,40,80,16));
    }
}
