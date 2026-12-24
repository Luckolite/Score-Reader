// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class WholePairTest {
    private static byte[] pair(int rows) {
        byte[] data = new byte[10000];
        Arrays.fill(data,(byte)255);
        for (int y : new int[]{40,60}) {
            for (int v = y-9; v <= y+9; v++) Arrays.fill(data,v*100+39,v*100+62,(byte)0);
            int depth = y == 40 ? 10 : rows;
            for (int v = y-5; v < y-5+depth; v++) Arrays.fill(data,v*100+48,v*100+53,(byte)255);
        }
        return data;
    }

    @Test public void needsTwoEnclosedOpenings() {
        assertTrue(OpenThirds.wholePair(pair(10),100,100,50,40,20));
        assertFalse(OpenThirds.wholePair(pair(0),100,100,50,40,20));
        assertFalse(OpenThirds.wholePair(pair(5),100,100,50,40,20));
    }

    @Test public void clippedPairRejected() {
        assertFalse(OpenThirds.wholePair(pair(10),100,100,50,80,20));
    }
}
