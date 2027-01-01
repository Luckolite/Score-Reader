// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class ShortDyadBeamTest {
    private static final int W = 160, H = 150;
    private static byte[] scene(boolean second, boolean broken) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 42; y <= 90; y += 12)
            Arrays.fill(ink, y * W, (y + 1) * W, (byte) 0);
        for (int y = 42; y <= 102; y++) {
            ink[y * W + 46] = 0;
            if (!broken || y >= 65) ink[y * W + 94] = 0;
        }
        for (int y = 42; y < 48; y++) {
            Arrays.fill(ink, y * W + 46, y * W + 95, (byte) 0);
            if (second) Arrays.fill(ink, (y - 10) * W + 46, (y - 10) * W + 95, (byte) 0);
        }
        return ink;
    }

    private static boolean accepts(byte[] gray, byte[] raw) throws Exception {
        var printed = new ArrayList<Object>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{40, 88}) {
            for (int y : new int[]{72, 102}) {
                int count = x == 40 ? 1 : 2;
                var n = new ScoreNoteEvent(0, (float) x / W, y == 72 ? 3 : -2, 0, 1,
                        (float) y / H, false, 0, count, 2, 0f).withBeamAndStem(count, 1, 0);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                        12f));
            }
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("singleDyadRail", List.class, List.class,
                byte[].class, byte[].class, int.class, int.class, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, printed, notes, gray, raw, W, H, false);
    }

    private static byte[] shadedThird(int first, int last, boolean second) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int y = 54; y <= 102; y++) {
            ink[y * W + 46] = (byte) first;
            ink[y * W + 94] = (byte) last;
        }
        for (int y = 42; y <= 90; y += 12)
            Arrays.fill(ink, y * W, (y + 1) * W, (byte) 0);
        for (int y = 51; y <= 57; y++) {
            Arrays.fill(ink, y * W + 46, y * W + 95, (byte) 0);
            if (second) Arrays.fill(ink, (y - 11) * W + 46, (y - 11) * W + 95, (byte) 0);
        }
        return ink;
    }

    private static boolean oneBeam(byte[] gray, byte[] raw, boolean opening) throws Exception {
        var printed = new ArrayList<Object>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{40, 88}) for (int y : new int[]{90, 102}) {
            int count = x == 40 ? 2 : 3;
            var n = new ScoreNoteEvent(0, (float) x/W, y == 90 ? 0 : -2, 0, 1, (float)y/H,
                    false, 0, count, 2, 0f).withBeamAndStem(count, 1, 0);
            if (x == 40) n = n.withFollowingRest(.5f).withLeadingRest(opening ? .5f : 0);
            notes.add(n);
            printed.add(IncomingTieGridScenes.make("DetectedNote", n, IncomingTieGridScenes.make(
                    "Component", 120, x-7, x+7, y-4, y+4, (float)x, (float)y), 12f));
        }
        var rests = new ArrayList<ScoreRestEvent>();
        if (opening) rests.add(new ScoreRestEvent(0,.1f,.5f,.12f,0,1,.5));
        rests.add(new ScoreRestEvent(0,.4f,.5f,.12f,0,1,.5));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs",
                List.class, List.class, List.class, List.class, List.class, byte[].class,
                byte[].class, byte[].class, int.class, int.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, List.of(new MeasureRegion(0,1,0,1)), rests,
                new ArrayList<>(), new byte[W*H], gray, raw, W, H, new IdentityHashMap<>());
        return notes.stream().allMatch(n -> n.beamCount() == 1);
    }

    @Test public void twoRestSlotsCanSupportOneFaintStemOnEitherSide() throws Exception {
        var left = shadedThird(159, 25, false);
        var right = shadedThird(25, 159, false);
        assertTrue(oneBeam(left, left.clone(), true));
        assertTrue(oneBeam(right, right.clone(), true));
        assertFalse(oneBeam(left, left.clone(), false));
        var both = shadedThird(159, 159, false);
        assertFalse(oneBeam(both, both.clone(), true));
    }

    @Test public void aMissingStemOrExtraBeamOnEitherPlaneBlocksTheRepair() throws Exception {
        var single = shadedThird(159, 25, false);
        for (var other : new byte[][] {shadedThird(240, 25, false), shadedThird(159, 25, true)}) {
            assertFalse(oneBeam(single, other, true));
            assertFalse(oneBeam(other, single, true));
        }
    }

    @Test public void bothRastersMustSupportOneShortBeamAndBothStems() throws Exception {
        var single = scene(false, false);
        var pair = scene(true, false);
        var broken = scene(false, true);
        assertTrue(accepts(single, single.clone()));
        assertFalse(accepts(pair, pair.clone()));
        assertFalse(accepts(single, pair));
        assertFalse(accepts(pair, single));
        assertFalse(accepts(single, broken));
    }

    @Test public void ownedSixteenthBetweenRepeatedAttacksBreaksOnlyOneUnopposedLine() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("clearTiesAcrossSharedRests",
                List.class, List.class);
        method.setAccessible(true);
        var a = new ScoreNoteEvent(0, .08f, 5, 1, 2, .5f, false, 0, 2)
                .withStemDirection(-1).withFollowingRest(.25f);
        var b = new ScoreNoteEvent(0, .24f, 5, 1, 2, .5f, true, 0, 2).withStemDirection(-1);
        var c = new ScoreNoteEvent(0, .32f, 7, 1, 2, .49f, false, 0, 2).withStemDirection(-1);
        var rest = List.of(new ScoreRestEvent(0, .16f, .5f, .03f, 1, 2, .25));
        assertEquals(List.of(a, b.withoutIncomingTie(), c), method.invoke(null, List.of(a, b, c), rest));
        for (var notes : List.of(List.of(a, b), List.of(a, b, c.withStemDirection(1)),
                List.of(a.withFollowingRest(0), b, c), List.of(a, b, c.withPositionInMeasure(.39f)),
                List.of(a, c.withPositionInMeasure(.16f), b, c),
                List.of(c.withPositionInMeasure(.03f).withBeamAndStem(0, 1, 2), a, b, c)))
            assertSame(notes, method.invoke(null, notes, rest));
    }

    @Test public void literalInterruptionRequiresBothSlotsAndOneVoice() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("clearTiesAcrossSharedRests",
                List.class, List.class);
        method.setAccessible(true);
        var a = new ScoreNoteEvent(0, .3f, 3, 0, 1, .4f, false, 0, 1, 2, 0f)
                .withBeamAndStem(1, 1, 0).withLeadingRest(.5f).withFollowingRest(.5f);
        var b = new ScoreNoteEvent(0, .8f, 3, 0, 1, .4f, true, 0, 1, 2, 0f)
                .withBeamAndStem(1, 1, 0);
        var rest = List.of(new ScoreRestEvent(0, .6f, .4f, .02f, 0, 1, .5));
        assertEquals(List.of(a, b.withoutIncomingTie()), method.invoke(null, List.of(a, b), rest));
        for (var notes : List.of(List.of(a.withLeadingRest(0), b), List.of(a, b.withStemDirection(-1)),
                List.of(a, a.withPositionInMeasure(.6f), b)))
            assertSame(notes, method.invoke(null, notes, rest));
        var original = List.of(a, b);
        assertSame(original, method.invoke(null, original, List.of()));
    }

    @Test public void provedPairsUseTheClockWindowEvenInSparseBars() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("alignDyadColumns", List.class);
        method.setAccessible(true);
        var n = new ScoreNoteEvent(0, .3f, 3, 0, 1, .4f, false, 0, 1, 2, 0f);
        var notes = new ArrayList<>(List.of(n, n.withPositionInMeasure(.316f),
                n.withPositionInMeasure(.8f), n.withPositionInMeasure(.819f)));
        method.invoke(null, notes);
        assertSame(n, notes.get(0));
        assertEquals(.316f, notes.get(1).positionInMeasure(), .0001f);
        for (int i = 2; i < 4; i++) assertEquals(.8095f, notes.get(i).positionInMeasure(), .0001f);
    }
    private static boolean splitColumns(boolean moving, boolean broken, boolean leading, boolean fresh) throws Exception {
        var ink = scene(false, broken);
        var printed = new ArrayList<Object>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{40, 88}) {
            for (int y = 42; y <= 108; y++) {
                if (broken && x == 88 && y < 65) continue;
                int start = y * W + x + 4 + Math.round(.05f * (y - 51));
                Arrays.fill(ink, start, start + 3, (byte) 0);
            }
            for (int step : new int[]{moving && x == 88 ? 3 : 2, -3}) {
                int cx = step < 0 ? x + 3 : x, y = 90 - step * 6;
                var n = new ScoreNoteEvent(0, (float) cx / W, step, 0, 1,
                        (float) y / H, false, 0, 1, 2, 0f).withStemDirection(1);
                if (!fresh && x == 40 && step < 0) n = n.withFollowingRest(.5f);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, cx - 7, cx + 7, y - 4, y + 4,
                                (float) cx, (float) y), 12f));
            }
        }
        var rests = new ArrayList<ScoreRestEvent>();
        if (leading) rests.add(new ScoreRestEvent(0, .1f, .5f, .12f, 0, 1, .5));
        rests.add(new ScoreRestEvent(0, .4f, .5f, .12f, 0, 1, .5));
        if (fresh) {
            rests.clear();
            for (int x : new int[]{18, 67}) {
                for (int y = 70; y < 78; y++)
                    Arrays.fill(ink, y * W + x - 7, y * W + x + 3, (byte) 0);
                for (int y = 1; y < 11; y++)
                    ink[(78 + y) * W + x - Math.round(.66f * y)] = 0;
            }
        }
        var recovered = new ArrayList<ScoreRestEvent>();
        var original = List.copyOf(notes);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs", List.class, List.class,
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class,
                int.class, int.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, List.of(new MeasureRegion(0, 1, 0, 1)), rests, recovered,
                new byte[ink.length], ink, ink.clone(), W, H, new IdentityHashMap<>());
        assertEquals(fresh ? 2 : 0, recovered.size());
        if (broken || !leading && !fresh) {
            for (int i = 0; i < 4; i++)
                assertEquals(original.get(i).positionInMeasure(), notes.get(i).positionInMeasure(), 0);
            return false;
        }
        for (int i = 0; i < 4; i++) {
            assertEquals(original.get(i).staffStep(), notes.get(i).staffStep());
            assertEquals(i < 2 ? .5 : 1.5, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2), 1e-6);
        }
        return true;
    }

    @Test public void newlyRecoveredRestsAlsoPreserveTiltedChords() throws Exception {
        assertTrue(splitColumns(false, false, false, true));
        assertFalse(splitColumns(false, true, false, true));
    }

    @Test public void tiltedChordsRequireBothStemsAndBothRestSlots() throws Exception {
        assertTrue(splitColumns(false, false, true, false));
        assertTrue(splitColumns(true, false, true, false));
        assertFalse(splitColumns(true, true, true, false));
        assertFalse(splitColumns(true, false, false, false));
    }

    @Test public void detachedEighthMayPrecedeTheSplitPair() throws Exception {
        var notes = new ArrayList<ScoreNoteEvent>();
        var printed = new ArrayList<Object>();
        for (int x : new int[]{12, 40, 88}) {
            for (int y : new int[]{72, 102}) {
                int level = x == 12 || x == 88 && y == 102 ? 1 : 2;
                var n = new ScoreNoteEvent(0, (float) x / W, y == 72 ? 3 : -2, 0, 1,
                        (float) y / H, false, 0, level).withBeamAndStem(level, 1, 0);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                        12f));
            }
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("splitDyadLevel", List.class, List.class,
                int.class, int.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var ink = scene(true, false);
        for (int y = 32; y < 43; y++) ink[y * W + 46] = ink[y * W + 94] = 0;
        assertEquals(5, method.invoke(null, printed, notes, 0, 6, ink, ink.clone(), W, H));
        assertEquals(-1, method.invoke(null, printed, notes, 0, 6, ink, scene(false, false), W, H));
        notes.set(5, notes.get(5).withStemDirection(-1));
        assertEquals(-1, method.invoke(null, printed, notes, 0, 6, ink, ink.clone(), W, H));
    }

    private static List<ScoreNoteEvent> flaggedTriplet() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{40, 88}) for (int y : new int[]{78, 102}) {
            int count = y == 102 && x == 88 ? 3 : 1;
            notes.add(new ScoreNoteEvent(0, (float) x/W, y == 78 ? 2 : -2, 0, 1,
                    (float) y/H, false, 0, count, 2, 0f).withBeamAndStem(count, count == 3 ? 0 : 1, 0));
        }
        return notes;
    }

    @Test public void onlyOneLowerConflictCanBorrowAnIndependentlyProvedRail() {
        var notes = flaggedTriplet();
        assertTrue(OmrScoreInterpreter.loneLowerFlag(notes));
        notes.set(0, notes.get(0).withStemDirection(-1));
        assertFalse(OmrScoreInterpreter.loneLowerFlag(notes));
        notes = flaggedTriplet();
        notes.set(1, notes.get(1).withBeamCount(2));
        assertFalse(OmrScoreInterpreter.loneLowerFlag(notes));
        notes = flaggedTriplet();
        notes.set(3, notes.get(3).withLeadingRest(.25f));
        assertFalse(OmrScoreInterpreter.loneLowerFlag(notes));
        notes = flaggedTriplet();
        notes.set(2, notes.get(2).withBeamCount(3));
        notes.set(3, notes.get(3).withBeamCount(1));
        assertFalse(OmrScoreInterpreter.loneLowerFlag(notes));
    }

    private static boolean provisional(byte[] gray, byte[] raw) throws Exception {
        var notes = flaggedTriplet();
        var printed = new ArrayList<Object>();
        for (var n : notes) {
            int x = Math.round(n.positionInMeasure()*W), y = Math.round(n.pageY()*H);
            printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 120, x-7,x+7,y-4,y+4,(float)x,(float)y), 12f));
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("verifyDyadRail", List.class, List.class,
                byte[].class, byte[].class, int.class, int.class, boolean.class, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, printed, notes, gray, raw, W, H, false, true);
    }

    @Test public void provisionalLowerFlagRejectsRealSecondBeamOrIncompleteShaft() throws Exception {
        var single = scene(false, false);
        assertTrue(provisional(single, single.clone()));
        assertFalse(provisional(single, scene(true, false)));
        assertFalse(provisional(scene(true, false), single));
        assertFalse(provisional(single, scene(false, true)));
    }
}
