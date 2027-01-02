// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedFlatCornersTest {
    private static final int W=64, H=60;

    private byte[] sign(boolean bowl) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int y=12; y<=37; y++) {
            image[y*W + 20] = image[y*W + 21] = 0;
            if (!bowl) continue;
            for (int x=21; x<=29; x++) {
                double rho = Math.pow((x-22)/7.,2) + Math.pow((y-29)/5.,2);
                if (rho >= .4 && rho <= 1) image[y*W+x]=0;
            }
        }
        return image;
    }

    private boolean accepted(byte[] source, byte[] prepared) {
        return KeySignatureChanges.repeatedFlatCorners(source, prepared, W, H, 20, 12, 28, 36, 10);
    }

    @Test public void requiresAgreementBetweenTwoImages() {
        byte[] source = sign(true);
        assertTrue(accepted(source, source.clone()));
        assertFalse(accepted(source, source));
        assertFalse(accepted(source, sign(false)));
        assertFalse(accepted(sign(false), source));
    }

    @Test public void rejectsSecondSpine() {
        byte[] sign = sign(true);
        for (int y=12; y<=37; y++) sign[y*W+28] = 0;
        assertFalse(accepted(sign, sign.clone()));
    }
}
