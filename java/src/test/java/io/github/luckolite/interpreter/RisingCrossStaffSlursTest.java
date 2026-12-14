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
