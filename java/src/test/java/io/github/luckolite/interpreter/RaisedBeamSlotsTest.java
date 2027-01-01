// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RaisedBeamSlotsTest {
    private static final int W = 320, H = 240;
    private static final MeasureRegion BAR = new MeasureRegion(0, 1, 0, 1);
    private static final SixteenthRestDetector.Staff STAFF =
            new SixteenthRestDetector.Staff(102, 166, 16, 0, 1);
    private final byte[] gray = new byte[W * H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private int x;

    private void box(int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(gray, y * W + left, y * W + right + 1, (byte) 0);
    }

    private void scene(int missing, boolean secondBulb, boolean extend) {
        notes.clear();
        Arrays.fill(gray, (byte) 255);
        x = 100 + 36 * missing;
        for (int i = 0; i < 4; i++) {
            if (i == missing) continue;
            int cx = 100 + 36 * i;
            notes.add(new ScoreNoteEvent(0, cx / (float) W, 10, 0, 1, 80f / H, false, 0, 2));
            box(cx - 10, 75, cx + 10, 85);
            box(cx - 10, 80, cx - 9, 154);
        }
        int start = missing == 0 ? extend ? x : 126 : 90;
        int stop = missing == 3 ? extend ? x : 162 : 198;
        box(start, 134, stop, 141);
        box(start, 146, stop, 154);
        box(x - 7, 77, x, 83);
        if (secondBulb) box(x - 11, 93, x - 4, 99);
        for (int y = 77; y <= 118; y++) {
            int cx = x + 9 - (y - 80) / 3;
            box(cx - 1, y, cx + 1, y);
        }
    }

    private List<ScoreRestEvent> read() {
        var found = new SixteenthRestDetector.Detection(List.of(), List.of());
        return RawBeamedTwoBulbRests.add(found, gray, W, H, List.of(BAR), List.of(STAFF), notes).rests();
    }


    private double raisedRest(boolean secondBulb, boolean rails, double prior) {
        return raisedRest(secondBulb, rails, prior, 0);
    }

    private double raisedRest(boolean secondBulb, boolean rails, double prior, int left) {
        Arrays.fill(gray, (byte) 255);
        notes.clear();
        for (int cx : new int[]{136, 172, 208}) {
            notes.add(new ScoreNoteEvent(0, cx / (float) W, 6, 0, 1, 118f / H, false, 0, 2));
            box(cx - 10, 113, cx + 10, 123);
            box(cx + 9, 51, cx + 10, 118);
        }
        notes.add(new ScoreNoteEvent(0, 208f / W, 2, 0, 1, 150f / H, false, 0, 2));
        box(217, 118, 218, 150);
        box(198, 145, 218, 155);
        box(rails ? 100 : 145, 51, 218, 58);
        box(rails ? 100 : 145, 63, 218, 70);
        box(93, 117, 100, 123);
        if (secondBulb) box(89, 133, 96, 139);
        for (int y = 117; y <= 158; y++) {
            int cx = 109 - (y - 120) / 3;
            box(cx - 1, y, cx + 1, y);
        }
        var rest = new ScoreRestEvent(0, (100f - left) / (W - left), 143f/H, 40f/H, 0, 1, prior);
        byte[] source = gray.clone();
        if (!secondBulb) box(89, 133, 96, 139);
        var bar = new MeasureRegion(left / (float) W, 1, 0, 1);
        notes.replaceAll(n -> n.withPositionInMeasure((n.positionInMeasure() * W - left) / (W - left)));
        var result = RawBeamedTwoBulbRests.refineClosingQuarterProposals(List.of(rest), notes,
                List.of(bar), List.of(STAFF), gray, source, W, H);
        assertEquals(1, result.size());
        return result.get(0).durationBeats();
    }

    @Test public void bothBulbsAndTheExtendedRailsMustSupportAReclassification() {
        assertEquals(.25, raisedRest(true, true, .5), 0);
        assertEquals(.25, raisedRest(true, true, 1), 0);
        assertEquals(.5, raisedRest(false, true, .5), 0);
        assertEquals(1, raisedRest(true, false, 1), 0);
    }

    @Test public void aCloseOpeningBarStillRequiresBothBulbsAndRails() {
        assertEquals(.25, raisedRest(true, true, .5, 84), 0);
        assertEquals(.5, raisedRest(true, true, .5, 87), 0);
        assertEquals(.5, raisedRest(false, true, .5, 84), 0);
        assertEquals(.5, raisedRest(true, false, .5, 84), 0);
    }

    @Test public void acceptsBothEndsAndInterior() {
        for (int slot = 0; slot < 4; slot++) {
            scene(slot, true, true);
            var rests = read();
            assertEquals("slot " + slot, 1, rests.size());
            assertEquals(.25, rests.get(0).durationBeats(), 0);
            assertEquals(x, rests.get(0).positionInMeasure() * W, 1);
        }
    }

    @Test public void requiresTheBeamToReachTheRestAndBothBulbs() {
        for (int slot : new int[]{0, 3}) {
            scene(slot, true, false);
            assertTrue(read().isEmpty());
            scene(slot, false, true);
            assertTrue(read().isEmpty());
        }
    }

    @Test public void occupiedAndUnprovedSlotsAreUntouched() {
        scene(3, true, true);
        notes.add(new ScoreNoteEvent(0, x / (float) W, 10, 0, 1, 80f / H, false, 0, 2));
        assertTrue(read().isEmpty());
        scene(3, true, true);
        notes.remove(0);
        assertTrue(read().isEmpty());
    }

    @Test public void interiorAliasNeedsTheOriginalPostEvenOnFadedPaper() {
        scene(1, true, true);
        var pair = new ArrayList<ScoreNoteEvent>();
        for (int cx : new int[] {100, 172})
            pair.add(new ScoreNoteEvent(0, cx / (float) W, 10, 0, 2, 80f / H, false, 0, 2));
        var proposal = List.of(new ScoreRestEvent(0, x / (float) W, 101f / H, 43f / H, 0, 2, 1));
        var staff = new SixteenthRestDetector.Staff(93, 157, 16, 0, 2);
        var faded = gray.clone();
        for (int y = 77; y <= 118; y++)
            for (int col = x - 11; col <= x + 10; col++)
                if (faded[y * W + col] == 0) faded[y * W + col] = (byte) 172;
        var read = RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposal, pair, List.of(BAR), List.of(staff), gray, faded, W, H);
        assertEquals(.25, read.get(0).durationBeats(), 0);
        for (int y = 93; y <= 99; y++)
            Arrays.fill(faded, y * W + x - 11, y * W + x - 3, (byte) 255);
        assertSame(proposal, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposal, pair, List.of(BAR), List.of(staff), gray, faded, W, H));
        var intact = gray.clone();
        box(x + 13, 78, x + 17, 82);
        assertSame(proposal, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposal, pair, List.of(BAR), List.of(staff), intact, gray, W, H));
    }

    private double refine(byte[] original) {
        var rest = new ScoreRestEvent(0, x / (float) W, 101f / H, 43f / H, 0, 1, 1);
        var staff = new SixteenthRestDetector.Staff(93, 157, 16, 0, 1);
        return RawBeamedTwoBulbRests.refineClosingQuarterProposals(List.of(rest), notes, List.of(BAR),
                List.of(staff), gray, original, W, H).get(0).durationBeats();
    }

    @Test public void quarterAliasRequiresTwoBulbsAndExtendedRailsOnBothPlanes() {
        for (int slot : new int[]{0, 3}) {
            scene(slot, true, true);
            assertEquals(.25, refine(gray.clone()), 0);
            var original = gray.clone();
            scene(slot, false, true);
            assertEquals(1, refine(original), 0);
            scene(slot, true, false);
            assertEquals(1, refine(original), 0);
            scene(slot, true, true);
            box(x + 13, 78, x + 17, 82);
            assertEquals(1, refine(original), 0);
        }
    }
}
