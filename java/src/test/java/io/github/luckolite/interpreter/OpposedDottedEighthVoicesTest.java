// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class OpposedDottedEighthVoicesTest {
    private static final int W = 700, H = 450, LEFT = 32, RIGHT = 672;

    @Test
    public void tiesTheTwoWrittenUpperVoicesToTheSamePrintedAttackColumns() {
        var score = page();
        var source = ink();
        var fixed = OpposedDottedEighthVoices.capture(score, source, source.clone(), W, H, 0);
        assertEquals(4, fixed.beamSource().groups().size());
        assertEquals(1, fixed.notes().get(21).beamCount());
        for (int i = 0; i < score.notes().size(); i++) {
            if (i != 21) assertSame(score.notes().get(i), fixed.notes().get(i));
        }
        double[] onsets = {0, 0, .75, 1.5, 1.5}, lengths = {1.5, .75, .75, .75, .75};
        try (var session = ScoreNoteTiming.beginTimingSession(fixed)) {
            for (int i = 0; i < onsets.length; i++) {
                var note = fixed.notes().get(18 + i);
                assertEquals(onsets[i], ScoreNoteTiming.beatInMeasure(note, fixed.notes(), 4), 0);
                assertEquals(lengths[i], ScoreNoteTiming.resolvedWrittenDurationBeats(note, fixed.notes(), 4), 0);
            }
        }
    }

    @Test
    public void needsBothTheOwnedUpperRailAndTheIndependentBassClock() {
        var score = page();
        var source = ink();
        var broken = source.clone();
        for (int y = 169; y <= 177; y++) {
            Arrays.fill(broken, y * W + 278, y * W + 400, (byte) 255);
        }
        assertSame(score, OpposedDottedEighthVoices.capture(score, source, broken, W, H, 0));
        var twoRails = source.clone();
        for (int y = 153; y <= 159; y++) {
            Arrays.fill(twoRails, y * W + x(0) - 9, y * W + x(12) - 8, (byte) 55);
        }
        assertSame(score, OpposedDottedEighthVoices.capture(score, source, twoRails, W, H, 0));
        var unprovedBass = score.withBeamSource(ScoreBeamSource.empty(score.notes().size()));
        assertSame(unprovedBass, OpposedDottedEighthVoices.capture(unprovedBass, source, source, W, H, 0));
    }

    @Test
    public void newBeamsAvoidPhysicalAnchorsOwnedBeforeNotesWereRemapped() {
        var score = page();
        var source = score.beamSource();
        var origins = new ArrayList<>(source.noteOrigins());
        var old = source.groups().get(0);
        var collision = new ScoreBeamSource.Anchor(0, 19);
        origins.set(0, Optional.of(collision));
        var columns = new ArrayList<>(old.columns());
        columns.set(0, new ScoreBeamSource.Column(List.of(collision)));
        var groups = new ArrayList<>(source.groups());
        groups.set(0, new ScoreBeamSource.Group(old.id(), columns, old.bridges(), old.hooks()));
        var remapped = score.withBeamSource(new ScoreBeamSource(groups, List.of(), origins));
        byte[] original = ink();
        var fixed = OpposedDottedEighthVoices.capture(remapped, original, original.clone(), W, H, 0);
        assertEquals(groups, fixed.beamSource().groups().subList(0, 3));
        assertEquals(Optional.of(collision), fixed.beamSource().noteOrigins().get(0));
        assertEquals(1, fixed.notes().get(21).beamCount());
        var added = fixed.beamSource().resolve().groups().get(3);
        assertEquals(List.of(19, 20, 21), added.columns().stream().flatMap(c -> c.owners().stream()).toList());
        assertSame(fixed, OpposedDottedEighthVoices.capture(fixed, original, original, W, H, 0));
    }

    @Test
    public void adjacentClosedVoicesEstablishShortSpansWithoutAPrintedMeter() {
        var source = page();
        byte[] pixels = ink();
        var closed = OpposedDottedEighthVoices.capture(source, pixels, pixels, W, H, 0);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int measure = 1; measure <= 2; measure++) {
            for (var n : closed.notes()) {
                notes.add(new ScoreNoteEvent(measure, n.positionInMeasure(), n.staffStep(), n.staffIndex(),
                        n.staffCount(), n.pageY(), n.tiedFromPrevious(), n.augmentationDots(), n.beamCount(),
                        n.writtenAccidental(), n.unbeamedDurationBeats(), n.tupletDivisor(), 0, 0,
                        n.clefBottomDiatonic(), false, 0, false, 0, 0, 1, n.stemDirection()));
            }
        }
        var measures = Collections.nCopies(4, source.measures().get(0));
        var paired = new ScorePageInterpretation(measures, notes).withBeamSource(ScoreBeamSource.join(
                List.of(closed.beamSource().onPage(0), closed.beamSource().onPage(1))));
        assertEquals(java.util.Set.of(1, 2), OpposedDottedEighthVoices.closedCompoundMeasures(paired));

        var singleton = new ScorePageInterpretation(measures, notes.subList(0, closed.notes().size()))
                .withBeamSource(closed.beamSource());
        assertEquals(java.util.Set.of(), OpposedDottedEighthVoices.closedCompoundMeasures(singleton));
        assertEquals(java.util.Set.of(), OpposedDottedEighthVoices.closedCompoundMeasures(
                paired.withMeterChanges(List.of(new ScoreMeterChange(2, 4, 4)))));
    }

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int group = 0; group < 3; group++) {
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (int i = 0; i < 6; i++) {
                int idx = group * 6 + i, step = i % 3 * 3;
                var anchor = new ScoreBeamSource.Anchor(0, idx);
                origins.add(Optional.of(anchor));
                columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                notes.add(note(x(idx), 380 - 9 * step, step, 1, 3, -1, 0, 0));
            }
            groups.add(new ScoreBeamSource.Group("printed-beam:0:" + group * 6, columns,
                    Collections.nCopies(5, 7), List.of()));
        }
        notes.add(note(x(0), 94, 4, 0, 0, 1, 1, 1));
        notes.add(note(x(0), 130, 0, 0, 1, -1, 1, 0));
        notes.add(note(x(6), 140, -1, 0, 1, -1, 1, 0));
        notes.add(note(x(12), 150, -2, 0, 0, -1, 1, 1));
        notes.add(note(x(12), 116, 2, 0, 1, 1, 1, 0));
        for (int i = 0; i < 5; i++) origins.add(Optional.empty());
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(LEFT / (float) W, RIGHT / (float) W, .13f, .92f)), notes)
                .withBeamSource(new ScoreBeamSource(groups, List.of(), origins));
    }

    private static ScoreNoteEvent note(int x, int y, int step, int staff,
            int beams, int direction, int dots, int duration) {
        return new ScoreNoteEvent(0, (x - LEFT) / (float) (RIGHT - LEFT), step, staff, 2,
                y / (float) H, false, dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                duration, 1, 0, 0, staff == 1 ? 18 : 30, false, 0, false, 0, 0, 1, direction);
    }

    private static int x(int slot) {
        return 52 + slot * 34;
    }

    private static byte[] ink() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 3; i++) {
            int x = x(i * 6) - 9;
            for (int y = 130 + i * 10; y <= 177; y++) gray[y * W + x] = 55;
        }
        for (int y = 169; y <= 177; y++) {
            Arrays.fill(gray, y * W + x(0) - 9, y * W + x(12) - 8, (byte) 55);
        }
        return gray;
    }

    private static ScorePageInterpretation dupleBar(boolean complete) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int slot = 0; slot < 8; slot++) {
            if (!complete && slot == 7) break;
            notes.add(dupleNote(slot, 1, 2, 0));
        }
        int first = notes.size();
        notes.add(dupleNote(0, -1, 1, 1));
        notes.add(dupleNote(3, -1, 2, 0));
        notes.add(dupleNote(4, -1, 1, 0));
        notes.add(dupleNote(6, -1, 2, 0));
        var a = new ScoreBeamSource.Anchor(0, first);
        var b = new ScoreBeamSource.Anchor(0, first+1);
        var group = new ScoreBeamSource.Group("opening", List.of(
                new ScoreBeamSource.Column(List.of(a)), new ScoreBeamSource.Column(List.of(b))),
                List.of(1), List.of(new ScoreBeamSource.Hook(1, 2, ScoreBeamSource.Direction.BACKWARD)));
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>(
                Collections.nCopies(notes.size(), Optional.empty()));
        origins.set(first, Optional.of(a));
        origins.set(first+1, Optional.of(b));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)))
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
    }

    private static ScoreNoteEvent dupleNote(int slot, int stem, int beams, int dots) {
        int step = stem > 0 ? 8 : 0;
        return new ScoreNoteEvent(0, (100 + slot*60)/(float)W, step, 0, 1,
                (220 - 8*step)/(float)H, false, dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE).withStemDirection(stem);
    }

    private static byte[] closingPair(boolean hook) {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte)250);
        for (int x : new int[]{330,450}) {
            for (int y = 220; y <= 268; y++) Arrays.fill(ink, y*W+x, y*W+x+3, (byte)15);
        }
        for (int y = 261; y <= 268; y++) Arrays.fill(ink, y*W+330, y*W+453, (byte)15);
        if (hook) for (int y = 247; y <= 253; y++) Arrays.fill(ink, y*W+436, y*W+451, (byte)15);
        return ink;
    }

    @Test public void opposingSixteenthsAndSingleRailRecoverClosingEighth() {
        var source = dupleBar(true);
        var fixed = OpposedDottedEighthVoices.closeDuplePairs(source, closingPair(false), closingPair(false), W,H);
        assertEquals(1, fixed.notes().get(11).beamCount());
        assertEquals(2, fixed.beamSource().groups().size());
        for (int i = 0; i < 11; i++) assertSame(source.notes().get(i), fixed.notes().get(i));
        assertSame(fixed, OpposedDottedEighthVoices.closeDuplePairs(fixed, closingPair(false), closingPair(false), W,H));
    }

    @Test public void realInwardHookOrIncompleteGridVetoesCorrection() {
        var source = dupleBar(true);
        var incomplete = dupleBar(false);
        var otherMeter = source.withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(source, OpposedDottedEighthVoices.closeDuplePairs(source, closingPair(true), closingPair(false), W,H));
        assertSame(source, OpposedDottedEighthVoices.closeDuplePairs(source, closingPair(false), closingPair(true), W,H));
        assertSame(incomplete, OpposedDottedEighthVoices.closeDuplePairs(incomplete, closingPair(false), closingPair(false), W,H));
        assertSame(otherMeter, OpposedDottedEighthVoices.closeDuplePairs(otherMeter, closingPair(false), closingPair(false), W,H));
    }

    @Test public void lateBeamCaptureCanStillRepairTheOpposingVoices() {
        var source = dupleBar(true);
        var gray = closingPair(false);
        var raw = gray.clone();
        var complete = PrintedBeamCompletion.apply(source, gray, raw, W, H, List.of());
        assertEquals(1, complete.notes().get(11).beamCount());
        assertEquals(2, complete.beamSource().groups().size());
        assertSame(source, OpposedDottedEighthVoices.closeDuplePairs(source, gray, gray, W, H));
    }
}
