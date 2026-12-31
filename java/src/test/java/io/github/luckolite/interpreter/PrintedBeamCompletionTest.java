// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class PrintedBeamCompletionTest {
    private static final int WIDTH = 240;
    private static final int HEIGHT = 180;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(49, 113, 16, 0, 1));

    @Test
    public void appendsTheOpticallyConnectedFourthColumn() {
        var score = incompleteQuartet();
        var ink = raster();
        var result = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT, STAFFS);
        assertEquals(List.of(3, 3, 3), result.beamSource().groups().get(0).bridges());
        assertEquals(score, result.withBeamSource(score.beamSource()));
    }

    @Test
    public void needsTheFinalRailInBothRasters() {
        var score = incompleteQuartet();
        var intact = raster();
        var erased = intact.clone();
        fill(erased, 163, 181, 24, 47, 255);
        assertSame(score, PrintedBeamCompletion.apply(score, intact, erased, WIDTH, HEIGHT, STAFFS));
        assertSame(score, PrintedBeamCompletion.apply(score, erased, intact, WIDTH, HEIGHT, STAFFS));
    }

    @Test
    public void singlePrintedRailExtendsTheDoubleBeamAcrossTwoEighths() {
        var score = mixedTriplet();
        var ink = raster();
        fill(ink, headX(1) + 11, headX(3) + 10, 40, 46, 255);
        for (int i = 2; i < 4; i++)
            fill(ink, headX(i) + 8, headX(i) + 10, 28, headY(i), 0);
        var result = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT, STAFFS);
        assertEquals(List.of(3, 1, 1), result.beamSource().groups().get(0).bridges());
        assertEquals(score, result.withBeamSource(score.beamSource()));

        var erased = ink.clone();
        fill(erased, 109, 128, 25, 33, 255);
        assertSame(score, PrintedBeamCompletion.apply(score, ink, erased, WIDTH, HEIGHT, STAFFS));
    }

    @Test public void filledChordHeadRequiresSharedShaftAndThickPrintedEighthRail() {
        var score = filledChord();
        byte[] intact = filledChordRaster(true, false);
        var recovered = PrintedBeamCompletion.apply(score, intact, intact.clone(), WIDTH, HEIGHT, STAFFS);
        assertEquals(1, recovered.notes().get(0).beamCount());
        assertEquals(0f, recovered.notes().get(0).unbeamedDurationBeats(), 0f);
        byte[] hollow = filledChordRaster(true, true);
        var rejected = PrintedBeamCompletion.apply(score, intact, hollow, WIDTH, HEIGHT, STAFFS);
        assertEquals(2f, rejected.notes().get(0).unbeamedDurationBeats(), 0f);
        byte[] thin = filledChordRaster(false, false);
        assertEquals(0, PrintedBeamCompletion.apply(score, thin, thin.clone(), WIDTH, HEIGHT, STAFFS)
                .notes().get(0).beamCount());
    }

    private static ScorePageInterpretation filledChord() {
        var bar = new MeasureRegion(15f / WIDTH, 232f / WIDTH, 16f / HEIGHT, 147f / HEIGHT);
        var notes = List.of(filledHead(39, 75, 0, 2), filledHead(39, 103, 1, 0), filledHead(90, 96, 1, 0));
        return new ScorePageInterpretation(List.of(bar), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
    }

    private static ScoreNoteEvent filledHead(int x, int y, int beams, float duration) {
        return new ScoreNoteEvent(0, (x - 15f) / 217, (113 - y) / 8, 0, 1, y / (float) HEIGHT,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(1);
    }

    private static byte[] filledChordRaster(boolean thick, boolean hollow) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = thick ? 28 : 31; y <= (thick ? 35 : 31); y++)
            for (int x = 47; x <= 98; x++) ink[y * WIDTH + x] = 0;
        for (int[] head : new int[][] {{39, 75}, {39, 103}, {90, 96}}) {
            for (int dy = -10; dy <= 10; dy++) for (int dx = -12; dx <= 12; dx++) {
                double ellipse = dx * dx / 121. + (dy + .4 * dx) * (dy + .4 * dx) / 41.;
                if (ellipse <= 1 && (!hollow || head[1] != 75 || ellipse >= .65))
                    ink[(head[1] + dy) * WIDTH + head[0] + dx] = 0;
            }
            for (int y = 31; y <= head[1]; y++) ink[y * WIDTH + head[0] + 8] = 0;
        }
        return ink;
    }

    private static ScorePageInterpretation mixedTriplet() {
        var base = incompleteQuartet();
        var notes = new ArrayList<ScoreNoteEvent>(base.notes());
        for (int index = 0; index < notes.size(); index++) {
            var note = notes.get(index).withTupletRatio(3, 2);
            if (index >= 2) note = note.withBeamAndStem(1, note.stemDirection(), 0);
            notes.set(index, note);
        }
        var source = base.beamSource();
        var first = source.groups().get(0).columns().subList(0, 2);
        var partial = new ScoreBeamSource(List.of(new ScoreBeamSource.Group(
                "first-two", first, List.of(3), List.of())), List.of(), source.noteOrigins());
        return new ScorePageInterpretation(base.measures(), notes).withBeamSource(partial);
    }

    private static ScorePageInterpretation incompleteQuartet() {
        var bar = new MeasureRegion(15f / WIDTH, 232f / WIDTH, 16f / HEIGHT, 147f / HEIGHT);
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < 4; i++) {
            int x = headX(i), y = headY(i);
            notes.add(new ScoreNoteEvent(0, (x - 15f) / 217, (113 - y) / 8, 0, 1, y / (float) HEIGHT,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            var owner = new ScoreBeamSource.Anchor(0, i);
            origins.add(Optional.of(owner));
            if (i < 3) columns.add(new ScoreBeamSource.Column(List.of(owner)));
        }
        var source = new ScoreBeamSource(List.of(new ScoreBeamSource.Group(
                "first-three", columns, List.of(3, 3), List.of())), List.of(), origins);
        return new ScorePageInterpretation(List.of(bar), notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(source);
    }

    private static int headX(int index) {
        return 39 + 51 * index;
    }

    private static int headY(int index) {
        return 103 - 7 * index;
    }

    private static byte[] raster() {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = 49; y <= 113; y += 16) fill(ink, 15, 231, y, y, 0);
        for (int i = 0; i < 4; i++) {
            int x = headX(i), y = headY(i);
            fill(ink, x - 7, x + 7, y - 4, y + 4, 0);
            fill(ink, x + 8, x + 10, 28, y, 0);
        }
        fill(ink, headX(0) + 8, headX(3) + 10, 26, 32, 0);
        fill(ink, headX(0) + 8, headX(3) + 10, 40, 46, 0);
        return ink;
    }

    private static void fill(byte[] raster, int left, int right, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(raster, y * WIDTH + left, y * WIDTH + right + 1, (byte) value);
    }

    private static final List<PlayingTechniqueDetector.Staff> PAIR = List.of(
            new PlayingTechniqueDetector.Staff(49, 113, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(209, 273, 16, 1, 2));

    private static ScorePageInterpretation interleaved(boolean chord, boolean reserved) {
        var bar = new MeasureRegion(15f / WIDTH, 232f / WIDTH, .02f, .97f);
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < 4; i++) {
            float x = (headX(i) - 15f) / 217;
            int y = headY(i);
            var upper = new ScoreNoteEvent(0, x, (113 - y) / 8, 0, 2, y / (2f * HEIGHT),
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
            notes.add(upper);
            if (chord && i == 1) notes.add(upper.withStaffStep(upper.staffStep() + 2));
            notes.add(new ScoreNoteEvent(0, x, 0, 1, 2, 273f / (2 * HEIGHT),
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
        }
        for (int i = 0; i < notes.size(); i++) origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        var detached = new ScoreBeamSource.Column(List.of(origins.get(2).get()));
        var source = new ScoreBeamSource(List.of(), reserved ? List.of(detached) : List.of(), origins);
        return new ScorePageInterpretation(List.of(bar), notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(source);
    }

    private static byte[] pairedRaster() {
        var ink = Arrays.copyOf(raster(), WIDTH * HEIGHT * 2);
        Arrays.fill(ink, WIDTH * HEIGHT, ink.length, (byte) 255);
        return ink;
    }

    @Test public void ensembleBridgeNeedsOneWrittenSixteenthRestAndAnUnbrokenRail() {
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        int height = HEIGHT * 3;
        for (int i = 0; i < 3; i++) {
            staffs.add(new PlayingTechniqueDetector.Staff(49 + HEIGHT * i, 113 + HEIGHT * i, 16, i, 3));
            notes.add(new ScoreNoteEvent(0, headX(i) / (float) WIDTH, (113 - headY(i)) / 8,
                    0, 3, headY(i) / (float) height, false, 0, i == 0 ? 1 : 2,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        }
        var source = new ScoreBeamSource(List.of(), List.of(), origins);
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var ink = Arrays.copyOf(raster(), WIDTH * height);
        Arrays.fill(ink, WIDTH * HEIGHT, ink.length, (byte) 255);
        fill(ink, headX(0) + 11, headX(1) + 7, 40, 46, 255);
        var duplet = notes.stream().map(n -> n.withTupletRatio(2, 3)).toList();
        var complete = new ScorePageInterpretation(measures, duplet).withBeamSource(source);
        var connected = PrintedBeamCompletion.apply(complete, ink, ink.clone(), WIDTH, height, staffs);
        assertEquals(List.of(1, 3), connected.beamSource().groups().get(0).bridges());
        var pair = new ScoreBeamSource(List.of(), List.of(), origins.subList(0, 2));
        var partial = new ScorePageInterpretation(measures, duplet.subList(0, 2)).withBeamSource(pair);
        assertSame(partial, PrintedBeamCompletion.apply(partial, ink, ink.clone(), WIDTH, height, staffs));

        notes.set(0, notes.get(0).withFollowingRest(.25f));
        var score = new ScorePageInterpretation(measures, notes.subList(0, 2)).withBeamSource(pair);
        assertSame(score, PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, height, staffs));
        var rest = new ScoreRestEvent(0, .27f, .15f, .04f, 0, 3, .25);
        var printed = score.withRests(List.of(rest));
        var fixed = PrintedBeamCompletion.apply(printed, ink, ink.clone(), WIDTH, height, staffs);
        assertEquals(List.of(1), fixed.beamSource().groups().get(0).bridges());
        // The same evidence may arrive after the initial completion pass.
        assertEquals(fixed, PrintedBeamCompletion.secondary(printed, ink, ink.clone(), WIDTH, height, staffs));
        assertSame(fixed, PrintedBeamCompletion.secondary(fixed, ink, ink.clone(), WIDTH, height, staffs));
        var erased = ink.clone();
        fill(erased, 60, 80, 24, 34, 255);
        assertSame(printed, PrintedBeamCompletion.apply(printed, ink, erased, WIDTH, height, staffs));
        assertSame(printed, PrintedBeamCompletion.secondary(printed, ink, erased, WIDTH, height, staffs));
        var doubled = score.withRests(List.of(rest, rest));
        assertSame(doubled, PrintedBeamCompletion.apply(doubled, ink, ink.clone(), WIDTH, height, staffs));
        assertSame(doubled, PrintedBeamCompletion.secondary(doubled, ink, ink.clone(), WIDTH, height, staffs));
    }

    @Test public void ensembleBeamsRequireOrderedStaffOwnersAndTwoVisibleRails() {
        int height = HEIGHT * 4;
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < 4; i++) {
            staffs.add(new PlayingTechniqueDetector.Staff(49 + HEIGHT * i, 113 + HEIGHT * i, 16, i, 4));
            notes.add(new ScoreNoteEvent(0, (headX(i) - 15f) / 217, (113 - headY(i)) / 8,
                    0, 4, headY(i) / (float) height, false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withStemDirection(1));
            origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(15f / WIDTH, 232f / WIDTH,
                .02f, .97f)), notes).withBeamSource(new ScoreBeamSource(List.of(), List.of(), origins));
        var ink = Arrays.copyOf(raster(), WIDTH * height);
        Arrays.fill(ink, WIDTH * HEIGHT, ink.length, (byte) 255);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, height, staffs);
        assertEquals(List.of(3, 3, 3), fixed.beamSource().groups().get(0).bridges());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        var group = fixed.beamSource().groups().get(0);
        var partial = new ScoreBeamSource.Group(group.id(), group.columns(), List.of(1, 3, 1), List.of());
        var undercount = score.withBeamSource(new ScoreBeamSource(List.of(partial), List.of(), origins));
        assertEquals(fixed, PrintedBeamCompletion.secondary(undercount, ink, ink.clone(), WIDTH, height, staffs));
        assertSame(undercount, PrintedBeamCompletion.secondary(undercount, ink, ink, WIDTH, height, staffs));
        assertSame(score, PrintedBeamCompletion.apply(score, ink, ink, WIDTH, height, staffs));
        var text = ink.clone();
        fill(text, 15, 231, 21, 47, 255);
        fill(text, 15, 231, 147, 151, 0);
        assertSame(score, PrintedBeamCompletion.apply(score, ink, text, WIDTH, height, staffs));
        var unrelated = new ArrayList<>(staffs);
        unrelated.set(3, new PlayingTechniqueDetector.Staff(589, 653, 16, 1, 2));
        assertSame(undercount, PrintedBeamCompletion.secondary(undercount, ink, ink.clone(), WIDTH, height, unrelated));
        assertSame(score, PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, height, unrelated));
        assertSame(score, PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, height,
                staffs.subList(0, 3)));
    }

    @Test public void sharedEighthSurvivesAChangeOfSystemSize() {
        var template = interleaved(false, false);
        var notes = new ArrayList<>(template.notes());
        var ink = pairedRaster();
        fill(ink, 16, 231, 26, 32, 255);
        for (int i = 0; i < 4; i++) {
            int x = headX(i), y = headY(i);
            var upper = notes.get(i * 2).withBeamAndStem(1, 1, 0);
            notes.set(i * 2, upper);
            notes.set(i * 2 + 1, new ScoreNoteEvent(0, upper.positionInMeasure(), upper.staffStep(), 0, 2,
                    upper.pageY(), false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(-1));
            fill(ink, x - 10, x - 8, y, y + 44, 0);
        }
        var origins = new ArrayList<>(template.beamSource().noteOrigins());
        var shared = notes.get(5);
        notes.add(new ScoreNoteEvent(0, shared.positionInMeasure(), shared.staffStep() - 4, 0, 2,
                (headY(2) + 32f) / (2 * HEIGHT), false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                .withStemDirection(-1));
        origins.add(Optional.of(new ScoreBeamSource.Anchor(0, 8)));
        int x = headX(2), y = headY(2) + 32;
        fill(ink, x - 7, x + 7, y - 4, y + 4, 0);
        fill(ink, x - 10, x - 8, y, y + 36, 0);
        var source = new ScoreBeamSource(List.of(), List.of(), origins);
        var score = new ScorePageInterpretation(template.measures(), notes).withBeamSource(source);
        var page = new ArrayList<>(PAIR);
        page.add(new PlayingTechniqueDetector.Staff(285, 349, 16, 0, 1));
        var fixed = PrintedBeamCompletion.secondary(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, page);
        assertEquals(score, fixed.withBeamSource(source));
        assertEquals(1, fixed.beamSource().groups().size());
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(1, 1, 1), group.bridges());
        for (int i = 0; i < 4; i++)
            assertEquals(List.of(new ScoreBeamSource.Anchor(0, 2 * i)), group.columns().get(i).members());
        var wide = ink.clone();
        fill(wide, 16, 231, 26, 39, 255);
        int second = headX(1);
        fill(wide, second + 8, second + 10, 47, headY(1), 255);
        fill(wide, second + 11, second + 12, 40, headY(1), 0);
        var competing = wide.clone();
        fill(competing, second + 5, second + 6, 40, headY(1), 0);
        assertEquals(fixed, PrintedBeamCompletion.secondary(score, wide, competing, WIDTH, 2 * HEIGHT, page));
        fill(competing, second + 11, second + 12, 47, headY(1), 255);
        org.junit.Assert.assertNotEquals(fixed,
                PrintedBeamCompletion.secondary(score, wide, competing, WIDTH, 2 * HEIGHT, page));
        var missing = ink.clone();
        for (int i = 0; i < 4; i++)
            fill(missing, headX(i) - 10, headX(i) - 8, headY(i), headY(i) + 70, 255);
        assertSame(score, PrintedBeamCompletion.secondary(score, ink, missing, WIDTH, 2 * HEIGHT, page));
        var malformed = List.of(PAIR.get(0), page.get(2), PAIR.get(1));
        assertSame(score, PrintedBeamCompletion.secondary(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, malformed));
        var blank = ink.clone();
        fill(blank, 20, 230, 18, 47, 255);
        assertSame(score, PrintedBeamCompletion.secondary(score, ink, blank, WIDTH, 2 * HEIGHT, page));
        assertSame(score, PrintedBeamCompletion.secondary(score, ink, ink, WIDTH, 2 * HEIGHT, page));
    }


    @Test public void opposingQuarterStemsDoNotOwnTheOtherVoicesDoubleBeam() {
        var template = interleaved(false, false);
        var notes = new ArrayList<>(template.notes());
        var ink = pairedRaster();
        for (int i = 0; i < 4; i++) {
            int x = headX(i);
            var upper = notes.get(i * 2);
            notes.set(i * 2 + 1, new ScoreNoteEvent(0, upper.positionInMeasure(), -2, 0, 2,
                    129f / (2 * HEIGHT), false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(-1));
            fill(ink, x - 7, x + 7, 125, 133, 0);
            fill(ink, x - 10, x - 8, 129, 173, 0);
        }
        var score = new ScorePageInterpretation(template.measures(), notes).withBeamSource(template.beamSource());
        var fixed = PrintedBeamCompletion.secondary(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR);
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        assertEquals(1, fixed.beamSource().groups().size());
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(3, 3, 3), group.bridges());
        for (int i = 0; i < 4; i++)
            assertEquals(List.of(new ScoreBeamSource.Anchor(0, 2 * i)), group.columns().get(i).members());
        var blank = ink.clone();
        fill(blank, 20, 230, 18, 47, 255);
        assertSame(score, PrintedBeamCompletion.secondary(score, ink, blank, WIDTH, 2 * HEIGHT, PAIR));
        for (int i = 1; i < notes.size(); i += 2) notes.set(i, notes.get(i).withStemDirection(1));
        var same = new ScorePageInterpretation(template.measures(), notes).withBeamSource(template.beamSource());
        assertSame(same, PrintedBeamCompletion.secondary(same, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
    }

    @Test public void followsThePrintedStaffAcrossInterleavedHands() {
        var score = interleaved(false, false);
        var ink = pairedRaster();
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR);
        assertEquals(1, fixed.beamSource().groups().size());
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(3, 3, 3), group.bridges());
        for (int i = 0; i < 4; i++)
            assertEquals(List.of(new ScoreBeamSource.Anchor(0, 2 * i)), group.columns().get(i).members());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        assertEquals(fixed, PrintedBeamCompletion.apply(fixed, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
    }

    @Test public void singleRasterRequiresAnEntireIsolatedEighthBeam() {
        var original = interleaved(false, false);
        var notes = new ArrayList<>(original.notes());
        for (int i = 0; i < notes.size(); i += 2)
            notes.set(i, notes.get(i).withBeamAndStem(1, 1));
        var score = new ScorePageInterpretation(original.measures(), notes)
                .withBeamSource(original.beamSource());
        var ink = pairedRaster();
        fill(ink, headX(0) + 8, headX(3) + 10, 40, 46, 255);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink, WIDTH, HEIGHT * 2, PAIR);
        assertEquals(1, fixed.beamSource().groups().size());
        assertEquals(List.of(1, 1, 1), fixed.beamSource().groups().get(0).bridges());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        assertSame(fixed, PrintedBeamCompletion.apply(fixed, ink, ink, WIDTH, HEIGHT * 2, PAIR));
        fill(ink, headX(3) + 10, headX(3) + 32, 26, 32, 0);
        assertSame(score, PrintedBeamCompletion.apply(score, ink, ink, WIDTH, HEIGHT * 2, PAIR));
    }

    @Test public void tallStemCanFinishAFragmentOnlyWithTwoContinuousShafts() {
        for (int flags : List.of(1, 2)) checkTallStem(flags);
    }

    private static void checkTallStem(int flags) {
        int mask = (1 << flags) - 1;
        var original = interleaved(false, false);
        var notes = new ArrayList<>(original.notes());
        var origins = original.beamSource().noteOrigins();
        var tail = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < notes.size(); i += 2) {
            notes.set(i, notes.get(i).withBeamAndStem(flags, 1));
            if (i > 0) tail.add(new ScoreBeamSource.Column(List.of(origins.get(i).get())));
        }
        var first = notes.get(0);
        int y = flags == 2 ? 145 : 129;
        if (flags == 2) {
            // An independent quarter occupies the space below the first bridge.
            notes.set(1, new ScoreNoteEvent(0, first.positionInMeasure() + 25f / 217, -2, 0, 2,
                    129f / (2 * HEIGHT), false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(-1));
        }
        notes.set(0, new ScoreNoteEvent(0, first.positionInMeasure(), flags == 2 ? -4 : -2, 0, 2, y / (2f * HEIGHT),
                false, 0, flags, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        var fragment = new ScoreBeamSource.Group("tail", tail, List.of(mask, mask), List.of());
        var score = new ScorePageInterpretation(original.measures(), notes)
                .withBeamSource(new ScoreBeamSource(List.of(fragment), List.of(), origins));
        var ink = pairedRaster();
        fill(ink, 0, WIDTH - 1, 0, 47, 255);
        fill(ink, headX(0) - 8, headX(0) + 10, 98, 107, 255);
        fill(ink, headX(0) - 7, headX(0) + 7, y - 4, y + 4, 0);
        if (flags == 2) {
            fill(ink, headX(0) + 18, headX(0) + 32, 125, 133, 0);
            fill(ink, headX(0) + 15, headX(0) + 17, 129, 176, 0);
        }
        for (int i = 0; i < 4; i++) fill(ink, headX(i) + 8, headX(i) + 10, 19, i == 0 ? y : 48, 0);
        fill(ink, headX(0) + 8, headX(3) + 10, 16, 22, 0);
        if (flags == 2) fill(ink, headX(0) + 8, headX(3) + 10, 29, 35, 0);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR);
        assertEquals(List.of(mask, mask, mask), fixed.beamSource().groups().get(0).bridges());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        // A nearby independent stroke must not extend the outer shaft.
        var crossing = ink.clone();
        fill(crossing, headX(0) + 6, headX(0) + 12, 4, 12, 0);
        assertEquals(fixed, PrintedBeamCompletion.apply(score, crossing, crossing.clone(), WIDTH, HEIGHT * 2, PAIR));
        if (flags == 2) {
            var missing = ink.clone();
            fill(missing, headX(0) + 13, headX(1) + 3, 28, 36, 255);
            assertEquals(score, PrintedBeamCompletion.apply(score, ink, missing, WIDTH, HEIGHT * 2, PAIR));
        }
        var broken = ink.clone();
        fill(broken, headX(0) + 7, headX(0) + 11, 40, 58, 255);
        assertEquals(score, PrintedBeamCompletion.apply(score, ink, broken, WIDTH, HEIGHT * 2, PAIR));
    }

    @Test public void chordOrDetachedOwnershipBreaksTheRun() {
        var ink = pairedRaster();
        for (var score : List.of(interleaved(true, false), interleaved(false, true))) {
            var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR);
            assertEquals(1, fixed.beamSource().groups().size());
            assertEquals(2, fixed.beamSource().groups().get(0).columns().size());
            assertEquals(score.beamSource().detachedColumns(), fixed.beamSource().detachedColumns());
        }
    }

    @Test public void rejectsMissingOrUnconfirmedRailsInEitherPlane() {
        var score = interleaved(false, false);
        var ink = pairedRaster();
        var blank = ink.clone();
        fill(blank, 0, WIDTH - 1, 0, 47, 255);
        assertEquals(score, PrintedBeamCompletion.apply(score, ink, blank, WIDTH, HEIGHT * 2, PAIR));
        assertEquals(score, PrintedBeamCompletion.apply(score, blank, ink, WIDTH, HEIGHT * 2, PAIR));
    }

    @Test public void tiledProjectionsMatchDirectInkAcrossStaffAndTileEdges() {
        int width = 205;
        byte[] ink = new byte[width * 64];
        new java.util.Random(413).nextBytes(ink);
        var budget = new FaintQuarterRestInk.Budget(20_000_000, 1_000_000);
        var rows = new PrintedBeamLocalFrame.Rows(ink, width, 16, budget);
        rows.prepare(5, 59, 5);
        for (int y = 5; y < 59; y++)
            for (int left : new int[]{0, 12, 63, 64, 135, 200}) {
                int count = 0;
                for (int x = left; x < width; x++)
                    if (PrintedBeamLocalFrame.thin(ink, width, x, y, 5, 16, budget)) count++;
                assertEquals(count, rows.count(left, width, y));
                assertEquals(count, rows.count(left, width, y));
            }
    }

    private static ScorePageInterpretation chordScore(boolean opposite) {
        var bar = new MeasureRegion(15f / WIDTH, 232f / WIDTH, .02f, .97f);
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int x : new int[]{55, 112, 165}) {
            for (int y : new int[]{65, 97}) {
                notes.add(new ScoreNoteEvent(0, (x - 15f) / 217, (113 - y) / 8, 0, 2,
                        y / (2f * HEIGHT), false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(opposite && y == 65 ? 1 : -1));
                origins.add(Optional.of(new ScoreBeamSource.Anchor(0, origins.size())));
            }
        }
        return new ScorePageInterpretation(List.of(bar), notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(new ScoreBeamSource(List.of(), List.of(), origins));
    }

    private static byte[] chordRaster() {
        var ink = new byte[WIDTH * HEIGHT * 2];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{55, 112, 165}) {
            for (int y : new int[]{65, 97}) fill(ink, x - 8, x + 8, y - 4, y + 4, 0);
            fill(ink, x - 9, x - 7, 65, 153, 0);
        }
        fill(ink, 46, 158, 145, 153, 0);
        return ink;
    }

    @Test public void requiresBothImagesToConnectCompleteChords() {
        var ink = chordRaster();
        var score = chordScore(false);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR);
        assertEquals(1, fixed.beamSource().groups().size());
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(1, 1), group.bridges());
        for (int i = 0; i < 3; i++)
            assertEquals(List.of(new ScoreBeamSource.Anchor(0, 2 * i),
                    new ScoreBeamSource.Anchor(0, 2 * i + 1)), group.columns().get(i).members());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        assertEquals(fixed, PrintedBeamCompletion.apply(fixed, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR));
        var thin = ink.clone();
        fill(thin, 46, 158, 145, 151, 255);
        assertEquals(score, PrintedBeamCompletion.apply(score, ink, thin, WIDTH, HEIGHT * 2, PAIR));
        assertEquals(score, PrintedBeamCompletion.apply(score, thin, ink, WIDTH, HEIGHT * 2, PAIR));
        var split = chordScore(true);
        assertEquals(split, PrintedBeamCompletion.apply(split, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR));
        assertEquals(split, PrintedBeamCompletion.secondary(split, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR));
    }


    @Test public void completeTripletRetainsEveryChordHeadAndRatio() {
        var ink = chordRaster();
        var base = chordScore(false);
        var triplets = base.notes().stream().map(n -> n.withTupletRatio(3, 2)).toList();
        var score = new ScorePageInterpretation(base.measures(), triplets).withBeamSource(base.beamSource());
        var result = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR);
        assertEquals(List.of(1, 1), result.beamSource().groups().get(0).bridges());
        assertEquals(score, result.withBeamSource(score.beamSource()));
        fill(ink, 126, 142, 145, 153, 255);
        assertEquals(score, PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, HEIGHT * 2, PAIR));
    }

    private static ScorePageInterpretation splitQuartet(boolean both) {
        var score = interleaved(false, false);
        var origins = score.beamSource().noteOrigins();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < 4; i++) columns.add(new ScoreBeamSource.Column(List.of(origins.get(i * 2).get())));
        var groups = new ArrayList<ScoreBeamSource.Group>();
        groups.add(new ScoreBeamSource.Group("left", columns.subList(0, 2), List.of(3), List.of()));
        if (both) groups.add(new ScoreBeamSource.Group("right", columns.subList(2, 4), List.of(3), List.of()));
        return score.withBeamSource(new ScoreBeamSource(groups, List.of(), origins));
    }

    @Test public void reunitesFragmentsWithoutStealingAnUnclaimedPair() {
        for (boolean both : List.of(true, false)) {
            var score = splitQuartet(both);
            var ink = pairedRaster();
            var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR);
            assertEquals(1, fixed.beamSource().groups().size());
            var group = fixed.beamSource().groups().get(0);
            assertEquals("left", group.id());
            assertEquals(List.of(3, 3, 3), group.bridges());
            assertEquals(score, fixed.withBeamSource(score.beamSource()));
            assertEquals(fixed, PrintedBeamCompletion.apply(fixed, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
        }
    }

    @Test public void splitGroupsNeedBothRailsInBothImages() {
        var score = splitQuartet(true);
        var ink = pairedRaster();
        for (int y : List.of(26, 40)) {
            var broken = ink.clone();
            fill(broken, headX(1) + 15, headX(2), y, y + 6, 255);
            assertEquals(score, PrintedBeamCompletion.apply(score, ink, broken, WIDTH, 2 * HEIGHT, PAIR));
            assertEquals(score, PrintedBeamCompletion.apply(score, broken, ink, WIDTH, 2 * HEIGHT, PAIR));
        }
    }

    @Test public void mixedValuesShareOnlyTheirPrintedPrimaryRail() {
        var score = splitQuartet(true);
        var notes = new ArrayList<>(score.notes());
        notes.set(0, notes.get(0).withBeamCount(1));
        notes.set(2, notes.get(2).withBeamDotsAndStem(1, 1, 1));
        var source = score.beamSource();
        var left = new ScoreBeamSource.Group("left", source.groups().get(0).columns(), List.of(1), List.of());
        score = new ScorePageInterpretation(score.measures(), notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(new ScoreBeamSource(List.of(left, source.groups().get(1)), List.of(), source.noteOrigins()));
        var ink = pairedRaster();
        fill(ink, 0, headX(2) + 7, 40, 46, 255);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR);
        assertEquals(1, fixed.beamSource().groups().size());
        assertEquals(List.of(1, 1, 3), fixed.beamSource().groups().get(0).bridges());
        assertEquals(score.notes(), fixed.notes());
        var broken = ink.clone();
        fill(broken, headX(1) + 14, headX(2), 26, 32, 255);
        assertEquals(score, PrintedBeamCompletion.apply(score, ink, broken, WIDTH, 2 * HEIGHT, PAIR));
    }

    @Test public void keepsRestHookAndAmbiguousOwnersSeparate() {
        var score = splitQuartet(true);
        var ink = pairedRaster();
        var rest = new ScoreRestEvent(0, .5f, .25f, .05f, 0, 2, .25, ScoreRestEvent.Kind.LITERAL);
        var rested = score.withRests(List.of(rest));
        assertEquals(rested, PrintedBeamCompletion.apply(rested, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
        var source = score.beamSource();
        var hook = new ScoreBeamSource.Hook(1, 3, ScoreBeamSource.Direction.BACKWARD);
        var left = new ScoreBeamSource.Group("left", source.groups().get(0).columns(), List.of(3), List.of(hook));
        var hooked = score.withBeamSource(new ScoreBeamSource(
                List.of(left, source.groups().get(1)), List.of(), source.noteOrigins()));
        assertEquals(hooked, PrintedBeamCompletion.apply(hooked, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
        var origins = new ArrayList<>(source.noteOrigins());
        origins.set(3, origins.get(2));
        var ambiguous = score.withBeamSource(new ScoreBeamSource(source.groups(), List.of(), origins));
        assertEquals(ambiguous, PrintedBeamCompletion.apply(ambiguous, ink, ink.clone(), WIDTH, 2 * HEIGHT, PAIR));
    }

    @Test public void forwardHookRequiresIndependentInkAndExactClosure() {
        var notes = List.of(
                new ScoreNoteEvent(0, .25f, 6, 0, 1, 65f / HEIGHT, false, 0, 2, 2, 0).withStemDirection(-1),
                new ScoreNoteEvent(0, .45f, 8, 0, 1, 49f / HEIGHT, false, 1, 2, 2, 0).withStemDirection(-1),
                new ScoreNoteEvent(0, .8f, 4, 0, 1, 81f / HEIGHT, false, 0, 1, 2, 0).withStemDirection(1));
        var columns = List.of(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 0))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 1))));
        var group = new ScoreBeamSource.Group("double", columns, List.of(3), List.of());
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 1, 4)))
                .withBeamSource(ScoreBeamSource.capture(0, 3, List.of(group), List.of()));
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        fill(ink, 50, 52, 65, 127, 0);
        fill(ink, 98, 100, 49, 127, 0);
        fill(ink, 50, 100, 117, 127, 0);
        fill(ink, 50, 100, 106, 113, 0);
        byte[] absent = ink.clone();
        fill(ink, 50, 63, 92, 101, 0);
        var repaired = PrintedBeamCompletion.apply(page, ink, ink.clone(), WIDTH, HEIGHT, STAFFS);
        assertEquals(3, repaired.notes().get(0).beamCount());
        assertEquals(List.of(new ScoreBeamSource.Hook(0, 3, ScoreBeamSource.Direction.FORWARD)),
                repaired.beamSource().groups().get(0).hooks());
        assertEquals(page, PrintedBeamCompletion.apply(page, absent, ink, WIDTH, HEIGHT, STAFFS));
        var longer = page.withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        assertEquals(longer, PrintedBeamCompletion.apply(longer, ink, ink.clone(), WIDTH, HEIGHT, STAFFS));
    }

    @Test public void filledDoubleBeamRequiresTwoRailsAndOpposingVoice() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0,.10f,6,0,1,.20f,false,1,0,2,1,1,0,0,30).withStemDirection(1));
        for (int i = 0; i < 3; i++) {
            for (int step : new int[]{1,4}) {
                notes.add(new ScoreNoteEvent(0,(72+i*40)/(float) WIDTH,step,0,1,(98-8*step)/(float) HEIGHT,
                        false,0,i == 0 ? 2 : 1,2,0,1,0,0,30).withStemDirection(-1));
            }
        }
        notes.add(new ScoreNoteEvent(0,.80f,6,0,1,.20f,false,0,1,2,0,1,0,0,30).withStemDirection(1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()))
                .withRests(List.of(new ScoreRestEvent(0,.04f,.6f,.1f,0,1,.5),
                        new ScoreRestEvent(0,.82f,.6f,.1f,0,1,.5)));
        byte[] gray = new byte[WIDTH*HEIGHT];
        Arrays.fill(gray, (byte)255);
        for (int y = 65; y <= 146; y++) {
            for (int x : new int[]{62,102}) Arrays.fill(gray, y*WIDTH+x, y*WIDTH+x+3, (byte)0);
            if (y >= 124) Arrays.fill(gray, y*WIDTH+62, y*WIDTH+103, (byte)0);
        }
        var solid = gray.clone();
        Arrays.fill(gray,136*WIDTH+65,136*WIDTH+102,(byte)75);
        var fixed = PrintedBeamCompletion.filledDyadRails(score,gray,gray.clone(),WIDTH,HEIGHT);
        assertEquals(List.of(3),fixed.beamSource().groups().get(0).bridges());
        assertEquals(2,fixed.notes().get(3).beamCount());
        assertEquals(2,fixed.notes().get(4).beamCount());
        assertSame(score,PrintedBeamCompletion.filledDyadRails(score,gray,solid,WIDTH,HEIGHT));
        var withoutRests = score.withRests(List.of());
        assertSame(withoutRests,PrintedBeamCompletion.filledDyadRails(withoutRests,gray,gray.clone(),WIDTH,HEIGHT));
    }

    @Test
    public void completesFarEndpointOnlyOnOneContinuousSharedShaft() {
        var ink = endpointInk();
        var original = endpointScore(1);
        var result = PrintedBeamCompletion.endpointDyads(original, ink, ink.clone(), WIDTH, HEIGHT);
        var source = result.beamSource();
        assertEquals(List.of(0, 1), source.resolve().groups().get(0).columns().get(0).owners());
        assertEquals(original, result.withBeamSource(original.beamSource()));
        assertSame(result, PrintedBeamCompletion.endpointDyads(result, ink, ink.clone(), WIDTH, HEIGHT));
        var unknown = endpointScore(0);
        assertEquals(source, PrintedBeamCompletion.endpointDyads(unknown, ink, ink.clone(), WIDTH, HEIGHT).beamSource());
        var blank = ink.clone();
        for (int y = 82; y < 105; y++) Arrays.fill(blank, y * WIDTH, (y + 1) * WIDTH, (byte) 255);
        assertSame(original, PrintedBeamCompletion.endpointDyads(original, ink, blank, WIDTH, HEIGHT));
        assertSame(original, PrintedBeamCompletion.endpointDyads(original, blank, ink, WIDTH, HEIGHT));
    }

    @Test
    public void rejectsIndependentFlagAndOpposedEndpoint() {
        var ink = endpointInk();
        var opposite = endpointScore(-1);
        assertSame(opposite, PrintedBeamCompletion.endpointDyads(opposite, ink, ink.clone(), WIDTH, HEIGHT));
        var unknown = endpointScore(0);
        for (int y = 110; y < 150; y++) Arrays.fill(ink, y * WIDTH + 49, y * WIDTH + 52, (byte) 0);
        assertSame(unknown, PrintedBeamCompletion.endpointDyads(unknown, ink, ink.clone(), WIDTH, HEIGHT));
    }

    private static byte[] endpointInk() {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = 16; y <= 110; y++) {
            for (int x : new int[]{70, 112, 154}) if (x == 70 || y <= 62)
                Arrays.fill(ink, y * WIDTH + x - 1, y * WIDTH + x + 2, (byte) 0);
            if (y <= 22) Arrays.fill(ink, y * WIDTH + 70, y * WIDTH + 155, (byte) 0);
        }
        return ink;
    }

    private static ScorePageInterpretation endpointScore(int direction) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < 4; i++) {
            boolean far = i == 1;
            notes.add(new ScoreNoteEvent(0, (60 + (i > 1 ? i - 1 : 0) * 42) / (float) WIDTH, far ? -2 : 4,
                    0, 1, (far ? 110 : 62) / (float) HEIGHT, false, 0, 1, 2, 0, 1, 0, 0, 30)
                    .withStemDirection(far ? direction : 1));
            var anchor = new ScoreBeamSource.Anchor(0, i);
            origins.add(far ? Optional.empty() : Optional.of(anchor));
            if (!far) columns.add(new ScoreBeamSource.Column(List.of(anchor)));
        }
        var group = new ScoreBeamSource.Group("primary", columns, List.of(1, 1), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
    }

    @Test
    public void closesOnlyAnUnbrokenThreeStemRailInCompoundTime() {
        var ink = endpointInk();
        var score = partialPulse();
        var result = PrintedBeamCompletion.compoundRails(score, ink, ink.clone(), WIDTH, HEIGHT, STAFFS);
        assertEquals(List.of(1, 1), result.beamSource().groups().get(0).bridges());
        assertEquals(score, result.withBeamSource(score.beamSource()));
        assertSame(result, PrintedBeamCompletion.compoundRails(result, ink, ink.clone(), WIDTH, HEIGHT, STAFFS));
        var erased = ink.clone();
        for (int y = 16; y <= 22; y++) Arrays.fill(erased, y * WIDTH + 75, y * WIDTH + 105, (byte)255);
        assertSame(score, PrintedBeamCompletion.compoundRails(score, ink, erased, WIDTH, HEIGHT, STAFFS));
        assertSame(score, PrintedBeamCompletion.compoundRails(score, erased, ink, WIDTH, HEIGHT, STAFFS));
        var simple = score.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(simple, PrintedBeamCompletion.compoundRails(simple, ink, ink.clone(), WIDTH, HEIGHT, STAFFS));
        var open = ink.clone();
        for (int y = 16; y <= 22; y++) Arrays.fill(open, y * WIDTH + 32, y * WIDTH + 71, (byte)0);
        assertSame(score, PrintedBeamCompletion.compoundRails(score, open, open.clone(), WIDTH, HEIGHT, STAFFS));
    }

    @Test
    public void preservesOccupiedAndUnresolvedPulseMembers() {
        var ink = endpointInk();
        var score = partialPulse();
        var source = score.beamSource();
        var groups = source.groups();
        var missing = new ArrayList<>(source.noteOrigins());
        missing.set(1, Optional.empty());
        var unresolved = score.withBeamSource(new ScoreBeamSource(groups, List.of(), missing));
        assertSame(unresolved, PrintedBeamCompletion.compoundRails(unresolved, ink, ink.clone(), WIDTH, HEIGHT, STAFFS));
        var hooked = new ScoreBeamSource.Group("held", groups.get(0).columns(), List.of(1),
                List.of(new ScoreBeamSource.Hook(0, 2, ScoreBeamSource.Direction.FORWARD)));
        var preserve = score.withBeamSource(new ScoreBeamSource(List.of(hooked), List.of(), source.noteOrigins()));
        assertSame(preserve, PrintedBeamCompletion.compoundRails(preserve, ink, ink.clone(), WIDTH, HEIGHT, STAFFS));
    }

    private static ScorePageInterpretation partialPulse() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{60, 102, 144})
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 6, 0, 1, 62f / HEIGHT,
                    false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(1));
        var a = new ScoreBeamSource.Anchor(0, 8);
        var b = new ScoreBeamSource.Anchor(0, 9);
        var group = new ScoreBeamSource.Group("partial", List.of(new ScoreBeamSource.Column(List.of(a)),
                new ScoreBeamSource.Column(List.of(b))), List.of(1), List.of());
        var beam = new ScoreBeamSource(List.of(group), List.of(), List.of(Optional.empty(), Optional.of(a), Optional.of(b)));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8))).withBeamSource(beam);
    }

    @Test
    public void separatesOpposedRailsOnlyWhenBothAreClosed() {
        for (boolean shared : List.of(false, true)) {
            var ink = endpointInk();
            for (int y = 110; y <= 160; y++) {
                for (int x : new int[]{50, 92, 134}) Arrays.fill(ink, y * WIDTH + x - 1, y * WIDTH + x + 2, (byte)0);
                if (y >= 154) Arrays.fill(ink, y * WIDTH + 50, y * WIDTH + 135, (byte)0);
            }
            if (shared) {
                for (int y = 16; y <= 62; y++) Arrays.fill(ink, y * WIDTH + 64, y * WIDTH + 111, (byte)255);
                for (int y = 62; y <= 110; y++) Arrays.fill(ink, y * WIDTH + 111, y * WIDTH + 114, (byte)0);
            }
            var score = opposedRailsFixture(shared);
            var result = PrintedBeamCompletion.compoundRails(score, ink, ink.clone(), WIDTH, HEIGHT, STAFFS);
            assertEquals(shared ? 2 : 3, result.beamSource().groups().size());
            assertEquals(score, result.withBeamSource(score.beamSource()));
            assertEquals(List.of(1, 1), result.beamSource().groups().get(1).bridges());
            var broken = ink.clone();
            for (int y = 16; y <= 22; y++) Arrays.fill(broken, y * WIDTH + 116, y * WIDTH + 147, (byte)255);
            assertSame(score, PrintedBeamCompletion.compoundRails(score, ink, broken, WIDTH, HEIGHT, STAFFS));
        }
    }

    private static ScorePageInterpretation opposedRailsFixture(boolean shared) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{60, 102, 144, 182, 222}) {
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 0, 0, 1, 110f / HEIGHT,
                    false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(shared && x == 102 ? 0 : -1));
            if (x <= 144 && (!shared || x == 144))
                notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 6, 0, 1, 62f / HEIGHT,
                        false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(1));
        }
        var a = new ScoreBeamSource.Anchor(0, 0);
        var b = new ScoreBeamSource.Anchor(0, 1);
        var group = new ScoreBeamSource.Group("other", List.of(new ScoreBeamSource.Column(List.of(a)),
                new ScoreBeamSource.Column(List.of(b))), List.of(1), List.of());
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        while (origins.size() < notes.size() - 2) origins.add(Optional.empty());
        origins.add(Optional.of(a));
        origins.add(Optional.of(b));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)))
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
    }
}
