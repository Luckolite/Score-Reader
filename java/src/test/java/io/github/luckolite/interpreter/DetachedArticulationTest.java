// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original asymmetric strokes. No font, model or score is needed. */
public class DetachedArticulationTest {
    private static final int W = 180, H = 150, X = 90, Y = 75, G = 10;
    private static final NoteArticulationDetector.Anchor HEAD =
            new NoteArticulationDetector.Anchor(X, Y, G, 0, null, 55, 95, 0, 2);
    private static final ScoreNoteEvent NOTE =
            new ScoreNoteEvent(0, .5f, 4, 0, 2, .5f, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);

    private static byte[] paper() {
        var image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        return image;
    }

    private static void sign(byte[] ink, int side, boolean accent) {
        int y = Y + side * 34;
        int length = accent ? 14 : 10;
        for (int i = 0; i <= length; i++) {
            int delta = Math.round(5f * i / length);
            int x = accent ? X + 7 - i : X;
            int row = accent ? y : y + side * (5 - i);
            for (int d : new int[]{delta, -delta, Math.min(0, 1 - delta)}) {
                if (accent) ink[(row + d) * W + x] = 0;
                else ink[row * W + x + d] = 0;
            }
        }
    }

    private static int read(byte[] prepared, byte[] raw) {
        var notes = new ArrayList<>(List.of(NOTE));
        NoteArticulationDetector.recoverShaftMarks(notes, List.of(HEAD), prepared, raw, W, H);
        return notes.get(0).articulations();
    }

    @Test public void detachedAccentSharesOnlyOnePrintedShaft() {
        var top = NOTE.withStemDirection(-1);
        var lower = new ScoreNoteEvent(0, .5f, 2, 0, 2, (Y + G) / (float) H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
        var bottom = new NoteArticulationDetector.Anchor(X, Y + G, G, 0, null, 55, 95, 0, 2);
        var ink = paper();
        sign(ink, -1, true);
        var noShaft = ink.clone();
        for (int y = Y; y <= Y + 4 * G; y++) ink[y * W + X - 6] = 0;
        var pair = new ArrayList<>(List.of(top, lower));
        DetachedArticulation.recover(pair, List.of(HEAD, bottom), ink, ink.clone(), W, H);
        for (var note : pair) assertEquals(NoteArticulation.ACCENT, note.articulations());

        for (var other : List.of(lower.withStemDirection(1), lower.withStemDirection(0),
                lower.withIncomingTie(0), lower.withBeamAndStem(1, -1),
                lower.withArticulations(NoteArticulation.TENUTO))) {
            var separate = new ArrayList<>(List.of(top, other));
            DetachedArticulation.recover(separate, List.of(HEAD, bottom), ink, ink.clone(), W, H);
            assertEquals(NoteArticulation.ACCENT, separate.get(0).articulations());
            assertSame(other, separate.get(1));
        }
        for (boolean raw : new boolean[]{false, true}) {
            var separate = new ArrayList<>(List.of(top, lower));
            DetachedArticulation.recover(separate, List.of(HEAD, bottom),
                    raw ? ink : noShaft, raw ? noShaft : ink, W, H);
            assertSame(lower, separate.get(1));
        }
        var next = new NoteArticulationDetector.Anchor(X, Y + G, G, 1, null, 70, 110, 1, 2);
        var otherStaff = new ArrayList<>(List.of(top, lower));
        DetachedArticulation.recover(otherStaff, List.of(HEAD, next), ink, ink.clone(), W, H);
        assertSame(lower, otherStaff.get(1));
    }

    @Test public void aRereadMayResolveOneAdditionalAccentHeadOnlyOnItsOriginalShaft() {
        var kept = NOTE.withBeamAndStem(1, -1).withArticulations(NoteArticulation.ACCENT);
        var extra = new ScoreNoteEvent(0, .5f, 2, 0, 2, (Y + G) / (float) H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withBeamAndStem(1, -1)
                .withArticulations(NoteArticulation.ACCENT);
        var pair = List.of(kept, extra);
        var ink = paper();
        sign(ink, -1, true);
        int[] matched = {1, 0};
        float[] xs = {.5f, .5f};
        var frame = new StaffGeometryReview.Pair(95f / H, 135f / H, G / (float) H, G / (float) W, 90, W, ink);
        assertFalse(RecognitionReview.sharedChordAccent(pair, matched, xs, frame, ink, W, H));
        for (int y = Y; y <= Y + 4 * G; y++) ink[y * W + X - 6] = 0;
        assertFalse(RecognitionReview.sharedChordAccent(pair, matched, xs, frame, ink, W, H));
        // Draw an isolated curved eighth flag reaching from the shaft tip to the lower head.
        for (int j = 0; j < 30; j++) {
            int x = X - 6 + Math.round(12 * (float) Math.sin(j * .061));
            for (int w = -1; w <= 1; w++) ink[(Y + 4 * G - j) * W + x + w] = 0;
        }
        assertTrue(RecognitionReview.sharedChordAccent(pair, matched, xs, frame, ink, W, H));
        assertFalse(RecognitionReview.sharedChordAccent(pair, new int[]{0, 1}, xs, frame, ink, W, H));
        assertFalse(RecognitionReview.sharedChordAccent(pair, new int[]{0, 0}, xs, frame, ink, W, H));
        assertFalse(RecognitionReview.sharedChordAccent(pair, matched, new float[]{.5f, .54f}, frame, ink, W, H));
        for (var other : List.of(extra.withStemDirection(1), extra.withStemDirection(0),
                extra.withIncomingTie(0), extra.withBeamAndStem(2, -1),
                extra.withArticulations(NoteArticulation.MARCATO)))
            assertFalse(RecognitionReview.sharedChordAccent(List.of(kept, other), matched, xs, frame, ink, W, H));
        assertFalse(RecognitionReview.sharedChordAccent(List.of(kept, extra, NOTE),
                new int[]{1, 0, 2}, new float[]{.5f, .5f, .5f}, frame, ink, W, H));
        var joined = ink.clone();
        sign(joined, 1, true);
        assertFalse(RecognitionReview.sharedChordAccent(pair, matched, xs, frame, joined, W, H));
        // Keep the second angle clear of the descending stem.
        var lower = paper();
        sign(lower, 1, true);
        for (int i = 0; i < lower.length - 13 * W; i++)
            if (lower[i] == 0) ink[i + 13 * W] = 0;
        assertFalse(RecognitionReview.sharedChordAccent(pair, matched, xs, frame, ink, W, H));
    }

    @Test public void openAnglesFollowThePrintedSide() {
        for (int side : new int[]{-1, 1}) {
            for (boolean accent : new boolean[]{true, false}) {
                byte[] ink = paper();
                sign(ink, side, accent);
                assertEquals(accent ? NoteArticulation.ACCENT : NoteArticulation.MARCATO,
                        read(ink, ink.clone()));
                assertEquals(accent ? NoteArticulation.ACCENT : NoteArticulation.MARCATO,
                        read(ink, ink));
                assertEquals(0, read(ink, paper()));
                assertEquals(0, read(paper(), ink));
            }
        }
    }

    @Test public void aBowInvertedCaretAndFilledWedgeDoNotQualify() {
        var ink = paper();
        sign(ink, -1, false);
        for (int j = 0; j < 5; j++) {
            for (int x = X - 5; x <= X + 5; x++) {
                int a = (36 + j) * W + x, b = (46 - j) * W + x;
                byte tmp = ink[a];
                ink[a] = ink[b];
                ink[b] = tmp;
            }
        }
        assertEquals(0, read(ink, ink.clone()));
        assertEquals(0, read(ink, ink));
        var filled = paper();
        sign(filled, -1, false);
        var open = filled.clone();
        for (int j = 0; j <= 10; j++) {
            int pos = (36 + j) * W + X;
            Arrays.fill(filled, pos - j / 2, pos + j / 2 + 1, (byte) 0);
        }
        assertEquals(0, read(filled, filled.clone()));
        assertEquals(0, read(filled, filled));
        assertEquals(0, read(open, filled));
    }

    @Test public void ambiguousAndExistingMarksArePreserved() {
        byte[] ink = paper();
        sign(ink, -1, true);
        var notes = new ArrayList<>(List.of(NOTE, NOTE));
        NoteArticulationDetector.recoverShaftMarks(notes, List.of(HEAD, HEAD), ink, ink.clone(), W, H);
        assertEquals(List.of(NOTE, NOTE), notes);
        var marked = NOTE.withArticulations(NoteArticulation.TENUTO);
        notes = new ArrayList<>(List.of(marked));
        NoteArticulationDetector.recoverShaftMarks(notes, List.of(HEAD), ink, ink.clone(), W, H);
        assertSame(marked, notes.get(0));
        sign(ink, 1, false);
        assertEquals(0, read(ink, ink.clone()));
        assertEquals(0, read(ink, ink));
    }

    @Test public void dotsNeedAnAttachedShaftAndWhitespaceInBothRasters() {
        var ink = paper();
        for (int y = 34; y <= 36; y++)
            for (int x = X + 5; x <= X + 7; x++) ink[y * W + x] = 0;
        var dot = ink.clone();
        assertEquals(0, read(ink, ink.clone()));
        assertEquals(0, read(ink, ink));
        for (int y = 41; y <= Y; y++) ink[y * W + X + 6] = 0;
        assertEquals(NoteArticulation.STACCATO, read(ink, ink.clone()));
        assertEquals(NoteArticulation.STACCATO, read(ink, ink));
        assertEquals(0, read(ink, dot));
        for (int y = 37; y < 41; y++) ink[y * W + X + 6] = 0;
        assertEquals(0, read(ink, ink.clone()));
        assertEquals(0, read(ink, ink));
    }
}
