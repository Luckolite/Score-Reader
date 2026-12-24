// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Three visible rules justify a clipped five-line frame only with physical edge-crossing bars. */
public final class ThreeVisibleClippedStaffTest {
    private static final int WIDTH = 1280;
    private record Page(byte[] labels, byte[] gray, int height, int targetY) {}

    private static void ink(byte[] labels, byte[] gray, int height, int x, int y, int role, boolean semantic) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= height) return;
        int pixel = y * WIDTH + x;
        if (semantic) labels[pixel] = (byte) role;
        gray[pixel] = 0;
    }

    private static Page page(int gap, int adjacent, float cropFraction, boolean upper, String kind) {
        int height = Math.max(gap, adjacent) * 24, crop = Math.round(cropFraction * gap), x = 320;
        int edge = upper ? -crop : height - gap * 4 + crop;
        int other = upper ? edge + 4 * gap + 9 * adjacent : edge - 13 * adjacent;
        int target = edge + (upper ? 3 : 1) * gap;
        int first = upper ? 2 : 0, last = upper ? 4 : 2;
        int left = kind.equals("fragment") ? 220 : 12, right = kind.equals("fragment") ? 560 : 1267;
        boolean semantic = !kind.equals("artwork");
        byte[] labels = new byte[WIDTH * height], gray = new byte[labels.length];
        Arrays.fill(gray, (byte)255);
        for (int line = first; line <= last; line++)
            for (int yy = edge + line * gap - 1; yy <= edge + line * gap + 1; yy++)
                for (int col = left; col <= right; col++) ink(labels, gray, height, col, yy, 4, semantic);
        for (int line = 0; line < 5; line++)
            for (int yy = other + line * adjacent - 1; yy <= other + line * adjacent + 1; yy++)
                for (int col = 12; col <= 1267; col++) ink(labels, gray, height, col, yy, 4, true);
        for (int col : new int[]{12,420,840,1267}) {
            int start, stop;
            if (kind.equals("fragment") && (col < left || col > right)) {
                start = other; stop = other + adjacent * 4;
            } else if (kind.equals("three-line")) {
                // Real three-line percussion bars end at their visible outer rules,
                // rather than continuing through the empty margin like clipped bars.
                start = Math.min(edge + first * gap, other);
                stop = Math.max(edge + last * gap, other + adjacent * 4);
            } else {
                start = Math.min(edge, other);
                stop = Math.max(edge + gap * 4, other + adjacent * 4);
            }
            for (int yy = Math.max(0, start); yy <= Math.min(height - 1, stop); yy++)
                for (int xx = col - 1; xx <= col + 1; xx++)
                    ink(labels, gray, height, xx, yy, 1, semantic || other <= yy && yy <= other + adjacent * 4);
        }
        if (semantic) {
            int rx = Math.round(gap * .625f), ry = Math.round(gap * .375f);
            for (int dy = -ry; dy <= ry; dy++)
                for (int dx = -rx; dx <= rx; dx++)
                    if (dx * dx / (double) (rx * rx) + dy * dy / (double) (ry * ry) <= 1)
                        ink(labels, gray, height, x + dx, target + dy, 2, true);
            int direction = upper ? 1 : -1, shaft = x - direction * (rx - 1);
            int tip = target + direction * Math.round(gap * 2.5f);
            for (int yy = Math.min(target, tip); yy <= Math.max(target, tip); yy++) {
                ink(labels, gray, height, shaft, yy, 1, true);
                ink(labels, gray, height, shaft + 1, yy, 1, true);
            }
        }
        return new Page(labels, gray, height, target);
    }

    @Test public void twoSharedBarsContinuingThroughThePageEdgeRecoverThreeVisibleRulePitch() {
        for (int[] pair : new int[][]{{12,12},{16,16},{12,20},{20,12},{8,16},{16,8}})
            for (float crop : new float[]{1.25f,1.5f})
                for (boolean upper : new boolean[]{true,false}) {
                    var page = page(pair[0], pair[1], crop, upper, "positive");
                    assertNull(ClippedStaffFrame.detectAdjacent(page.gray, WIDTH, page.height, pair[1], upper));
                    var measures = OmrMeasurePostProcessor.process(page.labels, page.gray, WIDTH, page.height);
                    var staffs = OmrScoreInterpreter.techniqueStaffs(page.labels, page.gray, WIDTH, page.height, measures);
                    assertEquals(List.of("0/2","1/2"), staffs.stream().map(s -> s.index()+"/"+s.count()).toList());
                    var notes = OmrScoreInterpreter.analyze(page.labels, page.gray, WIDTH, page.height, measures).notes();
                    var heads = notes.stream().filter(n -> Math.abs(n.pageY()*page.height-page.targetY)<5).toList();
                    assertEquals(1, heads.size());
                    assertEquals(upper ? 0 : 1, heads.get(0).staffIndex());
                    assertEquals(2, heads.get(0).staffCount());
                    assertEquals(upper ? 2 : 6, heads.get(0).staffStep());
                }
    }

    @Test public void genuineThreeLineStaffAndUnsupportedFragmentDoNotInventMissingPitchedRules() {
        for (boolean upper : new boolean[]{true,false})
            for (String kind : new String[]{"three-line","artwork","fragment"}) {
                var page = page(16,16,1.5f,upper,kind);
                var measures = OmrMeasurePostProcessor.process(page.labels,page.gray,WIDTH,page.height);
                var staffs = OmrScoreInterpreter.techniqueStaffs(page.labels,page.gray,WIDTH,page.height,measures);
                assertFalse(kind,staffs.stream().anyMatch(s->s.count()==2));
            }
    }
}
