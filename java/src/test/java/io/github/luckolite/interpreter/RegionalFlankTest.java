// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class RegionalFlankTest {
    private static final int W = 340, H = 240, X = 168, FLOOR = 158, GAP = 14;
    private static final float SLOPE = .078f;

    private static byte[] staff(int translation) {
        byte[] image = new byte[W*H];
        Arrays.fill(image, (byte) 230);
        for (int x=0; x<W; x++) {
            int base = FLOOR + Math.round((x-X)*SLOPE) + translation;
            for (int line=0; line<5; line++)
                for (int dy=-1; dy<=1; dy++) image[(base-line*GAP+dy)*W+x] = 25;
        }
        for (int y=FLOOR-4*GAP; y<=FLOOR+GAP; y++)
            image[y*W+X+7] = 0;
        return image;
    }

    private static boolean matches(byte[] a, byte[] b, float floor) {
        return StaffLocalRules.bracketedFrame(a,b,W,H,X,floor,GAP,SLOPE);
    }

    @Test public void matchingFlanksConfirmObscuredColumnOnlyAtMeasuredPhase() {
        var a = staff(0);
        assertTrue(matches(a,a.clone(),FLOOR));
        assertFalse(matches(a,a.clone(),FLOOR-2*GAP));
        assertFalse(matches(a,staff(5),FLOOR));
        assertFalse(matches(a,a,FLOOR));
    }

    @Test public void missingCenterOrSingleFlankCannotMovePitch() {
        var image = staff(0);
        for (int start : new int[] {0, X-2*GAP, X+GAP}) {
            var copy = image.clone();
            int end = start == 0 ? X-GAP : start < X ? X+2*GAP : W;
            for (int y=0; y<H; y++) Arrays.fill(copy,y*W+start,y*W+end,(byte)230);
            assertFalse(matches(image,copy,FLOOR));
            assertFalse(matches(copy,image,FLOOR));
        }
    }
}
