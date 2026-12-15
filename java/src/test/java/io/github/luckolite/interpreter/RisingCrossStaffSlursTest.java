// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class RisingCrossStaffSlursTest {
    private static final int W = 640, H = 480;

    private static ScorePageInterpretation score(boolean crossing) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreSlurPages.Anchor>>();
        for (int i = 0; i < (crossing ? 8 : 7); i++) {
            int staff = crossing && i >= 4 ? 0 : 1;
            int x = 96 + i * (crossing ? 40 : 32);
            int y = crossing ? (staff == 1 ? 368 : 232) - i * 16 : 220 + i * 16;
            int step = ((staff == 1 ? 352 : 160) - y) / 8;
            boolean finalChord = crossing && i == 7;
            notes.add(new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H,
                    false, 0, finalChord ? 0 : 2, 2, finalChord ? 1 : 0, 1, 0, 0, staff == 1 ? 18 : 30)
                    .withStemDirection(crossing || i >= 3 ? 1 : -1));
            origins.add(Optional.of(new ScoreSlurPages.Anchor(2, i)));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .125f, .7916667f)),
                notes, 1, List.of(), List.of()).withSlurSource(new ScoreSlurSource(List.of(), origins));
    }

    @Test public void captureRisingEighthsBeforeAnyOtherPhraseProvidesOwners() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            int staff = i < 3 ? 1 : 0;
            int y = (staff == 1 ? 413 : 268) - i * 30;
            notes.add(new ScoreNoteEvent(0, (95 + i * 56) / (float) W, i * 3, staff, 2, y / (float) H,
                    false, 0, 1, 2, 0, 1, 0, 0, staff == 1 ? 18 : 30).withStemDirection(1));
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 60f/H, 400f/H)),
                notes, 1, List.of(), List.of());
        var source = page.slurSource();
        var ink = raster(true, false);
        var line = raster(true, true);
        var found = RisingCrossStaffSlurs.appendEighths(source, page, 7, ink, ink.clone(), W, H);
        assertEquals(1, found.candidates().size());
        assertTrue(found.spans().isEmpty());
        assertEquals(new ScoreSlurPages.Anchor(7, 0), found.candidates().get(0).start());
        assertEquals(new ScoreSlurPages.Anchor(7, 5), found.candidates().get(0).end());
        assertSame(found, RisingCrossStaffSlurs.appendEighths(found, page, 7, ink, ink.clone(), W, H));
        assertSame(source, RisingCrossStaffSlurs.appendEighths(source, page, 7, ink, line, W, H));
        assertSame(source, RisingCrossStaffSlurs.appendEighths(source, page, 7, line, line.clone(), W, H));
        assertSame(source, RisingCrossStaffSlurs.appendEighths(source, page, -1, ink, ink.clone(), W, H));
        var brokenArc = ink.clone();
        for (int row = 0; row < H; row++)
            Arrays.fill(brokenArc, row * W + 130, row * W + 215, (byte) 219);
        assertSame(source, RisingCrossStaffSlurs.appendEighths(source, page, 7, ink, brokenArc, W, H));
        notes.set(2, notes.get(2).withStemDirection(-1));
        var broken = new ScorePageInterpretation(page.measures(), notes, 1, List.of(), List.of());
        assertSame(source, RisingCrossStaffSlurs.appendEighths(source, broken, 7, ink, ink.clone(), W, H));
    }

    private static byte[] raster(boolean crossing, boolean straight) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 219);
        int ax = crossing ? 100 : 96, ay = crossing ? 288 : 206;
        int bx = crossing ? 380 : 292, by = crossing ? 48 : 236;
        for (int i = 0; i <= 800; i++) {
            double t = i / 800.0, bend = straight ? 0 : (crossing ? .82 : .45) * t * (1 - t);
            int x = (int) Math.round(ax + (bx - ax) * t + (by - ay) * bend);
            int y = (int) Math.round(ay + (by - ay) * t - (bx - ax) * bend);
            for (int j = -1; j <= 1; j++)
                Arrays.fill(image, (y+j)*W+x-1, (y+j)*W+x+2, (byte) 90);
        }
        return image;
    }

    @Test public void risingRunAndDescendingReturnKeepTheirOriginalOwners() {
        for (boolean crossing : new boolean[]{true, false}) {
            var score = score(crossing);
            var raw = raster(crossing, false);
            var updated = RisingCrossStaffSlurs.apply(score, raw, raw.clone(), W, H);
            assertSame(score.clockContextSource(), updated.clockContextSource());
            assertEquals(score.notes(), updated.notes());
            assertTrue(updated.slurSource().spans().isEmpty());
            assertEquals(1, updated.slurSource().candidates().size());
            var arc = updated.slurSource().candidates().get(0);
            assertEquals(new ScoreSlurPages.Anchor(2, 0), arc.start());
            assertEquals(new ScoreSlurPages.Anchor(2, score.notes().size() - 1), arc.end());
            assertSame(updated, RisingCrossStaffSlurs.apply(updated, raw, raw.clone(), W, H));
        }
    }

    @Test public void straightRailsAndMissingInkDoNotSupplyABow() {
        for (boolean crossing : new boolean[]{true, false}) {
            var score = score(crossing);
            var raw = raster(crossing, false);
            var line = raster(crossing, true);
            assertSame(score, RisingCrossStaffSlurs.apply(score, raw, line, W, H));
            assertSame(score, RisingCrossStaffSlurs.apply(score, line, line.clone(), W, H));
            var broken = raw.clone();
            for (int y = 0; y < H; y++) Arrays.fill(broken, y*W+150, y*W+210, (byte) 220);
            assertSame(score, RisingCrossStaffSlurs.apply(score, broken, raw, W, H));
        }
    }
}
