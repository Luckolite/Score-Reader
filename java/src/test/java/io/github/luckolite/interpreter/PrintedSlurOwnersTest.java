// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedSlurOwnersTest {
    private static final int W = 240, H = 220;

    private StaffPitchTrack track() {
        return StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 150, 12}, new float[] {W - 1, 150, 12}));
    }

    private byte[] pixels(boolean shaft) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int x = 40; x <= 190; x++) {
            double t = 2.0 * (x - 40) / 150 - 1;
            gray[(int) Math.round(55 + 14 * t * t) * W + x] = 0;
        }
        if (shaft)
            for (int x = 41; x <= 42; x++) for (int y = 79; y <= 152; y++) gray[y * W + x] = 0;
        for (int y = 150; y <= 154; y++) for (int x = 30; x <= 38; x++) gray[y * W + x] = 0;
        for (int y = 126; y <= 130; y++) for (int x = 186; x <= 194; x++) gray[y * W + x] = 0;
        return gray;
    }

    private PrintedSlurContours.Bow bow(byte[] gray) {
        var bows = PrintedSlurContours.find(gray, null, W, H, 0, 20, W - 1, H - 1, track()).bows();
        assertEquals(1, bows.size());
        return bows.get(0);
    }

    private PrintedSlurOwners.Head start(int pitch, long tick) {
        return new PrintedSlurOwners.Head(7, 34, 152, 0, 1, 1, tick, pitch);
    }

    private PrintedSlurOwners.Head end(int pitch, long tick, int voice) {
        return new PrintedSlurOwners.Head(8, 190, 128, 0, 1, voice, tick, pitch);
    }

    private PrintedSlurOwners.Result resolve(
            byte[] gray, List<PrintedSlurOwners.Head> heads, Set<PrintedSlurOwners.Tie> ties) {
        return PrintedSlurOwners.resolve(
                "original-procedural-arc", 3, bow(gray), heads, ties, gray, W, H, track());
    }

    @Test
    public void risingOpeningShoulderNeedsAnAlignedChordAndAnIndependentEnd() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {94, 109, 112})
            for (int yy = y - 3; yy <= y + 3; yy++) {
                int x = y == 112 ? 205 : 52;
                Arrays.fill(gray, yy * W + x - 6, yy * W + x + 7, (byte) 35);
            }
        var opening = new PrintedSlurOwners.Head(0, 52, 94, 0, 1, 1, 0, 68);
        var lower = new PrintedSlurOwners.Head(1, 52, 109, 0, 1, 1, 0, 60);
        var ending = new PrintedSlurOwners.Head(2, 205, 112, 0, 1, 1, 100, 64);
        var rise = new PrintedSlurContours.Bow(List.of(
                new PrintedSlurContours.Point(26, 90), new PrintedSlurContours.Point(52, 79),
                new PrintedSlurContours.Point(110, 63), new PrintedSlurContours.Point(205, 100)), true, 2, 0);
        var bounded = PrintedSlurOwners.bind("opening", 0, rise, List.of(opening, lower, ending),
                gray, W, H, track());
        assertEquals(PrintedSlurOwners.Status.GEOMETRY_OWNED, bounded.status());
        assertEquals(0, bounded.span().orElseThrow().start().noteIndex());
        assertEquals(2, bounded.span().orElseThrow().end().noteIndex());

        var solo = PrintedSlurOwners.bind("solo", 0, rise, List.of(opening, ending), gray, W, H, track());
        assertEquals(PrintedSlurOwners.Status.NO_START_OWNER, solo.status());
        var flat = new PrintedSlurContours.Bow(List.of(
                new PrintedSlurContours.Point(26, 90), new PrintedSlurContours.Point(52, 87),
                new PrintedSlurContours.Point(110, 63), new PrintedSlurContours.Point(205, 100)), true, 2, 0);
        var noShoulder = PrintedSlurOwners.bind("flat", 0, flat, List.of(opening, lower, ending),
                gray, W, H, track());
        assertEquals(PrintedSlurOwners.Status.NO_START_OWNER, noShoulder.status());
    }

    @Test
    public void actualLongShaftBindsTheFirstHeadWithoutSamePitchRestriction() {
        var result = resolve(pixels(true), List.of(start(60, 0), end(72, 100, 1)), Set.of());
        assertEquals(PrintedSlurOwners.Status.RESOLVED, result.status());
        var span = result.span().orElseThrow();
        assertEquals(new ScoreSlurPages.Anchor(3, 7), span.start());
        assertEquals(new ScoreSlurPages.Anchor(3, 8), span.end());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
    }

    @Test
    public void absentLongShaftCannotBeReplacedByVerticalProximity() {
        var result = resolve(pixels(false), List.of(start(60, 0), end(72, 100, 1)), Set.of());
        assertEquals(PrintedSlurOwners.Status.NO_START_OWNER, result.status());
        assertTrue(result.span().isEmpty());
    }

    @Test
    public void overlappingHeadOwnershipStaysUnresolved() {
        var other = new PrintedSlurOwners.Head(9, 34, 152, 0, 1, 2, 0, 67);
        var result = resolve(pixels(true), List.of(start(60, 0), other, end(72, 100, 1)), Set.of());
        assertEquals(PrintedSlurOwners.Status.AMBIGUOUS_START, result.status());
    }

    @Test
    public void writtenClockMustAgreeWithThePhraseDirection() {
        assertEquals(
                PrintedSlurOwners.Status.REVERSED_CLOCK,
                resolve(pixels(true), List.of(start(60, 100), end(72, 0, 1)), Set.of()).status());
    }

    @Test
    public void exactRetainedTieDoesNotProduceADuplicateSlur() {
        var result =
                resolve(
                        pixels(true),
                        List.of(start(60, 0), end(60, 100, 1)),
                        Set.of(new PrintedSlurOwners.Tie(7, 8)));
        assertEquals(PrintedSlurOwners.Status.TIE_ALREADY_RETAINED, result.status());
    }

    @Test
    public void sameSoundingPitchWithoutTieProofIsAnExplicitAmbiguity() {
        assertEquals(
                PrintedSlurOwners.Status.SAME_PITCH_UNRESOLVED,
                resolve(pixels(true), List.of(start(60, 0), end(60, 100, 1)), Set.of()).status());
    }

    @Test
    public void contradictedRetainedTieIsNotTreatedAsValidatedGeometry() {
        assertEquals(
                PrintedSlurOwners.Status.TIE_PITCH_CONFLICT,
                resolve(
                                pixels(true),
                                List.of(start(60, 0), end(72, 100, 1)),
                                Set.of(new PrintedSlurOwners.Tie(7, 8)))
                        .status());
    }

    @Test
    public void duplicateHeadIdentitiesFailBeforeResolving() {
        try {
            resolve(pixels(true), List.of(start(60, 0), start(60, 0), end(72, 100, 1)), Set.of());
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void graceAndPrincipalOwnershipUseWrittenOrderWithoutRetimingEitherNote() {
        var grace = new PrintedSlurOwners.Head(7, 34, 152, 0, 1, 1, 100, -1000000, 60);
        assertEquals(
                PrintedSlurOwners.Status.RESOLVED,
                resolve(pixels(true), List.of(grace, end(72, 100, 1)), Set.of()).status());
        var after = new PrintedSlurOwners.Head(8, 190, 128, 0, 1, 1, 100, 1, 72);
        assertEquals(
                PrintedSlurOwners.Status.RESOLVED,
                resolve(pixels(true), List.of(start(60, 100), after), Set.of()).status());
    }

    @Test
    public void nearHeadEdgeHasItsOwnRawBodyProofWithoutAnUpwardStem() {
        var gray = pixels(false);
        for (int y = 81; y <= 87; y++) for (int x = 30; x <= 38; x++) gray[y * W + x] = 0;
        var head = new PrintedSlurOwners.Head(7, 34, 84, 0, 1, 1, 0, 83);
        assertEquals(
                PrintedSlurOwners.Status.RESOLVED,
                resolve(gray, List.of(head, end(69, 100, 1)), Set.of()).status());
    }

    @Test
    public void bareRailCannotSupplyNearHeadEdgeBodyProof() {
        var gray = pixels(false);
        for (int x = 25; x <= 42; x++) gray[84 * W + x] = 0;
        var head = new PrintedSlurOwners.Head(7, 34, 84, 0, 1, 1, 0, 83);
        assertEquals(
                PrintedSlurOwners.Status.NO_START_OWNER,
                resolve(gray, List.of(head, end(69, 100, 1)), Set.of()).status());
    }

    @Test
    public void rawHeadHintsDoNotInventMissingLongStemEvidence() {
        var gray = pixels(false);
        var heads = List.of(start(60, 0), end(72, 100, 1));
        var evidence = PrintedSlurOwners.headEvidence(heads, gray, W, H, track());
        assertTrue(evidence.contains(34, 152));
        assertFalse(evidence.contains(34, 100));
        assertFalse(evidence.closes(new PrintedSlurContours.Point(40, 69), 34, 152, true));
    }

    @Test
    public void rawRailCannotCreateAHeadOcclusionHint() {
        var gray = pixels(false);
        for (int x = 25; x <= 42; x++) gray[84 * W + x] = 0;
        var head = new PrintedSlurOwners.Head(7, 34, 84, 0, 1, 1, 0, 83);
        var hint = PrintedSlurOwners.headEvidence(List.of(head), gray, W, H, track());
        assertFalse(hint.contains(34, 84));
    }

    @Test
    public void subpixelHeadCentroidDoesNotReverseATerminalOnTheSameRasterColumn() {
        var gray = pixels(false);
        var head = new PrintedSlurOwners.Head(7, 34.4f, 152, 0, 1, 1, 0, 60);
        var hint = PrintedSlurOwners.headEvidence(List.of(head), gray, W, H, track());
        assertTrue(hint.closes(new PrintedSlurContours.Point(34, 140), 34, 152, true));
        assertFalse(hint.closes(new PrintedSlurContours.Point(32, 140), 34, 152, true));
    }
    @Test
    public void lowerSecondCanOwnASlurFromItsDisplacedInk() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 154; y <= 162; y++)
            Arrays.fill(gray, y * W + 39, y * W + 51, (byte) 20);
        for (int y = 149; y <= 153; y++)
            Arrays.fill(gray, y * W + 52, y * W + 62, (byte) 20);
        for (int y = 160; y <= 168; y++)
            Arrays.fill(gray, y * W + 114, y * W + 127, (byte) 20);
        var points = new ArrayList<PrintedSlurContours.Point>();
        for (int x = 45; x <= 120; x++) {
            float t = (x - 45) / 75f;
            points.add(new PrintedSlurContours.Point(x, 169 + 5 * t + 48 * t * (1 - t)));
        }
        var arc = new PrintedSlurContours.Bow(points, false, 1f, .025f);
        var lower = new PrintedSlurOwners.Head(0, 52, 158, 0, 1, 1, 0, 61);
        var upper = new PrintedSlurOwners.Head(1, 52, 152, 0, 1, 1, 0, 63);
        var ending = new PrintedSlurOwners.Head(2, 120, 164, 0, 1, 1, 100, 59);
        var owned = PrintedSlurOwners.bind("displaced", 0, arc, List.of(lower, upper, ending),
                gray, W, H, track());
        assertEquals(PrintedSlurOwners.Status.GEOMETRY_OWNED, owned.status());
        assertEquals(0, owned.span().orElseThrow().start().noteIndex());
        assertEquals(2, owned.span().orElseThrow().end().noteIndex());
        assertEquals(PrintedSlurOwners.Status.NO_START_OWNER,
                PrintedSlurOwners.bind("without-second", 0, arc, List.of(lower, ending),
                        gray, W, H, track()).status());
        for (int y = 154; y <= 162; y++)
            Arrays.fill(gray, y * W + 39, y * W + 51, (byte) 255);
        assertEquals(PrintedSlurOwners.Status.NO_START_OWNER,
                PrintedSlurOwners.bind("without-lower-head", 0, arc, List.of(lower, upper, ending),
                        gray, W, H, track()).status());
    }

    @Test
    public void broadAlignedChordNeedsARealSharedShaftToOwnItsLowerSlur() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {80, 146, 140}) {
            int x = y == 140 ? 156 : 60;
            for (int row = y - 4; row <= y + 4; row++)
                Arrays.fill(gray, row * W + x - 7, row * W + x + 8, (byte) 20);
        }
        for (int y = 72; y <= 146; y++)
            Arrays.fill(gray, y * W + 65, y * W + 68, (byte) 25);
        var lower = new PrintedSlurOwners.Head(0, 60, 146, 0, 1, 1, 0, 60);
        var upper = new PrintedSlurOwners.Head(1, 60, 80, 0, 1, 1, 0, 79);
        var finish = new PrintedSlurOwners.Head(2, 156, 140, 0, 1, 1, 100, 62);
        var arc = new PrintedSlurContours.Bow(List.of(new PrintedSlurContours.Point(59, 156),
                new PrintedSlurContours.Point(104, 174), new PrintedSlurContours.Point(155, 152)),
                false, 1.5f, .02f);
        var heads = List.of(lower, upper, finish);
        var owned = PrintedSlurOwners.bind("broad-chord", 0, arc, heads, gray, W, H, track());
        assertEquals(0, owned.span().orElseThrow().start().noteIndex());
        assertEquals(2, owned.span().orElseThrow().end().noteIndex());
        for (int y = 98; y <= 127; y++)
            Arrays.fill(gray, y * W + 65, y * W + 68, (byte) 255);
        assertEquals(PrintedSlurOwners.Status.AMBIGUOUS_START,
                PrintedSlurOwners.bind("detached-heads", 0, arc, heads, gray, W, H, track()).status());
    }

    @Test
    public void compactUpperBowUsesBothVisibleShaftTips() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var first = new PrintedSlurOwners.GeometryHead(0, 35, 80, 0, 1);
        var firstLow = new PrintedSlurOwners.GeometryHead(1, 35, 110, 0, 1);
        var last = new PrintedSlurOwners.GeometryHead(2, 77, 74, 0, 1);
        var lastLow = new PrintedSlurOwners.GeometryHead(3, 77, 104, 0, 1);
        for (var head : List.of(first, firstLow, last, lastLow)) fillHead(gray, head);
        fillUpstem(gray, 42, 40, 110);
        fillUpstem(gray, 84, 34, 104);
        var arc = syntheticBow(50, 46, 80, 40);
        var heads = List.of(first, firstLow, last, lastLow);
        var owned = PrintedSlurOwners.bind("paired-tips", 0, arc, heads, gray, W, H, track());
        assertEquals(0, owned.span().orElseThrow().start().noteIndex());
        assertEquals(2, owned.span().orElseThrow().end().noteIndex());
        for (int y = 40; y < 73; y++) for (int x = 41; x <= 43; x++) gray[y * W + x] = (byte) 255;
        assertTrue(PrintedSlurOwners.bind("missing-start-shaft", 0, arc, heads, gray, W, H, track()).span().isEmpty());
    }

    @Test
    public void theVisibleUpstemKeepsTheMovingVoiceInADisplacedUnison() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var moving = new PrintedSlurOwners.GeometryHead(0, 36, 89, 0, 1);
        var held = new PrintedSlurOwners.GeometryHead(1, 53, 89, 0, 1);
        var end = new PrintedSlurOwners.GeometryHead(2, 213, 74, 0, 1);
        for (var head : List.of(moving, held, end)) fillHead(gray, head);
        fillUpstem(gray, 43, 50, 89);
        fillUpstem(gray, 220, 34, 74);
        var arc = syntheticBow(50, 56, 216, 40);
        var heads = List.of(moving, held, end);
        var owned = PrintedSlurOwners.bind("moving-unison", 0, arc, heads, gray, W, H, track());
        assertEquals(0, owned.span().orElseThrow().start().noteIndex());
        assertEquals(2, owned.span().orElseThrow().end().noteIndex());
        for (int y = 50; y < 84; y++) for (int x = 42; x <= 44; x++) gray[y * W + x] = (byte) 255;
        var missing = PrintedSlurOwners.bind("missing-moving-shaft", 0, arc, heads, gray, W, H, track());
        assertEquals(1, missing.span().orElseThrow().start().noteIndex());
    }

    private static void fillHead(byte[] gray, PrintedSlurOwners.GeometryHead head) {
        int x = Math.round(head.x()), y = Math.round(head.y());
        for (int row = y - 4; row <= y + 4; row++)
            Arrays.fill(gray, row * W + x - 6, row * W + x + 7, (byte) 35);
    }

    private static void fillUpstem(byte[] gray, int x, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(gray, y * W + x - 1, y * W + x + 2, (byte) 35);
    }

    private static PrintedSlurContours.Bow syntheticBow(int left, int startY, int right, int endY) {
        var points = new ArrayList<PrintedSlurContours.Point>();
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            points.add(new PrintedSlurContours.Point(x, startY + (endY - startY) * t - 48 * t * (1 - t)));
        }
        return new PrintedSlurContours.Bow(points, true, 1, .025f);
    }
}
