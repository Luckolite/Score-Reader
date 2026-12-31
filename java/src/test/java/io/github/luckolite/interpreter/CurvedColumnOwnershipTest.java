// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedColumnOwnershipTest {
    private static final int W = 80, H = 90;
    private final byte[] labels = new byte[W * H], raw = new byte[W * H], gray = new byte[W * H];

    private void ink(int x, int y, int type) {
        int at = y * W + x;
        labels[at] = (byte) type;
        gray[at] = 24;
        raw[at] = 40;
    }

    private boolean pocket() {
        return OmrScoreInterpreter.singleReturnPocket(labels, gray, raw, W, H, 36, 30, 10);
    }

    @Test public void dimReturnNeedsAnOwnedContinuousShaft() {
        Arrays.fill(gray, (byte) 235);
        Arrays.fill(raw, (byte) 134);
        for (int y = 19; y < 60; y++) ink(33, y, 1);
        for (int y = 26; y < 43; y++) ink(y < 31 ? 40 : 42, y, 5);
        assertFalse(pocket());
        for (int y = 48; y < 61; y++)
            for (int x = 20; x < 32; x++) ink(x, y, 2);
        assertTrue(pocket());
        for (int y = 39; y < 46; y++) raw[y * W + 33] = (byte) 235;
        assertFalse(pocket());
        for (int y = 39; y < 46; y++) raw[y * W + 33] = 40;
        for (int y = 26; y < 43; y++) raw[y * W + 37] = 50;
        assertFalse(pocket());
    }

    @Test public void compressedOwnerCanRequestProofWithoutAuthorizingATransfer() {
        assertTrue(OmrScoreInterpreter.displacedColumnFrame(10, 12, 8, true));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(10, 12, 8, false));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(10, 12, 11, true));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(7, 12, 8, true));
        assertTrue(OmrScoreInterpreter.displacedColumnFrame(12, 12, 11, false));
    }

    private void wideReturn(int direction) {
        Arrays.fill(gray, (byte) 235);
        Arrays.fill(raw, (byte) 140);
        Arrays.fill(labels, (byte) 0);
        for (int y = 10; y <= 55; y++) ink(29, y, 1);
        for (int j = -3; j <= 11; j++) ink(j < 1 ? 36 : 40, 30 + j * direction, 5);
        for (int j = 17; j <= 22; j++)
            for (int x = 1; x <= 12; x++) ink(29 - direction * x, 30 + j * direction, 2);
    }

    @Test public void wideReturnsNeedBothArmsAndTheSameShaftOnBothPlanes() {
        for (int direction : new int[] {-1, 1}) {
            wideReturn(direction);
            assertTrue(pocket());
            for (int j = 6; j <= 11; j++) raw[(30 + j * direction) * W + 40] = (byte) 140;
            assertFalse(pocket());
            wideReturn(direction);
            for (int j = 17; j <= 22; j++)
                Arrays.fill(labels, (30 + j * direction) * W, (31 + j * direction) * W, (byte) 0);
            assertFalse(pocket());
            wideReturn(direction);
            for (int j = 4; j <= 13; j++) gray[(30 + j * direction) * W + 29] = (byte) 235;
            assertFalse(pocket());
        }
    }

    @Test public void bothMembersMustLandOnInteriorPitchSlots() {
        assertTrue(OmrScoreInterpreter.interiorDyadSteps(45,55,55,10));
        assertTrue(OmrScoreInterpreter.interiorDyadSteps(30,50,55,10));
        assertFalse(OmrScoreInterpreter.interiorDyadSteps(40,60,55,10));
        assertFalse(OmrScoreInterpreter.interiorDyadSteps(32,50,55,10));
        assertFalse(OmrScoreInterpreter.interiorDyadSteps(35,50,55,10));
    }
}
