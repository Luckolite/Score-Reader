// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class GapStaffSystemReviewTest {
    private static final int WIDTH = 1088;
    private static final int HEIGHT = 400;
    private static final int LEFT = 48;
    private static final int RIGHT = 340;

    @Test
    public void darkAndFadedSourceCanRequestTheSameInteriorSystem() {
        var source = new Raster();
        var complete = source.plan(ScoreNoteEvent.CLEF_BASS);
        assertNotNull(complete);
        assertNull(complete.tone());
        assertEquals(1, complete.before());
        assertEquals(1, complete.system());
        assertEquals(2, complete.crops().size());

        source.fade();
        var faded = source.plan(ScoreNoteEvent.CLEF_BASS);
        assertNotNull(faded);
        assertNotNull(faded.tone());
        assertEquals(complete.before(), faded.before());
        assertEquals(complete.evidence(), faded.evidence());
    }

    @Test
    public void brokenConnectorOrConflictingAdjacentClefVetoesRetry() {
        var raw = new Raster();
        assertNull(raw.plan(ScoreNoteEvent.CLEF_TREBLE));
        for (int y = 169; y < 200; y++) {
            Arrays.fill(raw.gray, y * WIDTH + LEFT, y * WIDTH + LEFT + 8, (byte) 250);
        }
        assertNull(raw.plan(ScoreNoteEvent.CLEF_BASS));
    }

    @Test
    public void railOnlyEvidenceCannotEraseFaintNoteheadsOrUnrelatedStrokes() {
        for (int gap : new int[] {5, 7, 8, 11, 14, 17}) {
            var rail = new StaffRosterReview.Rail(40, 40 + 4 * gap, gap);
            var labels = new byte[WIDTH * HEIGHT];
            var gray = new byte[labels.length];
            Arrays.fill(gray, (byte) 250);
            int x = 70, y = 40 + gap * 2;
            Arrays.fill(gray, y * WIDTH + 30, y * WIDTH + 110, (byte) 110);
            assertTrue(GapStaffSystemReview.bareStaffRule(labels, gray, WIDTH, HEIGHT, x, y, rail));

            int offRule = (y + 1) * WIDTH + x;
            gray[offRule] = (byte) 228;
            assertFalse(GapStaffSystemReview.bareStaffRule(labels, gray, WIDTH, HEIGHT, x, y, rail));
            gray[offRule] = (byte) 250;
            labels[y * WIDTH + x] = OmrMeasurePostProcessor.NOTEHEAD;
            assertFalse(GapStaffSystemReview.bareStaffRule(labels, gray, WIDTH, HEIGHT, x, y, rail));
            labels[y * WIDTH + x] = 0;
            gray[y * WIDTH + x] = (byte) 250;
            assertFalse(GapStaffSystemReview.bareStaffRule(labels, gray, WIDTH, HEIGHT, x, y, rail));
        }
    }

    @Test
    public void reindexGracePrincipalWithoutChangingItsWrittenClock() {
        var event = new java.util.HashMap<Object,Object>();
        var placement = new ScoreNoteTiming.WrittenPlacement(.5, .125, 2, 1, true, 25);
        event.put("writtenPlacement", placement);
        assertTrue(Main.remapWrittenPrincipal(event, new int[] {0, 1, 10}));
        assertEquals(new ScoreNoteTiming.WrittenPlacement(.5, .125, 10, 1, true, 25),
                event.get("writtenPlacement"));
        assertFalse(Main.remapWrittenPrincipal(event, new int[] {0, 1, 10}));
    }

    @Test
    public void onlyImplicitEquivalentWrittenPlacementsNormalizeAcrossACrop() {
        var event = new java.util.HashMap<Object,Object>();
        event.put("startBeat", 624_000L);
        event.put("durationBeats", 1d);
        var ordinary = new ScoreNoteTiming.WrittenPlacement(1, 1, -1, -1, false, 0);
        event.put("writtenPlacement", ordinary);
        Main.removeRedundantWrittenPlacement(event, 12);
        assertFalse(event.containsKey("writtenPlacement"));
        var expressive = new ScoreNoteTiming.WrittenPlacement(1, .5, -1, -1, false, 0);
        event.put("writtenPlacement", expressive);
        Main.removeRedundantWrittenPlacement(event, 12);
        assertSame(expressive, event.get("writtenPlacement"));
        var grace = new ScoreNoteTiming.WrittenPlacement(1, 1, 9, 0, false, 25);
        event.put("writtenPlacement", grace);
        Main.removeRedundantWrittenPlacement(event, 12);
        assertSame(grace, event.get("writtenPlacement"));
    }

    @Test
    public void angleFallbackPreservesRailsAndStillRequiresThePrintedConnector() throws Exception {
        var fit = GapStaffSystemReview.class.getDeclaredMethod("tiltedSource", byte[].class, byte[].class,
                int.class, int.class);
        fit.setAccessible(true);
        for (float slope : new float[] {-.018f, .018f}) {
            var raster = new Raster();
            raster.slant(slope);
            var plan = raster.plan(ScoreNoteEvent.CLEF_BASS);
            assertNotNull(plan);
            assertNotNull(fit.invoke(null, raster.labels, raster.gray, WIDTH, HEIGHT));
            assertEquals(1, plan.before());
            assertEquals(1, plan.system());
            for (int y = 174; y < 199; y++)
                Arrays.fill(raster.gray, y * WIDTH + LEFT - 3, y * WIDTH + LEFT + 8, (byte) 250);
            assertNull(fit.invoke(null, raster.labels, raster.gray, WIDTH, HEIGHT));
        }
    }

    @Test
    public void twoCropsCannotCorroborateAnInheritedPitchWhenTheyShareTheSameKey() {
        var plan = new Raster().plan(ScoreNoteEvent.CLEF_BASS);
        var measures = List.of(new MeasureRegion(.1f, .9f, .1f, .8f));
        var fromKey = new ScoreNoteEvent(0, .5f, 4, 0, 2, .4f, false, 0, 0)
                .withClef(ScoreNoteEvent.CLEF_TREBLE)
                .withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        var proof = new ScorePageInterpretation(measures, List.of(fromKey));
        var page = new ScorePageInterpretation(measures, List.of(fromKey))
                .withKeyChanges(List.of(new ScoreKeyChange(0, -1)));
        assertFalse(GapStaffSystemReview.agreedInheritedPitch(page, proof, plan, 2));
        var explicit = new ScorePageInterpretation(measures, List.of(fromKey.withWrittenAccidental(0)));
        assertTrue(GapStaffSystemReview.agreedInheritedPitch(page, explicit, plan, 2));
        assertTrue(GapStaffSystemReview.agreedInheritedPitch(page, proof, plan, -1));
    }

    @Test
    public void faintBarlineCanCorroborateAlreadyDetectedRailsButMissingInkCannot() {
        var raster = new Raster();
        for (int at = 0; at < raster.gray.length; at++) {
            if (raster.labels[at] == OmrMeasurePostProcessor.STAFF
                    || raster.labels[at] == OmrMeasurePostProcessor.NOTEHEAD) raster.gray[at] = (byte) 130;
        }
        for (int y = 140; y <= 235; y++) raster.gray[y * WIDTH + RIGHT] = (byte) 165;
        var page = raster.page(ScoreNoteEvent.CLEF_BASS);
        var plan = raster.plan(ScoreNoteEvent.CLEF_BASS);
        assertNotNull(plan);
        assertNull(plan.tone());
        var a = detailAt(plan.crops().get(0));
        var b = detailAt(plan.crops().get(1));
        var found = GapStaffSystemReview.recover(page, a, b, plan, raster.labels, raster.gray, WIDTH, HEIGHT);
        assertEquals(3, found.measures().size());
        assertEquals(6, found.notes().size());
        for (int y = 140; y <= 235; y++) raster.gray[y * WIDTH + RIGHT] = (byte) 250;
        assertSame(page, GapStaffSystemReview.recover(page, a, b, plan, raster.labels, raster.gray, WIDTH, HEIGHT));
    }

    private static ScorePageInterpretation detailAt(StaffRosterReview.Crop crop) {
        float cropWidth = crop.right() - crop.left(), cropHeight = crop.bottom() - crop.top();
        float left = LEFT / cropWidth, right = RIGHT / cropWidth;
        float top = (140 - crop.top()) / cropHeight, bottom = (235 - crop.top()) / cropHeight;
        float position = (90f - LEFT) / (RIGHT - LEFT);
        return new ScorePageInterpretation(List.of(new MeasureRegion(left, right, top, bottom)),
                List.of(new ScoreNoteEvent(0, position, 5, 0, 2, (157 - crop.top()) / cropHeight, false, 0, 0)
                                .withClef(ScoreNoteEvent.CLEF_TREBLE),
                        new ScoreNoteEvent(0, position, 5, 1, 2, (220 - crop.top()) / cropHeight, false, 0, 0)
                                .withClef(ScoreNoteEvent.CLEF_BASS)));
    }

    private static final class Raster {
        final byte[] labels = new byte[WIDTH * HEIGHT];
        final byte[] gray = new byte[labels.length];

        Raster() {
            Arrays.fill(gray, (byte) 250);
            for (int top : new int[] {140, 207}) {
                for (int y = top; y <= top + 28; y += 7) {
                    Arrays.fill(gray, y * WIDTH + LEFT, y * WIDTH + RIGHT + 1, (byte) 85);
                    Arrays.fill(labels, y * WIDTH + LEFT, y * WIDTH + RIGHT + 1, OmrMeasurePostProcessor.STAFF);
                }
            }
            for (int y = 140; y <= 235; y++) {
                gray[y * WIDTH + 50] = 80;
                gray[y * WIDTH + RIGHT] = 80;
            }
            for (int x : new int[] {90, 159, 228, 288}) {
                for (int y : new int[] {157, 220}) {
                    for (int row = y - 2; row <= y + 2; row++) {
                        Arrays.fill(gray, row * WIDTH + x - 4, row * WIDTH + x + 5, (byte) 60);
                        Arrays.fill(labels, row * WIDTH + x - 4, row * WIDTH + x + 5, OmrMeasurePostProcessor.NOTEHEAD);
                    }
                }
            }
        }

        void slant(float slope) {
            var originalLabels = labels.clone();
            var originalGray = gray.clone();
            Arrays.fill(labels, (byte) 0);
            Arrays.fill(gray, (byte) 250);
            for (int x = 0; x < WIDTH; x++) {
                int shift = Math.round(slope * (x - (LEFT + RIGHT) / 2f));
                for (int y = Math.max(0, -shift); y < Math.min(HEIGHT, HEIGHT - shift); y++) {
                    labels[(y + shift) * WIDTH + x] = originalLabels[y * WIDTH + x];
                    gray[(y + shift) * WIDTH + x] = originalGray[y * WIDTH + x];
                }
            }
        }

        void fade() {
            for (int i = 0; i < gray.length; i++) gray[i] = (byte) (250 - .48f * (250 - (gray[i] & 255)));
        }

        GapStaffSystemReview.Plan plan(int followingClef) {
            return GapStaffSystemReview.plan(page(followingClef), labels, gray, WIDTH, HEIGHT);
        }

        private ScorePageInterpretation page(int followingClef) {
            return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .8f, .04f, .24f),
                    new MeasureRegion(.05f, .8f, .75f, .96f)),
                    List.of(note(0, 0, ScoreNoteEvent.CLEF_TREBLE, .1f),
                            note(0, 1, ScoreNoteEvent.CLEF_BASS, .2f),
                            note(1, 0, ScoreNoteEvent.CLEF_TREBLE, .8f),
                            note(1, 1, followingClef, .9f)));
        }

        private static ScoreNoteEvent note(int bar, int staff, int clef, float y) {
            return new ScoreNoteEvent(bar, .5f, 5, staff, 2, y, false, 0, 0).withClef(clef);
        }
    }
}
