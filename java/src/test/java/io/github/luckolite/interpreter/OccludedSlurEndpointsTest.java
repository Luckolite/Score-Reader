// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OccludedSlurEndpointsTest {
    private static final int WIDTH = 285, HEIGHT = 240, GAP = 16;
    private final byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[WIDTH * HEIGHT];
    private final ArrayList<PrintedSlurOwners.GeometryHead> heads = new ArrayList<>();
    private final ArrayList<ScoreNoteEvent> notes = new ArrayList<>();

    @Test public void readsASeparateUpperSlurBetweenOpposingChordShafts() {
        staff(174);
        head(101, 107, 8, 1, 1);
        head(101, 149, 3, 1, 1);
        head(165, 99, 9, -1, 1);
        head(165, 141, 4, -1, 1);
        shaft(110, 112, 56, 150);
        shaft(154, 156, 100, 191);
        for (int x = 121; x <= 165; x++) {
            double t = (x - 121) / 44.0;
            int y = (int) Math.round(64 + 19 * t - 15 * 4 * t * (1 - t));
            arcInk(x, y, (int) Math.round(8 * t * (1 - t)));
        }
        var frame = frame(174);
        var found = DetachedLedgerSlurComponents.aboveStaff(gray, WIDTH, HEIGHT, frame,
                notes, List.of(), budget(), budget(), budget(), budget()).values().stream()
                .filter(DetachedLedgerSlurComponents.Owners::opposingShafts).toList();
        assertEquals(1, found.size());
        assertEquals(0, found.get(0).first().owner());
        assertEquals(2, found.get(0).second().owner());
        notes.set(2, notes.get(2).withStemDirection(1));
        assertTrue(DetachedLedgerSlurComponents.aboveStaff(gray, WIDTH, HEIGHT, frame,
                notes, List.of(), budget(), budget(), budget(), budget()).values().stream()
                .noneMatch(DetachedLedgerSlurComponents.Owners::opposingShafts));
    }

    @Test public void tracesARealLowerArcPastAnIndependentlyHeldHead() {
        staff(162);
        head(90, 138, 3, 1, 1);
        head(90.5f, 162, 0, -1, 0);
        head(160, 130, 4, 1, 1);
        var frame = frame(162);
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        assertTrue(DetachedLedgerSlurComponents.belowStaff(gray, labels, WIDTH, HEIGHT, frame, notes,
                bars, List.of(), budget()).isEmpty());
        for (int x = 103; x <= 160; x++) {
            double t = (x - 90) / 70.0;
            int y = (int) Math.round(153 - 3 * t + 13 * 4 * t * (1 - t));
            arcInk(x, y - 1, 2);
        }
        var found = DetachedLedgerSlurComponents.belowStaff(gray, labels, WIDTH, HEIGHT, frame, notes,
                bars, List.of(), budget()).values().stream().toList();
        assertEquals(1, found.size());
        assertEquals(0, found.get(0).first().owner());
        assertEquals(2, found.get(0).second().owner());
    }

    @Test public void centeredRepeatedOuterPitchCanPhraseAcrossChangingChordMembers() {
        staff(174);
        head(101, 110, 8, -1, 1);
        head(101, 150, 3, -1, 1);
        head(172, 110, 8, -1, 1);
        head(172, 142, 4, -1, 1);
        shaft(91, 93, 110, 190);
        shaft(162, 164, 110, 182);
        var span = new ScoreSlurPages.Span("original-centered-return", new ScoreSlurPages.Anchor(0, 0),
                new ScoreSlurPages.Anchor(0, 2), ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID,
                List.of(new ScoreSlurSpan.ArcEvidence(0, 101f / WIDTH, 94f / HEIGHT, 172f / WIDTH, 94f / HEIGHT)));
        var source = ScoreSlurSource.capture(List.of(), List.of(span), List.of(new ScoreSlurPages.Page(0, 4)));
        var sounding = List.of(
                new PrintedSlurOwners.Head(0, 101, 110, 0, 1, 0, 0, 0, 79),
                new PrintedSlurOwners.Head(1, 101, 150, 0, 1, 0, 0, 0, 69),
                new PrintedSlurOwners.Head(2, 172, 110, 0, 1, 0, 7560, 0, 79),
                new PrintedSlurOwners.Head(3, 172, 142, 0, 1, 0, 7560, 0, 71));
        var first = new ScoreNoteTiming.WrittenPlacement(0, .75, -1, 0, false, 0);
        var end = new ScoreNoteTiming.WrittenPlacement(.75, .75, -1, 0, false, 0);
        var clocks = java.util.Map.of(0, first, 1, first, 2, end, 3, end);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(110, 174, 16, 0, 1));
        var confirmed = PrintedSlurRecognition.promoteCenteredChordPhrases(
                source, notes, 0, clocks, sounding, staffs, java.util.Set.of(), gray, WIDTH, HEIGHT);
        assertEquals(List.of(span), confirmed.spans());
        assertTrue(confirmed.candidates().isEmpty());
        assertSame(source, PrintedSlurRecognition.promoteCenteredChordPhrases(source,
                notes, 0, clocks, sounding, staffs, java.util.Set.of(new PrintedSlurOwners.Tie(0, 2)),
                gray, WIDTH, HEIGHT));
    }

    private static long[] budget() { return new long[] {500_000}; }

    private PrintedSlurPageCapture.Frame<PrintedSlurOwners.GeometryHead> frame(int bottom) {
        var track = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {20, bottom, GAP}, new float[] {255, bottom, GAP}));
        return new PrintedSlurPageCapture.Frame<>(20, 35, 260, 205, track, heads);
    }

    private void staff(int bottom) {
        Arrays.fill(gray, (byte) 255);
        for (int y = bottom - 4 * GAP; y <= bottom; y += GAP)
            for (int x = 20; x < 260; x++) ink(x, y, 4);
    }

    private void head(float x, int y, int step, int direction, int beams) {
        heads.add(new PrintedSlurOwners.GeometryHead(heads.size(), x, y, 0, 1));
        notes.add(new ScoreNoteEvent(0, x / WIDTH, step, 0, 1, y / (float) HEIGHT,
                false, 1, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction));
        for (int xx = Math.round(x) - 9; xx <= x + 9; xx++)
            for (int yy = y - 5; yy <= y + 5; yy++)
                if (Math.pow((xx - x) / 9, 2) + Math.pow((yy - y) / 5.0, 2) <= 1) ink(xx, yy, 2);
    }

    private void shaft(int left, int right, int top, int bottom) {
        for (int x = left; x <= right; x++)
            for (int y = top; y <= bottom; y++) ink(x, y, 1);
    }

    private void arcInk(int x, int top, int extra) {
        for (int y = top; y <= top + extra; y++) ink(x, y, 5);
    }

    private void ink(int x, int y, int label) {
        gray[y * WIDTH + x] = 25;
        labels[y * WIDTH + x] = (byte) label;
    }
}
