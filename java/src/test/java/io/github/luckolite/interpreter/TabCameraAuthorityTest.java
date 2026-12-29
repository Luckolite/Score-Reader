// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import static org.junit.Assert.*;

public class TabCameraAuthorityTest {
    private static final int WIDTH = 600, HEIGHT = 700, FIRST = 240, GAP = 20;
    private static final TablatureDecoder.Word TEXT =
            new TablatureDecoder.Word("Prelude", .1f, .1f, .22f, .14f);

    @Test
    public void unrelatedTextCannotProtectFiveLinesOrAnUnconfirmedSixLineBand() throws Exception {
        assertFalse(TablatureDecoder.hasPrintedAuthority(rules(5), WIDTH, HEIGHT, List.of(TEXT)));
        var six = rules(6);
        assertFalse(TablatureDecoder.detect(six, WIDTH, HEIGHT).isEmpty());
        assertFalse(TablatureDecoder.hasPrintedAuthority(six, WIDTH, HEIGHT, List.of(TEXT)));
    }

    @Test
    public void aRealTabGridProtectsEmptyAndMixedTablature() throws Exception {
        var gray = rules(6);
        for (int x : new int[] {21, 578})
            for (int y = FIRST; y <= FIRST + GAP * 5; y++) gray[y * WIDTH + x] = 0;
        assertTrue(TablatureDecoder.hasPrintedAuthority(gray, WIDTH, HEIGHT, List.of()));
        for (int y = 58; y <= 114; y += 14)
            Arrays.fill(gray, y * WIDTH + 20, y * WIDTH + 580, (byte) 0);
        assertTrue(TablatureDecoder.hasPrintedAuthority(gray, WIDTH, HEIGHT, List.of(TEXT)));
        var tabs = TablatureDecoder.detect(gray, WIDTH, HEIGHT);
        byte[] notation = TablatureDecoder.withoutTabs(gray, WIDTH, HEIGHT, tabs, true);
        assertEquals(0, notation[58 * WIDTH + 100]);
        assertEquals(255, notation[FIRST * WIDTH + 100] & 255);
    }

    private static byte[] rules(int count) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int row = 0; row < count; row++) {
            int y = FIRST + row * GAP;
            Arrays.fill(gray, y * WIDTH + 20, y * WIDTH + 580, (byte) 0);
        }
        return gray;
    }
}
