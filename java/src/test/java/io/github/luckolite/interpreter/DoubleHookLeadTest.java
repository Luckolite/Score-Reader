// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DoubleHookLeadTest {
    private static ScoreNoteEvent note(float x, int staff, int dots, float lead) {
        return new ScoreNoteEvent(0, x, 4, staff, 2, staff == 0 ? .28f : .72f, false,
                dots, 2 - dots, 2, 0, 1, 0, 0, 30, false, lead);
    }

    private static OmrScoreInterpreter.RestLead read(boolean present, int bands, float attack) {
        return read(present, bands, attack, 0);
    }

    private static OmrScoreInterpreter.RestLead read(boolean present, int bands, float attack, int stem) {
        int width = 500, height = 200;
        byte[] gray = new byte[width * height], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 235);
        for (int i = 0; i < bands; i++) {
            int mid = 88 - (40 - 16 * i);
            int left = i == 0 ? 29 : 24;
            for (int y = mid - 3; y <= mid + 3; y++)
                for (int x = left; x < left + (i == 2 ? 4 : 9); x++) {
                    gray[y * width + x] = 42;
                    labels[y * width + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
        }
        var notes = List.of(note(.06f, 1, 1, 0).withBeamAndStem(1, 1),
                note(.13f, 0, 0, present ? .5f : 0),
                note(.20f, 0, 0, 0), note(.27f, 0, 0, 0), note(attack, 1, 0, 0).withBeamAndStem(stem == 0 ? 2 : 1, 1),
                note(.34f, 0, 0, 0), note(.34f, 1, 0, 0).withBeamAndStem(1, stem));
        return EnsembleRestRecovery.recoverDoubleHookLead(notes,
                present ? List.of(new ScoreRestEvent(0, .06f, .32f, .2f, 0, 2, .5)) : List.of(),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(24, 88, 16, 0, 2)),
                labels, gray, gray.clone(), width, height);
    }

    @Test public void missingAndMergedHooksAgreeOnRestAndAttack() {
        for (boolean present : new boolean[]{true, false}) {
            var lead = read(present, 3, .27f);
            assertNotNull(lead);
            assertEquals(1, lead.rests().size());
            assertEquals(.25, lead.rests().get(0).durationBeats(), 0);
            assertEquals(.25, lead.notes().get(1).leadingRestBeats(), 0);
        }
    }

    @Test public void lostSecondaryBeamRequiresNewOpposedGroup() {
        assertNull(read(false, 3, .27f, 1));
        var lead = read(false, 3, .27f, -1);
        assertNotNull(lead);
        assertEquals(2, lead.notes().get(4).beamCount());
    }

    @Test public void requireTailAndOppositeStaffAlignment() {
        assertNull(read(true, 2, .27f));
        assertNull(read(false, 3, .34f));
        assertNull(read(false, 0, .27f));
    }

    private static OmrScoreInterpreter.RestLead octaves(int hooks, int interval) {
        int w = 500, h = 400;
        byte[] g = new byte[w*h], labels = new byte[g.length];
        Arrays.fill(g, (byte) 245);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int x = staff == 0 ? 30 : 100;
            int bottom = staff == 0 ? 88 : 288;
            for (int i = 0; i < (staff == 0 ? hooks : 3); i++) {
                int mid = bottom - 40 + 16 * i;
                for (int y = mid - 3; y <= mid + 3; y++)
                    for (int col = x - 4; col < x + (i == 2 ? 0 : 5); col++)
                        g[y*w+col] = 42;
            }
        }
        for (int col : new int[]{0, 1, 2, 3, 3}) {
            boolean lower = col == 0 || notes.size() == 8;
            for (int step : new int[]{1, 1 + interval}) {
                var n = note(.06f + col * .07f, lower ? 1 : 0, 0, col == 1 ? .5f : 0)
                        .withStaffStep(step).withBeamAndStem(col == 0 || col == 2 ? 1 : 2, lower ? 1 : -1);
                notes.add(col == 0 ? n.withFollowingRest(.5f) : n);
            }
        }
        return EnsembleRestRecovery.recoverOctaveHookRests(notes,
                List.of(new ScoreRestEvent(0, .06f, .16f, .10f, 0, 2, .5),
                        new ScoreRestEvent(0, .20f, .66f, .10f, 1, 2, .5)),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(24, 88, 16, 0, 2),
                        new SixteenthRestDetector.Staff(224, 288, 16, 1, 2)),
                labels, g, g.clone(), w, h);
    }

    @Test public void exchangedRestsCorrectBothHeadsAndPreserveTheirOwners() {
        var result = octaves(3, 7);
        assertNotNull(result);
        for (var r : result.rests()) assertEquals(.25, r.durationBeats(), 0);
        for (int i = 0; i < 2; i++) {
            assertEquals(.25, result.notes().get(i).followingRestBeats(), 0);
            assertEquals(.25, result.notes().get(i+2).leadingRestBeats(), 0);
            assertEquals(2, result.notes().get(i+4).beamCount());
        }
        assertNull(octaves(2, 7));
        assertNull(octaves(3, 6));
    }

    private static ScoreNoteEvent bassPairNote(float x, int staff, int step, int stem, int dots) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .2f : .7f, false, dots, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, staff == 0 ? 30 : 18, false, 0,
                false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void dottedBassTailNeedsIndependentEighthAnchors() {
        var notes = new java.util.ArrayList<>(java.util.List.of(
                bassPairNote(.05f, 1, -6, 1, 1), bassPairNote(.051f, 1, 1, 1, 1),
                bassPairNote(.21f, 1, 5, 1, 0), bassPairNote(.28f, 1, 7, -1, 0),
                bassPairNote(.28f, 1, 11, -1, 0), bassPairNote(.39f, 1, 3, -1, 0),
                bassPairNote(.05f, 0, 3, 1, 0), bassPairNote(.16f, 0, 2, 1, 0),
                bassPairNote(.28f, 0, 4, -1, 0), bassPairNote(.39f, 0, 6, -1, 0)));
        var repaired = EnsembleRestRecovery.closeDottedBassOctaves(notes, java.util.List.of());
        assertEquals(2, repaired.get(2).beamCount());
        assertEquals(1, notes.get(2).beamCount());
        assertSame(repaired, EnsembleRestRecovery.closeDottedBassOctaves(repaired, java.util.List.of()));
        notes.set(8, bassPairNote(.34f, 0, 4, -1, 0));
        assertSame(notes, EnsembleRestRecovery.closeDottedBassOctaves(notes, java.util.List.of()));
        notes.set(8, bassPairNote(.28f, 0, 4, -1, 0));
        notes.set(7, bassPairNote(.16f, 0, 2, 1, 1));
        assertSame(notes, EnsembleRestRecovery.closeDottedBassOctaves(notes, java.util.List.of()));
    }

    @Test public void tiedLowerOctaveClosesDottedPairOnlyAtAlignedNextAttack() {
        for (float anchor : new float[]{.55f, .57f}) {
            var notes = new java.util.ArrayList<ScoreNoteEvent>();
            for (int step : new int[]{0, 7}) {
                notes.add(bassPairNote(.34f, 0, step, -1, 1));
                notes.add(bassPairNote(.48f, 0, step, -1, 0));
                notes.add(bassPairNote(.55f, 0, step, -1, 0).withBeamCount(2));
                notes.add(bassPairNote(anchor, 1, step, 1, 0).withBeamAndStem(0, 1, 1)
                        .withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
            }
            EnsembleRestRecovery.closeDottedOctaveBeforeTie(notes, List.of(0, 4, 1, 5, 2, 6, 3, 7), .34f, .07f);
            for (int i : new int[]{1, 5}) assertEquals(anchor == .55f ? 2 : 1, notes.get(i).beamCount());
        }
    }

    @Test public void aSecondRailMustEndAtTheMiddleOctave() {
        int w = 160, h = 140;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 240);
        for (int y = 44; y <= 50; y++) Arrays.fill(ink, y * w + 25, y * w + 106, (byte) 30);
        assertFalse(EnsembleRestRecovery.pairedOctaveSecondary(ink, ink.clone(), w, h, 25, 101, 16, 40));
        for (int y = 56; y <= 62; y++) Arrays.fill(ink, y * w + 25, y * w + 66, (byte) 30);
        assertTrue(EnsembleRestRecovery.pairedOctaveSecondary(ink, ink.clone(), w, h, 25, 101, 16, 40));
        byte[] raw = ink.clone();
        for (int y = 56; y <= 62; y++) Arrays.fill(raw, y * w + 65, y * w + 106, (byte) 30);
        assertFalse(EnsembleRestRecovery.pairedOctaveSecondary(ink, raw, w, h, 25, 101, 16, 40));
    }

    @Test public void upperFigureAndFollowingChordBoundFourBassSixteenths() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i <= 4; i++) {
            float x = .32f + i * .06f;
            notes.add(note(x, 1, 0, 0).withBeamAndStem(i == 4 ? 1 : i == 2 ? 3 : 2, i == 4 ? -1 : 1));
            if (i != 3) notes.add(note(x, 0, 0, 0).withBeamAndStem(i == 2 ? 1 : 2, -1));
        }
        assertSame(notes, EnsembleRestRecovery.closeIsolatedBassSubdivision(notes, List.of()));
        notes.add(note(.56f, 1, 0, 0).withStaffStep(8).withBeamAndStem(1, -1));
        var repaired = EnsembleRestRecovery.closeIsolatedBassSubdivision(notes, List.of());
        assertEquals(2, repaired.get(4).beamCount());
        assertEquals(3, notes.get(4).beamCount());
        notes.set(6, notes.get(6).withBeamCount(3));
        assertSame(notes, EnsembleRestRecovery.closeIsolatedBassSubdivision(notes, List.of()));
    }

    @Test public void mislabeledSpaceRequiresFilledInkAndAnAttachedStem() {
        int w = 80;
        byte[] ink = new byte[w * w], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 235);
        for (int y = 33; y <= 47; y++)
            for (int x = 30; x <= 50; x++) {
                ink[y * w + x] = 45;
                labels[y * w + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        assertFalse(BassClefHeaders.maskedSpaceInk(labels, ink, ink.clone(), w, w, 40, 40, 16));
        for (int y = 41; y <= 62; y++) {
            ink[y * w + 31] = 45;
            labels[y * w + 31] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        assertTrue(BassClefHeaders.maskedSpaceInk(labels, ink, ink.clone(), w, w, 40, 40, 16));
        byte[] raw = ink.clone();
        raw[40 * w + 40] = (byte) 235;
        assertFalse(BassClefHeaders.maskedSpaceInk(labels, ink, raw, w, w, 40, 40, 16));
    }

    @Test public void requireARepeatedUpperFigureBeforeLengtheningTheHeldNote() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) notes.add(note(.40f + i * .06f, 1, 0, 0).withBeamAndStem(2, 1));
        for (int i : new int[]{3, 5}) notes.add(note(.64f, 1, 0, 0).withStaffStep(i).withBeamAndStem(1, -1));
        for (int i : new int[]{0, 1, 2, 4, 5, 6})
            notes.add(note(.40f + i * .06f, 0, 0, 0).withStaffStep(6 - i % 4)
                    .withBeamAndStem(i == 6 ? 1 : 2, -1));
        var fixed = EnsembleRestRecovery.closeIsolatedBassSubdivision(notes, List.of());
        assertEquals(1, fixed.get(8).beamCount());
        assertEquals(2, notes.get(8).beamCount());
        notes.set(11, notes.get(11).withStaffStep(7));
        assertSame(notes, EnsembleRestRecovery.closeIsolatedBassSubdivision(notes, List.of()));
    }

    @Test public void separateHookRequiresSupportedBulbAndNarrowTailOnBothPlanes() {
        int w = 80;
        var ink = new byte[w * w];
        var labels = ink.clone();
        Arrays.fill(ink, (byte) 240);
        for (int y = 27; y < 34; y++)
            for (int x = 30; x < 38; x++) {
                labels[y*w+x] = OmrMeasurePostProcessor.STEM_OR_REST;
                ink[y*w+x] = 40;
            }
        assertFalse(EnsembleRestRecovery.singleHookInk(labels, ink, ink.clone(), w, w, 40, 30, 16));
        for (int y = 30; y <= 52; y++) {
            int x = 45 - Math.round(.44f * (y - 30));
            Arrays.fill(ink, y*w+x-1, y*w+x+2, (byte) 40);
        }
        assertTrue(EnsembleRestRecovery.singleHookInk(labels, ink, ink.clone(), w, w, 40, 30, 16));
        var raw = ink.clone();
        Arrays.fill(raw, 46*w, 47*w, (byte) 240);
        assertFalse(EnsembleRestRecovery.singleHookInk(labels, ink, raw, w, w, 40, 30, 16));
    }
}
