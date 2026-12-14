// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.lang.reflect.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic rhythms and ambiguity controls, no private score data. */
public class CompleteOpposedWrittenClockTest {
    static List<ScoreNoteEvent> mixed(boolean rest) {
        float[] up = {.06f, .21f, .37f, .52f, .68f, .79f, .93f},
                down = {.06f, .21f, .37f, .52f, .68f, .86f};
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < up.length; i++)
            notes.add(
                    new ScoreNoteEvent(0, up[i], 12 + i % 3, 0, 1, .3f, false, 0, 1)
                            .withStemDirection(1)
                            .withTupletRatio(i < 4 ? 1 : 3, i < 4 ? 1 : 2));
        for (int i = rest ? 1 : 0; i < down.length; i++)
            notes.add(
                    new ScoreNoteEvent(0, down[i], 2 + i % 2, 0, 1, .4f, false, 0, 1)
                            .withStemDirection(-1));
        return notes;
    }

    static ScoreNoteEvent replace(ScoreNoteEvent n, String key, Object value) throws Exception {
        var c = ScoreNoteEvent.class.getRecordComponents();
        var values = new Object[c.length];
        var types = new Class<?>[c.length];
        for (int i = 0; i < c.length; i++) {
            types[i] = c[i].getType();
            values[i] = c[i].getName().equals(key) ? value : c[i].getAccessor().invoke(n);
        }
        return ScoreNoteEvent.class.getDeclaredConstructor(types).newInstance(values);
    }

    static Object proof(List<ScoreNoteEvent> notes) throws Exception {
        var method =
                ParallelTripletClock.class.getDeclaredMethod(
                        "findCompleteOpposedWrittenVoices",
                        ScoreNoteEvent.class,
                        List.class,
                        double.class,
                        boolean.class);
        method.setAccessible(true);
        return method.invoke(null, notes.get(0), notes, 3d, false);
    }

    static void placements(List<ScoreNoteEvent> notes, boolean rest) {
        for (boolean batched : new boolean[] {false, true}) {
            var session = batched ? ScoreNoteTiming.beginTimingSession() : null;
            try {
                for (int stem : new int[] {1, -1}) {
                    double onset = stem == -1 && rest ? .5 : 0;
                    for (var n : notes)
                        if (n.stemDirection() == stem) {
                            var p = ScoreNoteTiming.writtenPlacement(n, notes, 3).orElseThrow();
                            assertEquals(onset, p.onsetBeats(), 1e-9);
                            assertEquals(
                                    ScoreNoteTiming.writtenDurationBeats(n),
                                    p.durationBeats(),
                                    1e-9);
                            onset += ScoreNoteTiming.writtenDurationBeats(n);
                        }
                    assertEquals(3, onset, 1e-9);
                }
            } finally {
                if (session != null) session.close();
            }
        }
    }

    @Test
    public void completeMixedLanesKeepEachWrittenAttackAndDuration() {
        placements(mixed(false), false);
    }

    @Test
    public void repeatedCoincidentShaftsAnchorMissingLeadingRest() {
        placements(mixed(true), true);
    }

    @Test
    public void explicitLeadingRestUsesTheSameIndependentClock() {
        var n = mixed(true);
        n.set(7, n.get(7).withLeadingRest(.5f));
        placements(n, true);
    }

    @Test
    public void unknownStemCannotEstablishASecondVoice() throws Exception {
        var n = mixed(false);
        n.set(8, n.get(8).withStemDirection(0));
        assertNull(proof(n));
    }

    @Test
    public void bridgeNeedsItsSeparateCrossStaffProof() throws Exception {
        var n = mixed(false);
        n.set(8, n.get(8).withCrossStaffBeam());
        assertNull(proof(n));
    }

    @Test
    public void graceAttacksCannotFillTheMetricalLane() throws Exception {
        var n = mixed(false);
        n.set(8, n.get(8).withArticulations(NoteOrnament.GRACE));
        assertNull(proof(n));
    }

    @Test
    public void singleLaneCannotProveAnOpposingClock() throws Exception {
        var n = mixed(false);
        n.removeIf(x -> x.stemDirection() == -1);
        assertNull(proof(n));
    }

    @Test
    public void twoIncompleteLanesCannotInventAnOpening() throws Exception {
        var n = mixed(true);
        n.remove(0);
        assertNull(proof(n));
    }

    @Test
    public void coincidentPositionsWithDifferentBeatsDeclineTheRepair() throws Exception {
        var n = mixed(false);
        n.set(n.size() - 1, replace(n.get(n.size() - 1), "positionInMeasure", .93f));
        assertNull(proof(n));
    }

    @Test
    public void missingInternalAttackCannotBecomeALeadingRest() throws Exception {
        var n = mixed(false);
        n.remove(9);
        assertNull(proof(n));
    }

    @Test
    public void aSingleCoincidentAnchorIsInsufficient() throws Exception {
        var n = mixed(false);
        for (int i = 8; i < n.size(); i++)
            n.set(i, replace(n.get(i), "positionInMeasure", n.get(i).positionInMeasure() + .04f));
        assertNull(proof(n));
    }

    @Test
    public void conflictingChordDurationsCannotEstablishALane() throws Exception {
        var n = mixed(false);
        n.add(n.get(0).withTupletRatio(3, 2));
        assertNull(proof(n));
    }

    @Test
    public void anInteriorLeadingRestHintIsAmbiguous() throws Exception {
        var n = mixed(false);
        n.set(9, n.get(9).withLeadingRest(.5f));
        assertNull(proof(n));
    }

    @Test
    public void overfullVoiceCannotBeCompressedToFit() throws Exception {
        var n = mixed(false);
        n.add(replace(n.get(7), "positionInMeasure", .99f));
        assertNull(proof(n));
    }

    @Test
    public void opposedQuarterAndEighthClocksWorkAcrossMeters() {
        for (int beats : new int[] {2, 3, 4}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < beats; i++)
                notes.add(
                        new ScoreNoteEvent(
                                        0, .05f + i * .9f / beats, 12, 0, 1, .3f, false, 0, 0, 0, 1)
                                .withStemDirection(1));
            for (int i = 0; i < beats * 2; i++)
                notes.add(
                        new ScoreNoteEvent(0, .05f + i * .45f / beats, 2, 0, 1, .4f, false, 0, 1)
                                .withStemDirection(-1));
            for (var n : notes) {
                var p = ScoreNoteTiming.writtenPlacement(n, notes, beats).orElseThrow();
                assertEquals((n.positionInMeasure() - .05) * beats / .9, p.onsetBeats(), 1e-6);
                assertEquals(n.stemDirection() == 1 ? 1 : .5, p.durationBeats(), 1e-9);
            }
        }
    }
    private static List<ScoreNoteEvent> beamedChordsBesideTiedHalf() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .04f, 5, 0, 1, .35f, true, 0, 0)
                .withBeamDotsAndStem(0, 0, -1, 2));
        for (int i = 0; i < 4; i++) {
            float x = .08f + .26f * i;
            notes.add(new ScoreNoteEvent(0, x, 2, 0, 1, .4f, false, 0, 1).withStemDirection(1));
            notes.add(new ScoreNoteEvent(0, x + .001f, 7, 0, 1, .3f, false, 0, 1).withStemDirection(1));
        }
        return notes;
    }

    @Test
    public void displacedFullBarHoldAllowsFourBeamedChordAttacks() {
        var notes = beamedChordsBesideTiedHalf();
        for (int i = 0; i < notes.size(); i++) {
            double expected = i == 0 ? 0 : ((i - 1) / 2) * .5;
            var written = ScoreNoteTiming.writtenPlacement(notes.get(i), notes, 2).orElseThrow();
            assertEquals(expected, written.onsetBeats(), 1e-9);
        }
    }

    @Test
    public void printedRestOrMissingAttackPreventsFullBarProof() {
        var notes = beamedChordsBesideTiedHalf();
        notes.set(1, notes.get(1).withLeadingRest(.25f));
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(notes.get(1), notes, 2)));
        notes = beamedChordsBesideTiedHalf();
        notes.subList(3, 5).clear();
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(notes.get(1), notes, 2)));
    }
    @Test
    public void untiedFullBarHoldKeepsMixedBeamedValues() {
        float[] x = {.105f, .288f, .395f, .501f, .608f, .76f, .87f};
        double[] durations = {.75, .25, .25, .25, .5, .25, .75};
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .05f, 5, 0, 1, .35f, false, 1, 0)
                .withBeamDotsAndStem(0, 1, -1, 2));
        for (int i = 0; i < x.length; i++) {
            int dots = i == 0 || i == x.length - 1 ? 1 : 0;
            int beams = durations[i] == .25 ? 2 : 1;
            notes.add(new ScoreNoteEvent(0, x[i], 2 + i, 0, 1, .4f, false, dots, beams)
                    .withStemDirection(1));
        }
        var playback = ScorePlacementMap.resolvePlayback(notes, 3f, List.of());
        double onset = 0;
        for (int i = 0; i < x.length; i++) {
            var placement = ScoreNoteTiming.writtenPlacement(notes.get(i + 1), notes, 3).orElseThrow();
            assertEquals(onset, placement.onsetBeats(), 1e-9);
            assertEquals(durations[i], placement.durationBeats(), 1e-9);
            assertEquals(onset, playback.get(i + 1).onsetBeats(), 1e-9);
            assertEquals(durations[i], playback.get(i + 1).durationBeats(), 1e-9);
            onset += durations[i];
        }
    }

    @Test
    public void heldChordMayPrintJustAfterTheFirstMovingHead() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .055f, 2, 0, 1, .4f, false, 0, 1).withStemDirection(1));
        notes.add(new ScoreNoteEvent(0, .100f, 5, 0, 1, .35f, false, 0, 0)
                .withBeamDotsAndStem(0, 0, -1, 2));
        notes.add(new ScoreNoteEvent(0, .101f, 8, 0, 1, .25f, false, 0, 0)
                .withBeamDotsAndStem(0, 0, -1, 2));
        for (int i = 1; i <= 3; i++)
            notes.add(new ScoreNoteEvent(0, .28f * i, 2, 0, 1, .4f, false, 0, 1).withStemDirection(1));
        for (int i = 0; i < notes.size(); i++) {
            double expected = i < 3 ? 0 : (i - 2) * .5;
            assertEquals(expected, ScoreNoteTiming.writtenPlacement(notes.get(i), notes, 2)
                    .orElseThrow().onsetBeats(), 1e-9);
        }
    }

    @Test
    public void twoCompleteVoicesCanAlignNearbyDisplacedColumns() throws Exception {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .08f, 7, 0, 1, .25f, false, 1, 1).withStemDirection(-1));
        notes.add(new ScoreNoteEvent(0, .33f, 8, 0, 1, .24f, false, 1, 1).withStemDirection(-1));
        notes.add(new ScoreNoteEvent(0, .53f, 9, 0, 1, .23f, false, 1, 0)
                .withBeamDotsAndStem(0, 1, -1, 1));
        notes.add(new ScoreNoteEvent(0, .105f, 2, 0, 1, .4f, false, 1, 0)
                .withBeamDotsAndStem(0, 1, 1, 1));
        for (float x : new float[] {.558f, .72f, .88f})
            notes.add(new ScoreNoteEvent(0, x, 3, 0, 1, .38f, false, 0, 1).withStemDirection(1));
        assertNotNull(proof(notes));
        placements(notes, new double[] {0, .75, 1.5, 0, 1.5, 2, 2.5});
        notes.set(4, replace(notes.get(4), "positionInMeasure", .62f));
        assertNull(proof(notes));
    }

    private static void placements(List<ScoreNoteEvent> notes, double[] expected) {
        for (int i = 0; i < notes.size(); i++) {
            var p = ScoreNoteTiming.writtenPlacement(notes.get(i), notes, 3).orElseThrow();
            assertEquals(expected[i], p.onsetBeats(), 1e-9);
        }
    }

    @Test
    public void interleavedVoicesRetainTheirSilentSlotsAndWrittenValues() throws Exception {
        var notes = new ArrayList<ScoreNoteEvent>();
        float[] x = {.064f, .163f, .264f, .364f, .504f, .603f};
        for (int i = 0; i < x.length; i++)
            notes.add(new ScoreNoteEvent(0, x[i], 2 + i, 0, 1, .4f, false, 0, 2).withStemDirection(1));
        notes.add(new ScoreNoteEvent(0, .455f, 9, 0, 1, .27f, false, 0, 1).withStemDirection(-1));
        notes.add(new ScoreNoteEvent(0, .704f, 8, 0, 1, .28f, false, 1, 1).withStemDirection(-1));
        notes.add(new ScoreNoteEvent(0, .873f, 7, 0, 1, .29f, false, 1, 1).withStemDirection(-1));
        placements(notes, new double[] {0, .25, .5, .75, 1, 1.25, 1, 1.5, 2.25});
        var playback = ScorePlacementMap.resolvePlayback(notes, 3f, List.of());
        assertEquals(.5, playback.get(6).durationBeats(), 1e-9);
        assertEquals(.75, playback.get(8).durationBeats(), 1e-9);
        notes.set(5, replace(notes.get(5), "positionInMeasure", .530f));
        var proof = ParallelTripletClock.class.getDeclaredMethod(
                "interleavedSixteenthClock", ScoreNoteEvent.class, List.class, double.class);
        proof.setAccessible(true);
        assertNull(proof.invoke(null, notes.get(0), notes, 3d));
    }

    private static ScoreNoteEvent bass(float x, int step, int stem, int beats) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .8f - .003f * step, false, 0, 0)
                .withBeamDotsAndStem(0, 0, stem, beats);
    }

    private static List<ScoreNoteEvent> displacedDyad() {
        return new ArrayList<>(List.of(bass(.08f, 2, 1, 1), bass(.29f, 8, 1, 1),
                bass(.36f, 6, -1, 2), bass(.36f, 8, -1, 2), bass(.74f, 10, 1, 1)));
    }

    @Test
    public void displacedQuarterAndHalfShareTheSecondBeatWithOrWithoutClosingAttack() {
        for (int count : new int[] {4, 5}) {
            var notes = displacedDyad().subList(0, count);
            for (boolean batch : new boolean[] {false, true}) {
                try (var session = batch ? ScoreNoteTiming.beginTimingSession() : null) {
                    for (int i = 0; i < count; i++) {
                        var p = ScoreNoteTiming.writtenPlacement(notes.get(i), notes, 3).orElseThrow();
                        assertEquals(i == 0 ? 0 : i == 4 ? 2 : 1, p.onsetBeats(), 1e-9);
                        assertEquals(i == 2 || i == 3 ? 2 : 1, p.durationBeats(), 1e-9);
                    }
                }
            }
        }
    }

    @Test
    public void incompleteUnisonOrConflictingRhythmCannotSupplyTheSecondBeat() {
        var notes = displacedDyad();
        var moving = notes.get(1);
        for (var replacement : List.of(moving.withLeadingRest(.5f), moving.withStemDirection(-1),
                moving.withBeamAndStem(1, 1, 0), moving.withStaffStep(7),
                moving.withPositionInMeasure(.13f), moving.withWrittenAccidental(-1))) {
            notes.set(1, replacement);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(replacement, notes, 3)));
        }
        notes.set(1, moving);
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(moving, notes, 4)));
        notes.set(4, notes.get(4).withPositionInMeasure(.42f));
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(moving, notes, 3)));
    }

    @Test
    public void graceBeforeTiedHoldCannotDelayTheClosingEighth() {
        var prefix = new ScoreNoteEvent(2, .02f, 9, 0, 2, .2f, false, 0, 1)
                .withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        var tie = new ScoreNoteEvent(2, .16f, 9, 0, 2, .2f, true, 1, 0)
                .withBeamAndStem(0, 1, 2f);
        var first = new ScoreNoteEvent(2, .16f, 5, 0, 2, .3f, false, 0, 0)
                .withBeamAndStem(0, -1, 2f);
        var middle = new ScoreNoteEvent(2, .71f, 4, 0, 2, .3f, false, 0, 1).withStemDirection(-1);
        var last = new ScoreNoteEvent(2, .88f, 3, 0, 2, .3f, false, 0, 1).withStemDirection(-1);
        assertEquals(2.5, ScoreNoteTiming.writtenPlacement(last,
                List.of(prefix, first, tie, middle, last), 3).orElseThrow().onsetBeats(), 0);
        var attack = tie.withoutIncomingTie();
        assertEquals(2.5, ScoreNoteTiming.writtenPlacement(last,
                List.of(prefix, attack, first, middle, last), 3).orElseThrow().onsetBeats(), 0);
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(last,
                List.of(attack, first, middle.withStemDirection(1), last), 3)));
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(last,
                List.of(tie, first.withFollowingRest(.5f), middle, last), 3)));
    }
}
