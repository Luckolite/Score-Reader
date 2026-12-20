// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.io.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic scans. No supplied candidate boxes or precomputed anchors. */
public class OpticalPedalPathTest {
    private static final int W = 1000, H = 740;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staffs = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<MeasureRegion> bars = new ArrayList<>();

    public OpticalPedalPathTest() {
        Arrays.fill(gray, (byte) 255);
        system(0);
    }

    private void system(int y) {
        staffs.add(new PlayingTechniqueDetector.Staff(y + 80, y + 144, 16, 0, 1));
        for (int i = 0; i < 5; i++) line(100, 899, y + 80 + i * 16);
        for (int i = 1; i <= 4; i++)
            notes.add(new ScoreNoteEvent(bars.size(), .2f * i, 0, 0, 1, (y + 144f) / H,
                    false, 0, 0, 0, 1, 1, 0));
        bars.add(new MeasureRegion(.1f, .9f, (y + 40f) / H, (y + 190f) / H));
    }

    private void line(int left, int right, int y) {
        for (int x = left; x <= right; x++) gray[y * W + x] = 0;
    }

    private void hook(int x, int y) {
        for (int i = 0; i <= 16; i++) gray[(y-i) * W + x] = 0;
    }

    private void notch(int x) {
        for (int i = -16; i <= 16; i++) {
            gray[240 * W + x+i] = (byte) 255;
            gray[(224+Math.abs(i))*W+x+i] = 0;
        }
    }

    private ScorePageInterpretation page() { return new ScorePageInterpretation(bars, notes); }

    private List<ScoreExpressiveEvent> detect() {
        byte[] square = new byte[64];
        var reader = new PrintedPedalGlyphs(square, 8, 8, square, 8, 8);
        return OpticalPedalPath.capture(page(), gray, W, H, staffs, reader, 0).expressiveEvents();
    }

    private List<String> types() {
        var event = detect().get(0);
        return OpticalPedalPath.expand(event, page(), new ScoreMeterMap(4, List.of())).stream()
                .map(e -> PrintedPedalDirection.read(e).orElseThrow().type()).toList();
    }

    @Test public void notchesRequirePairedSlopesAndRealWrittenColumns() {
        line(100,899,240); hook(100,240); hook(899,240); notch(420); notch(740);
        assertEquals(List.of("start","change","change","stop"), types());
        var event = detect().get(0);
        var moved = ScorePedalDetector.offsetEvidence(event, 2, 3);
        assertEquals("pedal-path-v1:2;2;2;3", moved.targetEventId().orElseThrow());
        assertEquals(3, moved.evidence().get(1).pageIndex());
        notes.remove(1);
        assertTrue(OpticalPedalPath.expand(event, page(), new ScoreMeterMap(4, List.of())).isEmpty());
        assertTrue(detect().isEmpty());
    }

    @Test public void flatBreakBetweenTwoAnchorsDoesNotReleaseThePedal() {
        line(100,420,240); hook(100,240); line(580,899,240); hook(899,240);
        assertEquals(List.of("start","discontinue","resume","stop"), types());
        assertTrue(PedalPerformance.resolve(detect(), new ScoreMeterMap(4,List.of()),1).spans().isEmpty());
        hook(420,240); hook(580,240);
        assertTrue(detect().isEmpty());
    }

    @Test public void adjacentSystemsRequireBothOpenEdgesAndMatchingStaff() {
        system(320);
        line(100,899,240); hook(100,240);
        assertTrue(detect().isEmpty());
        line(100,899,560); hook(899,560);
        assertEquals(List.of("start","continue","stop"), types());
        staffs.set(1, new PlayingTechniqueDetector.Staff(400,464,16,1,2));
        assertTrue(detect().isEmpty());
    }

    private static InputStream assets() throws IOException {
        var resource = OpticalPedalPathTest.class.getResourceAsStream("glyphs/pedal_templates/glyphs.bin");
        if (resource != null) return resource;
        var file = new File("src/main/assets/pedal_templates/glyphs.bin");
        return new FileInputStream(file.exists() ? file : new File("app", file.getPath()));
    }

    @Test public void recognitionNeedsBothScriptAndPedalContext() throws Exception {
        PrintedPedalGlyphs reader;
        try (var input = assets()) { reader = PrintedPedalGlyphs.load(input); }
        try (var input = new DataInputStream(assets())) {
            assertEquals(0x50444731, input.readInt());
            assertEquals(5, input.readInt());
            for (int kind = 1; kind <= 5; kind++) {
                assertEquals(kind, input.readInt());
                int w = input.readInt(), h = input.readInt();
                byte[] source = new byte[w*h];
                input.readFully(source);
                if (kind == 2) continue;
                Arrays.fill(gray, 160*W, gray.length, (byte) 255);
                int rows = 37, cols = Math.round(w * rows / (float) h);
                int x0 = 260 - Math.round(.32f * cols);
                for (int y = 0; y < rows; y++)
                    for (int x = 0; x < cols; x++)
                        gray[(241-rows+y)*W+x0+x] = source[(y*h/rows)*w+x*w/cols];
                assertTrue(OpticalPedalPath.capture(page(), gray, W, H, staffs, reader, 0)
                        .expressiveEvents().isEmpty());
                line(x0 + cols + 7, 899, 240);
                hook(899,240);
                var events = OpticalPedalPath.capture(page(), gray, W, H, staffs, reader, 0).expressiveEvents();
                assertEquals("kind " + kind, 1, events.size());
                var path = OpticalPedalPath.expand(events.get(0), page(), new ScoreMeterMap(4,List.of()));
                assertEquals(2, path.size());
                var start = PrintedPedalDirection.read(path.get(0)).orElseThrow();
                assertEquals(kind >= 4 ? "sostenuto" : "start", start.type());
                assertTrue(start.line() && start.sign());
                assertEquals(kind == 3 || kind == 5, start.abbreviated());
            }
        }
    }

    @Test public void strayInteriorStemAndUnownedNotchFailClosed() {
        line(100,899,240); hook(100,240); hook(899,240); hook(420,240);
        assertTrue(detect().isEmpty());
        notch(420); notch(490);
        assertTrue(detect().isEmpty());
    }
}
