// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import java.util.Arrays;
import org.junit.Test;

public class MeasuredTailEdgeTest {
    private static final int W = 360, H = 240;
    private static final float GAP = 12, FLOOR = 155, TILT = .13f;
    private static final int EDGE = 160;

    private static byte[] rules(float shift, int count) {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 247);
        for (int x = 0; x < W; x++) {
            for (int i = 0; i < count; i++) {
                int y = Math.round(FLOOR + shift + (x - EDGE) * TILT - i * GAP);
                for (int j = -1; j <= 1; j++) plane[(y + j) * W + x] = 10;
            }
        }
        return plane;
    }

    private static float[] project(byte[] raw, byte[] prepared, int x, int span) {
        var track = new StaffPitchTrack(List.of(new float[]{EDGE - span, FLOOR - span * TILT, GAP},
                new float[]{EDGE, FLOOR, GAP}));
        var tail = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(EDGE - span, EDGE)));
        return OmrScoreInterpreter.confirmedTailEdge(tail, prepared, raw, W, H, x, x - 7, x + 7);
    }

    @Test public void confirmsTheShortContinuationIndependentlyOfChordOrSingleNote() {
        for (int offset : new int[]{15, 20, 25}) {
            float[] fit = project(rules(0, 5), rules(0, 5), EDGE + offset, 100);
            assertNotNull(fit);
            assertEquals(FLOOR + offset * TILT, fit[0], 1f);
            assertEquals(GAP, fit[1], .6f);
        }
    }

    @Test public void doesNotBridgeUnconfirmedOrDistantInk() {
        byte[] plane = rules(0, 5);
        assertNull(project(plane, plane, EDGE + 20, 100));
        assertNull(project(plane, rules(0, 4), EDGE + 20, 100));
        assertNull(project(rules(4, 5), plane, EDGE + 20, 100));
        assertNull(project(plane, rules(0, 5), EDGE + 32, 100));
        assertNull(project(plane, rules(0, 5), EDGE + 20, 45));
    }

    private static byte[] white() {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 247);
        return p;
    }

    private static void dot(byte[] ink, int x, int y) {
        for (int row = y - 2; row <= y + 2; row++)
            Arrays.fill(ink, row*W + x - 2, row*W + x + 3, (byte) 15);
    }

    @Test public void distinguishesTwoLowerArticulationsFromALateralDot() {
        var ink = white();
        dot(ink, 98, 115);
        assertFalse(OmrScoreInterpreter.advancingStaccatos(ink, W, H, 100, 100, 128, 90, GAP, TILT));
        dot(ink, 126, 105);
        assertTrue(OmrScoreInterpreter.advancingStaccatos(ink, W, H, 100, 100, 128, 90, GAP, TILT));
        dot(ink, 114, 100);
        assertFalse(OmrScoreInterpreter.advancingStaccatos(ink, W, H, 100, 100, 128, 90, GAP, TILT));
    }

    private static byte[] beam(boolean dotted, int hook) {
        var ink = white();
        if (dotted) dot(ink, 116, 101);
        for (int x = 88; x <= 130; x++) {
            int row = Math.round(100 + TILT * (x - 100));
            for (int y = 38; y <= 44; y++) ink[(row + y)*W + x] = 14;
            if (x > 130 - hook)
                for (int y = 31; y <= 35; y++) ink[(row + y)*W + x] = 14;
        }
        return ink;
    }

    @Test public void requiresDotAndBrokenSecondaryRail() {
        for (int length : new int[]{0, 10, 42}) {
            assertEquals(length == 10, OmrScoreInterpreter.inclinedDownHook(
                    beam(true, length), W, H, 100, 100, 140, 111, GAP, TILT));
        }
        assertFalse(OmrScoreInterpreter.inclinedDownHook(beam(false, 10), W, H, 100, 100, 140, 111, GAP, TILT));
    }
    @Test public void shadedSpaceDotNeedsShortBackwardHook() {
        for (int length : new int[]{0, 10, 42}) {
            var ink = white();
            Arrays.fill(ink, (byte) 149);
            for (int x = 88; x <= 130; x++) {
                for (int y = 38; y <= 44; y++) ink[(100 + y)*W + x] = 14;
                if (x > 130 - length)
                    for (int y = 31; y <= 35; y++) ink[(100 + y)*W + x] = 14;
            }
            assertFalse(OmrScoreInterpreter.inclinedDownHook(ink, W, H, 100, 100, 140, 106, GAP, 0));
            dot(ink, 116, 100);
            assertEquals(length == 10, OmrScoreInterpreter.inclinedDownHook(
                    ink, W, H, 100, 100, 140, 106, GAP, 0));
        }
    }

    @Test public void separatedUpperFragmentRequiresRailAndMissingLedger() {
        var ink = white();
        dot(ink, 120, 6);
        assertFalse(OmrScoreInterpreter.aboveSeparateRail(ink, W, H, 120, 6, GAP));
        for (int y = 24; y <= 25; y++) Arrays.fill(ink, y*W + 80, y*W + 161, (byte) 15);
        assertTrue(OmrScoreInterpreter.aboveSeparateRail(ink, W, H, 120, 6, GAP));
        Arrays.fill(ink, 36*W + 108, 36*W + 133, (byte) 15);
        assertFalse(OmrScoreInterpreter.aboveSeparateRail(ink, W, H, 120, 6, GAP));
        assertFalse(OmrScoreInterpreter.aboveSeparateRail(ink, W, H, 2, 6, GAP));
    }

    @Test public void dottedChordRequiresShaftAndIsolatedRightHook() {
        for (int length : new int[]{0, 10, 42}) {
            byte[] ink = new byte[W*H];
            Arrays.fill(ink, (byte)245);
            for (int y = 66; y < 74; y++) Arrays.fill(ink, y*W+104, y*W+145, (byte)12);
            for (int y = 77; y < 82; y++) Arrays.fill(ink, y*W+145-length, y*W+145, (byte)12);
            assertFalse(OmrScoreInterpreter.upperChordHook(ink,W,H,100,100,105,160,140,GAP));
            for (int y = 66; y <= 160; y++) ink[y*W+106+(y-100)/12] = 14;
            assertEquals(length == 10, OmrScoreInterpreter.upperChordHook(ink,W,H,100,100,105,160,140,GAP));
        }
    }

    @Test public void aTiltedDottedChordKeepsOneAttackEvenWithCorrectValues() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var box = component.getDeclaredConstructors()[0];
        box.setAccessible(true);
        var note = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructors()[0];
        note.setAccessible(true);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dottedChordHooks", List.class,
                List.class, byte[].class, byte[].class, int.class, int.class,
                java.util.IdentityHashMap.class, java.util.IdentityHashMap.class);
        method.setAccessible(true);
        byte[] ink = white();
        for (int y = 66; y < 74; y++) Arrays.fill(ink, y*W+104, y*W+145, (byte)12);
        for (int y = 77; y < 82; y++) Arrays.fill(ink, y*W+135, y*W+145, (byte)12);
        for (int y = 66; y <= 160; y++) ink[y*W+106+(y-100)/12] = 14;
        int[] x = {100, 102, 105, 140, 162, 198}, steps = {5, 0, -5, 4, 5, 4};
        var printed = new java.util.ArrayList<>();
        var events = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < x.length; i++) {
            int y = 130 - steps[i] * 6;
            int dots = i < 3 || i == 4 ? 1 : 0;
            var e = new ScoreNoteEvent(0, (x[i] - 68) / 144f, steps[i], 0, 1, y / (float) H,
                    false, dots, dots == 1 ? 1 : 2, 2, 0).withStemDirection(i < 4 ? 1 : -1);
            events.add(e);
            var c = box.newInstance(134, x[i]-7, x[i]+7, y-6, y+6, (float)x[i], (float)y);
            printed.add(note.newInstance(e, c, GAP));
        }
        var original = List.copyOf(events);
        method.invoke(null, printed, events, ink, white(), W, H, null, null);
        assertEquals(original, events);
        method.invoke(null, printed, events, ink, ink.clone(), W, H, null, null);
        double[] beats = {0, 0, 0, .75, 1, 1.75};
        for (int i = 0; i < events.size(); i++) {
            assertEquals(beats[i], ScoreNoteTiming.beatInMeasure(events.get(i), events, 2), 1e-6);
            assertEquals(original.get(i).withPositionInMeasure(events.get(i).positionInMeasure()), events.get(i));
        }

        // A repeated descent is only corroboration. Require the dot and
        // a secondary hook, rather than a second rail, in both planes.
        method = OmrScoreInterpreter.class.getDeclaredMethod("inclinedHookPairs", List.class,
                List.class, byte[].class, byte[].class, int.class, int.class,
                java.util.IdentityHashMap.class, java.util.IdentityHashMap.class);
        method.setAccessible(true);
        var admissions = new java.util.IdentityHashMap<>();
        var routes = new java.util.IdentityHashMap<>();
        var expected = List.copyOf(events);
        events.set(4, events.get(4).withBeamDotsAndStem(2, 0, -1, 0));
        var before = List.copyOf(events);
        var pair = white();
        for (int y = 138; y <= 144; y++) Arrays.fill(pair, y*W+153, y*W+192, (byte)14);
        for (int y = 131; y <= 135; y++) Arrays.fill(pair, y*W+182, y*W+192, (byte)14);
        for (int y = 99; y <= 101; y++) Arrays.fill(pair, y*W+177, y*W+180, (byte)14);
        pair[99*W+177] = pair[101*W+179] = (byte)247;
        var weak = pair.clone();
        weak[101*W+177] = (byte)247;
        var rail = pair.clone();
        for (int y = 131; y <= 135; y++) Arrays.fill(rail, y*W+153, y*W+182, (byte)14);
        for (byte[] raw : new byte[][] {weak, rail}) {
            method.invoke(null, printed, events, pair, raw, W, H, admissions, routes);
            assertEquals(before, events);
        }
        events.set(0, events.get(0).withBeamDotsAndStem(1, 0, 1, 0));
        method.invoke(null, printed, events, pair, pair.clone(), W, H, admissions, routes);
        assertEquals(before.get(4), events.get(4));
        events.set(0, before.get(0));
        method.invoke(null, printed, events, pair, pair.clone(), W, H, admissions, routes);
        assertEquals(expected, events);
    }

    @Test public void chordRestsPreserveOnlyOpticallySharedBeams() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var box = component.getDeclaredConstructors()[0];
        box.setAccessible(true);
        var note = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructors()[0];
        note.setAccessible(true);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("alignBeamedDyadPairs", List.class,
                List.class, byte[].class, byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        for (boolean hook : new boolean[]{false, true}) {
            var ink = white();
            for (int y = 68; y < 75; y++) Arrays.fill(ink, y*W+106, y*W+143, (byte)12);
            for (int y = 79; y < 86; y++) Arrays.fill(ink, y*W+(hook ? 133 : 106), y*W+143, (byte)12);
            for (int y = 68; y <= 122; y++) ink[y*W+106] = ink[y*W+142] = 14;
            var printed = new java.util.ArrayList<Object>();
            var events = new java.util.ArrayList<ScoreNoteEvent>();
            for (int j = 0; j < 4; j++) {
                int x = j < 2 ? 100 : 136, y = j % 2 == 0 ? 110 : 122;
                int beams = j == 2 || j == 0 && !hook ? 2 : 1;
                var e = new ScoreNoteEvent(0, x / 220f, -2*(j%2), 0, 1, y / (float)H, false, 0, beams);
                if (!hook) e = j < 2 ? e.withLeadingRest(.25f) : e.withFollowingRest(.5f);
                events.add(e);
                var c = box.newInstance(130, x-7, x+7, y-5, y+5, (float)x, (float)y);
                printed.add(note.newInstance(e, c, GAP));
            }
            var before = List.copyOf(events);
            var changes = new java.util.IdentityHashMap<>();
            method.invoke(null, printed, events, ink, white(), W, H, changes);
            assertEquals(before, events);
            var other = ink.clone();
            for (int y=79; y<86; y++) Arrays.fill(other, y*W+107, y*W+142, (byte)(hook ? 12 : 246));
            method.invoke(null, printed, events, ink, other, W, H, changes);
            assertEquals(before, events);
            events.set(3, before.get(3).withStemDirection(-1));
            method.invoke(null, printed, events, ink, ink.clone(), W, H, changes);
            assertTrue(changes.isEmpty());
            events.set(3, before.get(3));
            method.invoke(null, printed, events, ink, ink.clone(), W, H, changes);
            for (int j = 0; j < 4; j++)
                assertEquals(before.get(j).withBeamAndStem(j < 2 && hook ? 1 : 2, 1, 0), events.get(j));
        }
    }

    @Test public void emptySpaceBelowRuleRejectsOnlyHeadsWithoutLowerRims() {
        for (int size : new int[]{8, 12, 20}) {
            int x = 100, y = 80;
            var ink = white();
            assertFalse(OmrScoreInterpreter.paperBelowRule(ink, W, x, y, size, size));
            Arrays.fill(ink, y*W+x, y*W+x+size, (byte)100);
            assertFalse(OmrScoreInterpreter.paperBelowRule(ink, W, x, y, size, size));
            Arrays.fill(ink, (y+size)*W+x, (y+size)*W+x+size, (byte)105);
            assertTrue(OmrScoreInterpreter.paperBelowRule(ink, W, x, y, size, size));
            // A faint pencil rim is sufficient to preserve a hollow head.
            Arrays.fill(ink, (y+size-2)*W+x, (y+size-2)*W+x+size, (byte)190);
            assertFalse(OmrScoreInterpreter.paperBelowRule(ink, W, x, y, size, size));
            Arrays.fill(ink, (y+size-2)*W+x, (y+size-2)*W+x+size, (byte)42);
            assertFalse(OmrScoreInterpreter.paperBelowRule(ink, W, x, y, size, size));
        }
    }
}
