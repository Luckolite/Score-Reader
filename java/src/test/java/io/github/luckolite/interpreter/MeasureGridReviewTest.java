// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MeasureGridReviewTest {
    @Test public void observationCountsWitnessesWithoutChangingTheDecision() {
        var heads = new ArrayList<MeasureGridReview.Head>();
        for (int i = 0; i < 20; i++) heads.add(new MeasureGridReview.Head(.05 + i * .04, .3));
        for (int size : new int[] {17, 18, 20}) {
            var subset = heads.subList(0, size);
            var check = new MeasureGridReview.Observation();
            assertEquals(MeasureGridReview.comparable(heads, subset),
                    MeasureGridReview.comparable(heads, subset, check));
            assertEquals(18, check.required);
            assertEquals(size < 18 ? -1 : 18, check.matched);
            assertEquals(size < 18 ? "headCount" : null, check.reason);
        }
        var shifted = new ArrayList<>(heads);
        for (int i = 17; i < 20; i++) shifted.set(i, new MeasureGridReview.Head(.4, .6));
        var check = new MeasureGridReview.Observation();
        assertFalse(MeasureGridReview.comparable(heads, shifted, check));
        assertEquals("headOverlap", check.reason);
        assertEquals(17, check.matched);
    }

    private static final int WIDTH = 400, HEIGHT = 150;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 90, 10, 0, 1));

    @Test public void collapsedRestDoesNotDisableReviewOfAnIndependentMissingDivider() {
        byte[] raster = ink();
        for (int y = 50; y <= 90; y++)
            for (int x : new int[] {80, 120, 240}) raster[y * WIDTH + x] = 0;
        var collapsed = new MeasureRegion(.1f, .3f, .29f, .7f);
        var written = new MeasureRegion(.3f, .9f, .29f, .7f);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x = 140; x <= 330; x += 16)
            notes.add(new ScoreNoteEvent(2, (x - 120) / 240f, 4, 0, 1, .5f, false, 0));
        var page = new ScorePageInterpretation(List.of(collapsed, collapsed, written), notes)
                .withRests(List.of(ScoreRestEvent.fullMeasure(0, .5f, .5f, .05f, 0, 1),
                        ScoreRestEvent.fullMeasure(1, .5f, .5f, .05f, 0, 1)))
                .withMultiRestGroups(List.of(new ScoreMultiRestGroup(0, 2, 0, 1)));
        var evidence = MeasureGridReview.inspect(page, STAFFS, raster, WIDTH, HEIGHT);
        assertEquals(0, evidence.empty());
        assertEquals(1, evidence.omitted());
        assertEquals(.6, evidence.omittedRules().get(0).x(), .01);
        var split = new ArrayList<ScoreNoteEvent>();
        for (int x = 140; x <= 330; x += 16)
            split.add(new ScoreNoteEvent(x < 240 ? 1 : 2, (x - (x < 240 ? 120 : 240)) / 120f,
                    4, 0, 1, .5f, false, 0));
        var shortened = new ScorePageInterpretation(List.of(collapsed,
                new MeasureRegion(.3f, .6f, .29f, .7f), new MeasureRegion(.6f, .9f, .29f, .7f)), split)
                .withRests(List.of(ScoreRestEvent.fullMeasure(0, .5f, .5f, .05f, 0, 1)));
        var alternate = MeasureGridReview.inspect(shortened, STAFFS, raster, WIDTH, HEIGHT);
        assertFalse(MeasureGridReview.prefers(page, evidence, shortened, alternate));
        assertFalse(MeasureGridReview.strongerAcrossFrames(evidence, alternate, shortened));
        var retained = new ArrayList<ScoreNoteEvent>();
        for (int x = 140; x <= 330; x += 16)
            retained.add(new ScoreNoteEvent(x < 240 ? 2 : 3, (x - (x < 240 ? 120 : 240)) / 120f,
                    4, 0, 1, .5f, false, 0));
        var repaired = new ScorePageInterpretation(List.of(collapsed, collapsed,
                shortened.measures().get(1), shortened.measures().get(2)), retained)
                .withRests(page.rests()).withMultiRestGroups(page.multiRestGroups());
        var corrected = MeasureGridReview.inspect(repaired, STAFFS, raster, WIDTH, HEIGHT);
        assertTrue(MeasureGridReview.prefers(page, evidence, repaired, corrected));
        assertFalse(MeasureGridReview.strongerAcrossFrames(evidence, corrected, repaired));
        assertTrue(evidence.needsDetail());
    }

    @Test public void missingRuleProofRequestsReviewAndAProvedGridCanReplaceIt() {
        var raster = ink();
        var original = score(.5f, .1f, .25f, .375f, .5f, .625f, .75f, .9f);
        var candidate = score(.5f, .1f, .375f, .625f, .9f);
        var disputed = MeasureGridReview.inspect(original, STAFFS, raster, WIDTH, HEIGHT);
        var corrected = MeasureGridReview.inspect(candidate, STAFFS, raster, WIDTH, HEIGHT);
        assertEquals(new MeasureGridReview.Evidence(2, 3), disputed);
        assertEquals(new MeasureGridReview.Evidence(2, 0), corrected);
        assertTrue(disputed.needsDetail());
        assertFalse(corrected.needsDetail());
        assertTrue(MeasureGridReview.prefers(original, disputed, candidate, corrected));
        assertFalse(MeasureGridReview.prefers(original, disputed,
                score(.54f, .1f, .375f, .625f, .9f), corrected));
        assertFalse(MeasureGridReview.prefers(original, disputed, candidate,
                new MeasureGridReview.Evidence(1, 0)));
    }

    @Test public void confirmsAnExistingSlantedCutOnTheLocalSourceRails() {
        byte[] source = new byte[WIDTH * HEIGHT];
        Arrays.fill(source, (byte) 255);
        for (int y = 72; y <= 112; y += 10)
            Arrays.fill(source, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        byte[] prepared = source.clone();
        for (int y = 72; y <= 112; y++)
            prepared[y * WIDTH + 198 + Math.round((y - 72) * .1f)] = 0;

        var written = score(.61f, .1f, .5f, .9f);
        assertEquals(0, MeasureGridReview.inspect(written, STAFFS, prepared, source, WIDTH, HEIGHT).supported());
        assertEquals(1, MeasureGridReview.inspect(
                written, STAFFS, prepared, prepared.clone(), WIDTH, HEIGHT).supported());
    }

    @Test public void aLineOfStaffInkOrAShortStemIsNotABarline() {
        var raster = ink();
        for (int y = 55; y < 85; y++) raster[y * WIDTH + 200] = 0;
        var score = score(.5f, .1f, .375f, .5f, .625f, .9f);
        assertEquals(new MeasureGridReview.Evidence(2, 1),
                MeasureGridReview.inspect(score, STAFFS, raster, WIDTH, HEIGHT));
    }

    @Test public void findsAnOmittedDividerInsideAnOtherwiseSupportedGrid() {
        int height = 300;
        var rows = List.of(new PlayingTechniqueDetector.Staff(92, 132, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(146, 186, 10, 1, 2));
        var raster = new byte[WIDTH * height];
        Arrays.fill(raster, (byte) 255);
        for (var staff : rows)
            for (int y = (int) staff.top(); y <= staff.bottom(); y += 10)
                Arrays.fill(raster, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 92; y <= 186; y++)
            for (int x : new int[]{150, 200, 250}) raster[y * WIDTH + x] = 0;
        var merged = score(.5f, .1f, .375f, .625f, .9f);
        var split = score(.5f, .1f, .375f, .5f, .625f, .9f);
        var before = MeasureGridReview.inspect(merged, rows, raster, WIDTH, height);
        var after = MeasureGridReview.inspect(split, rows, raster, WIDTH, height);
        assertEquals(1, before.omitted());
        assertTrue(before.needsDetail());
        assertEquals(0, after.omitted());
        assertTrue(MeasureGridReview.prefers(merged, before, split, after));
        assertFalse(MeasureGridReview.prefers(merged, before, score(.5f, .1f, .375f, .55f, .625f, .9f), after));

        var original = raster.clone();
        for (int y = 133; y < 146; y++) original[y * WIDTH + 200] = (byte) 255;
        var disconnected = MeasureGridReview.inspect(merged, rows, raster, original, WIDTH, height);
        assertEquals(0, disconnected.omitted());
        assertFalse(disconnected.needsDetail());

        // A cleaner row elsewhere cannot explain a disappeared divider.
        for (int unsupported : new int[]{0, 2}) {
            var disputed = new MeasureGridReview.Evidence(before.supported(), unsupported,
                    2 - unsupported, before.omittedRules());
            assertTrue(MeasureGridReview.prefers(merged, disputed, split, after));
            assertFalse(MeasureGridReview.prefers(merged, disputed, merged, disconnected));
            assertFalse(MeasureGridReview.strongerAcrossFrames(disputed, disconnected, merged));
            assertFalse(MeasureGridReview.prefers(merged, disputed,
                    score(.5f, .1f, .375f, .55f, .625f, .9f), after));
        }
    }

    @Test public void fullHeightStemIsNotAMissingBarlineWhenItsHeadJoinsTheShaft() {
        var original = ink();
        for (int y = 50; y <= 90; y++) original[y * WIDTH + 200] = 0;
        var merged = score(.36f, .1f, .375f, .625f, .9f);
        var notes = new ArrayList<>(merged.notes());
        notes.add(new ScoreNoteEvent(1, .57f, 7, 0, 1, .36f, false, 0)
                .withStemDirection(-1));
        var owned = new ScorePageInterpretation(merged.measures(), notes);
        var touching = original.clone();
        for (int y = 53; y <= 57; y++) {
            Arrays.fill(original, y * WIDTH + 204, y * WIDTH + 211, (byte) 0);
            Arrays.fill(touching, y * WIDTH + 200, y * WIDTH + 211, (byte) 0);
        }
        assertEquals(1, MeasureGridReview.inspect(owned, STAFFS, original, WIDTH, HEIGHT).omitted());
        assertEquals(1, MeasureGridReview.inspect(merged, STAFFS, touching, WIDTH, HEIGHT).omitted());
        var clear = MeasureGridReview.inspect(owned, STAFFS, touching, WIDTH, HEIGHT);
        assertFalse(clear.needsDetail());
        var missing = MeasureGridReview.inspect(merged, STAFFS, touching, WIDTH, HEIGHT);
        var disputed = new MeasureGridReview.Evidence(missing.supported(), 2, 0, missing.omittedRules());
        // A connected notehead explains the full-height stroke in the alternate.
        assertTrue(MeasureGridReview.stronger(disputed, clear, owned.measures()));
        assertFalse(MeasureGridReview.stronger(missing, clear, owned.measures()));
        var unrelated = new MeasureGridReview.Evidence(missing.supported(), 2, 0,
                List.of(new MeasureGridReview.Head(.5, .75)));
        assertFalse(MeasureGridReview.stronger(unrelated, clear, owned.measures()));
    }

    @Test public void findsAReplacedDividerAtTheSameMeasureCountOnOffsetSlantedStaves() {
        int height = 300, gap = 10;
        var rows = List.of(new PlayingTechniqueDetector.Staff(60, 100, gap, 0, 2),
                new PlayingTechniqueDetector.Staff(145, 185, gap, 1, 2));
        byte[] source = new byte[WIDTH * height];
        Arrays.fill(source, (byte) 255);
        for (int y : new int[] {82, 92, 102, 112, 122, 170, 180, 190, 200, 210})
            Arrays.fill(source, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int cut : new int[] {150, 200, 250})
            for (int y = 82; y <= 210; y++)
                source[y * WIDTH + cut - 4 + Math.round((y - 82) / 16f)] = 0;
        var swapped = pairedScore(.1f, .375f, .575f, .625f, .9f);
        var restored = pairedScore(.1f, .375f, .5f, .625f, .9f);
        var disputed = MeasureGridReview.inspect(swapped, rows, source, WIDTH, height);
        var valid = MeasureGridReview.inspect(restored, rows, source, WIDTH, height);
        assertEquals(restored.measures().size(), swapped.measures().size());
        assertEquals(1, disputed.omitted());
        assertEquals(.5, disputed.omittedRules().get(0).x(), .02);
        assertTrue(disputed.needsDetail());
        assertFalse(valid.needsDetail());
        assertTrue(MeasureGridReview.prefers(swapped, disputed, restored, valid));

        byte[] rawWithoutJoin = source.clone();
        for (int y = 123; y < 170; y++)
            Arrays.fill(rawWithoutJoin, y * WIDTH + 192, y * WIDTH + 209, (byte) 255);
        assertEquals(0, MeasureGridReview.inspect(swapped, rows, source, rawWithoutJoin, WIDTH, height).omitted());

        byte[] crease = source.clone();
        for (int y = 55; y < 82; y++) crease[y * WIDTH + 196] = 0;
        for (int y = 211; y < 236; y++) crease[y * WIDTH + 204] = 0;
        assertEquals(0, MeasureGridReview.inspect(swapped, rows, crease, WIDTH, height).omitted());
    }

    private static ScorePageInterpretation pairedScore(float... edges) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < edges.length - 1; bar++) {
            float left = edges[bar], right = edges[bar + 1];
            bars.add(new MeasureRegion(left, right, .16f, .8f));
            for (int staff = 0; staff < 2; staff++)
                for (int i = 0; i < 12; i++) {
                    float x = .12f + i * .066f;
                    if (x >= left && x < right)
                        notes.add(new ScoreNoteEvent(bar, (x - left) / (right - left), 4, staff, 2,
                                (102 + 88 * staff) / 300f, false, 0));
                }
        }
        return new ScorePageInterpretation(bars, notes);
    }

    @Test public void omittedEnsembleRuleNeedsOneFiniteShaftAcrossEverySelectedStaff() {
        int height = 300;
        var rows = List.of(new PlayingTechniqueDetector.Staff(92, 132, 10, 0, 3),
                new PlayingTechniqueDetector.Staff(146, 186, 10, 1, 3),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 2, 3));
        byte[] original = new byte[WIDTH * height];
        Arrays.fill(original, (byte) 255);
        for (var row : rows)
            for (int y = (int) row.top(); y <= row.bottom(); y += 10)
                Arrays.fill(original, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 92; y <= 240; y++)
            for (int x : new int[]{150, 200, 250}) original[y * WIDTH + x] = 0;
        var merged = ensembleScore(.1f, .375f, .625f, .9f);
        var split = ensembleScore(.1f, .375f, .5f, .625f, .9f);
        var missing = MeasureGridReview.inspect(merged, rows, original, WIDTH, height);
        var full = MeasureGridReview.inspect(split, rows, original, WIDTH, height);
        assertEquals(1, missing.omitted());
        assertEquals(.5, missing.omittedRules().get(0).x(), 1e-6);
        assertTrue(MeasureGridReview.prefers(merged, missing, split, full));
        assertFalse(full.needsDetail());

        byte[] broken = original.clone();
        for (int y = 189; y <= 191; y++) broken[y * WIDTH + 200] = (byte) 255;
        assertEquals(0, MeasureGridReview.inspect(merged, rows, original, broken, WIDTH, height).omitted());

        byte[] middleBranch = original.clone();
        for (int y = 161; y <= 163; y++)
            Arrays.fill(middleBranch, y * WIDTH + 200, y * WIDTH + 212, (byte) 0);
        assertEquals(0, MeasureGridReview.inspect(merged, rows, middleBranch, WIDTH, height).omitted());

        byte[] unregisteredMiddle = original.clone();
        for (int y = 146; y <= 186; y += 10) {
            Arrays.fill(unregisteredMiddle, y * WIDTH, (y + 1) * WIDTH, (byte) 255);
            unregisteredMiddle[y * WIDTH + 200] = 0;
        }
        assertEquals(0, MeasureGridReview.inspect(merged, rows, original, unregisteredMiddle, WIDTH, height).omitted());
    }

    private static ScorePageInterpretation ensembleScore(float... edges) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < edges.length - 1; bar++) {
            float left = edges[bar], right = edges[bar + 1];
            bars.add(new MeasureRegion(left, right, .3f, .82f));
            for (int staff = 0; staff < 3; staff++)
                for (int i = 0; i < 12; i++) {
                    float x = .12f + i * .064f;
                    if (x >= left && x < right)
                        notes.add(new ScoreNoteEvent(bar, (x - left) / (right - left), 4, staff, 3,
                                (112 + 54 * staff) / 300f, false, 0));
                }
        }
        return new ScorePageInterpretation(bars, notes);
    }

    private static byte[] ink() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int y = 50; y <= 90; y += 10) Arrays.fill(raster, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 50; y <= 90; y++) {
            raster[y * WIDTH + 150] = 0;
            raster[y * WIDTH + 250] = 0;
        }
        return raster;
    }

    private static ScorePageInterpretation score(float y, float... edges) {
        var measures = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < edges.length - 1; bar++) {
            float left = edges[bar], right = edges[bar + 1];
            measures.add(new MeasureRegion(left, right, .3f, .65f));
            for (int i = 0; i < 20; i++) {
                float x = .12f + i * .038f;
                if (x < left || x >= right) continue;
                notes.add(new ScoreNoteEvent(bar, (x - left) / (right - left), 2, 0, 1, y,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
        }
        return new ScorePageInterpretation(measures, notes);
    }

    @Test public void closeHeadsCanTradePartnersWithoutChangingStructuralEligibility() {
        var a = new ArrayList<MeasureGridReview.Head>();
        var b = new ArrayList<MeasureGridReview.Head>();
        for (int i = 0; i < 12; i++) {
            double y = .05 + .07 * i;
            a.add(new MeasureGridReview.Head(.501, y));
            a.add(new MeasureGridReview.Head(.507, y));
            b.add(new MeasureGridReview.Head(.503, y));
            b.add(new MeasureGridReview.Head(.495, y));
        }
        assertTrue(MeasureGridReview.comparable(a, b));
        java.util.Collections.reverse(a);
        assertTrue(MeasureGridReview.comparable(a, b));
        b.subList(0, 3).clear();
        assertFalse(MeasureGridReview.comparable(a, b));
    }

    @Test public void longRunCanReassignAChainAcrossTheSortedSearchWindow() {
        var a = new ArrayList<MeasureGridReview.Head>();
        var b = new ArrayList<MeasureGridReview.Head>();
        for (int i = 0; i < 100; i++) {
            a.add(new MeasureGridReview.Head(.1 + i * .007, .35));
            b.add(new MeasureGridReview.Head(.1 + i * .007, .35));
        }
        // The last source has just one candidate. It forces every previous
        // owner to take its neighbor instead, all the way to the other end.
        a.set(99, new MeasureGridReview.Head(.094, .35));
        assertTrue(MeasureGridReview.matches(a, b, 100));
        java.util.Collections.reverse(b);
        assertTrue(MeasureGridReview.matches(a, b, 100));
        b.set(0, new MeasureGridReview.Head(Double.NaN, .35));
        assertFalse(MeasureGridReview.matches(a, b, 100));
        assertTrue(MeasureGridReview.matches(a, b, 99));
    }

    private static List<MeasureGridReview.Head> twoRows(int secondRow, int count) {
        var out = new ArrayList<MeasureGridReview.Head>();
        for (int i = 0; i < 54; i++)
            out.add(MeasureGridReview.located(.08 + .015 * i, .15, new int[]{0}, 0, 0, 1));
        for (int i = 0; i < count; i++)
            out.add(MeasureGridReview.located(.20 + .03 * i, .75, new int[]{secondRow}, 0, 0, 1));
        return out;
    }

    @Test public void protectsBothEndsAndInteriorOfANonOrdinalMatchingRow() {
        var original = twoRows(1, 12);
        for (int first : new int[]{0, 4, 8}) {
            var next = twoRows(2, 12);
            next.subList(54 + first, 54 + first + 4).clear();
            java.util.Collections.reverse(next);
            assertTrue(MeasureGridReview.matches(original, next, 60));
            assertFalse(MeasureGridReview.comparable(original, next));
            assertTrue(MeasureGridReview.comparable(next, original));
        }
    }

    @Test public void allowsDiscardingPhantomOrUnconfirmedStaffAndScatteredLoss() {
        var original = twoRows(1, 6);
        assertTrue(MeasureGridReview.comparable(original, twoRows(2, 0)));
        assertTrue(MeasureGridReview.comparable(original, twoRows(2, 2)));
        var next = twoRows(2, 12);
        for (int at : new int[]{11, 8, 6, 1}) next.remove(54 + at);
        assertTrue(MeasureGridReview.comparable(twoRows(1, 12), next));
        // A single chord is a single column even if it spans four pitches.
        var chord = twoRows(1, 4);
        for (int i = 0; i < 4; i++)
            chord.add(MeasureGridReview.located(.36, .74 + i * .004, new int[]{1}, 0, 0, 1));
        assertTrue(MeasureGridReview.comparable(chord, twoRows(2, 4)));
    }

    @Test public void anchoredStaffCannotLoseASequenceAtIdenticalPageCoordinates() {
        var original = twoRows(1, 0);
        for (int i = 0; i < 12; i++)
            original.add(MeasureGridReview.located(.2 + .03 * i, .7, new int[]{1}, 0, 0, 2));
        for (int first : new int[]{0, 4, 8}) {
            var next = new ArrayList<>(original);
            for (int i = first; i < first + 4; i++)
                next.set(54 + i, MeasureGridReview.located(.2 + .03 * i, .7, new int[]{2}, 0, 1, 2));
            assertTrue(MeasureGridReview.matches(original, next, original.size()));
            assertFalse(MeasureGridReview.comparable(original, next));
            var chord = new ArrayList<>(next);
            chord.add(original.get(54 + first));
            assertTrue(MeasureGridReview.comparable(original, chord));
            next.set(54 + first, original.get(54 + first));
            assertTrue(MeasureGridReview.comparable(original, next));
        }
        // A different physical roster is not evidence of a swap within one pair.
        var regrouped = new ArrayList<>(original);
        for (int i = 0; i < 12; i++)
            regrouped.set(54 + i, MeasureGridReview.located(.2 + .03 * i, .7, new int[]{2}, 0, 0, 1));
        assertTrue(MeasureGridReview.comparable(original, regrouped));
    }

    @Test public void twoIndependentColumnsCannotInvertBothMembersOfAPair() {
        var source = twoRows(1, 0);
        var swap = new ArrayList<>(source);
        for (int column = 0; column < 2; column++) {
            for (int staff = 0; staff < 2; staff++) {
                double x = .3 + .05 * column, y = .6 + staff * .08;
                source.add(MeasureGridReview.located(x, y, new int[]{1}, 0, staff, 2));
                swap.add(MeasureGridReview.located(x, y, new int[]{3}, 0, 1 - staff, 2));
            }
        }
        assertFalse(MeasureGridReview.comparable(source, swap));
        // A chord mate, a different system or one disputed column is inconclusive.
        swap.add(source.get(54));
        assertTrue(MeasureGridReview.comparable(source, swap));
        swap.remove(swap.size() - 1);
        swap.set(54, MeasureGridReview.located(.3, .6, new int[]{2}, 0, 1, 2));
        assertTrue(MeasureGridReview.comparable(source, swap));
        swap.set(54, source.get(54));
        assertTrue(MeasureGridReview.comparable(source, swap));
    }

    private static List<MeasureGridReview.Head> staggeredPair(boolean swapped, double lowerShift,
            double gap, boolean chord) {
        var heads = twoRows(1, 0);
        for (int i = 0; i < 2; i++) {
            for (int staff = 0; staff < 2; staff++) {
                for (int tone = 0; tone < (chord ? 2 : 1); tone++) {
                    heads.add(MeasureGridReview.located(.25 + .055 * i + staff * lowerShift,
                            .60 + staff * gap + tone * .01, new int[]{swapped ? 3 : 1},
                            0, swapped ? 1 - staff : staff, 2));
                }
            }
        }
        return heads;
    }

    @Test public void nearbyChordTonesOnTheSameWrongStaffDoNotCancelAnExactTransfer() {
        var original = staggeredPair(false, 0, .08, true);
        var swapped = staggeredPair(true, 0, .08, true);
        assertFalse(MeasureGridReview.comparable(original, swapped));
        java.util.Collections.reverse(swapped);
        assertFalse(MeasureGridReview.comparable(original, swapped));
        // A plausible upper-staff mate on the disputed first chord restores ambiguity.
        swapped.add(MeasureGridReview.located(.25, .605, new int[]{3}, 0, 0, 2));
        assertTrue(MeasureGridReview.comparable(original, swapped));
    }

    @Test public void staggeredAttacksCanStillReverseTwoSeparatedOverlappingStaffBands() {
        assertFalse(MeasureGridReview.comparable(staggeredPair(false, .021, .08, false),
                staggeredPair(true, .021, .08, false)));
        // Nonoverlapping phrases, small vertical separation and existing crossed voices.
        for (double[] shape : new double[][]{{.062, .08}, {.021, .02}, {.021, -.08}})
            assertTrue(MeasureGridReview.comparable(staggeredPair(false, shape[0], shape[1], false),
                    staggeredPair(true, shape[0], shape[1], false)));
    }

    @Test public void aSeparateRegisteredChordToneCannotCoverAStaffTransfer() {
        var source = staggeredPair(false, 0, .08, false);
        var target = staggeredPair(true, 0, .08, false);
        var mate = MeasureGridReview.located(.25, .606, new int[]{3}, 0, 0, 2);
        target.add(mate);
        // An extra upper note could be the original. Its proximity alone is inconclusive.
        assertTrue(MeasureGridReview.comparable(source, target));
        source.add(MeasureGridReview.located(.25, .606, new int[]{1}, 0, 0, 2));
        target.set(54, MeasureGridReview.located(.251, .601, new int[]{3}, 0, 1, 2));
        assertFalse(MeasureGridReview.comparable(source, target));
        java.util.Collections.reverse(target);
        assertFalse(MeasureGridReview.comparable(source, target));
        // The same registered tone on a different system is not a usable witness.
        target.set(0, MeasureGridReview.located(.25, .606, new int[]{2}, 0, 0, 2));
        assertTrue(MeasureGridReview.comparable(source, target));
    }

    @Test public void nearbyUpperToneCannotBeClaimedAgainByASecondDisplacedHead() {
        var source = staggeredPair(false, 0, .08, false);
        var target = staggeredPair(true, 0, .08, false);
        source.add(MeasureGridReview.located(.25, .611, new int[]{1}, 0, 0, 2));
        target.add(MeasureGridReview.located(.25, .611, new int[]{3}, 0, 0, 2));
        assertFalse(MeasureGridReview.comparable(source, target));
        // A second plausible center close to the first still prevents the inference.
        target.add(MeasureGridReview.located(.25, .601, new int[]{3}, 0, 0, 2));
        assertTrue(MeasureGridReview.comparable(source, target));
    }

    @Test public void aDisputedUnisonCannotProveWhichToneMoved() {
        var source = staggeredPair(false, 0, .08, false);
        var target = staggeredPair(true, 0, .08, false);
        source.add(MeasureGridReview.located(.25, .606, new int[]{1}, 0, 0, 2));
        target.add(MeasureGridReview.located(.25, .606, new int[]{3}, 0, 0, 2));
        source.add(MeasureGridReview.located(.25, .601, new int[]{1}, 0, 0, 2));
        assertTrue(MeasureGridReview.comparable(source, target));
    }
}
