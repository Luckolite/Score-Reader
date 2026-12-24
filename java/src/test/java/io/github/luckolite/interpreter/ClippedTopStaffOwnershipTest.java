// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ClippedTopStaffOwnershipTest {
    private static final int WIDTH = 1280;
    private static final int[] COLUMNS = {12, 420, 840, 1267};
    private record Geometry(byte[] gray, byte[] labels, int height, int staffTop, int otherTop) {}

    private static void ink(byte[] labels, byte[] gray, int height, int x, int y, int kind) {
        if (y < 0 || y >= height || x < 0 || x >= WIDTH) return;
        int index = y * WIDTH + x;
        labels[index] = (byte) kind;
        gray[index] = 0;
    }

    private static Geometry page(int gap, int crop, boolean upper, boolean connected) {
        int h = gap * 24;
        int edgeTop = upper ? -crop : h - 4 * gap + crop;
        int otherTop = upper ? edgeTop + 13 * gap : edgeTop - 13 * gap;
        byte[] gray = new byte[WIDTH * h], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{edgeTop, otherTop}) {
            for (int line = 0; line < 5; line++)
                for (int y = top + line * gap - 1; y <= top + line * gap + 1; y++)
                    for (int x = 12; x < WIDTH - 12; x++) ink(labels, gray, h, x, y, 4);
            for (int column : COLUMNS)
                for (int y = top; y <= top + 4 * gap; y++)
                    for (int x = column - 1; x <= column + 1; x++) ink(labels, gray, h, x, y, 1);
        }
        if (connected)
            for (int column : COLUMNS)
                for (int y = Math.min(edgeTop, otherTop); y <= Math.max(edgeTop, otherTop) + 4 * gap; y++)
                    for (int x = column - 1; x <= column + 1; x++) ink(labels, gray, h, x, y, 1);
        return new Geometry(gray, labels, h, edgeTop, otherTop);
    }

    @Test public void mirroredUpperFrameReconstructsTheMissingLineAtSeveralScales() {
        for (int gap : new int[]{12, 16, 20, 24})
            for (int crop : new int[]{2, gap / 4, gap / 2, gap * 3 / 4}) {
                var image = page(gap, crop, true, false);
                var frame = ClippedStaffFrame.detectUpper(image.gray, WIDTH, image.height, gap);
                assertNotNull(frame);
                assertEquals(-crop, frame.top(), .6);
                assertEquals(4 * gap - crop, frame.bottom(), .6);
                assertEquals(4 * gap - crop, frame.localBottom(image.gray, WIDTH, image.height, 660), .6);
            }
    }

    @Test public void connectedCroppedStavesShareTheirSystemAtBothEdges() {
        for (int gap : new int[]{12, 16, 20, 24})
            for (int crop : new int[]{2, gap / 4, gap / 2, gap * 3 / 4})
                for (boolean upper : new boolean[]{true, false}) {
                    var image = page(gap, crop, upper, true);
                    var measures = OmrMeasurePostProcessor.process(image.labels, image.gray, WIDTH, image.height);
                    assertEquals(3, measures.size());
                    var staffs = OmrScoreInterpreter.techniqueStaffs(image.labels, image.gray, WIDTH, image.height, measures);
                    assertEquals(List.of("0/2", "1/2"), staffs.stream().map(s -> s.index() + "/" + s.count()).toList());
                }
    }

    @Test public void croppedMiddleRuleAndFollowingStaffNotesKeepTheCorrectIndexAndPitchPhase() {
        for (boolean upper : new boolean[]{true, false})
            for (boolean targetEdge : new boolean[]{true, false}) {
                int gap = 16;
                var image = page(gap, 8, upper, true);
                int center = (targetEdge ? image.staffTop : image.otherTop) + 2 * gap, x = 320;
                int rx = 10, ry = 6;
                for (int dy = -ry; dy <= ry; dy++)
                    for (int dx = -rx; dx <= rx; dx++)
                        if (dx * dx / (double) (rx * rx) + dy * dy / (double) (ry * ry) <= 1)
                            ink(image.labels, image.gray, image.height, x + dx, center + dy, 2);
                for (int y = center - 40; y <= center; y++) {
                    ink(image.labels, image.gray, image.height, x + rx - 1, y, 1);
                    ink(image.labels, image.gray, image.height, x + rx, y, 1);
                }
                var measures = OmrMeasurePostProcessor.process(image.labels, image.gray, WIDTH, image.height);
                var result = OmrScoreInterpreter.analyze(image.labels, image.gray, WIDTH, image.height, measures);
                var heads = result.notes().stream().filter(n -> Math.abs(n.pageY() * image.height - center) < 5).toList();
                assertEquals(1, heads.size());
                assertEquals(2, heads.get(0).staffCount());
                assertEquals(targetEdge == upper ? 0 : 1, heads.get(0).staffIndex());
                assertEquals(4, heads.get(0).staffStep());
            }
    }

    @Test public void disconnectedEdgeDoesNotInventSharedGrandStaffMembership() {
        for (boolean upper : new boolean[]{true, false}) {
            var image = page(16, 8, upper, false);
            var measures = OmrMeasurePostProcessor.process(image.labels, image.gray, WIDTH, image.height);
            var staffs = OmrScoreInterpreter.techniqueStaffs(image.labels, image.gray, WIDTH, image.height, measures);
            assertFalse(staffs.stream().anyMatch(s -> s.count() > 1));
        }
    }
}
