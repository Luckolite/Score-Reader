// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScoreLayoutMappingTest {
    @Test public void quarterTurnsSampleEachPixelAndInvertSourcePositions() {
        byte[] raw = {1, 2, 3, 4, 5, 6};
        for (String mode : List.of("rotate-left", "rotate-right", "rotate-180")) {
            var regions = ScoreLayoutMapping.regions(mode, raw, 3, 2);
            var r = regions.get(0);
            var image = ScoreLayoutRaster.crop(r, raw, 3, 2, r.turns() == 2 ? 3 : 2);
            byte[] expected = switch (mode) {
                case "rotate-left" -> new byte[]{3, 6, 2, 5, 1, 4};
                case "rotate-right" -> new byte[]{4, 1, 5, 2, 6, 3};
                default -> new byte[]{6, 5, 4, 3, 2, 1};
            };
            assertArrayEquals(expected, image.gray());
            var layout = ScoreLayoutMapping.prepare(regions, raw, 3, 2, null);
            for (int i = 0; i < raw.length; i++) {
                var pt = layout.source((i % image.width() + .5) / image.width(), (i / image.width() + .5) / image.height());
                assertEquals(expected[i], raw[(int)(pt.y()*2)*3 + (int)(pt.x()*3)]);
            }
        }
    }

    @Test public void spreadIsReadLeftThenRightAndMappedToOriginal() {
        byte[] raw = {10, 10, 20, 20, 10, 10, 20, 20};
        var pair = ScoreLayoutMapping.regions("spread", raw, 4, 2);
        var layout = ScoreLayoutMapping.prepare(pair, raw, 4, 2, null);
        assertEquals(8, layout.raster.height());
        for (int i = 0; i < 32; i++) assertEquals(i < 16 ? 10 : 20, layout.raster.gray()[i]);
        assertEquals(.25, layout.source(.5, .25).x(), 1e-6);
        assertEquals(.75, layout.source(.5, .75).x(), 1e-6);
        assertEquals(.5, layout.source(.5, .75).y(), 1e-6);
        assertEquals(pair.subList(0, 1), ScoreLayoutMapping.regions("left", raw, 4, 2));
        assertEquals(pair.subList(1, 2), ScoreLayoutMapping.regions("right", raw, 4, 2));
        assertTrue(ScoreLayoutMapping.regions("single", raw, 4, 2).isEmpty());
    }

    @Test public void sourceLayoutProtectsOnlyConfirmedTab() {
        var proposal = new TablatureDecoder.Staff(100, 9, -1, List.of(), List.of());
        var confirmed = new TablatureDecoder.Staff(100, 9, -1,
                List.of(new TablatureDecoder.Fret(150, 100, 0, 3)), List.of());
        assertFalse(ScoreLayoutMapping.keepTabSource(List.of(proposal)));
        assertTrue(ScoreLayoutMapping.keepTabSource(List.of(confirmed)));
    }

    @Test public void spreadRejectsOrphanedEventsBeforeProjection() {
        var gray = new byte[8];
        var pair = ScoreLayoutMapping.regions("spread", gray, 4, 2);
        var layout = ScoreLayoutMapping.prepare(pair, gray, 4, 2, null);
        var measures = List.of(new MeasureRegion(.2f, .8f, .1f, .3f),
                new MeasureRegion(.1f, .9f, .55f, .9f));
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            notes.add(new ScoreNoteEvent(i / 6, (i % 6 + 1) / 8f, i, 0, 1,
                    i < 6 ? .2f : .7f, false, 0));
        }
        var score = new ScorePageInterpretation(measures, List.copyOf(notes));
        assertTrue(layout.supports(score));
        notes.add(new ScoreNoteEvent(2, .4f, 0, 0, 1, .7f, false, 0));
        assertFalse(layout.supports(new ScorePageInterpretation(measures, notes)));
        assertFalse(layout.supports(score.withRests(List.of(
                new ScoreRestEvent(2, .95f, .7f, .06f, 0, 1, .5)))));
    }

    @Test public void oversizedTurnDeclinesBeforeAllocating() {
        var r = new ScoreImageLayout.Region(0, 0, 1, 1, 1);
        assertNull(ScoreLayoutRaster.crop(r, new byte[2048], 2048, 1, 2048));
        assertNull(ScoreLayoutRaster.crop(r, new byte[4], 2, 3, 2));
    }

    @Test public void reviewedPixelsStayInTheSameLogicalHalfAndOrientation() {
        for (var mode : List.of("rotate-left", "rotate-180", "spread")) {
            byte[] gray = new byte[1024 * 512];
            var regions = ScoreLayoutMapping.regions(mode, gray, 1024, 512);
            var layout = ScoreLayoutMapping.prepare(regions, gray, 1024, 512, null);
            int w = RecognitionReview.retryWidth(layout.raster.width());
            int h = (int) Math.round((double) layout.raster.height() * w / layout.raster.width());
            var retry = layout.reviewed(new CameraPerspective.Rasters(null, null, null, w, h));
            assertEquals(w, retry.raster.width());
            assertEquals(h, retry.raster.height());
            assertEquals(layout.source(.2, .3), retry.source(.2, .3));
            assertEquals(layout.source(.8, .7), retry.source(.8, .7));
            assertThrows(IllegalArgumentException.class, () -> layout.reviewed(
                    new CameraPerspective.Rasters(null, null, null, w, h / 2)));
        }
    }
}
