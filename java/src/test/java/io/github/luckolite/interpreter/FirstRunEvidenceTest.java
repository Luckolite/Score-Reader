// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

/** A short, independently drawn tapered run. The tied head is absent from the input notes. */
public class FirstRunEvidenceTest {
    private static final int W = 900, H = 520;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H], raw = new byte[W * H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final MeasureRegion bar = new MeasureRegion(100f / W, 732f / W, 50f / H, 450f / H);

    private static float position(int x) {
        return (x - 100) / 632f;
    }

    private void add(int x, int y, int staff, int step, int beams, float rest) {
        notes.add(new ScoreNoteEvent(0, position(x), step, staff, 2, y / (float) H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withFollowingRest(rest)
                .withStemDirection(-1));
    }

    private void box(int x, int y, int w, int h, byte role) {
        for (int i = y; i < y + h; i++) {
            int from = i * W + x;
            Arrays.fill(labels, from, from + w, role);
            Arrays.fill(gray, from, from + w, (byte) 12);
            Arrays.fill(raw, from, from + w, (byte) 62);
        }
    }

    public FirstRunEvidenceTest() {
        Arrays.fill(gray, (byte) 250);
        Arrays.fill(raw, (byte) 233);
        add(172, 120, 0, 9, 0, 0);
        box(207, 111, 18, 18, OmrMeasurePostProcessor.NOTEHEAD);
        box(169, 104, 39, 3, OmrMeasurePostProcessor.SYMBOL);
        for (int i = 0; i < 17; i++) add(252 + 20 * i, 130 + 10 * (i % 7), 0, 7 - i % 7, i == 4 ? 1 : 4, 0);
        for (int i = 0; i < 4; i++)
            box(208, 224 + i * 15, i < 2 ? 316 : 356, 13, OmrMeasurePostProcessor.SYMBOL);
        for (int x : new int[]{172, 220, 637, 712}) {
            add(x, 360, 1, 4, x == 712 ? 1 : 0, x == 220 ? .5f : 0);
            add(x, 400, 1, 0, x == 712 ? 1 : x == 220 ? 3 : 0, x == 220 ? .5f : 0);
        }
        for (int i = 0; i < 5; i++) add(604 + i * 28, 200, 0, 0, 1, 0);
    }

    private ScorePageInterpretation score() {
        var source = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var members = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            source.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
            if (i >= notes.size() - 5) {
                members.add(i);
                notes.set(i, notes.get(i).withStemDirection(1).withTupletRatio(5, 4));
            }
        }
        var beams = ClosedArpeggioTriplets.replaceGroups(new ScoreBeamSource(List.of(), List.of(), source),
                members, List.of(List.of(1, 1, 1, 1)), 0);
        return new ScorePageInterpretation(List.of(bar), notes, 0, List.of(), List.of(), List.of(),
                List.of(new ScoreRestEvent(0, position(604), .7f, .03f, 1, 2, .5, ScoreRestEvent.Kind.LITERAL)))
                .withBeamSource(beams);
    }

    private ScorePageInterpretation recover(ScorePageInterpretation score) {
        return FirstRunEvidence.recover(score, labels, gray, raw, W, H);
    }

    @Test public void tiedContinuationAndTaperFillExactlyOneBeat() {
        var score = score();
        var result = recover(score);
        assertEquals(score.notes().size() + 1, result.notes().size());
        assertTrue(result.notes().get(1).tiedFromPrevious());
        assertEquals(8, result.notes().get(0).staffStep());
        assertEquals(5, TerminalQuintuplet.clock(result).size());
        try (var session = ScoreNoteTiming.beginTimingSession(result)) {
            var pulses = result.notes().stream().map(n -> ScoreNoteTiming.boundedBeamPulse(n, 4))
                    .filter(java.util.Objects::nonNull).toList();
            assertEquals(18, pulses.size());
            assertEquals(1, pulses.stream().mapToDouble(ScoreNoteTiming.BoundedBeamPulse::duration).sum(), 1e-7);
            assertEquals(4, pulses.get(17).duration() / pulses.get(0).duration(), 1e-7);
        }
        assertSame(result, recover(result));
    }

    private List<ScoreNoteTiming.BoundedBeamPulse> longRun(int spacing, int lastPitch) {
        notes.clear();
        add(120, 120, 0, 8, 0, 0);
        for (int i = 0; i < 40; i++) add(150 + i * 10, 120, 0, (39 - i) % 5, 4, 0);
        add(540 + spacing, 120, 0, 0, 2, 0);
        add(540 + 2 * spacing, 120, 0, lastPitch, 2, 0);
        add(540 + 3 * spacing, 120, 0, 0, 1, 0);
        var result = ScoreNoteTiming.openingBeamPulse(
                new ScorePageInterpretation(List.of(bar), notes), notes.get(0),
                java.util.Map.of(notes.get(notes.size() - 1), 2.0));
        return notes.stream().map(result::get).filter(java.util.Objects::nonNull).toList();
    }

    @Test public void repeatedLandingSlowsOneSubdivisionAndKeepsTheRails() {
        var pulses = longRun(15, 0);
        assertEquals(42, pulses.size());
        assertEquals(1.0 / 44, pulses.get(0).duration(), 1e-10);
        assertEquals(2.0 / 44, pulses.get(41).duration(), 1e-10);
        assertEquals(2, pulses.get(41).beamCount());
        assertEquals(2, pulses.get(41).onset() + pulses.get(41).duration(), 1e-10);
        for (var pulse : pulses)
            assertEquals(pulse.duration(), (double) pulse.normal() / (pulse.actual() << pulse.beamCount()), 1e-10);
    }

    @Test public void literalBeamRatioSurvivesWhenPitchOrSpacingDisagrees() {
        for (var pulses : List.of(longRun(15, 1), longRun(10, 0), longRun(26, 0))) {
            assertEquals(42, pulses.size());
            assertEquals(4, pulses.get(41).duration() / pulses.get(0).duration(), 1e-10);
        }
    }

    @Test public void noInsertionFromAHeadLabelAlone() {
        var score = score();
        for (int y = 110; y < 130; y++) Arrays.fill(raw, y * W + 205, y * W + 228, (byte) 255);
        assertSame(score, recover(score));
    }

    @Test public void missingCounterStaffSupportVetoesRepair() {
        notes.remove(18);
        var score = score();
        assertSame(score, recover(score));
    }

    @Test public void absentArcPreservesSingleHead() {
        var score = score();
        for (int y = 100; y < 110; y++) Arrays.fill(raw, y * W + 169, y * W + 208, (byte) 255);
        assertSame(score, recover(score));
    }

    @Test public void bothSharpBarsAndShaftDirectionsSupportCarry() {
        box(230, 122, 11, 4, OmrMeasurePostProcessor.CLEF_OR_KEY);
        box(230, 132, 11, 4, OmrMeasurePostProcessor.CLEF_OR_KEY);
        box(237, 114, 3, 22, OmrMeasurePostProcessor.CLEF_OR_KEY);
        box(231, 122, 3, 24, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var score = score();
        var edited = recover(score);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, edited.notes().get(2).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, edited.notes().get(9).writtenAccidental());
        for (int y = 114; y < 147; y++) Arrays.fill(raw, y * W + 230, y * W + 241, (byte) 255);
        var unmarked = recover(score);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, unmarked.notes().get(2).writtenAccidental());
    }

    @Test public void upperGraceAloneCannotImplyOctave() {
        notes.set(21, new ScoreNoteEvent(0, position(220), -3, 1, 2, 430f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withFollowingRest(.5f));
        notes.add(20, new ScoreNoteEvent(0, position(196), 4, 1, 2, 360f / H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withArticulations(NoteOrnament.GRACE));
        var score = score();
        assertEquals(1, recover(score).notes().stream().filter(ScoreNoteTiming::grace).count());
        box(191, 425, 11, 11, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(2, recover(score).notes().stream().filter(ScoreNoteTiming::grace).count());
    }

    @Test public void missingTaperVetoesRepair() {
        var score = score();
        for (int y = 224; y < 254; y++) box(524, y, 40, 1, OmrMeasurePostProcessor.SYMBOL);
        assertSame(score, recover(score));
    }

    @Test public void brokenBeamVetoesRepair() {
        var score = score();
        for (int y = 224; y < 284; y++) Arrays.fill(raw, y * W + 315, y * W + 365, (byte) 255);
        assertSame(score, recover(score));
    }

    @Test public void displacedGraceAndBeamNeedRealHeadAndEmptyStemTip() {
        notes.add(0, new ScoreNoteEvent(0, position(150), 3, 0, 2, 180f/H, false, 0,
                2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        notes.add(2, new ScoreNoteEvent(0, position(216), 0, 0, 2, 200f/H, false, 0,
                1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
        var input = score();
        assertSame(input, recover(input));
        box(126, 145, 13, 13, OmrMeasurePostProcessor.NOTEHEAD);
        var result = recover(input);
        assertTrue(ScoreNoteTiming.grace(result.notes().get(0)));
        assertTrue(result.notes().get(2).tiedFromPrevious());
        assertEquals(input.notes().size(), result.notes().size());
        box(141, 171, 18, 18, OmrMeasurePostProcessor.NOTEHEAD);
        assertSame(input, recover(input));
    }
}
