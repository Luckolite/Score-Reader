// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Original two-rail fragment with inclined chord stems and optional rests. */
public final class InclinedDyadBeamTest {
    private static final int W = 320, H = 220, GAP = 12;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];
    private final byte[] source;
    private final List<Object> printed = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<ScoreRestEvent> rests = new ArrayList<>(), existing = new ArrayList<>();

    public InclinedDyadBeamTest() throws Exception {
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 6; i++) {
            int col = i / 2, shift = i % 2 == 0 ? 1 : 0;
            int dx = col == 2 ? 144 : col * 48;
            int x = 80 + dx - shift * 3, y = 100 + dx / 4 + shift * 24;
            var note = new ScoreNoteEvent(0, (x - 20) / 260f, 1 - shift * 4, 0, 1,
                    y / (float) H, false, 0, i == 1 ? 2 : 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
            notes.add(note);
            printed.add(IncomingTieGridScenes.make("DetectedNote", note,
                    IncomingTieGridScenes.make("Component", 120, x - 8, x + 8, y - 5, y + 5, (float) x, (float) y),
                    (float) GAP));
        }
        for (int dx : new int[] {0,48}) {
            int top = 61 + dx / 4;
            for (int t = 0; t <= 63; t++) gray[(top + t) * W + 91 + dx - Math.round(t / 8f)] = 0;
        }
        for (int x = 91; x <= 139; x++) {
            int top = 61 + Math.round((x - 91) / 4f);
            for (int y = top - 3; y <= top + 3; y++) {
                gray[y * W + x] = 0;
                gray[(y + GAP) * W + x] = 0;
            }
        }
        for (int x : new int[] {48,180}) {
            int middle = 82 + (x - 80) / 4;
            for (int y = middle - 8; y < middle; y++)
                for (int j = x - 7; j <= x + 2; j++) gray[y * W + j] = 0;
            for (int t = 0; t < 10; t++) {
                int k = (middle + t) * W + x - Math.round(t * .7f);
                labels[k] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[k] = 0;
            }
        }
        source = gray.clone();
    }

    private int solve() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("restoreInclinedDyadBeams",
                List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class,
                List.class, List.class, List.class, java.util.IdentityHashMap.class, java.util.IdentityHashMap.class);
        method.setAccessible(true);
        return ((java.util.Map<?, ?>) method.invoke(null, printed, notes, labels, gray, source, W, H,
                List.of(new MeasureRegion(20f / W, 280f / W, 0, 1)), existing, rests,
                new java.util.IdentityHashMap<>(), new java.util.IdentityHashMap<>())).size();
    }

    @Test public void twoStemsAndTwoRestsCloseTheBar() throws Exception {
        assertEquals(4, solve());
        assertEquals(2, rests.size());
        for (int i = 0; i < 6; i++) {
            assertEquals(i < 4 ? 2 : 1, notes.get(i).beamCount());
            assertEquals(i < 2 ? .5 : i < 4 ? .75 : 1.5,
                    ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
        }
    }

    @Test public void missingReturnInSourceBlocksTransfer() throws Exception {
        for (int x = 103; x < 121; x++) {
            int y = 73 + Math.round((x - 91) / 4f);
            for (int j = y - 3; j <= y + 3; j++) source[j * W + x] = (byte) 255;
        }
        assertEquals(0, solve());
    }

    private void shadeSeam(int prepared, int original) {
        for (int x = 96; x < 134; x++) {
            int y = 61 + Math.round((x - 91) / 4f);
            for (int j = y + 4; j <= y + 8; j++) {
                gray[j * W + x] = (byte) (j == y + 6 ? prepared : 34);
                source[j * W + x] = (byte) (j == y + 6 ? original : 32);
            }
        }
    }

    @Test public void shadedSeamSeparatesThickRailsOnBothPlanes() throws Exception {
        shadeSeam(106, 84);
        assertEquals(4, solve());
    }

    @Test public void brighteningOnlyOnePlaneCannotSplitOneStroke() throws Exception {
        shadeSeam(106, 32);
        assertEquals(0, solve());
    }

    @Test public void faintVariationsInsideOneStrokeAreNotASeam() throws Exception {
        shadeSeam(51, 54);
        assertEquals(0, solve());
    }

    private void earlyRailProof(boolean opposed) throws Exception {
        for (int i = 2; i < 4; i++) {
            int shift = i == 2 ? 1 : 0;
            int x = 128 - shift * 3, y = 112 + shift * 24;
            var note = notes.get(i).withBeamAndStem(2, opposed && i == 2 ? -1 : 1);
            notes.set(i, note);
            printed.set(i, IncomingTieGridScenes.make("DetectedNote", note,
                    IncomingTieGridScenes.make("Component", 120, x - 8, x + 8, y - 5, y + 5, (float) x, (float) y),
                    (float) GAP));
        }
        verifyRails();
    }

    private void verifyRails() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("confirmDyadRails",
                List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, labels, gray, source, W, H);
    }

    @Test public void splitFirstColumnIsReconciledBeforeRestAssignment() throws Exception {
        shadeSeam(106, 84);
        earlyRailProof(false);
        for (int i = 0; i < 4; i++) assertEquals(2, notes.get(i).beamCount());
    }

    private void hookBeforeSplit(boolean complete) throws Exception {
        notes.subList(4, 6).clear();
        printed.subList(4, 6).clear();
        for (int i = 2; i < 4; i++) {
            var n = notes.get(i).withBeamAndStem(2, 1);
            int x = i == 2 ? 125 : 128, y = i == 2 ? 136 : 112;
            notes.set(i, n);
            printed.set(i, IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 120, x-8, x+8, y-5, y+5, (float)x, (float)y),
                    (float) GAP));
        }
        for (int i = 0; i < 4; i++) {
            int x = 25 + (i/2) * 25, y = i%2 == 0 ? 124 : 100;
            var n = new ScoreNoteEvent(0, x / (float) W, i%2 == 0 ? -3 : 1, 0, 1, y / (float) H,
                    false, 0, i == 3 ? 2 : 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
            notes.add(i, n);
            printed.add(i, IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 120, x-8, x+8, y-5, y+5, (float)x, (float)y),
                    (float) GAP));
        }
        for (int x=0; x<65; x++) for (int y=45; y<133; y++) gray[y*W+x] = source[y*W+x] = (byte)255;
        for (int x : new int[]{31,56}) for (int y = 61; y <= 124; y++)
            gray[y*W+x] = source[y*W+x] = 0;
        for (int x = 31; x <= 56; x++) for (int y = 58; y <= 64; y++) {
            gray[y*W+x] = source[y*W+x] = 0;
            if (x >= 46 && complete) gray[(y+12)*W+x] = source[(y+12)*W+x] = 0;
        }
        verifyRails();
    }

    @Test public void aPrecedingHookRequiresIndependentInk() throws Exception {
        hookBeforeSplit(true);
        for (int i=0; i<8; i++) assertEquals(i<2 ? 1 : 2, notes.get(i).beamCount());
    }

    @Test public void aSubsequentBeamDoesNotProveAnAbsentHook() throws Exception {
        hookBeforeSplit(false);
        assertEquals(1, notes.get(2).beamCount());
    }

    @Test public void opposedVoicesKeepTheirIndependentCounts() throws Exception {
        earlyRailProof(true);
        assertEquals(1, notes.get(0).beamCount());
    }

    @Test public void missingSeamCannotUnifyCountsEarly() throws Exception {
        shadeSeam(106, 32);
        earlyRailProof(false);
        assertEquals(1, notes.get(0).beamCount());
    }

    @Test public void mergedSourceBandCannotSupplyTwoRails() throws Exception {
        for (int x = 94; x < 134; x++) {
            int y = 61 + Math.round((x - 91) / 4f);
            for (int j = y; j <= y + GAP; j++) source[j * W + x] = 0;
        }
        assertEquals(0, solve());
    }

    @Test public void disconnectedShaftDoesNotOwnBeam() throws Exception {
        for (int y = 86; y <= 94; y++) Arrays.fill(gray, y * W + 80, y * W + 96, (byte) 255);
        assertEquals(0, solve());
    }

    @Test public void missingSecondRestDoesNotMoveOpening() throws Exception {
        for (int y = 90; y < 120; y++) Arrays.fill(source, y * W + 160, y * W + 192, (byte) 255);
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
        assertEquals(0, notes.get(0).leadingRestBeats(), 0);
    }

    @Test public void conflictingStemDoesNotBecomeShared() throws Exception {
        notes.set(2, notes.get(2).withStemDirection(-1));
        assertEquals(0, solve());
    }

    @Test public void partialHookDoesNotBecomeCompleteRail() throws Exception {
        for (int x = 116; x < 138; x++) {
            int y = 73 + Math.round((x - 91) / 4f);
            for (int j = y - 3; j <= y + 3; j++) {
                if (j == y) continue;
                gray[j * W + x] = source[j * W + x] = (byte) 255;
            }
        }
        assertEquals(0, solve());
    }

    @Test public void onePlaneBulbCannotMoveAnAttack() throws Exception {
        for (int y = 65; y < 74; y++) Arrays.fill(source, y * W + 38, y * W + 55, (byte) 255);
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void restsRequireIndependentTailLabels() throws Exception {
        Arrays.fill(labels, (byte) 0);
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void existingRestPreventsDuplicatingOrRelocatingRests() throws Exception {
        existing.add(new ScoreRestEvent(0, .1f, .42f, .1f, 0, 1, .25));
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void unrelatedExtraAttackDoesNotCloseTheBar() throws Exception {
        notes.add(notes.get(5));
        printed.add(printed.get(5));
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void fullyAgreedSingleBeamIsNotOverridden() throws Exception {
        notes.set(1, notes.get(1).withBeamAndStem(1, 1));
        assertEquals(0, solve());
    }

    @Test public void visualLeadRequiresConfirmedInteriorRest() throws Exception {
        for (int y = 0; y < H; y++) Arrays.fill(labels, y * W, y * W + 65, (byte) 0);
        assertEquals(4, solve());
        assertEquals(2, rests.size());
    }

    @Test public void unlabelledInteriorRestDoesNotMoveClock() throws Exception {
        for (int y = 0; y < H; y++) Arrays.fill(labels, y * W + 150, y * W + W, (byte) 0);
        assertEquals(4, solve());
        assertTrue(rests.isEmpty());
    }

    private void horizontal(boolean doubleBeam) throws Exception {
        notes.subList(4, 6).clear();
        printed.clear();
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int shift = 1 - i % 2;
            int x = 80 + (i / 2) * 48 - shift * 3, y = 100 + shift * 24;
            printed.add(IncomingTieGridScenes.make("DetectedNote", notes.get(i),
                    IncomingTieGridScenes.make("Component", 120, x - 8, x + 8, y - 5, y + 5, (float) x, (float) y),
                    (float) GAP));
        }
        for (int x : new int[] {91, 139})
            for (int t = 0; t <= 63; t++) gray[(61 + t) * W + x - Math.round(t / 8f)] = 0;
        for (int y = 58; y <= 64; y++) {
            Arrays.fill(gray, y * W + 91, y * W + 140, (byte) 0);
            if (doubleBeam) Arrays.fill(gray, (y + GAP) * W + 90, (y + GAP) * W + 139, (byte) 0);
        }
        System.arraycopy(gray, 0, source, 0, gray.length);
    }

    @Test public void levelRailsAndLeaningShaftsResolveQuarterFallback() throws Exception {
        horizontal(true);
        notes.set(0, notes.get(0).withBeamAndStem(0, 1, 1));
        assertEquals(4, solve());
        for (var n : notes) {
            assertEquals(2, n.beamCount());
            assertEquals(0, n.unbeamedDurationBeats(), 0);
        }
    }

    @Test public void oneFullRailBetweenIsolatedDyads() throws Exception {
        horizontal(false);
        assertEquals(4, solve());
        for (var n : notes) assertEquals(1, n.beamCount());
    }

    @Test public void shortHookBlocksSingleRailTransfer() throws Exception {
        horizontal(false);
        for (int y = 70; y <= 76; y++) for (int x = 90; x < 104; x++)
            gray[y * W + x] = source[y * W + x] = 0;
        assertEquals(0, solve());
    }

    @Test public void missingShaftOnOnePlaneBlocksLevelRailTransfer() throws Exception {
        horizontal(true);
        for (int row = 82; row <= 102; row++) Arrays.fill(source, row * W + 128, row * W + 142, (byte) 255);
        assertEquals(0, solve());
    }

    private void finalFlag(boolean secondary) {
        for (int t = 0; t <= 63; t++) {
            int at = (97 + t) * W + 235 - Math.round(t / 8f);
            gray[at] = source[at] = 0;
            if (t >= 12 && t <= 15) gray[at + 4] = source[at + 4] = 0;
            if (t >= 18 && t <= 35) {
                gray[at + 10] = source[at + 10] = 0;
                if (secondary && t < 24) gray[at + 5] = source[at + 5] = 0;
            }
        }
        for (int i = 4; i <= 5; i++) notes.set(i, notes.get(i).withBeamAndStem(2, 1));
    }

    @Test public void detachedFlagHasOnlyOneReturn() throws Exception {
        finalFlag(false);
        assertEquals(6, solve());
        assertEquals(1, notes.get(4).beamCount());
        assertEquals(1, notes.get(5).beamCount());
    }

    @Test public void secondFlagPreventsChangingLastDyad() throws Exception {
        finalFlag(true);
        assertEquals(4, solve());
        assertEquals(2, notes.get(4).beamCount());
        assertEquals(2, notes.get(5).beamCount());
    }

    private void restPair(boolean subdivisions) throws Exception {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        notes.clear();
        printed.clear();
        for (int center : subdivisions ? new int[] {80, 176, 224} : new int[] {80, 176}) {
            for (int shift = 0; shift <= 1; shift++) {
                int y = 100 + 24 * shift;
                var note = new ScoreNoteEvent(0, (center - 20) / 260f, 1 - shift * 4, 0, 1,
                        y / (float) H, false, 0, subdivisions && center != 80 ? 2 : 1, 2, 0, 1, 0, 0, 30)
                        .withStemDirection(1);
                notes.add(note);
                printed.add(IncomingTieGridScenes.make("DetectedNote", note,
                        IncomingTieGridScenes.make("Component", 120, center - 8, center + 8, y - 5, y + 5,
                                (float) center, (float) y), (float) GAP));
            }
        }
        for (int x : new int[] {48, 132}) {
            int axis = 94;
            for (int y = axis - 8; y < axis; y++)
                Arrays.fill(gray, y * W + x - 7, y * W + x + 3, (byte) 0);
            for (int t = 0; t < 10; t++) {
                int k = (axis + t) * W + x - Math.round(t * .7f);
                labels[k] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[k] = 0;
            }
        }
        System.arraycopy(gray, 0, source, 0, gray.length);
    }

    @Test public void loweredEighthRestsDoNotNeedDisputedBeams() throws Exception {
        restPair(false);
        assertEquals(0, solve());
        assertEquals(2, rests.size());
        for (int i = 0; i < 4; i++)
            assertEquals(i < 2 ? .5 : 1.5, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
    }

    @Test public void sixteenthsCanFollowTheInteriorRest() throws Exception {
        restPair(true);
        assertEquals(0, solve());
        assertEquals(2, rests.size());
        for (int i = 0; i < 6; i++)
            assertEquals(i < 2 ? .5 : i < 4 ? 1.5 : 1.75,
                    ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
    }

    @Test public void lowerAliasOnOnlyOnePlaneIsNotARest() throws Exception {
        restPair(true);
        for (int y = 80; y <= 108; y++) Arrays.fill(source, y * W + 116, y * W + 147, (byte) 255);
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void splitDurationsBlockPairedRests() throws Exception {
        restPair(false);
        notes.set(2, notes.get(2).withBeamAndStem(2, 1));
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void quarterFallbackDoesNotBorrowRestTime() throws Exception {
        restPair(false);
        for (int j = 0; j < 2; j++) notes.set(j, notes.get(j).withBeamAndStem(0, 1, 1));
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void twoOpticalRestsWithoutLabelsCannotMoveClock() throws Exception {
        restPair(false);
        Arrays.fill(labels, (byte) 0);
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void noRestWhenSecondPulseFallsInsideADyad() throws Exception {
        restPair(true);
        for (int j = 0; j < 2; j++) {
            notes.set(j, notes.get(j).withBeamAndStem(2, 1));
            notes.set(j + 2, notes.get(j + 2).withBeamAndStem(1, 1));
        }
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void opposedVoicesCannotUseSingleStaffRestPair() throws Exception {
        restPair(false);
        notes.set(1, notes.get(1).withStemDirection(-1));
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void twoPossibleInteriorRestsAreAmbiguous() throws Exception {
        restPair(false);
        for (int row = 80; row <= 108; row++) for (int col = 120; col <= 138; col++) {
            int p = row * W + col;
            gray[p + 24] = gray[p];
            source[p + 24] = source[p];
            labels[p + 24] = labels[p];
        }
        assertEquals(0, solve());
        assertTrue(rests.isEmpty());
    }

    @Test public void shortHookAndStaffRuleAreNotCutsOnTheOpeningDyads() throws Exception {
        Arrays.fill(gray, (byte) 255);
        for (int y = 60; y <= 108; y += GAP)
            Arrays.fill(gray, y*W, (y+1)*W, (byte) 0);
        for (int x : new int[]{86, 122})
            for (int y = 70; y <= 120; y++)
                Arrays.fill(gray, y*W + x-1, y*W + x+2, (byte) 0);
        for (int y = 69; y <= 75; y++)
            Arrays.fill(gray, y*W + 86, y*W + 123, (byte) 0);
        for (int y = 81; y <= 87; y++)
            Arrays.fill(gray, y*W + 86, y*W + 94, (byte) 0);
        System.arraycopy(gray, 0, source, 0, gray.length);
        assertEquals(List.of(3,3,3,3,2,2), checkPrefix(false));
        checkPrefix(false, true);
        assertEquals(List.of(2,2,2,1,0,0), notes.stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(List.of(0,0,0,0,2,2), checkPrefix(true, true));
        assertEquals(List.of(2,2,1,1,0,0), notes.stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(List.of(0,0,0,0,2,2), checkPrefix(true));
        assertEquals(List.of(2,2,1,1,0,0), notes.stream().map(ScoreNoteEvent::beamCount).toList());
        for (int y = 81; y <= 87; y++)
            Arrays.fill(gray, y*W + 86, y*W + 123, (byte) 0);
        System.arraycopy(gray, 0, source, 0, gray.length);
        assertEquals(List.of(3,3,3,3,2,2), checkPrefix(true));
        checkPrefix(true, true);
        assertEquals(List.of(2,2,2,1,0,0), notes.stream().map(ScoreNoteEvent::beamCount).toList());
    }

    private List<Integer> checkPrefix(boolean rest) throws Exception {
        return checkPrefix(rest, false);
    }

    private List<Integer> checkPrefix(boolean rest, boolean splitBeam) throws Exception {
        notes.clear();
        printed.clear();
        for (int i = 0; i < 6; i++) {
            int x = 80 + (i / 2)*36, y = 108 + (i % 2)*GAP;
            var n = new ScoreNoteEvent(0, x/(float)W, -2*(i%2), 0, 1, y/(float)H, false, 0)
                    .withBeamAndStem(i < 4 ? (splitBeam && i == 3 ? 1 : 2) : 0, 1, i < 4 ? 0 : 1)
                    .withArticulations(NoteOrnament.withTremolo(0, i < 4 ? (splitBeam ? 0 : 3) : 2));
            notes.add(n);
            printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 100, x-6, x+6, y-5, y+5, (float)x, (float)y),
                    (float)GAP));
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("verifyHookedDyads",
                List.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class, List.class, byte[].class);
        method.setAccessible(true);
        var lead = new ScoreRestEvent(0, .1f, .5f, .1f, 0, 1, .25);
        method.invoke(null, printed, notes, rest ? List.of(lead) : List.of(), gray, source, W, H, List.of(), labels);
        return notes.stream().map(n -> NoteOrnament.tremoloBeams(n.articulations())).toList();
    }

    @Test public void aSeparateObliqueStrokeVetoesBeamletRecovery() {
        Arrays.fill(gray, (byte) 255);
        for (int x = -8; x <= 8; x++) {
            int center = 90 - Math.round(.6f*x);
            for (int y = center-2; y <= center+2; y++) gray[y*W + 86+x] = 0;
        }
        assertFalse(OmrScoreInterpreter.cleanBeamShoulder(gray, gray.clone(), W, H, 86, 0, 108, GAP, false));
    }

    @Test public void steepCompactBeamNeedsOneRailAndTwoAttachedShafts() {
        byte[] a = new byte[W*(H+20)], map = new byte[W*(H+20)];
        Arrays.fill(a,(byte) 245);
        for (int col = 80; col <= 104; col++) {
            int center = 68-(col-80)/2;
            for (int row = center-5; row <= center+5; row++) {
                a[row*W+col] = 50;
                map[row*W+col] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        for (int col : new int[]{80,104}) {
            for (int row = col == 80 ? 68 : 56; row <= (col == 80 ? 152 : 122); row++) {
                a[row*W+col] = 90;
                map[row*W+col] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        assertTrue(PrintedSingleBeamPath.compactLeap(map,a,a.clone(),W,H+20,16,70,152,94,92,122,1));
        byte[] broken = a.clone();
        for (int row = 82; row < 100; row++) broken[row*W+80] = (byte) 245;
        assertFalse(PrintedSingleBeamPath.compactLeap(map,a,broken,W,H+20,16,70,152,94,92,122,1));
        broken = a.clone();
        for (int row = 56; row < 70; row++) broken[row*W+92] = (byte) 245;
        assertFalse(PrintedSingleBeamPath.compactLeap(map,a,broken,W,H+20,16,70,152,94,92,122,1));
        for (int col = 80; col <= 104; col++)
            for (int row = 73; row < 79; row++) a[row*W+col] = 50;
        assertFalse(PrintedSingleBeamPath.compactLeap(map,a,a.clone(),W,H+20,16,70,152,94,92,122,1));
    }
}
