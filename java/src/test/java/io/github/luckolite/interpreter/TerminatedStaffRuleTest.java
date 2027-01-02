// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TerminatedStaffRuleTest {
    private static final int W=110;

    private byte[] ruled(int thickness) {
        byte[] ink=new byte[W*W];
        Arrays.fill(ink,(byte)245);
        for (int y=25; y<=81; y++) {
            int x=y*W+60;
            Arrays.fill(ink,x-thickness,x+thickness+1,(byte)35);
            if (thickness>=4) ink[x+1]=(byte)216;
            if ((y-25)%14==0) Arrays.fill(ink,x-45,x+1,(byte)30);
        }
        return ink;
    }

    private boolean proves(byte[] a) {
        return PrintedTremoloOwnership.terminatedStaffRule(a,W,W,60,75,56,64,70,82,14);
    }

    @Test public void aSeamInsideTheClosingRuleCanSplitOneMask() {
        byte[] ink=ruled(5);
        assertTrue(proves(ink));
        assertTrue(PrintedTremoloOwnership.terminatedStaffRule(ink,W,W,60,53,56,64,45,60,13));
        assertFalse(PrintedTremoloOwnership.terminatedStaffRule(ink,W,W,60,53,47,64,45,60,13));
    }

    @Test public void keepThinStemsAndRejectContinuingOrBrokenStaffs() {
        assertFalse(proves(ruled(1)));
        byte[] a=ruled(5);
        Arrays.fill(a,53*W+20,53*W+54,(byte)245);
        assertFalse(proves(a));
        a=ruled(5);
        Arrays.fill(a,53*W+65,53*W+90,(byte)20);
        assertFalse(proves(a));
        a=ruled(5);
        Arrays.fill(a,48*W+53,48*W+68,(byte)245);
        assertFalse(proves(a));
    }
}
