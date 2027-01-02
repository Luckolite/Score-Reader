// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class NeighborAccidentalTest {
    @Test public void detachedFingerOneHasNeitherAFlatBowlNorAnAttachedShaft() {
        byte[] ink=new byte[120*120];
        Arrays.fill(ink,(byte)255);
        for(int y=48;y<=65;y++) Arrays.fill(ink,y*120+57,y*120+63,(byte)0);
        assertTrue(WrittenAccidentalSelection.narrowFingerInk(ink,120,120,60,60,20));
        byte[] shaft=ink.clone();
        for(int y=20;y<=48;y++) shaft[y*120+58]=0;
        assertFalse(WrittenAccidentalSelection.narrowFingerInk(shaft,120,120,60,60,20));
        for(int y=57;y<=64;y++) Arrays.fill(ink,y*120+62,y*120+73,(byte)0);
        assertFalse(WrittenAccidentalSelection.narrowFingerInk(ink,120,120,60,60,20));
    }
}
