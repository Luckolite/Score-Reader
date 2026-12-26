// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OffsetHollowStemTest {
    private static byte[] ring() {
        byte[] a = new byte[160*160];
        Arrays.fill(a,(byte)255);
        rect(a, 67,74,93,76);
        rect(a,67,83,93,85);
        rect(a,67,75,69,84);
        rect(a,91,75,93,84);
        return a;
    }
    private static void rect(byte[] a,int l,int t,int r,int b) {
        for(int y=t;y<=b;y++) Arrays.fill(a,y*160+l,y*160+r+1,(byte)0);
    }
    @Test public void rightAttachedDownstemProvesHalf() {
        byte[] a=ring();
        rect(a,91,80,93,116);
        assertTrue(OffsetHollowStem.read(a,160,160,80,80,14));
    }
    @Test public void wholeHeadAndUnattachedMarkAreRetained() {
        byte[] a=ring();
        assertFalse(OffsetHollowStem.read(a,160,160,80,80,14));
        rect(a,91,98,93,116);
        assertFalse(OffsetHollowStem.read(a,160,160,80,80,14));
    }
    @Test public void filledHeadOrBarStrokeDoesNotProveAnOpenNote() {
        byte[] a=ring();
        rect(a,67,74,93,85);
        rect(a,91,80,93,116);
        assertFalse(OffsetHollowStem.read(a,160,160,80,80,14));
    }
}
