// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DyadPrefixRestTest {
    private static final int W = 240, H = 176, G = 16, X = 54, Y = 72;
    private final byte[] labels = new byte[W * H];
    private final byte[] ink = new byte[W * H];
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(32f/W, 192f/W, .2f, .9f));

    private void shape(boolean upper, boolean lower, boolean tail) {
        Arrays.fill(ink, (byte) 215);
        Arrays.fill(labels, (byte) 0);
        for (int y = Y - 6; y <= Y + 38; y++) {
            for (int x = X - G; x <= X + G + 3; x++) {
                if (upper && Math.hypot(x - X, y - Y) <= G * .31
                        || lower && Math.hypot(x - X + G / 2, y - Y - G) <= G * .31
                        || tail && y >= Y && Math.abs(x - X - .88 * G + .58 * (y - Y)) <= 1.5) {
                    ink[y * W + x] = 45;
                    labels[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
            }
        }
    }

    private ScoreNoteEvent head(float position, int step, int beams, float beats) {
        return new ScoreNoteEvent(0, position, step, 0, 1, (120f - step * G / 2) / H,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats);
    }

    private List<ScoreRestEvent> recover(List<ScoreRestEvent> rests, float ending, byte[] raw) {
        var notes = List.of(head(.25f, 0, 2, 0), head(.25f, -2, 2, 0), head(.48f, 1, 1, 0),
                head(.75f, 0, 0, ending));
        return RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                rests, notes, bars, labels, ink, raw, W, H);
    }

    @Test public void completeShapeClosesTheColumnDeficit() {
        shape(true,true,true);
        var rests = recover(List.of(),1,ink.clone());
        assertEquals(1, rests.size());
        assertEquals(.25, rests.get(0).durationBeats(), 0);
        assertTrue(rests.get(0).positionInMeasure() < .25f);
        assertSame(rests, recover(rests, 1, ink.clone()));
    }

    @Test public void bothBulbsAndDescendingTailAreRequired() {
        for (int missing = 0; missing < 3; missing++) {
            shape(missing != 0, missing != 1, missing != 2);
            assertTrue(recover(List.of(),1,ink.clone()).isEmpty());
        }
    }

    @Test public void rejectContradictoryOrMissingEvidence() {
        shape(true,true,true);
        byte[] blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 230);
        assertTrue(recover(List.of(),1,blank).isEmpty());
        assertTrue(recover(List.of(),1,ink).isEmpty());
        assertTrue(recover(List.of(),.5f,ink.clone()).isEmpty());
        Arrays.fill(labels, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(recover(List.of(),1,ink.clone()).isEmpty());
    }

    @Test public void onlyAnOverlappingSingleEighthCanBeReconsidered() {
        shape(true,true,true);
        var prior = new ScoreRestEvent(0, .14f, (Y + G) / (float) H, .14f, 0, 1, .5);
        var unrelated = new ScoreRestEvent(0, .8f, (Y + G) / (float) H, .14f, 0, 1, .5);
        var notes = List.of(head(.25f, 0, 2, 0), head(.25f, -2, 2, 0), head(.48f, 1, 1, 0),
                head(.75f, 0, 0, 1).withArticulations(NoteOrnament.withTremolo(0, 2)));
        var kept = List.of(prior);
        assertSame(kept, recover(kept, 1, ink.clone()));
        var corrected = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                kept, notes, bars, labels, ink, ink.clone(), W, H);
        assertEquals(1, corrected.size());
        assertEquals(.25, corrected.get(0).durationBeats(), 0);
        for (var ambiguous : List.of(List.of(prior, unrelated), List.of(unrelated))) {
            assertSame(ambiguous, RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                    ambiguous, notes, bars, labels, ink, ink.clone(), W, H));
        }
    }
    private void band(int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                ink[y * W + x] = 30;
                labels[y * W + x] = OmrMeasurePostProcessor.SYMBOL;
            }
    }

    @Test public void secondaryHookRequiresTheRailAndOneSidedInk() {
        for (int variant = 0; variant <= 3; variant++) {
            shape(true, true, true);
            if (variant != 1) band(80, 117, 69, 76);
            if (variant != 2) band(80, 91, 84, 91);
            if (variant == 3) band(67, 79, 84, 91);
            assertEquals(variant == 0, RawBeamedTwoBulbRests.openingHook(
                    labels, ink, ink.clone(), W, H, 72, 108, 120, G));
        }
    }
    @Test public void reviseQuarterOnlyWithBothRestAndHookEvidence() {
        var prior = new ScoreRestEvent(0, .14f, (Y + G) / (float) H, .14f, 0, 1, 1);
        int marks = NoteOrnament.withTremolo(0, 2);
        var notes = List.of(head(.25f, 0, 1, 0).withArticulations(marks),
                head(.25f, -2, 1, 0).withArticulations(marks), head(.48f, 1, 1, 0),
                head(.75f, 0, 0, 1).withArticulations(marks));
        var kept = List.of(prior);
        for (int variant = 0; variant < 3; variant++) {
            shape(true, variant != 2, true);
            band(80, 117, 69, 76);
            if (variant != 1) band(80, 91, 84, 91);
            var fixes = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
            var rests = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                    kept, notes, bars, labels, ink, ink.clone(), W, H, fixes);
            if (variant == 0) {
                assertEquals(.25, rests.get(0).durationBeats(), 0);
                assertEquals(2, fixes.size());
                for (var n : fixes.values()) {
                    assertEquals(2, n.beamCount());
                    assertEquals(0, NoteOrnament.tremoloBeams(n.articulations()));
                }
            } else {
                assertSame(kept, rests);
                assertTrue(fixes.isEmpty());
            }
        }
    }

    private List<ScoreNoteEvent> repeatedDyads() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++) {
            float position = .25f + i * .17f;
            notes.add(head(position, 0, 2 - i % 2, 0));
            notes.add(head(position, -2, 2 - i % 2, 0));
        }
        return notes;
    }

    private List<ScoreRestEvent> tryRepeated(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes) {
        return RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                rests, notes, bars, labels, ink, ink.clone(), W, H);
    }

    @Test public void repeatedChordsRecheckOnlyTheOverlappingPrintedRest() {
        shape(true, true, true);
        var notes = repeatedDyads();
        for (double duration : new double[]{.5, 1}) {
            var prior = List.of(new ScoreRestEvent(0, .14f, (Y + G) / (float) H, .14f, 0, 1, duration));
            var fixed = tryRepeated(prior, notes);
            assertEquals(1, fixed.size());
            assertEquals(.25, fixed.get(0).durationBeats(), 0);
            assertSame(fixed, tryRepeated(fixed, notes));
        }
        var away = List.of(new ScoreRestEvent(0, .03f, (Y + G) / (float) H, .14f, 0, 1, 1));
        assertSame(away, tryRepeated(away, notes));
    }

    @Test public void keyMaskCanCoverABulbButNeverAHead() {
        shape(true, true, true);
        var notes = repeatedDyads();
        for (int i = 0; i < labels.length; i++)
            if (i / W <= Y + 5 && labels[i] != 0) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertEquals(1, tryRepeated(List.of(), notes).size());
        for (int i = 0; i < labels.length; i++)
            if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY) labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(tryRepeated(List.of(), notes).isEmpty());
    }

    @Test public void rejectSingleFlagMissingShaftAndInconsistentChords() {
        var prior = List.of(new ScoreRestEvent(0, .14f, (Y + G) / (float) H, .14f, 0, 1, .5));
        var notes = repeatedDyads();
        shape(true, false, true);
        assertSame(prior, tryRepeated(prior, notes));
        shape(true, true, false);
        assertSame(prior, tryRepeated(prior, notes));
        shape(true, true, true);
        notes.set(9, head(.93f, -3, 2, 0));
        assertSame(prior, tryRepeated(prior, notes));
        notes.set(9, head(.93f, -2, 1, 0));
        assertSame(prior, tryRepeated(prior, notes));
        notes.set(8, head(.93f, 0, 1, 0));
        assertSame(prior, tryRepeated(prior, notes));
    }

    private List<ScoreNoteEvent> entrance(int secondBeams) {
        return List.of(head(.25f, 1, 2, 0).withStemDirection(1),
                head(.25f, -3, 2, 0).withStemDirection(1),
                head(.52f, 1, secondBeams, 0).withStemDirection(1),
                head(.52f, -3, secondBeams, 0).withStemDirection(1));
    }

    private void raised(boolean upper, boolean lower, boolean tail, boolean hook) {
        shape(upper, lower, tail);
        for (byte[] raster : new byte[][] {ink, labels})
            System.arraycopy(raster, 13 * W, raster, 0, (H - 13) * W);
        band(80, 82, 56, 134);
        band(80, 124, 51, 61);
        band(20, 170, 71, 73);
        if (hook) band(80, 92, 67, 77);
    }

    @Test public void raisedRestAndHookProveTheFirstBeatWithoutSettledClosingVoices() {
        raised(true, true, true, true);
        for (double prior : new double[] {0, .5, 1}) {
            List<ScoreRestEvent> old = prior == 0 ? List.of()
                    : List.of(new ScoreRestEvent(0, .14f, .42f, .20f, 0, 1, prior));
            var updated = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                    old, entrance(1), bars, labels, ink, ink.clone(), W, H);
            assertEquals(1, updated.size());
            assertEquals(.25, updated.get(0).durationBeats(), 0);
        }
    }

    @Test public void raisedGlyphDoesNotOverrideAnotherVoiceOrAContradictoryRaster() {
        var old = List.of(new ScoreRestEvent(0, .14f, .42f, .20f, 0, 1, 1));
        for (int i = 0; i < 4; i++) {
            raised(i != 0, i != 1, i != 2, i != 3);
            assertSame(old, RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                    old, entrance(1), bars, labels, ink, ink.clone(), W, H));
        }
        raised(true, true, true, true);
        var blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 240);
        assertSame(old, RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                old, entrance(1), bars, labels, ink, blank, W, H));
        assertSame(old, RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                old, entrance(2), bars, labels, ink, ink.clone(), W, H));
        var unrelated = List.of(new ScoreRestEvent(0, .8f, .42f, .20f, 0, 1, 1));
        assertSame(unrelated, RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                unrelated, entrance(1), bars, labels, ink, ink.clone(), W, H));
    }

    @Test public void thePrintedHookCanResolvePendingStemsButNeverContradictKnownOnes() {
        var pending = entrance(1).stream().map(n -> n.withStemDirection(0)).toList();
        raised(true, true, true, true);
        var found = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(), pending, bars, labels, ink, ink.clone(), W, H);
        assertEquals(1, found.size());
        assertEquals(.25, found.get(0).durationBeats(), 0);
        for (int i = 0; i < 2; i++) {
            var opposed = new java.util.ArrayList<>(pending);
            opposed.set(i, opposed.get(i).withStemDirection(-1));
            assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                    List.of(), opposed, bars, labels, ink, ink.clone(), W, H).isEmpty());
        }
        raised(true, true, true, false);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(), pending, bars, labels, ink, ink.clone(), W, H).isEmpty());
    }

    private List<ScoreRestEvent> mixed(List<ScoreRestEvent> existing, byte[] raw, int beams) {
        return mixed(existing, raw, beams, false);
    }

    private List<ScoreRestEvent> mixed(List<ScoreRestEvent> existing, byte[] raw, int beams, boolean tied) {
        var top = head(.25f, 1, 1, 0);
        if (tied) top = top.withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        var notes = List.of(top, head(.25f, -4, 1, 0),
                head(.44f, 1, beams, 0), head(.44f, -4, 2, 0),
                head(.78f, 3, 2, 0), head(.78f, -2, 2, 0),
                head(.98f, 3, 2, 0), head(.98f, -2, 2, 0));
        return OmrScoreInterpreter.mixedDyadRests(existing,
                notes.stream().map(n -> n.withBeamAndStem(n.beamCount(), 1)).toList(),
                bars, labels, ink, raw, W, H);
    }

    @Test public void bothLiteralBodiesAreRequiredAcrossTwoBeamedDyads() {
        shape(true, true, true);
        for (int y = 56; y <= 120; y += G)
            Arrays.fill(ink, y * W + 96, y * W + 190, (byte) 0);
        byte[] missing = ink.clone();
        for (int y = 78; y < 88; y++)
            Arrays.fill(ink, y * W + 121, y * W + 134, (byte) 0);
        for (int i = 1; i < G - 1; i++) ink[(88+i) * W + 130 - Math.round(.66f*i)] = 0;
        var recovered = mixed(List.of(), ink.clone(), 2);
        assertEquals(2, recovered.size());
        assertEquals(.25, recovered.get(0).durationBeats(), 0);
        assertEquals(.5, recovered.get(1).durationBeats(), 0);
        assertSame(recovered, mixed(recovered, ink.clone(), 2));
        assertTrue(mixed(List.of(), missing, 2).isEmpty());
        assertTrue(mixed(List.of(), ink.clone(), 2, true).isEmpty());
        assertTrue(mixed(List.of(), ink.clone(), 1).isEmpty());
        var unrelated = List.of(new ScoreRestEvent(0, .36f, .5f, .25f, 0, 1, .5));
        assertSame(unrelated, mixed(unrelated, ink.clone(), 2));
        var longer = new ScoreRestEvent(0, .14f, .5f, .25f, 0, 1, .5);
        assertEquals(recovered, mixed(List.of(longer), ink.clone(), 2));
    }

    @Test public void remeasuredBeamStillNeedsTheWholeRaisedRest() {
        var notes = new java.util.ArrayList<>(entrance(2));
        notes.add(head(.75f, 1, 0, 1));
        notes.add(head(.75f, -3, 0, 1));
        for (int omit = 0; omit <= 4; omit++) {
            raised(omit != 1, omit != 2, omit != 3, omit != 4);
            var found = RawBeamedTwoBulbRests.verifiedDyadLead(
                    notes, bars.get(0), labels, ink, ink.clone(), W, H, G);
            if (omit == 0) {
                assertNotNull(found);
                assertEquals(.25, found.durationBeats(), 0);
                assertEquals(2, notes.get(2).beamCount());
            } else assertNull(found);
        }
    }

    @Test public void pooledSlopeNeedsParallelEdgesAndTheSameOverallLimit() {
        assertTrue(OmrScoreInterpreter.parallelDyadRise(4.7f,5.04f,35));
        assertTrue(OmrScoreInterpreter.parallelDyadRise(-5.04f,-4.7f,35));
        assertFalse(OmrScoreInterpreter.parallelDyadRise(4.2f,5.04f,35));
        assertFalse(OmrScoreInterpreter.parallelDyadRise(5.0f,5.04f,35));
    }

    @Test public void aSeparatedSharpCanShareItsMaskWithBothRestBulbs() {
        var first = head(.45f,1,1,0).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
        var notes = new java.util.ArrayList<>(List.of(head(.45f,-2,1,0),first,
                head(.72f,-2,1,0),head(.72f,1,1,0).withIncomingTie(ScoreNoteEvent.ACCIDENTAL_SHARP),
                head(.92f,-2,0,1),head(.92f,1,0,1)));
        for (int omit = 0; omit <= 3; omit++) {
            shape(omit != 1, omit != 2, omit != 3);
            for (int i=0; i<labels.length; i++)
                if (labels[i] != 0) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            var rest = RawBeamedTwoBulbRests.verifiedDyadLead(notes,bars.get(0),labels,ink,ink.clone(),W,H,G);
            if (omit != 0) {
                assertNull(rest);
                continue;
            }
            assertNotNull(rest);
            assertEquals(.25,rest.durationBeats(),0);
            assertEquals((X-32f)/160,rest.positionInMeasure(),.02f);
            var absent = new byte[ink.length];
            Arrays.fill(absent,(byte)240);
            assertNull(RawBeamedTwoBulbRests.verifiedDyadLead(notes,bars.get(0),labels,ink,absent,W,H,G));
            notes.set(1,head(.45f,1,1,0));
            assertNull(RawBeamedTwoBulbRests.verifiedDyadLead(notes,bars.get(0),labels,ink,ink.clone(),W,H,G));
            notes.set(1,first);
        }
    }
}
