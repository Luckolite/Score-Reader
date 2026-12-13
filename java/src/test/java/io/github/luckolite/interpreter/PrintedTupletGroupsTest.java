// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedTupletGroupsTest {
    private static final int W = 400, H = 240;
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, .2f, .8f));

    @Test public void outerHooksOwnTheEntireMixedGroup() throws Exception {
        var notes = List.of(note(80, 0), note(164, 1).withTupletRatio(3, 2),
                note(230, 0).withTupletRatio(3, 2), note(320, 1));
        var image = bracket(3);
        var result = PrintedTupletGroups.recover(notes, BARS, notes.size(), image, W, H);
        assertTrue(result.stream().allMatch(n -> n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2));
        assertEquals(2, result.stream().mapToDouble(ScoreNoteTiming::writtenDurationBeats).sum(), 1e-6);
        for (int y = 41; y <= 54; y++) image[y * W + 329] = (byte)255;
        assertSame(notes, PrintedTupletGroups.recover(notes, BARS, notes.size(), image, W, H));
        assertSame(notes, PrintedTupletGroups.recover(notes, BARS, notes.size(), bracket(5), W, H));
    }

    @Test public void aRestCanLeadThePair() throws Exception {
        var notes = List.of(note(320, 0), note(80, 1));
        var result = PrintedTupletGroups.recover(notes, BARS, 1, bracket(3), W, H);
        assertEquals(2.0 / 3, result.get(0).durationScale(), 1e-6);
        assertEquals(2.0 / 3, result.get(1).durationScale(), 1e-6);
    }

    @Test public void textOverQuartersCannotSupplyTheNumber() {
        var notes = List.of(note(80, 0), note(200, 0), note(320, 0)).stream()
                .map(n -> n.withTupletRatio(3, 2)).toList();
        var score = new ScorePageInterpretation(BARS, notes, 1,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        var direction = new PlayingTechniqueDetector.Word("softly, with expression", .16f, .22f, .86f, .34f);
        var numeral = new PlayingTechniqueDetector.Word("3", .48f, .20f, .52f, .30f);
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte)255);
        assertSame(score, PrintedQuarterTriplets.recover(
                score, List.of(direction, numeral), image, image, W, H));
        var result = PrintedQuarterTriplets.recover(score, List.of(direction), image, image, W, H);
        assertTrue(result.notes().stream().allMatch(n -> n.tupletDivisor() == 1));
    }

    @Test public void dottedEighthSeptupletRequiresTheNumber() throws Exception {
        var notes = java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> note(50 + i * 50, 1).withBeamDotsAndStem(1, 1, -1)).toList();
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte)255);
        assertSame(notes, PrintedTupletGroups.recover(notes, BARS, 7, image, W, H));
        var glyph = TupletConsensusFont.glyph(7, 22, 0, 0, 1);
        for (int i = 0; i < glyph.height(); i++)
            System.arraycopy(glyph.gray(), (glyph.top() + i) * 100 + glyph.left(),
                    image, (i + 149) * W + 200 - glyph.width() / 2, glyph.width());
        var result = PrintedTupletGroups.recover(notes, BARS, 7, image, W, H);
        assertTrue(result.stream().allMatch(n -> n.tupletDivisor() == 7 && n.tupletNormalNotes() == 4));
        assertEquals(3, result.stream().mapToDouble(ScoreNoteTiming::writtenDurationBeats).sum(), 1e-6);
    }

    @Test public void brokenTwoNeedsAnIndependentPrintedPair() {
        int width = CompoundDupletTest.W, height = CompoundDupletTest.H;
        var image = CompoundDupletTest.ink(true, true, false);
        System.arraycopy(image, 0, image, 250 * width, 250 * width);
        for (int y = 456; y <= 458; y++)
            Arrays.fill(image, y * width + 162, y * width + 175, (byte)255);
        for (int y = 459; y <= 461; y++)
            Arrays.fill(image, y * width + 172, y * width + 175, (byte)255);
        var notes = new java.util.ArrayList<>(CompoundDupletTest.notes());
        for (var n : CompoundDupletTest.notes())
            notes.add(new ScoreNoteEvent(1, n.positionInMeasure(), n.staffStep(), 0, 1, .7f,
                    false, n.augmentationDots(), n.beamCount(), 2, n.unbeamedDurationBeats(), 1)
                    .withStemDirection(-1));
        var bars = List.of(new MeasureRegion(0, 1, .05f, .37f), new MeasureRegion(0, 1, .55f, .87f));
        var result = TripletOnsetOwnership.neutralPrintedPairs(notes, bars, CompoundDupletTest.meter(),
                image, width, height, false);
        assertEquals(2, result.get(3).tupletDivisor());
        assertEquals(3, result.get(4).tupletNormalNotes());
        Arrays.fill(image, 0, 250 * width, (byte)255);
        assertEquals(notes, TripletOnsetOwnership.neutralPrintedPairs(notes, bars, CompoundDupletTest.meter(),
                image, width, height, false));
    }

    private static ScoreNoteEvent note(int x, int beams) {
        return new ScoreNoteEvent(0, x / (float)W, 8, 0, 1, .4f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(-1);
    }

    private static byte[] bracket(int digit) throws Exception {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte)255);
        var glyph = TupletConsensusFont.glyph(digit, 22, 0, 0, 1);
        int x = 200 - glyph.width() / 2;
        for (int i = 0; i < glyph.height(); i++)
            System.arraycopy(glyph.gray(), (glyph.top() + i) * 100 + glyph.left(),
                    image, (i + 29) * W + x, glyph.width());
        Arrays.fill(image, 40 * W + 71, 40 * W + 183, (byte)0);
        Arrays.fill(image, 40 * W + 217, 40 * W + 330, (byte)0);
        for (int y = 41; y <= 54; y++) image[y * W + 71] = image[y * W + 329] = 0;
        return image;
    }
}
