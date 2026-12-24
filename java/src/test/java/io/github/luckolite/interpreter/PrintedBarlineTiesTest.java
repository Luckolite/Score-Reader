// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedBarlineTiesTest {
    private static final int W = 400, H = 240;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(0, .495f, 0, 1), new MeasureRegion(.505f, 1, 0, 1));
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 1));

    private static ScoreNoteEvent note(int m, int step, int marks) {
        return note(m, step, marks, m == 0 ? 130f / 198 : 68f / 198);
    }

    private static ScoreNoteEvent note(int m, int step, int marks, float x) {
        return new ScoreNoteEvent(m, x, step, 0, 1,
                (160 - step * 10f) / H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                1, 1, 0, marks, 30, false, 0, false, 0, 0, 1, -1);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes,
            List<ScoreKeyChange> keys, List<ScoreRestEvent> rests) {
        return new ScorePageInterpretation(BARS, notes, 0, keys, List.of(), List.of(), rests);
    }

    private static byte[] ink(int side) {
        var p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        for (int y = 80; y <= 160; y += 20) Arrays.fill(p, y * W, (y + 1) * W, (byte) 32);
        for (int y = 80; y <= 160; y++) p[y * W + 200] = 0;
        if (side != 0) for (int x = 141; x <= 259; x++) {
            float t = (x - 130) / 140f;
            int y = Math.round(120 + side * 20 * (.47f + 1.04f * 4 * t * (1 - t)));
            for (int j = -1; j <= 1; j++) p[(y+j) * W + x] = 0;
        }
        return p;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation input, byte[] a, byte[] b) {
        return PrintedBarlineTies.apply(input, a, b, W, H, STAFFS);
    }

    @Test public void chordMemberNeedsItsOwnReturningStrokeAndAnIndependentTiedNeighbor() {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(184, 224, 10, 1, 2));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{34, 166}) for (int step : new int[]{8, 6}) {
            notes.add(new ScoreNoteEvent(0, x / 198f, step, 0, 2, (160 - step * 10f) / H,
                    x == 166 && step == 8, 0, x == 166 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    x == 166 ? 0 : 1).withClef(30).withStemDirection(1));
        }
        var score = score(notes, List.of(), List.of());
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x = 58; x <= 150; x++) {
            float t = (x - 58) / 92f;
            int y = Math.round(100 + 20 * (.18f + .58f * 4 * t * (1 - t)));
            for (int row = y - 1; row <= y + 1; row++) ink[row * W + x] = 0;
        }
        var linked = PrintedBarlineTies.apply(score, ink, ink.clone(), W, H, staffs);
        assertTrue(linked.notes().get(3).tiedFromPrevious());
        assertEquals(notes.subList(0, 3), linked.notes().subList(0, 3));
        assertSame(linked, PrintedBarlineTies.apply(linked, ink, ink.clone(), W, H, staffs));
        var rule = new byte[W * H];
        Arrays.fill(rule, (byte) 255);
        Arrays.fill(rule, 115 * W, 116 * W, (byte) 0);
        assertSame(score, PrintedBarlineTies.apply(score, ink, rule, W, H, staffs));
        assertSame(score, PrintedBarlineTies.apply(score, rule, rule.clone(), W, H, staffs));
        var single = score(List.of(notes.get(1), notes.get(3)), List.of(), List.of());
        assertSame(single, PrintedBarlineTies.apply(single, ink, ink.clone(), W, H, staffs));
    }

    @Test public void followsReturningInkOnEitherSideAcrossABarline() {
        var score = score(List.of(note(0, 4, 0), note(1, 4, 0)), List.of(), List.of());
        for (int side : new int[] {-1, 1}) {
            var p = ink(side);
            var out = apply(score, p, p.clone());
            assertFalse(out.notes().get(0).tiedFromPrevious());
            assertTrue(out.notes().get(1).tiedFromPrevious());
            assertSame(out, apply(out, p, p.clone()));
        }
    }

    @Test public void rejectsRulesMissingSourceAndSinglePlaneArtifacts() {
        var score = score(List.of(note(0, 4, 0), note(1, 4, 0)), List.of(), List.of());
        var p = ink(1);
        assertSame(score, apply(score, p, p));
        assertSame(score, apply(score, p, ink(0)));
        assertSame(score, apply(score, ink(0), ink(0)));
        assertSame(score, apply(score, p, ink(-1)));
    }

    @Test public void carriesAnAlterationAcrossTheArcAndOnlyThroughExistingTies() {
        for (int sign : new int[]{-1, 0, 1}) {
            var first = note(0, 4, 0).withWrittenAccidental(sign);
            var next = note(1, 4, 0);
            var continuation = note(1, 4, 0, .58f).withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
            var attack = note(1, 4, 0, .85f);
            var input = score(List.of(first, next, continuation, attack), List.of(), List.of());
            var out = apply(input, ink(-1), ink(-1));
            for (int i : List.of(1, 2)) {
                assertTrue(out.notes().get(i).tiedFromPrevious());
                assertEquals(sign, out.notes().get(i).writtenAccidental());
            }
            assertSame(attack, out.notes().get(3));
            assertSame(input, apply(input, ink(0), ink(0)));
            assertSame(input, apply(input, ink(1), ink(0)));
        }
    }

    @Test public void rejectsConflictingOrDetachedAlterations() {
        var sharp = note(0, 4, 0).withWrittenAccidental(1);
        var opening = note(1, 4, 0);
        var earlier = note(0, 4, 0, .2f).withWrittenAccidental(-1);
        for (var notes : List.of(List.of(earlier, sharp, opening),
                List.of(earlier, note(0, 4, 0), opening),
                List.of(sharp, opening.withWrittenAccidental(0)),
                List.of(sharp, opening.withWrittenAccidental(1)),
                List.of(sharp, note(1, 4, NoteArticulation.STACCATO)),
                List.of(sharp, sharp, opening), List.of(sharp, opening, opening))) {
            var example = score(notes, List.of(), List.of());
            assertSame(example, apply(example, ink(-1), ink(-1)));
        }
    }

    @Test public void preservesReattacksAmbiguousChordsAndChangesOfKey() {
        var first = note(0, 4, 0);
        var next = note(1, 4, 0);
        var pair = List.of(first, next);
        for (var example : List.of(
                score(pair, List.of(new ScoreKeyChange(1, 1)), List.of()),
                score(pair, List.of(), List.of(new ScoreRestEvent(0, .9f, .5f, .03f, 0, 1, .5))),
                score(List.of(first, note(0, 5, 0, .90f), next), List.of(), List.of()),
                score(List.of(first, first, next), List.of(), List.of()),
                score(List.of(first, next, next), List.of(), List.of()),
                score(List.of(first, note(1, 5, 0)), List.of(), List.of()),
                score(List.of(first, note(1, 4, NoteArticulation.STACCATO)), List.of(), List.of())))
            assertSame(example, apply(example, ink(1), ink(1)));
    }
}
