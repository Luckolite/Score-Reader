// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SingleLedgerBeamEndTest {
    private static final int W = 244, H = 226;
    private static final int[] X = {90, 128, 167}, Y = {52, 68, 77};

    private static OmrScoreInterpreter.Analysis run(boolean erase, boolean closedCore) {
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 126; y <= 190; y += 16) paint(labels, gray, 15, y, 228, y, 4);
        for (int i = 0; i < X.length; i++) {
            int x = X[i], y = Y[i];
            paint(labels, gray, x - 10, y, x - 8, 161, 1);
            for (int rule = 110; rule >= y - 7; rule -= 16)
                paint(labels, gray, x - 14, rule, x + 14, rule, 4);
            oval(labels, gray, x, y, 10, 8, 2);
        }
        paint(labels, gray, 80, 153, 159, 160, 1);
        paint(labels, gray, 80, 141, 159, 147, 1);
        paint(labels, gray, 156, 143, 159, 157, 1);
        for (int y = 141; y <= 161; y++)
            for (int x = 144; x <= 161; x++)
                if ((gray[y * W + x] & 255) < 165 && (x <= 159 || y == 158)) labels[y * W + x] = 2;
        if (closedCore) oval(labels, gray, 152, 150, 9, 8, 2);
        byte[] original = gray.clone();
        if (erase)
            for (int y = 136; y <= 151; y++)
                Arrays.fill(original, y * W + 95, y * W + 107, (byte) 255);
        var regions = List.of(new MeasureRegion(26f / W, 198f / W, 100f / H, 212f / H));
        return OmrScoreInterpreter.analyze(labels, gray, W, H, regions, original);
    }

    private static void paint(
            byte[] labels, byte[] gray, int left, int top, int right, int bottom, int label) {
        for (int y = top; y <= bottom; y++) {
            Arrays.fill(gray, y * W + left, y * W + right + 1, (byte) 0);
            Arrays.fill(labels, y * W + left, y * W + right + 1, (byte) label);
        }
    }

    private static void oval(
            byte[] labels, byte[] gray, int cx, int cy, int rx, int ry, int label) {
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++)
                if (dx * dx / (float) (rx * rx) + dy * dy / (float) (ry * ry) <= 1)
                    paint(labels, gray, cx + dx, cy + dy, cx + dx, cy + dy, label);
    }

    @Test
    public void keepsTheGenuineFinalSixteenthAndDiscardsItsBorrowedBeamMask() {
        var notes = run(false, false).notes();
        assertEquals(List.of(90, 128, 167), columns(notes));
        assertEquals(List.of(2, 2, 2), notes.stream().map(ScoreNoteEvent::beamCount).toList());
    }

    @Test
    public void preservesAnIndependentHeadAndRequiresBothRasterProofs() {
        assertEquals(List.of(90, 128, 152, 167), columns(run(true, false).notes()));
        assertEquals(List.of(90, 128, 152, 167), columns(run(false, true).notes()));
    }

    private static List<Integer> columns(List<ScoreNoteEvent> notes) {
        return notes.stream().map(n -> Math.round(26 + 172 * n.positionInMeasure())).toList();
    }
}
