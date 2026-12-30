// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

public final class GridFrameWitnessesTest {
    private static final int WIDTH = 704, HEIGHT = 512;
    private static final MeasureGridReview.Evidence ORIGINAL = new MeasureGridReview.Evidence(3, 2);
    private static final MeasureGridReview.Evidence IMPROVED = new MeasureGridReview.Evidence(3, 0);
    private static final GridFrameWitnesses.Coverage PRIMARY =
            new GridFrameWitnesses.Coverage("same-parent", WIDTH, HEIGHT, 16, 35, 680, 465);

    private static ScorePageInterpretation score(int phase, boolean split, boolean lose, boolean migrate) {
        var bars = split ? List.of(new MeasureRegion(.08f, .5f, .12f, .81f),
                        new MeasureRegion(.5f, .92f, .12f, .81f))
                : List.of(new MeasureRegion(.08f, .92f, .12f, .81f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 20; i++) {
            if (lose && (i == 4 || i == 12)) continue;
            // Physical head x is registered into the parent; phase changes only the pixel center.
            float x = .10f + i * .04f + phase / (float) WIDTH;
            int bar = split && x >= .5f ? 1 : 0;
            var measure = bars.get(bar);
            float position = (x - measure.left()) / (measure.right() - measure.left());
            notes.add(new ScoreNoteEvent(bar, position, migrate && i == 9 ? 3 : 2,
                    migrate && i == 9 ? 1 : 0, 2, .30f, false).withClef(ScoreNoteEvent.CLEF_TREBLE));
        }
        return new ScorePageInterpretation(bars, notes);
    }

    @org.junit.Test public void structuralReplacementRetainsEveryObservedHead() {
        var before = score(0, false, false, false);
        for (int phase : new int[] {0, 1, 2, 4}) {
            var alternate = new GridFrameWitnesses.Coverage("same-parent", WIDTH, HEIGHT,
                    19 + phase, 34, 670 - phase, 465);
            var valid = score(phase, true, false, false);
            var lost = score(phase, true, true, false);
            var migrated = score(phase, true, false, true);
            assertCase(before, valid, alternate, true);
            assertCase(before, lost, alternate, false);
            assertCase(before, migrated, alternate, false);
        }
        var good = score(0, true, false, false);
        assertCase(before, good, new GridFrameWitnesses.Coverage("other-parent", WIDTH, HEIGHT,
                16, 35, 680, 465), false);
        assertCase(before, good, new GridFrameWitnesses.Coverage("same-parent", WIDTH, HEIGHT,
                90, 35, 680, 465), false);
    }

    @org.junit.Test public void rejectAlteredSupportEvenIfTheBoundsStillFit() throws Exception {
        byte[] parent = new byte[32];
        byte[] raster = new byte[200];
        var header = java.nio.ByteBuffer.allocate(92);
        for (int value : new int[]{0x47535231, 4, 1, 10, 5, 20, 10, 1, 1, 9, 4, 1, 1, 19, 9})
            header.putInt(value);
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        digest.update(parent);
        digest.update(header.array(), 0, header.position());
        for (int i = 0; i < 3; i++) digest.update(raster);
        header.put(digest.digest());
        var observed = sample(header.array(), parent, raster);
        org.junit.Assert.assertEquals(observed.before(), observed.after());
        org.junit.Assert.assertNull(sample(new byte[0], parent, raster));
        header.putInt(28, 2);
        org.junit.Assert.assertThrows(java.io.IOException.class, () -> sample(header.array(), parent, raster));
    }

    private static ReviewFrameObservation.Pair sample(byte[] trailer, byte[] parent, byte[] raster) throws Exception {
        var input = new java.io.DataInputStream(new java.io.ByteArrayInputStream(trailer));
        return ReviewFrameObservation.readOptional(input, parent, 4, 10, 5, 20, 10, raster, raster, raster);
    }

    private static void assertCase(ScorePageInterpretation before, ScorePageInterpretation after,
            GridFrameWitnesses.Coverage coverage, boolean expected) {
        if (!MeasureGridReview.prefers(before, ORIGINAL, after, IMPROVED))
            throw new AssertionError("Control did not reach the production structural selection policy");
        if (GridFrameWitnesses.preserves(before, PRIMARY, after, coverage) != expected)
            throw new AssertionError("Unexpected typed frame-witness decision: expected " + expected);
    }

    private static ScorePageInterpretation cluster(float... xs) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : xs) notes.add(new ScoreNoteEvent(0, x, 2, 0, 1, .30f, false)
                .withClef(ScoreNoteEvent.CLEF_TREBLE));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes);
    }

    @org.junit.Test public void aFlexibleWitnessDoesNotConsumeTheOnlyMatchForItsNeighbor() {
        var a = cluster(.501f, .507f);
        org.junit.Assert.assertTrue(GridFrameWitnesses.preserves(a, PRIMARY, cluster(.503f, .495f), PRIMARY));
        org.junit.Assert.assertFalse(GridFrameWitnesses.preserves(a, PRIMARY, cluster(.503f), PRIMARY));
        org.junit.Assert.assertFalse(GridFrameWitnesses.preserves(a, PRIMARY, cluster(.503f, .490f), PRIMARY));
    }
}
