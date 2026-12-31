// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class CameraPaperBoundaryTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 800;

    @Test
    public void texturedSidesRequireBothAnExteriorClusterAndABrightPaperTransition() throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT];
        byte[] labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 85);
        Arrays.fill(labels, (byte) 4);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++)
            notes.add(new ScoreNoteEvent(0, .03f, 1, 0, 1, .38f + i * .02f, false, 0));
        var leftOnly = new ScorePageInterpretation(measures, List.copyOf(notes));
        notes.add(new ScoreNoteEvent(0, .97f, 1, 0, 1, .38f, false, 0));
        notes.add(new ScoreNoteEvent(0, .97f, 1, 0, 1, .48f, false, 0));
        var both = new ScorePageInterpretation(measures, notes);
        Arrays.fill(gray, 365 * WIDTH, 366 * WIDTH, (byte) 100);
        for (var original : List.of(leftOnly, both)) {
            boundary.retry(original, labels, gray, gray, gray, WIDTH, HEIGHT, clean -> {
                int value = original == both ? 0 : 4;
                assertEquals(value, clean.labels()[360 * WIDTH + 56]);
                assertEquals(value, clean.labels()[360 * WIDTH + 584]);
                assertEquals(4, clean.labels()[360 * WIDTH + 60]);
                assertEquals(4, clean.labels()[360 * WIDTH + 579]);
                assertEquals(4, clean.labels()[365 * WIDTH + 56]);
                assertEquals(4, clean.labels()[150 * WIDTH + 56]);
                return null;
            });
        }
        assertEquals(4, labels[360 * WIDTH + 56]);
    }

    @Test
    public void repeatedGeometryCrossingsCanRetryWithoutExteriorNotes() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        var real = List.of(new MeasureRegion(.19f, .87f, .3f, .4f),
                new MeasureRegion(.19f, .87f, .6f, .7f));
        var inside = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 36; i++) {
            int row = i / 18;
            inside.add(new ScoreNoteEvent(row, .12f + (i % 18) * .04f,
                    1, 0, 1, .35f + row * .3f, false, 0));
        }
        var clean = new ScorePageInterpretation(real, inside);
        var regions = new ArrayList<>(real);
        regions.add(new MeasureRegion(.01f, .98f, .43f, .47f));
        assertNull(boundary.recoveryBoundary(new ScorePageInterpretation(regions, inside)));
        regions.add(new MeasureRegion(.01f, .15f, .60f, .65f));
        var noisy = new ScorePageInterpretation(regions, inside);
        var retry = boundary.recoveryBoundary(noisy);
        assertNotNull(retry);
        assertTrue(retry.preservesInterior(noisy, clean));
        var twoVoices = new ArrayList<>(inside);
        twoVoices.set(0, inside.get(0).withBeamAndStem(1, 1, 0));
        twoVoices.add(inside.get(0).withBeamAndStem(0, -1, 1));
        assertTrue(retry.preservesInterior(noisy, new ScorePageInterpretation(real, twoVoices)));
        twoVoices.set(twoVoices.size() - 1, twoVoices.get(0));
        assertFalse(retry.preservesInterior(noisy, new ScorePageInterpretation(real, twoVoices)));
        assertFalse(retry.preservesInterior(noisy, noisy));
        assertFalse(retry.preservesInterior(noisy,
                new ScorePageInterpretation(real, inside.subList(0, inside.size() - 1))));

        var body = new ArrayList<>(inside);
        body.add(new ScoreNoteEvent(2, .5f, 1, 0, 1, .45f, false, 0));
        assertNull(boundary.recoveryBoundary(new ScorePageInterpretation(regions, body)));
    }

    @Test
    public void aProvedClippedCornerMasksOnlyTheTwoAvailableSides() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++)
            for (int x = 0; x < WIDTH; x++)
                gray[y * WIDTH + x] = (byte) (54 + ((x / 21 + y / 17) & 1) * 28);
        for (int y = 170; y < HEIGHT; y++)
            Arrays.fill(gray, y * WIDTH, y * WIDTH + 546, (byte) 212);
        byte[] labels = new byte[gray.length];
        Arrays.fill(labels, (byte) 4);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        var cleanRegions = List.of(new MeasureRegion(.14f, .72f, .47f, .57f));
        var regions = List.of(cleanRegions.get(0), new MeasureRegion(.20f, .99f, .38f, .44f));
        var interior = new ArrayList<ScoreNoteEvent>();
        int staffRow = 0;
        for (int i = 0; i < 24; i++)
            interior.add(new ScoreNoteEvent(staffRow, .12f + i * .03f, 2, 0, 1, .51f, false, 0));
        var noisy = new ArrayList<>(interior);
        for (float x : new float[]{.89f, .91f, .93f, .95f, .97f})
            noisy.add(new ScoreNoteEvent(1, x, 2, 0, 1, .41f, false, 0));
        var before = new ScorePageInterpretation(regions, noisy);
        var retry = boundary.recoveryBoundary(before);
        assertNotNull(retry);
        assertTrue(retry.preservesInterior(before, new ScorePageInterpretation(cleanRegions, interior)));
        assertFalse(retry.preservesInterior(before,
                new ScorePageInterpretation(cleanRegions, interior.subList(1, interior.size()))));

        byte[] masked = gray.clone();
        retry.maskOutside(labels, masked, null, WIDTH, HEIGHT);
        assertEquals(0, labels[50 * WIDTH + 400]);
        assertEquals(0, labels[450 * WIDTH + 610]);
        assertEquals(4, labels[450 * WIDTH]);
        assertEquals(4, labels[(HEIGHT - 1) * WIDTH + 380]);
        // Two fitted straight portions cannot imply a corner if their meeting is absent.
        for (int y = 145; y < 237; y++)
            Arrays.fill(gray, y * WIDTH + 478, y * WIDTH + 570, (byte) 58);
        assertNull(CameraPaperBoundary.detect(gray, WIDTH, HEIGHT));
    }

    @Test
    public void masksOnlyExteriorOfVisiblePaperWithoutChangingSourceCoordinates() {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] gray = new byte[labels.length];
        byte[] corrected = new byte[labels.length];
        Arrays.fill(gray, (byte) 95);
        Arrays.fill(corrected, (byte) 130);
        Arrays.fill(labels, (byte) 4);
        drawPaper(gray, y -> 60 + y / 45, y -> 580 + y / 45);
        for (int y = 240; y <= 600; y += 90) {
            for (int line = y; line < y + 30; line += 6)
                Arrays.fill(gray, line * WIDTH + 110, line * WIDTH + 450, (byte) 25);
        }
        byte[] originalGray = gray.clone();
        byte[] originalLabels = labels.clone();
        byte[] originalCorrected = corrected.clone();

        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);
        boundary.maskOutside(labels, gray, corrected, WIDTH, HEIGHT);

        for (int y = 72; y < HEIGHT - 68; y++) {
            int left = y * WIDTH + 60 + y / 45;
            int right = y * WIDTH + 580 + y / 45;
            assertArrayEquals(Arrays.copyOfRange(originalGray, left, right),
                    Arrays.copyOfRange(gray, left, right));
            assertArrayEquals(Arrays.copyOfRange(originalLabels, left, right),
                    Arrays.copyOfRange(labels, left, right));
            assertArrayEquals(Arrays.copyOfRange(originalCorrected, left, right),
                    Arrays.copyOfRange(corrected, left, right));
        }
        assertEquals(0, labels[WIDTH * 340 + 20]);
        assertEquals(255, gray[WIDTH * 340 + 20] & 255);
        assertEquals(255, corrected[WIDTH * 340 + 20] & 255);
    }

    @Test
    public void preservesWhiteScansAndStrongPerspective() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = 240; y < 650; y += 10)
            Arrays.fill(gray, y * WIDTH + 110, y * WIDTH + 500, (byte) 25);
        assertRefused(gray);

        Arrays.fill(gray, (byte) 90);
        drawPaper(gray, y -> 155 - y / 5, y -> 500 + y / 9);
        assertRefused(gray);
    }

    @Test
    public void requiresExteriorNotesAndPreservesIndependentInteriorEvidence() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60 + y / 45, y -> 580 + y / 45);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        List<MeasureRegion> measures = List.of(new MeasureRegion(0, 1, 0, 1));
        List<ScoreNoteEvent> printed = new ArrayList<>();
        for (int i = 0; i < 30; i++)
            printed.add(new ScoreNoteEvent(0, .2f + i * .02f, 1, 0, 1, .45f, false, 0));
        for (int i = 0; i < 8; i++)
            printed.add(new ScoreNoteEvent(0, .2f + i * .02f, 1, 0, 1, .62f, false, 0));
        List<ScoreNoteEvent> withNoise = new ArrayList<>(printed);
        for (int i = 0; i < 10; i++)
            withNoise.add(new ScoreNoteEvent(0, .03f, 1, 0, 1, .2f + i * .02f, false, 0));
        var clean = new ScorePageInterpretation(measures, printed);
        var noisy = new ScorePageInterpretation(measures, withNoise);
        var trimmed = new ScorePageInterpretation(measures, printed.subList(0, 30));

        assertFalse(boundary.hasExteriorNotes(clean));
        assertTrue(boundary.hasExteriorNotes(noisy));
        assertTrue(boundary.preservesInterior(noisy, clean));
        assertFalse(boundary.preservesInterior(noisy, trimmed));
    }

    @Test
    public void abandonsAnApronBandOnlyWhenTheOriginalPhotoPutsEveryLostHeadOffPaper() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var printed = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 40; i++)
            printed.add(new ScoreNoteEvent(0, .2f + i * .015f, 1, 0, 1, .33f, false, 0));
        var withTable = new ArrayList<>(printed);
        for (int i = 0; i < 10; i++)
            withTable.add(new ScoreNoteEvent(0, .96f, 1, 0, 1, .38f + i * .015f, false, 0));
        for (int i = 0; i < 9; i++)
            withTable.add(new ScoreNoteEvent(0, .919f, 1, 0, 1, .65f + i * .0015f, false, 0));
        var noisy = new ScorePageInterpretation(measures, withTable);
        var clean = new ScorePageInterpretation(measures, printed);
        assertFalse(boundary.preservesInterior(noisy, clean));
        assertTrue(boundary.preservesInterior(noisy, clean, null, gray, WIDTH, HEIGHT));

        byte[] irregularEdge = gray.clone();
        for (int y = 512; y <= 547; y++)
            Arrays.fill(irregularEdge, y * WIDTH + 580, y * WIDTH + 595, (byte) 218);
        assertFalse(boundary.preservesInterior(noisy, clean, null, irregularEdge, WIDTH, HEIGHT));
        assertFalse(boundary.preservesInterior(noisy,
                new ScorePageInterpretation(measures, printed.subList(1, 40)), null, gray, WIDTH, HEIGHT));
    }

    @Test
    public void sparseExteriorRecoveryRequiresTheWholeMeasureAndEveryInteriorHead() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        byte[] labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 95);
        Arrays.fill(labels, (byte) 4);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        var measures = List.of(new MeasureRegion(0, 1, 0, 1), new MeasureRegion(0, 1, 0, 1));
        var interior = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 40; i++)
            interior.add(new ScoreNoteEvent(0, .18f + i * .017f, 1, 0, 1, .45f, false, 0));
        var exterior = new ArrayList<>(interior);
        for (float x : new float[]{.923f, .924f, .96f, .98f})
            exterior.add(new ScoreNoteEvent(1, x, 1, 0, 1, .45f, false, 0));
        var noisy = new ScorePageInterpretation(measures, exterior);
        assertFalse(boundary.hasExteriorNotes(noisy));
        var recovery = boundary.recoveryBoundary(noisy);
        assertNotNull(recovery);
        var clean = new ScorePageInterpretation(measures, interior);
        assertTrue(recovery.preservesInterior(noisy, clean));
        assertFalse(recovery.preservesInterior(noisy,
                new ScorePageInterpretation(measures, interior.subList(0, 39))));

        recovery.maskOutside(labels, gray, null, WIDTH, HEIGHT);
        int row = 360 * WIDTH;
        assertEquals(4, labels[row + 578]);
        assertEquals(0, labels[row + 592]);
        exterior.add(new ScoreNoteEvent(1, .8f, 1, 0, 1, .45f, false, 0));
        assertNull(boundary.recoveryBoundary(new ScorePageInterpretation(measures, exterior)));
    }

    @Test
    public void repeatedPaperCrossingsKeepTheNormalMargin() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        var regions = new ArrayList<>(List.of(new MeasureRegion(.19f, .87f, .3f, .4f),
                new MeasureRegion(.19f, .87f, .5f, .6f), new MeasureRegion(0, .16f, .3f, .4f)));
        var inside = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 42; i++) {
            int staffRow = i / 21;
            inside.add(new ScoreNoteEvent(staffRow, .12f + (i % 21) * .034f,
                    1, 0, 1, .35f + staffRow * .2f, false, 0));
        }
        var withTable = new ArrayList<>(inside);
        for (float x : new float[]{.05f, .12f, .20f, .30f})
            withTable.add(new ScoreNoteEvent(2, x, 1, 0, 1, .35f, false, 0));
        var clean = new ScorePageInterpretation(regions.subList(0, 2), inside.subList(0, 41));
        var oneMargin = new ScorePageInterpretation(regions, withTable);
        var tight = boundary.recoveryBoundary(oneMargin);
        assertNotNull(tight);
        assertFalse(tight.preservesInterior(oneMargin, clean));

        regions.add(new MeasureRegion(0, .16f, .5f, .6f));
        var repeated = new ScorePageInterpretation(regions, withTable);
        var normal = boundary.recoveryBoundary(repeated);
        assertNotNull(normal);
        assertTrue(normal.preservesInterior(repeated, clean));

        withTable.add(new ScoreNoteEvent(3, .92f, 1, 0, 1, .55f, false, 0));
        var crossingWithNote = new ScorePageInterpretation(regions, withTable);
        assertFalse(boundary.recoveryBoundary(crossingWithNote).preservesInterior(crossingWithNote, clean));
    }

    @Test
    public void oppositeEmptyFragmentsCanSplitAPopulatedSystemBand() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60, y -> 580);
        var paper = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(paper);

        var body = new MeasureRegion(.19f, .79f, .33f, .448f);
        var left = new MeasureRegion(.005f, .14f, .43f, .46f);
        var right = new MeasureRegion(.75f, .957f, .431f, .461f);
        var distant = new MeasureRegion(.75f, .957f, .56f, .59f);
        var heads = List.of(new ScoreNoteEvent(0, .4f, 1, 0, 1, .4f, false, 0),
                new ScoreNoteEvent(0, .6f, 1, 0, 1, .42f, false, 0));
        var baseline = new ScorePageInterpretation(List.of(body, left, right), heads);
        assertFalse(paper.hasExteriorNotes(baseline));
        var retry = paper.recoveryBoundary(baseline);
        assertNotNull(retry);
        assertTrue(retry.preservesInterior(baseline, new ScorePageInterpretation(List.of(body), heads)));
        assertFalse(retry.preservesInterior(baseline,
                new ScorePageInterpretation(List.of(body), heads.subList(0, 1))));
        assertNull(paper.recoveryBoundary(new ScorePageInterpretation(List.of(body, left), heads)));
        assertNull(paper.recoveryBoundary(new ScorePageInterpretation(List.of(body, left, distant), heads)));
    }

    @Test
    public void severeExteriorCanHideTwoOriginalPrintedRows() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        byte[] labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 95);
        drawPaper(gray, y -> 60, y -> 580);
        var boundary = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(boundary);

        var merged = List.of(new MeasureRegion(0, 1, .27f, .75f),
                new MeasureRegion(0, .08f, .28f, .4f),
                new MeasureRegion(0, .08f, .47f, .54f),
                new MeasureRegion(.92f, 1, .6f, .7f));
        var separated = List.of(new MeasureRegion(0, 1, .28f, .38f),
                new MeasureRegion(0, 1, .47f, .54f),
                new MeasureRegion(0, 1, .6f, .7f));
        var baseline = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 32; i++)
            baseline.add(new ScoreNoteEvent(0, .18f + i * .019f, 1, 0, 1, .33f, false, 0));
        var clean = new ArrayList<>(baseline);
        for (int i = 0; i < 24; i++)
            baseline.add(new ScoreNoteEvent(0, .025f, 1, 0, 1, .25f + i * .02f, false, 0));
        for (int m = 1; m < 3; m++) {
            float y = m == 1 ? .5f : .64f;
            for (int i = 0; i < 4; i++) {
                float x = .24f + i * .14f;
                clean.add(new ScoreNoteEvent(m, x, 1, 0, 1, y, false, 0));
                int px = Math.round(x * WIDTH), py = Math.round(y * HEIGHT);
                for (int row = py - 2; row <= py + 2; row++) {
                    Arrays.fill(gray, row * WIDTH + px - 2, row * WIDTH + px + 3, (byte) 12);
                    Arrays.fill(labels, row * WIDTH + px - 2, row * WIDTH + px + 3,
                            OmrMeasurePostProcessor.NOTEHEAD);
                }
            }
        }
        var before = new ScorePageInterpretation(merged, baseline);
        var after = new ScorePageInterpretation(separated, clean);
        assertFalse(boundary.preservesInterior(before, after));
        assertTrue(boundary.preservesInterior(before, after, labels, gray, WIDTH, HEIGHT));
        assertFalse(boundary.preservesInterior(before, after, new byte[gray.length], gray, WIDTH, HEIGHT));
        assertFalse(boundary.preservesInterior(before,
                new ScorePageInterpretation(List.of(separated.get(0), separated.get(1), separated.get(1)), clean),
                labels, gray, WIDTH, HEIGHT));
        assertFalse(boundary.preservesInterior(new ScorePageInterpretation(merged, baseline.subList(0, 42)),
                after, labels, gray, WIDTH, HEIGHT));
    }

    @Test
    public void retryRetainsAliasedRastersAndNeverChangesTheFirstPass() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        byte[] labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 95);
        Arrays.fill(labels, (byte) 4);
        drawPaper(gray, y -> 60 + y / 45, y -> 580 + y / 45);
        byte[] originalGray = gray.clone(), originalLabels = labels.clone();
        var paper = CameraPaperBoundary.detect(gray, WIDTH, HEIGHT);
        assertNotNull(paper);

        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var retained = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 24; i++)
            retained.add(new ScoreNoteEvent(0, .2f + i * .02f, 1, 0, 1, .45f, false, 0));
        var noisy = new ArrayList<>(retained);
        for (int i = 0; i < 10; i++)
            noisy.add(new ScoreNoteEvent(0, .03f, 1, 0, 1, .2f + i * .02f, false, 0));
        var before = new ScorePageInterpretation(measures, noisy);
        var after = new ScorePageInterpretation(measures, retained);
        assertTrue(paper.hasExteriorNotes(before));
        record Decoded(ScorePageInterpretation score) implements CameraPaperBoundary.Recovery {}
        var result = paper.retry(before, labels, gray, gray, gray, WIDTH, HEIGHT, rasters -> {
            assertSame(rasters.gray(), rasters.companion());
            assertNotSame(gray, rasters.gray());
            assertEquals(0, rasters.labels()[340 * WIDTH + 20]);
            assertEquals(255, rasters.gray()[340 * WIDTH + 20] & 255);
            return new Decoded(after);
        });
        assertNotNull(result);
        assertSame(after, result.score());
        assertNull(paper.retry(before, labels, gray, null, gray, WIDTH, HEIGHT, rasters -> {
            assertNull(rasters.companion());
            throw new IllegalArgumentException("Unusable masked geometry");
        }));
        assertArrayEquals(originalGray, gray);
        assertArrayEquals(originalLabels, labels);
    }

    private static void drawPaper(byte[] gray, java.util.function.IntUnaryOperator left,
            java.util.function.IntUnaryOperator right) {
        for (int y = 72; y < HEIGHT - 68; y++) {
            Arrays.fill(gray, y * WIDTH + left.applyAsInt(y),
                    y * WIDTH + right.applyAsInt(y), (byte) 215);
        }
    }

    private static void assertRefused(byte[] gray) {
        byte[] original = gray.clone();
        assertNull(CameraPaperBoundary.detect(gray, WIDTH, HEIGHT));
        assertArrayEquals(original, gray);
    }

    @Test
    public void refitsFourVisibleEdgesWhenGridRoundsTheShortEdgeInward() {
        int width = 768, height = 1024;
        double[][] corners = {{394.04, 270.32}, {691.20, 351.73}, {359.16, 753.68}, {76.80, 562.66}};
        double[][] paper = new double[4][2];
        for (int i = 0; i < paper.length; i++) {
            paper[i][0] = (corners[i][0] - .5) / width;
            paper[i][1] = (corners[i][1] - .5) / height;
        }
        var gray = polygon(paper, width, height);
        var map = CameraPaperBoundary.perspective(gray, width, height);
        assertNotNull(map);
        for (int i = 0; i < corners.length; i++) {
            var source = map.source(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0);
            assertEquals(corners[i][0], source.x() * width, 1.25);
            assertEquals(corners[i][1], source.y() * height, 1.25);
        }

        // The upper edge has a missing section at one of its contrast witnesses.
        for (int y = 282; y <= 340; y++)
            Arrays.fill(gray, y * width + 513, y * width + 572, (byte) 81);
        assertNull(CameraPaperBoundary.perspective(gray, width, height));

        for (var point : paper) {
            point[0] = .5 + (point[0] - .5) * .97;
            point[1] = .5 + (point[1] - .5) * .97;
        }
        assertNull(CameraPaperBoundary.perspective(polygon(paper, width, height), width, height));

        double[][] nearParallel = {{.490, .195}, {.835, .445}, {.515, .770}, {.164, .528}};
        assertNull(CameraPaperBoundary.perspective(polygon(nearParallel, width, height), width, height));
    }

    @Test
    public void recoversLevelShortEdgeWithStronglyLeaningFlanks() {
        int width = 768, height = 1024;
        double[][][] shapes = {
                {{368.24, 299.46}, {691.20, 410.02}, {389.95, 724.54}, {76.80, 720.98}},
                {{378.05, 299.46}, {691.20, 303.02}, {399.76, 724.54}, {76.80, 613.98}},
        };
        for (var corners : shapes) {
            double[][] paper = new double[4][2];
            for (int i = 0; i < paper.length; i++) {
                paper[i][0] = (corners[i][0] - .5) / width;
                paper[i][1] = (corners[i][1] - .5) / height;
            }
            var map = CameraPaperBoundary.perspective(polygon(paper, width, height), width, height);
            assertNotNull(map);
            for (int i = 0; i < corners.length; i++) {
                var point = map.source(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0);
                assertEquals(corners[i][0], point.x() * width, 1.25);
                assertEquals(corners[i][1], point.y() * height, 1.25);
                paper[i][0] = .5 + (paper[i][0] - .5) * .96;
                paper[i][1] = .5 + (paper[i][1] - .5) * .96;
            }
            assertNull(CameraPaperBoundary.perspective(polygon(paper, width, height), width, height));
        }

        double[][] nearlyParallel = {{.48, .29}, {.90, .30}, {.52, .71}, {.10, .70}};
        assertNull(CameraPaperBoundary.perspective(polygon(nearlyParallel, width, height), width, height));
    }

    @Test
    public void ordersFourVisibleEdgesByTheOpeningBrace() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{94.58, 520.80}, {260.19, 87.04}, {673.42, 511.46}, {653.72, 936.96}},
                false, 0);
    }

    @Test
    public void ordersACompactCompoundViewRecoveredFromTheAlternateFrame() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{418.71, 283.77}, {691.20, 401.22}, {320.48, 740.23}, {76.80, 520.17}},
                true, 2);
    }

    @Test
    public void ordersFourSignedEdgesOfACompactNegativeRoll() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{76.80, 511.30}, {318.50, 301.37}, {691.20, 612.83}, {422.81, 722.63}},
                true, 2);
    }

    @Test
    public void ordersACompactCompoundViewWithAnAlmostLevelShortEdge() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{409.23, 318.00}, {691.20, 381.27}, {347.10, 706.00}, {76.80, 544.21}},
                true, 2);
    }

    @Test
    public void ordersACompoundViewWithAnAlmostVerticalFlank() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{79.95, 547.18}, {219.79, 87.04}, {677.64, 495.91}, {688.05, 936.96}},
                true, 0);
    }

    @Test
    public void ordersACompoundViewWithOnePrintedTrebleStaff() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{409.23, 318.00}, {691.20, 381.27}, {347.10, 706.00}, {76.80, 544.21}});
    }

    @Test
    public void ordersACompoundViewWithConvergingShortEdgesInTheAlternateFrame() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{395.59, 336.22}, {691.20, 345.57}, {379.63, 687.78}, {76.80, 586.75}});
    }

    @Test
    public void ordersACompoundViewWhoseCornerCannotBeWitnessedInTheAlternateFrame() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{113.49, 539.30}, {213.35, 87.04}, {623.16, 509.01}, {654.51, 936.96}});
    }

    @Test
    public void ordersACompoundViewWithASteepForeshortenedFlank() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{76.80, 502.14}, {374.94, 350.04}, {691.20, 606.70}, {410.28, 673.96}});
    }

    @Test
    public void ordersACompoundViewWithTwoConvergingFlanks() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{691.20, 90.79}, {586.90, 559.88}, {86.80, 933.21}, {76.80, 376.51}});
    }

    @Test
    public void ordersACompoundViewWithANearlyHorizontalBorderRefit() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{401.42, 350.23}, {691.20, 347.51}, {364.09, 676.49}, {76.80, 591.13}});
    }

    @Test
    public void ordersACompoundViewWithAFlankFoundInTheOppositeSignedScan() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{96.45, 536.72}, {148.07, 87.04}, {591.50, 506.68}, {671.55, 936.96}});
    }

    @Test
    public void ordersACompactViewWhoseBordersAgreeInTheWiderFrame() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{405.98, 365.49}, {691.20, 390.98}, {372.63, 658.51}, {76.80, 555.29}});
    }

    @Test
    public void ordersACompoundViewWhoseAxesAreFoundInSeparateSignedScans() {
        assertPrintedTrebleOrientsPaper(
                new double[][] {{102.28, 609.58}, {76.80, 103.92}, {557.54, 479.96}, {691.20, 920.08}});
    }

    private static void assertPrintedTrebleOrientsPaper(double[][] physical) {
        int width = 768, height = 1024;
        var corners = new CameraPerspective.Point[4];
        for (int i = 0; i < corners.length; i++) {
            physical[i][0] /= width;
            physical[i][1] /= height;
            corners[i] = new CameraPerspective.Point(physical[i][0], physical[i][1]);
        }
        var drawing = CameraPerspective.checkedCorners(corners[0], corners[1], corners[2], corners[3]);
        byte[] score = polygon(physical, width, height);
        byte[] noClef = score.clone();
        byte[] ambiguous = score.clone();
        byte[] reversed = score.clone();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int at = y * width + x;
                if (score[at] == 81) continue;
                var point = drawing.analysis((x + .5) / width, (y + .5) / height);
                double u = point.x() * width, v = point.y() * 994;
                double rail = 475 + Math.round((v - 475) / 11) * 11;
                boolean runs = u > 193 && u < 575 && v > 473 && v < 521 && Math.abs(v - rail) < 1.5;
                boolean opening = openingTrebleInk(u, v);
                if (runs) score[at] = noClef[at] = ambiguous[at] = reversed[at] = 0;
                if (opening) score[at] = ambiguous[at] = 0;
                if (openingTrebleInk(width - u, 994 - v)) ambiguous[at] = reversed[at] = 0;
            }
        }
        assertNull(CameraPaperBoundary.perspective(noClef, width, height));
        assertNull(CameraPaperBoundary.perspective(ambiguous, width, height));
        var opposite = CameraPaperBoundary.perspective(reversed, width, height);
        assertNotNull(opposite);
        assertEquals(corners[2].x(), opposite.source(0, 0).x(), 2.0 / width);
        assertEquals(corners[2].y(), opposite.source(0, 0).y(), 2.0 / height);
        var perspective = CameraPaperBoundary.perspective(score, width, height);
        assertNotNull(perspective);
        for (int i = 0; i < corners.length; i++) {
            var point = perspective.source(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0);
            assertEquals(corners[i].x(), point.x(), 2.0 / width);
            assertEquals(corners[i].y(), point.y(), 2.0 / height);
        }
    }

    private static boolean openingTrebleInk(double x, double y) {
        boolean crown = Math.pow((x - 218) / 5.8, 2) + Math.pow((y - 465) / 8, 2) < 1;
        boolean curl = Math.pow((x - 212) / 8, 2) + Math.pow((y - 529) / 8, 2) < 1;
        boolean neck = y > 465 && y < 529 && Math.abs(x - (218 - (y - 465) * .06)) < 2.1;
        double eye = Math.pow((x - 208) / 11, 2) + Math.pow((y - 506) / 10, 2);
        return crown || curl || neck || eye > .5 && eye < 1;
    }

    @Test
    public void ordersForeshortenedGrandStaffFromOriginalRailWindows() {
        assertOpeningBraceOrientsPaper(
                new double[][] {{395.59, 336.22}, {691.20, 345.57}, {379.63, 687.78}, {76.80, 586.75}},
                true, 4);
    }

    private static void assertOpeningBraceOrientsPaper(
            double[][] physical, boolean requireUnbrokenEdges, int railGap) {
        int width = 768, height = 1024;
        double[][] paper = new double[4][2];
        var corners = new CameraPerspective.Point[4];
        for (int i = 0; i < corners.length; i++) {
            paper[i][0] = physical[i][0] / width;
            paper[i][1] = physical[i][1] / height;
            corners[i] = new CameraPerspective.Point(paper[i][0], paper[i][1]);
        }
        var drawing = CameraPerspective.checkedCorners(corners[0], corners[1], corners[2], corners[3]);
        byte[] upright = polygon(paper, width, height);
        byte[] unbraced = upright.clone();
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (upright[index] == 81) continue;
                var point = drawing.analysis((x + .5) / width, (y + .5) / height);
                double u = point.x() * 768, v = point.y() * 994;
                if (v < 413 || v > 579) continue;
                boolean rule = Math.abs(u - 215) < 1.7 || Math.abs(u - 650) < 1.7;
                if (!rule && u > 215 && u < 650) {
                    double nearest = v < 495 ? 415 + Math.round((v - 415) / 11.5) * 11.5
                            : 532 + Math.round((v - 532) / 11.5) * 11.5;
                    rule = (v < 462 || v > 530) && Math.abs(v - nearest) < 1.4
                            && (int) u % (5 + railGap) < 5;
                }
                if (rule) upright[index] = unbraced[index] = 0;
                double t = (v - 415) / 163;
                double brace = 208 - 5 * Math.sin(2 * Math.PI * t) * Math.sin(2 * Math.PI * t)
                        - 12 * Math.exp(-Math.pow((t - .5) / .055, 2));
                if (t >= 0 && t <= 1 && Math.abs(u - brace) < 2.1) upright[index] = 0;
            }
        assertNull(CameraPaperBoundary.perspective(unbraced, width, height));
        var result = CameraPaperBoundary.perspective(upright, width, height);
        assertNotNull(result);
        for (int i = 0; i < corners.length; i++) {
            var point = result.source(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0);
            assertEquals(physical[i][0], point.x() * width, 2);
            assertEquals(physical[i][1], point.y() * height, 2);
        }
        var opening = drawing.source(.27, .50);
        var mapped = result.analysis(opening.x(), opening.y());
        assertEquals(.27, mapped.x(), .004);
        assertEquals(.50, mapped.y(), .004);

        if (requireUnbrokenEdges) {
            int x = (int) Math.round((physical[0][0] + physical[1][0]) / 2);
            int y = (int) Math.round((physical[0][1] + physical[1][1]) / 2);
            for (int row = y - 25; row <= y + 25; row++)
                Arrays.fill(upright, row * width + x - 22, row * width + x + 23, (byte) 81);
            assertNull(CameraPaperBoundary.perspective(upright, width, height));
        }
    }

    private static byte[] polygon(double[][] quad, int width, int height) {
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 81);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean inside = true;
                for (int i = 0; i < quad.length && inside; i++) {
                    var a = quad[i];
                    var b = quad[(i + 1) % quad.length];
                    inside = (b[0] - a[0]) * (y / (double) height - a[1])
                            >= (b[1] - a[1]) * (x / (double) width - a[0]);
                }
                if (inside) gray[y * width + x] = (byte) 235;
            }
        }
        return gray;
    }



    @Test public void threeFrameEdgesAdmitAFlatPageReachingTheTopOfThePhoto() {
        int width = 1_000, height = 1_400;
        byte[] gray = new byte[width * height];
        java.util.Arrays.fill(gray, (byte) 45);
        for (int y = 0; y < 1_250; y++)
            java.util.Arrays.fill(gray, y * width + 110, y * width + 895, (byte) 217);
        var crop = CameraPaperBoundary.perspective(gray, width, height);
        assertNotNull(crop);
        assertTrue(crop.distant);
        assertEquals(0, crop.source(.5, 0).y(), .006);
        assertEquals(.11, crop.source(0, .5).x(), .025);
        assertEquals(.895, crop.source(1, .5).x(), .025);
        assertEquals(.89, crop.source(.5, 1).y(), .03);

        java.util.Arrays.fill(gray, (byte) 217);
        assertNull(CameraPaperBoundary.perspective(gray, width, height));
    }
}
