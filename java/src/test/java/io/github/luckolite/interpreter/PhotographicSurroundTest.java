// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import static org.junit.Assert.*;

public class PhotographicSurroundTest {
    private static final int W = 640, H = 640;
    private final byte[] labels = new byte[W * H];
    private final byte[] source = new byte[W * H];
    private final List<SystemRun> systems = new ArrayList<>();

    public PhotographicSurroundTest() {
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                int noise = (19 * x + 7 * y) % 101;
                labels[y * W + x] = noise < 18 ? SYMBOL : noise < 27 ? NOTEHEAD : 0;
                source[y * W + x] = (byte) (45 + x / 10);
            }
        for (int top = 63; top < H - 60; top += 150) {
            systems.add(
                    new SystemRun(new StaffRun(top, top + 40, 10, 8, W - 9, List.of(8, W - 9), 0)));
            for (int y = top; y <= top + 40; y += 10)
                Arrays.fill(labels, y * W + 8, y * W + W - 8, STAFF);
        }
    }

    private void print(byte[] image, int left, int right) {
        for (var row : systems)
            for (int y = row.top; y <= row.bottom; y += 10)
                Arrays.fill(image, y * W + left, y * W + right, (byte) 0);
    }

    private byte[] apply(byte[] prepared) {
        return PhotographicSurround.suppress(
                labels, source, W, H, new StaffSystems(systems, prepared, W, H));
    }

    @Test
    public void unsupportedRowsWithdrawOnlyStaffLabelsWithoutMutatingInput() {
        var before = labels.clone();
        byte[] result = apply(source);
        assertNotSame(labels, result);
        assertArrayEquals(before, labels);
        for (int i = 0; i < result.length; i++) if (labels[i] == STAFF) before[i] = 0;
        assertArrayEquals(before, result);
    }

    @Test
    public void originalOrPreparedStaffProtectsLowContrastRows() {
        byte[] prepared = source.clone();
        print(prepared, 80, W - 80);
        assertSame(labels, apply(prepared));
        print(source, 80, W - 80);
        assertSame(labels, apply(source));
    }

    @Test
    public void photographedSheetProtectsInnerAndNearEdgeHeads() {
        for (int y = 0; y < H; y++) Arrays.fill(source, y * W + 96, y * W + W - 96, (byte) 205);
        print(source, 118, W - 118);
        int row = 215 * W;
        for (int x : new int[] {24, W - 25, 93, W - 94, 111, W - 112}) labels[row + x] = NOTEHEAD;
        byte[] before = labels.clone();
        byte[] result = apply(source);
        assertArrayEquals(before, labels);
        assertEquals(0, result[row + 24]);
        assertEquals(0, result[row + W - 25]);
        for (int x : new int[] {93, W - 94, 111, W - 112}) assertEquals(NOTEHEAD, result[row + x]);
        print(source, 8, W - 8);
        byte[] shadowed = apply(source);
        assertEquals(NOTEHEAD, shadowed[row + 24]);
        assertEquals(NOTEHEAD, shadowed[row + W - 25]);
    }

    @Test
    public void ordinaryPagesAndShortLayoutsRemainUntouched() {
        var last = systems.remove(systems.size() - 1);
        assertSame(labels, apply(source));
        systems.add(last);
        Arrays.fill(source, (byte) 250);
        assertSame(labels, apply(source));
    }
}
