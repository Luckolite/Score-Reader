// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SparseUpFlagOwnershipTest {
    private static final int W = 160, H = 160, X = 73, Y = 67;
    private final byte[] labels = new byte[W*H], gray = new byte[W*H];
    private byte[] raw;
    private int gap;
    private SymbolStemHeadRecovery.Head pocket;

    private void sample(int x, int y, byte label) {
        labels[y*W+x] = label;
        gray[y*W+x] = 48;
    }

    private void draw(int scale) {
        gap = scale;
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 232);
        pocket = new SymbolStemHeadRecovery.Head(X - 1, Y - gap/2, X + gap + 1, Y + gap/2,
                gap*gap, X + gap*.55f, Y);
        for (int y = Y - gap*3/2; y <= Y + 2*gap; y++)
            sample(X, y, OmrMeasurePostProcessor.STEM_OR_REST);
        for (int x = X - gap; x < X; x++)
            sample(x, Y + 2*gap, OmrMeasurePostProcessor.NOTEHEAD);
        for (int y = Y-gap; y <= Y + gap*5/4; y++) {
            int offset = Math.round(Math.min(.88f * gap, .66f*gap + .59f*(y-Y)));
            for (int x = X + offset; x <= X + offset + 1; x++)
                if (x > X) sample(x, y, OmrMeasurePostProcessor.SYMBOL);
        }
        raw = gray.clone();
    }

    private boolean owned() {
        return SymbolStemHeadRecovery.ownedUpFlag(labels, gray, raw, W, H, pocket,
                X, Y-gap*3/2, X-gap*.65f, Y+2*gap, gap);
    }

    @Test public void flagBendsBeyondTheStaffPocketAcrossScales() {
        for (int scale : new int[] {8, 10, 13, 17, 24}) {
            draw(scale);
            assertTrue("gap " + scale, owned());
        }
    }

    @Test public void labelledHeadAndClosedRimKeepTheirOwnEvidence() {
        draw(12);
        sample(X+5, Y+3, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(owned());
        draw(12);
        // A rim confined to the oval cannot own the space beneath it.
        Arrays.fill(labels, (Y+8)*W+X+4, (Y+8)*W+X+16, (byte) 0);
        assertFalse(owned());
    }

    @Test public void wrongSideAndUnobservedShaftCannotRemoveAnOval() {
        draw(16);
        assertFalse(SymbolStemHeadRecovery.ownedUpFlag(labels, gray, raw, W, H, pocket,
                X, Y-24, X+10, Y+32, gap));
        raw[(Y+2)*W+X] = (byte) 255;
        assertFalse(owned());
        draw(16);
        Arrays.fill(labels, (Y+32)*W, (Y+33)*W, (byte) 0);
        assertFalse(owned());
    }

    @Test public void eachViewMustSupportTheRibbon() {
        draw(12);
        Arrays.fill(raw, Y*W+X+3, Y*W+X+16, (byte) 255);
        assertFalse(owned());
        draw(12);
        raw = gray;
        assertFalse(owned());
    }
}
