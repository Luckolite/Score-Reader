// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class EnsembleOpeningEvidenceTest {
    private static final int W = 420, H = 870;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];
    private final List<OmrScoreInterpreter.Staff> rows = new ArrayList<>();
    private final List<Object> glyphs = new ArrayList<>();

    public EnsembleOpeningEvidenceTest() {
        Arrays.fill(gray, (byte) 245);
        for (int i = 0; i < 8; i++) {
            int y = 60 + 100 * i;
            var staff = new OmrScoreInterpreter.Staff(y, y + 48, 12);
            staff.count = 4;
            staff.index = i % 4;
            rows.add(staff);
            for (int line = y; line <= y + 48; line += 12) ink(38, line, 398, line, 4);
        }
    }

    private void ink(int x0, int y0, int x1, int y1, int label) {
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                labels[y * W + x] = (byte) label;
                gray[y * W + x] = 15;
            }
    }

    private void glyph(int area, int x, int y, int r, int b) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component").getDeclaredConstructors()[0];
        c.setAccessible(true);
        glyphs.add(c.newInstance(area, x, r, y, b, (x + r) / 2f, (y + b) / 2f));
    }

    private int detect(int index, byte[] raw) throws Exception {
        var f = Arrays.stream(OmrScoreInterpreter.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("ensembleOpening")).findFirst().orElseThrow();
        f.setAccessible(true);
        Object mark = f.invoke(null, rows, rows.get(index), glyphs, labels, gray, raw, W, H, 148f);
        if (mark == null) return -1;
        var clef = mark.getClass().getDeclaredMethod("clef");
        clef.setAccessible(true);
        return (int) clef.invoke(mark);
    }

    private void loop(int y) throws Exception {
        ink(65, y - 13, 67, y + 64, 3);
        ink(50, y + 17, 53, y + 41, 3);
        ink(51, y + 15, 89, y + 18, 3);
        ink(51, y + 40, 87, y + 43, 3);
        ink(87, y + 16, 92, y + 41, 3);
        glyph(690, 50, y - 13, 92, y + 64);
    }

    @Test public void requireIndependentRepeatedUndottedLoop() throws Exception {
        loop(60);
        assertEquals(-1, detect(0, gray.clone()));
        byte[] raw = gray.clone();
        loop(460);
        assertEquals(-1, detect(0, raw));
        assertEquals(-1, detect(0, gray));
        assertEquals(ScoreNoteEvent.CLEF_TREBLE, detect(0, gray.clone()));
        assertEquals(-1, detect(1, gray.clone()));
    }

    @Test public void requireReturningTailAndTwoPrintedSymbolDots() throws Exception {
        int top = 262;
        ink(56, top + 4, 61, top + 10, 3);
        ink(60, top, 74, top + 3, 3);
        ink(73, top + 3, 77, top + 20, 3);
        ink(62, top + 21, 66, top + 30, 3);
        glyph(180, 56, top, 77, top + 30);
        ink(87, top + 4, 91, top + 8, 5);
        byte[] raw = gray.clone();
        assertEquals(-1, detect(2, raw));
        ink(87, top + 16, 91, top + 20, 5);
        assertEquals(-1, detect(2, raw));
        assertEquals(ScoreNoteEvent.CLEF_BASS, detect(2, gray.clone()));
        ink(87, top + 16, 91, top + 20, 1);
        assertEquals(-1, detect(2, gray.clone()));
    }

    @Test public void anUpperBassNeedsASeparatelyProvedLowerPair() {
        var bands = new ArrayList<PlayingTechniqueDetector.Staff>();
        var measures = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (var row : rows)
            bands.add(new PlayingTechniqueDetector.Staff(row.top, row.bottom, row.gap, row.index, row.count));
        for (int bar = 0; bar < 4; bar++) {
            int y = 400 * (bar / 2);
            float x = .1f + (bar % 2) * .4f;
            measures.add(new MeasureRegion(x, x + .4f, (56 + y) / (float) H, (412 + y) / (float) H));
            for (int lane : new int[]{0, 2, 3})
                notes.add(new ScoreNoteEvent(bar, .4f, 4, lane, 4, (84 + y + 100 * lane) / (float) H, false)
                        .withClef(lane == 2 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS));
        }
        var score = new ScorePageInterpretation(measures, notes);
        byte[] blank = gray.clone();
        for (int x : new int[]{210, 378})
            for (int y : new int[]{0, 400}) ink(x, y + 285, x, y + 390, 1);
        assertEquals(-1, MixedStaffBrace.independentBassLimit(bands, score, blank, gray, W, H));
        assertEquals(2, MixedStaffBrace.independentBassLimit(bands, score, gray.clone(), gray, W, H));
        ink(210, 94, 210, 292, 1);
        assertEquals(-1, MixedStaffBrace.independentBassLimit(bands, score, gray.clone(), gray, W, H));
    }
}
