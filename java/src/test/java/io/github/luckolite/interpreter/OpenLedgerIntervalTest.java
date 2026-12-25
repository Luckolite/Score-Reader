// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpenLedgerIntervalTest {
    private final byte[] ink=new byte[190*160];

    private void fill(int x,int y,int width,int height,int value) {
        for(int i=y;i<y+height;i++) Arrays.fill(ink,i*190+x,i*190+x+width,(byte)value);
    }
    public OpenLedgerIntervalTest() {
        Arrays.fill(ink,(byte)197);
        fill(40,80,100,2,70);
        fill(81,53,16,20,58);
        fill(86,57,6,4,197);
        fill(75,62,30,5,48);
        fill(83,72,18,18,65);
        fill(89,76,5,3,148);
        fill(83,77,6,1,114);
        fill(87,82,8,4,194);
        fill(99,79,2,32,69);
    }
    private OpenLedgerInterval.Pair read() {
        return OpenLedgerInterval.read(ink,190,160,88,80,12);
    }

    @Test public void twoOpenHeadsWithOneLedgerAndAStem() {
        var found=read();
        assertNotNull(found);
        assertEquals(64,found.upper());
        assertEquals(80,found.lower());
    }

    @Test public void noStemCannotClaimLowerLane() {
        fill(98,91,5,21,211);
        assertNull(read());
    }

    @Test public void missingCounterDoesNotInferAPartner() {
        fill(86,57,6,4,60);
        assertNull(read());
    }

    @Test public void counterWhollyInSpaceCannotClaimTopRule() {
        fill(89,76,5,3,65);
        assertNull(read());
    }

    @Test public void secondLedgerRejectsInterval() {
        fill(75,72,30,2,45);
        assertNull(read());
    }
}
