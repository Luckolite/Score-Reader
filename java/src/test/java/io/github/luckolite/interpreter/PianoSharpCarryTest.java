// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PianoSharpCarryTest {
    private static final int W = 420, H = 400;
    private final byte[] ink = new byte[W * H];

    private ScoreNoteEvent head(int measure, int x, int step) {
        return new ScoreNoteEvent(measure, (float) x / W, step, 0, 2, (190 - 10 * step) / (float) H,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30, false,
                0, false, 0, 0, 1).withStemDirection(-1);
    }

    private void sharp(int x, int y) {
        Arrays.fill(ink, (byte) 240);
        for (int dx = -9; dx <= 9; dx++)
            for (int side = -1; side <= 1; side += 2) {
                int cy = y + side * 10 - Math.round(dx * .7f);
                for (int row = cy - 3; row <= cy + 3; row++) ink[row * W + x + dx] = 30;
            }
        for (int row = y - 26; row <= y + 26; row++)
            for (int side = -1; side <= 1; side += 2)
                Arrays.fill(ink, row * W + x + side * 5 - 1, row * W + x + side * 5 + 2, (byte) 80);
    }

    private ScorePageInterpretation score(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1), new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of());
    }

    @Test public void followsWrittenPitchThroughOctaveBracketButStopsAtNaturalAndBarline() {
        var a = head(0, 110, 6);
        var b = head(0, 170, 6);
        var c = head(0, 230, 6).withWrittenAccidental(0);
        var original = score(List.of(a.withOctaveShift(1), b, c, head(0, 290, 6), head(1, 90, 6)));
        sharp(85, 130);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var result = PianoSharpCarry.apply(original, new byte[ink.length], ink, ink.clone(), W, H, marks::add);
        assertEquals(List.of(1, 1, 0, 2, 2), result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
        assertEquals(1, marks.size());
        assertEquals(1, result.notes().get(0).octaveShift());
    }

    @Test public void rejectsAnIncompleteOrSinglePlaneSharp() {
        sharp(85, 130);
        var original = score(List.of(head(0, 110, 6), head(0, 170, 6)));
        var partial = ink.clone();
        Arrays.fill(partial, W * 109, W * 129, (byte) 240);
        for (var plane : List.of(partial, new byte[ink.length]))
            assertSame(original, PianoSharpCarry.apply(original, new byte[ink.length], plane, ink, W, H,
                    mark -> fail("An unproved mark must not be attached")));
    }

    @Test public void transfersSharpOffTheLowerSecondAndRepairsBothRepeats() {
        sharp(85, 180);
        var lower = head(0, 110, 0).withBeamAndStem(0, 1, 1).withWrittenAccidental(1);
        var upper = head(0, 110, 1).withBeamAndStem(0, -1, 1);
        var original = score(List.of(lower, upper, head(0, 190, 0).withWrittenAccidental(1), head(0, 260, 1)));
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var fixed = PianoSharpCarry.apply(original, new byte[ink.length], ink, ink.clone(), W, H, marks::add);
        assertEquals(List.of(2, 1, 2, 1), fixed.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
        assertEquals(1, marks.size());
    }

    @Test public void parallelStemsCrossingThinRulesDoNotMakeASharp() {
        var original = score(List.of(head(0, 110, 6), head(0, 170, 6)));
        sharp(82, 130);
        for (int row = 104; row <= 156; row++)
            Arrays.fill(ink, row * W + 79, row * W + 86, (byte) (row == 120 || row == 140 ? 50 : 240));
        assertSame(original, PianoSharpCarry.apply(original, new byte[ink.length], ink,
                ink.clone(), W, H, mark -> fail("Missing crossbar centres")));
    }

    @Test public void oneStemCannotProveBothSidesOfASharp() {
        var original = score(List.of(head(0, 110, 6), head(0, 170, 6)));
        for (int side : new int[] {-1, 1}) {
            sharp(82, 130);
            for (int row = 104; row <= 156; row++) {
                if (row >= 115 && row <= 145) continue;
                int x = 82 + 5 * side;
                Arrays.fill(ink, row * W + x - 2, row * W + x + 3, (byte) 240);
            }
            assertSame(original, PianoSharpCarry.apply(original, new byte[ink.length], ink,
                    ink.clone(), W, H, mark -> fail("Both ends belong to one stem")));
        }
    }

    @Test public void bothSharpSpinesCannotStopOnTheSameSideOfTheNote() {
        var pitch = head(0, 110, 6);
        var repeat = head(0, 170, 6);
        for (int side : new int[]{-1, 1}) {
            var neighbor = head(0, 110, 6 + side * 2).withWrittenAccidental(side > 0 ? 0 : 1);
            var original = score(List.of(pitch, neighbor, repeat));
            sharp(82, 130);
            byte[] clipped = ink.clone();
            for (int row = 17; row <= 28; row++) {
                int start = (130 + side * row) * W + 70;
                Arrays.fill(clipped, start, start + 25, (byte)240);
            }
            var result = PianoSharpCarry.apply(original, new byte[ink.length], clipped, ink,
                    W, H, mark -> fail("One-sided sharp must not be printed or carried"));
            assertSame(original, result);
            var intact = PianoSharpCarry.apply(original, new byte[ink.length], ink, ink.clone(),
                    W, H, mark -> {});
            assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, intact.notes().get(0).writtenAccidental());
            assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, intact.notes().get(2).writtenAccidental());
        }
    }

    @Test public void rejectsNearHeadStemWithAnEmptyOuterSpine() {
        sharp(93, 130);
        var original = score(List.of(head(0, 110, 6), head(0, 170, 6)));
        var broken = ink.clone();
        for (int row = 126; row <= 134; row++)
            Arrays.fill(broken, W * row + 80, W * row + 94, (byte) 240);
        assertSame(original, PianoSharpCarry.apply(original, new byte[ink.length], broken, broken.clone(),
                W, H, mark -> fail("One chord stem cannot prove both sharp spines")));
        var result = PianoSharpCarry.apply(original, new byte[ink.length], ink, ink.clone(), W, H, mark -> {});
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, result.notes().get(0).writtenAccidental());
    }

    @Test public void staggeredOctaveRequiresBothPrintedSigns() {
        var low = head(0, 200, 6).withBeamCount(0).withWrittenAccidental(-1);
        var high = head(0, 200, 13).withBeamCount(0).withWrittenAccidental(1);
        var original = score(List.of(low, high));
        sharp(158, 60);
        var labels = new byte[ink.length];
        Arrays.fill(labels, (byte) OmrMeasurePostProcessor.CLEF_OR_KEY);
        var one = PianoSharpCarry.apply(original, labels, ink, ink.clone(), W, H, m -> {});
        assertEquals(-1, one.notes().get(0).writtenAccidental());
        byte[] upper = ink.clone();
        sharp(181, 130);
        System.arraycopy(upper, 0, ink, 0, 95 * W);
        var both = PianoSharpCarry.apply(original, labels, ink, ink.clone(), W, H, m -> {});
        assertEquals(1, both.notes().get(0).writtenAccidental());
        assertEquals(-1, PianoSharpCarry.apply(original, labels, upper, ink, W, H, m -> {})
                .notes().get(0).writtenAccidental());
        var beamed = score(List.of(low.withBeamCount(2), high.withBeamCount(2)));
        assertEquals(-1, PianoSharpCarry.apply(beamed, labels, ink, ink.clone(), W, H, m -> {})
                .notes().get(0).writtenAccidental());
    }

    @Test public void beamedLedgerCrossNeedsSymbolSupportAndBothRasters() {
        var note = new ScoreNoteEvent(0, 120f / W, 12, 1, 2, 160f / H, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 18, false, 0, false, 0, 0, 1)
                .withStemDirection(-1);
        var original = score(List.of(note));
        Arrays.fill(ink, (byte) 255);
        var blank = ink.clone();
        byte[] labels = new byte[W * H];
        for (int y = -9; y <= 9; y++)
            for (int x = -9; x <= 9; x++)
                if (Math.abs(Math.abs(y) - Math.abs(x)) <= 3) {
                    int at = (160 + y) * W + 95 + x;
                    ink[at] = 0;
                    labels[at] = OmrMeasurePostProcessor.SYMBOL;
                }
        var both = PianoSharpCarry.apply(original, labels, ink, ink.clone(), W, H, m -> {});
        assertEquals(ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP, both.notes().get(0).writtenAccidental());
        assertSame(original, PianoSharpCarry.apply(original, labels, blank, ink, W, H, m -> {}));
        assertSame(original, PianoSharpCarry.apply(original, new byte[W * H], ink, ink.clone(), W, H, m -> {}));
    }

    @Test public void staffRuleAtTheWaistRequiresSeparateArmEvidence() {
        var note = new ScoreNoteEvent(0, 140f / W, 6, 1, 2, 180f / H, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0, 18, false, 0, false, 0, 0, 1)
                .withStemDirection(1);
        var original = score(List.of(note));
        Arrays.fill(ink, (byte) 255);
        byte[] labels = new byte[W * H];
        for (int y = -9; y <= 9; y++)
            for (int x = -9; x <= 9; x++)
                if (Math.abs(Math.abs(y) - Math.abs(x)) <= 3) {
                    int at = (180 + y) * W + 105 + x;
                    ink[at] = 0;
                    if (y != 0) labels[at] = OmrMeasurePostProcessor.SYMBOL;
                }
        var both = PianoSharpCarry.apply(original, labels, ink, ink.clone(), W, H, m -> {});
        assertEquals(ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP, both.notes().get(0).writtenAccidental());
        Arrays.fill(labels, 0, 180 * W, (byte) 0);
        assertSame(original, PianoSharpCarry.apply(original, labels, ink, ink.clone(), W, H, m -> {}));
    }

    @Test public void displacedSecondMovesSharpColumnButNotItsOwner() {
        var offset = head(0, 72, 4).withBeamAndStem(0, 0, 1);
        var low = head(0, 100, 0).withBeamAndStem(0, -1, 1);
        var high = head(0, 100, 5).withBeamAndStem(0, -1, 1);
        var repeat = head(0, 230, 0).withBeamAndStem(0, -1, 1);
        var peer = head(0, 218, 4).withBeamAndStem(0, -1, 1);
        var chord = score(List.of(offset, low, high, peer, repeat));
        sharp(42, 190);
        var labels = new byte[ink.length];
        for (int row = 155; row < 225; row++)
            Arrays.fill(labels, row * W + 30, row * W + 57, (byte) OmrMeasurePostProcessor.CLEF_OR_KEY);
        var result = PianoSharpCarry.apply(chord, labels, ink, ink.clone(), W, H, m -> {});
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, result.notes().get(1).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, result.notes().get(4).writtenAccidental());
        assertEquals(high, result.notes().get(2));
        assertEquals(offset, result.notes().get(0));
        var plain = score(List.of(low, high, peer, repeat));
        assertSame(plain, PianoSharpCarry.apply(plain, labels, ink, ink.clone(), W, H, m -> {}));
        var blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        assertSame(chord, PianoSharpCarry.apply(chord, labels, blank, ink, W, H, m -> {}));
    }

    @Test public void aThirdReturnNeedsBothImagesAndLeavesAnIndependentSharpAlone() {
        var prior = head(0, 100, 0).withStemDirection(1);
        var next = head(0, 167, 3);
        var notes = List.of(prior, next);
        sharp(144, 160);
        for (int y = 110; y <= 190; y++) ink[y * W + 111] = 20;
        for (int x = 112; x <= 129; x++) {
            for (int d : new int[]{5, 21, 37}) {
                int y = 110 + x - 111 + d;
                for (int row = y - 2; row <= y + 2; row++) ink[row * W + x] = 20;
            }
        }
        var bar = new MeasureRegion(0, 1, 0, 1);
        byte[] clear = new byte[ink.length];
        Arrays.fill(clear, (byte) 255);
        assertEquals(-1, PianoSharpCarry.precedingFlag(notes, next, bar, ink, clear, W, H, 167, 160, 20));
        assertEquals(131, PianoSharpCarry.precedingFlag(notes, next, bar, ink, ink.clone(), W, H, 167, 160, 20));
        var actual = PianoSharpCarry.apply(score(notes), new byte[ink.length], ink, ink.clone(), W, H, p -> {});
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, actual.notes().get(1).writtenAccidental());
    }
}
