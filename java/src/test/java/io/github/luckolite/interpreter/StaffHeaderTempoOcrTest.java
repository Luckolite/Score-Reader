// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffHeaderTempoOcrTest {
    final int W = 640, H = 280;
    byte[] gray = new byte[W * H];

    public StaffHeaderTempoOcrTest() {
        Arrays.fill(gray, (byte) 255);
    }

    void box(int x, int y, int w, int h) {
        for (int yy = y; yy < y + h; yy++) for (int xx = x; xx < x + w; xx++) gray[yy * W + xx] = 0;
    }

    void staff() {
        for (int y = 160; y <= 200; y += 10) box(20, y, 600, 1);
    }

    OcrText text(OcrText.Box box) {
        var e = new OcrText.Element("96", box, List.of());
        return new OcrText(
                "96",
                List.of(
                        new OcrText.Block(
                                "96", box, List.of(new OcrText.Line("96", box, List.of(e))))));
    }

    @Test
    public void noPrintedStaffMakesNoInferenceCall() throws Exception {
        box(80, 100, 20, 10);
        assertTrue(
                StaffHeaderTempoOcr.words(
                                gray,
                                W,
                                H,
                                (g, w, h) -> {
                                    fail("unproved staff");
                                    return null;
                                })
                        .isEmpty());
    }

    @Test
    public void emptyHeadersMakeNoInferenceCall() throws Exception {
        staff();
        assertTrue(
                StaffHeaderTempoOcr.words(
                                gray,
                                W,
                                H,
                                (g, w, h) -> {
                                    fail("empty header");
                                    return null;
                                })
                        .isEmpty());
    }

    @Test
    public void cropCoordinatesReturnToOriginalPage() throws Exception {
        staff();
        box(80, 100, 20, 10);
        var words =
                StaffHeaderTempoOcr.words(
                        gray,
                        W,
                        H,
                        (g, w, h) -> {
                            assertEquals(0, g[20 * w + 80]);
                            return text(new OcrText.Box(80, 20, 100, 30));
                        });
        assertEquals(1, words.size());
        assertEquals(80f / W, words.get(0).left(), .0001);
        assertEquals(100f / H, words.get(0).top(), .0001);
    }

    @Test
    public void overlappingWindowsRetainBoundaryEvidence() throws Exception {
        staff();
        box(300, 100, 20, 10);
        var words =
                StaffHeaderTempoOcr.words(
                        gray, W, H, (g, w, h) -> text(new OcrText.Box(1, 1, 20, 10)));
        assertEquals(2, words.size());
        assertTrue(words.get(1).left() > words.get(0).left());
    }

    @Test
    public void invalidOcrBoxesCannotEscapeCrop() throws Exception {
        staff();
        box(80, 100, 20, 10);
        assertTrue(
                StaffHeaderTempoOcr.words(
                                gray, W, H, (g, w, h) -> text(new OcrText.Box(-1, 0, w + 1, 20)))
                        .isEmpty());
    }

    @Test
    public void invalidRasterDoesNotCallReader() throws Exception {
        assertTrue(
                StaffHeaderTempoOcr.words(
                                new byte[2],
                                Integer.MAX_VALUE,
                                2,
                                (g, w, h) -> {
                                    fail();
                                    return null;
                                })
                        .isEmpty());
    }

    @Test
    public void readerReceivesOwnedCopy() throws Exception {
        staff();
        box(80, 100, 20, 10);
        var original = gray.clone();
        StaffHeaderTempoOcr.words(
                gray,
                W,
                H,
                (g, w, h) -> {
                    Arrays.fill(g, (byte) 0);
                    return null;
                });
        assertArrayEquals(original, gray);
    }

    @Test
    public void paleOpeningNeedsAllFiveRulesAndKeepsLocalOcrBounded() throws Exception {
        box(20, 100, W - 40, 2);
        for (int y = 160; y <= 200; y += 10)
            Arrays.fill(gray, y * W + 20, y * W + 400, (byte) 185);
        assertTrue(RawStaffLineDetector.detect(gray, W, H).isEmpty());
        int[] calls = {0};
        StaffHeaderTempoOcr.words(gray, W, H, (g, w, h) -> { calls[0]++; return null; });
        assertEquals(2, calls[0]);
        var bar = new MeasureRegion(.1f, .6f, 145f / H, 218f / H);
        var area = new TempoDirectionGeometry(gray, W, H, List.of(bar));
        assertEquals(160f / H, area.measures().get(0).top(), .0001f);

        Arrays.fill(gray, 180 * W, 181 * W, (byte) 255);
        StaffHeaderTempoOcr.words(gray, W, H, (g, w, h) -> { fail("four lines"); return null; });
        area = new TempoDirectionGeometry(gray, W, H, List.of(bar));
        assertEquals(bar.top(), area.measures().get(0).top(), .0001f);
    }

    @Test
    public void overlappingCompactEquationReusesSecondWindowAboveTheAttack() throws Exception {
        for (int y = 60; y <= 84; y += 6)
            Arrays.fill(gray, y * W + 20, y * W + 390, (byte) 185);
        box(106, 35, 26, 10);
        var heights = new ArrayList<Integer>();
        StaffHeaderTempoOcr.words(gray, W, H, (g, w, h) -> {
            heights.add(h);
            var b = new OcrText.Box(104, 22, 133, 35);
            var e = new OcrText.Element("=98", b, List.of());
            var line = new OcrText.Line("=98", b, List.of(e));
            return new OcrText("=98", List.of(new OcrText.Block("=98", b, List.of(line))));
        });
        assertEquals(2, heights.size());
        assertTrue(heights.get(0) > heights.get(1));
    }

    @Test
    public void aPaleFringeCannotMoveAHeadingToTheLowerStaff() {
        for (int y : new int[] {73, 81, 89, 98, 106, 156, 165, 173, 182, 190})
            Arrays.fill(gray, y * W + 20, y * W + 470, (byte) 182);
        for (int y : new int[] {72, 107})
            Arrays.fill(gray, y * W + 20, y * W + 470, (byte) 202);
        var staff = TempoDirectionGeometry.tempoStaffs(gray, W, H, List.of());
        assertEquals(1, staff.size());
        assertEquals(73, staff.get(0).top());
    }
}
