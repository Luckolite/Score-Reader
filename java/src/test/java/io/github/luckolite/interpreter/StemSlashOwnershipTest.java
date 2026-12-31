package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StemSlashOwnershipTest {
    private static final int WIDTH = 140;
    private static final int HEIGHT = 126;
    private static final float GAP = 17.25f;

    @Test
    public void takesTheThickSlantedWingsOffTheNoteRosterOnlyWithBothInkPlanes() throws Exception {
        byte[] prepared = page(246, true, true, false);
        byte[] original = page(164, true, true, false);
        assertTrue(owns(prepared, original));

        byte[] removedWings = page(164, false, true, false);
        assertFalse(owns(prepared, removedWings));
        assertFalse(owns(page(246, false, true, false), original));
        assertFalse(owns(prepared, page(164, true, false, false)));
    }

    @Test
    public void leavesTheSideAttachedChordHeadAlone() throws Exception {
        byte[] prepared = page(246, false, true, true);
        byte[] original = page(164, false, true, true);
        assertFalse(owns(prepared, original));
    }

    @Test
    public void recoversTheExposedEdgeWhenAStaffLineMergesWithTheOtherEdge() throws Exception {
        byte[] prepared = ruled(246), original = ruled(219);
        assertTrue(owns(prepared, original));
        assertFalse(owns(prepared, page(219, false, true, false)));

        byte[] continuedBeam = original.clone();
        for (int y = 49; y < 57; y++)
            Arrays.fill(continuedBeam, y * WIDTH + 88, y * WIDTH + 120, (byte) 25);
        assertFalse(owns(prepared, continuedBeam));

        byte[] filled = prepared.clone();
        for (int y = 92; y < 105; y++)
            Arrays.fill(filled, y * WIDTH + 59, y * WIDTH + 76, (byte) 25);
        assertFalse(owns(filled, original));
    }

    @Test
    public void largerHalfNoteDoesNotStrandAMaskTooLargeForTheCompactFilter() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object slash = constructor.newInstance(202, 67, 88, 45, 60, 77.45f, 52.64f);
        Object owner = constructor.newInstance(355, 56, 78, 90, 107, 67.15f, 98.55f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(14, 83, GAP);
        var result = (List<?>) method.invoke(null, page(246, true, true, false),
                page(219, true, true, false), WIDTH, HEIGHT, List.of(owner, slash), List.of(staff));
        org.junit.Assert.assertEquals(List.of(slash), result);
    }

    private static byte[] ruled(int paper) {
        return page(paper, true, true, false, true);
    }

    private static boolean owns(byte[] prepared, byte[] original) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object possibleSlash = constructor.newInstance(202, 67, 88, 45, 60, 77.45f, 52.64f);
        Object halfNote = constructor.newInstance(317, 56, 78, 90, 107, 67.15f, 98.55f);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("broadStemSlash",
                byte[].class, byte[].class, int.class, int.class, component, component, float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, prepared, original, WIDTH, HEIGHT,
                possibleSlash, halfNote, GAP);
    }

    private static byte[] page(int paper, boolean slash, boolean cap, boolean chord) {
        return page(paper, slash, cap, chord, false);
    }

    private static byte[] page(int paper, boolean slash, boolean cap, boolean chord, boolean lowerRule) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) paper);
        int first = lowerRule ? 3 : 14;
        for (int line = first; line <= first + 68; line += 17) {
            int thickness = lowerRule ? 5 : 2;
            Arrays.fill(ink, line * WIDTH, (line + thickness) * WIDTH, (byte) 25);
        }
        for (int y = 90; y <= 107; y++) {
            for (int x = 56; x <= 78; x++) {
                double across = (x - 67) / 11f;
                double down = (y - 98.5 + (x - 67) * .22) / 8f;
                double ellipse = across * across + down * down;
                if (ellipse <= 1 && ellipse >= .39) ink[y * WIDTH + x] = 25;
            }
        }
        Arrays.fill(ink, 98 * WIDTH + 50, 98 * WIDTH + 85, (byte) 25);
        for (int y = cap ? 40 : 47; y <= 98; y++) {
            Arrays.fill(ink, y * WIDTH + 76, y * WIDTH + 79, (byte) 25);
        }
        if (slash) {
            for (int x = 67; x <= 88; x++) {
                int bottom = 60 - Math.round((x - 67) * .35f);
                for (int y = bottom - 9; y <= bottom; y++) ink[y * WIDTH + x] = 25;
            }
        }
        if (chord) {
            for (int y = 46; y <= 59; y++) {
                for (int x = 57; x <= 77; x++) {
                    double across = (x - 67) / 10f;
                    double down = (y - 52 + (x - 67) * .2) / 7f;
                    if (across * across + down * down <= 1) ink[y * WIDTH + x] = 25;
                }
            }
        }
        return ink;
    }
    @Test public void bothObliqueWingsMustCrossTheDyadStemOnBothPlanes() throws Exception {
        byte[] prepared = slashedDyad(236, .42f);
        byte[] original = slashedDyad(183, .42f);
        assertTrue(sharedStem(prepared, original, true));
        assertFalse(sharedStem(prepared, original, false));
        assertFalse(sharedStem(prepared, slashedDyad(183, 0), true));
        assertFalse(sharedStem(slashedDyad(236, -.42f), original, true));
        byte[] rail = prepared.clone();
        for (int y = 35; y < 56; y++)
            Arrays.fill(rail, y * WIDTH + 74, y * WIDTH + 94, (byte) 26);
        assertFalse(sharedStem(rail, original, true));
    }

    private static boolean sharedStem(byte[] prepared, byte[] original, boolean withLower) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object slash = constructor.newInstance(130, 60, 72, 36, 54, 66f, 45f);
        Object upper = constructor.newInstance(140, 52, 66, 62, 74, 59f, 68f);
        Object lower = constructor.newInstance(140, 52, 66, 86, 98, 59f, 92f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class, java.util.Map.class,
                byte[].class, java.util.Map.class);
        method.setAccessible(true);
        var roster = withLower ? List.of(upper, slash, lower) : List.of(upper, slash);
        var owners = new java.util.IdentityHashMap<Object, Integer>();
        boolean found = ((List<?>) method.invoke(null, prepared, original, WIDTH, HEIGHT, roster,
                List.of(new OmrScoreInterpreter.Staff(26, 74, 12)), owners, null, null)).contains(slash);
        if (found) assertTrue(owners.size() == 2 && owners.containsKey(upper) && owners.containsKey(lower));
        else assertTrue(owners.isEmpty());
        return found;
    }

    private static byte[] slashedDyad(int paper, float slope) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) paper);
        for (int y = 26; y <= 92; y++) ink[y * WIDTH + 66] = 18;
        for (int center : new int[]{68, 92}) {
            for (int y = -6; y <= 6; y++)
                for (int x = -7; x <= 7; x++)
                    if (x * x + y * y * 1.4f <= 49) ink[(center + y) * WIDTH + 59 + x] = 18;
        }
        for (int center : new int[]{40, 50})
            for (int x = -7; x <= 7; x++)
                for (int y = -3; y <= 3; y++)
                    ink[(center + y - Math.round(x * slope)) * WIDTH + 66 + x] = 18;
        return ink;
    }
    @Test public void onlyContinuousSameDirectionStemCarriesUpperRhythm() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var detected = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var box = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        var make = detected.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        var event = detected.getDeclaredMethod("event");
        var carry = OmrScoreInterpreter.class.getDeclaredMethod("carryUpstemRhythm", List.class,
                java.util.Map.class, byte[].class, byte[].class, int.class, int.class);
        box.setAccessible(true);
        make.setAccessible(true);
        carry.setAccessible(true);
        event.setAccessible(true);
        Object top = box.newInstance(140, 52, 66, 62, 74, 59f, 68f);
        Object base = box.newInstance(125, 54, 67, 86, 98, 61f, 92f);
        Object owner = box.newInstance(130, 88, 101, 86, 98, 95f, 92f);
        var upper = new ScoreNoteEvent(0, .3f, 1, 0, 1, 68f / HEIGHT, false, 0, 1);
        var lower = new ScoreNoteEvent(0, .33f, -3, 0, 1, 92f / HEIGHT, false, 0, 0, 2, 1);
        for (int variant = 0; variant < 5; variant++) {
            var a = slashedDyad(236, .42f);
            var b = slashedDyad(183, .42f);
            if (variant == 1 || variant == 2)
                for (int y = 78; y <= 82; y++) (variant == 1 ? a : b)[y * WIDTH + 66] = (byte) 232;
            var original = variant == 3 ? lower.withStemDirection(-1) : lower;
            var notes = new java.util.ArrayList<>(List.of(make.newInstance(upper, top, 12f),
                    make.newInstance(original, base, 12f), make.newInstance(lower, owner, 12f)));
            carry.invoke(null, notes, variant == 4 ? java.util.Map.of() : java.util.Map.of(owner, 1),
                    a, b, WIDTH, HEIGHT);
            var resolved = (ScoreNoteEvent) event.invoke(notes.get(1));
            if (variant == 0) {
                assertTrue(resolved.beamCount() == 1);
                assertTrue(resolved.positionInMeasure() == upper.positionInMeasure());
            } else assertTrue(resolved == original);
        }
    }

    @Test public void sourceEighthBeforeSparseTremoloRequiresItsOwnInk() throws Exception {
        int w = 320, h = 240;
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var detected = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var box = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        var make = detected.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        var recover = OmrScoreInterpreter.class.getDeclaredMethod("rawDyadEntrances", List.class,
                List.class, java.util.Map.class, List.class, byte[].class, byte[].class, int.class, int.class);
        box.setAccessible(true);
        make.setAccessible(true);
        recover.setAccessible(true);
        var first = box.newInstance(130, 85, 99, 131, 143, 92f, 137f);
        var owner = box.newInstance(130, 151, 165, 131, 143, 158f, 137f);
        var attack = new ScoreNoteEvent(0, .35f, 0, 0, 1, 137f / h, false, 0, 1);
        var quarter = new ScoreNoteEvent(0, .7625f, 0, 0, 1, 137f / h, false, 0, 0, 2, 1);
        var notes = List.of(make.newInstance(attack, first, 14.25f), make.newInstance(quarter, owner, 14.25f));
        var bars = List.of(new MeasureRegion(36f / w, 196f / w, .2f, .8f));
        byte[] staff = new byte[w * h];
        Arrays.fill(staff, (byte) 255);
        for (int i = 0; i < 5; ++i) {
            int row = Math.round(80 + 14.25f * i) * w;
            Arrays.fill(staff, row + 16, row + 300, (byte) 0);
        }
        var cuts = java.util.Map.of(owner, 1);
        for (int center : new int[]{55, 130}) {
            byte[] raw = staff.clone();
            for (int y = -3; y <= 3; ++y)
                for (int x = -4; x <= 4; ++x)
                    if (9 * x * x + 16 * y * y <= 144) raw[(100 + y) * w + center + x] = 0;
            for (int y = 97; y <= 123; ++y) {
                int p = y * w + center + 8 - (y - 97) * 10 / 26;
                raw[p] = raw[p + 1] = 0;
            }
            var found = (List<?>) recover.invoke(null, List.of(), notes, cuts, bars, staff, raw, w, h);
            if (center == 55) {
                assertTrue(found.size() == 1 && ((ScoreRestEvent) found.get(0)).durationBeats() == .5);
                assertTrue(recover.invoke(null, found, notes, cuts, bars, staff, raw, w, h) == found);
            } else assertTrue(found.isEmpty());
        }
        assertTrue(((List<?>) recover.invoke(null, List.of(), notes, cuts, bars,
                staff, staff.clone(), w, h)).isEmpty());
    }

    @Test
    public void returningFlagNeedsAnInteriorAndADetachedDarkWall() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object top = constructor.newInstance(124, 52, 66, 62, 74, 59f, 68f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("openFlagInterior",
                byte[].class, int.class, int.class, component, int.class, float.class);
        method.setAccessible(true);
        byte[] plane = new byte[WIDTH * HEIGHT];
        Arrays.fill(plane, (byte) 235);
        for (int y = 26; y <= 68; y++) plane[y * WIDTH + 66] = 24;
        assertFalse((boolean) method.invoke(null, plane, WIDTH, HEIGHT, top, 66, 12f));
        for (int y = 38; y <= 47; y++) Arrays.fill(plane, y * WIDTH + 74, y * WIDTH + 77, (byte) 21);
        assertTrue((boolean) method.invoke(null, plane, WIDTH, HEIGHT, top, 66, 12f));
        for (int y = 35; y <= 50; y++) Arrays.fill(plane, y * WIDTH + 67, y * WIDTH + 80, (byte) 21);
        assertFalse((boolean) method.invoke(null, plane, WIDTH, HEIGHT, top, 66, 12f));
    }

    @Test
    public void aDownstemPairNeedsTwoSlantedBreaksAndAFilledHead() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object head = constructor.newInstance(235, 89, 107, 32, 48, 98f, 40f);
        Object stroke = constructor.newInstance(207, 81, 99, 64, 84, 90f, 74f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("descendingStemSlashes",
                byte[].class, byte[].class, int.class, int.class, component, component, float.class);
        method.setAccessible(true);
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 246);
        for (int y = 32; y <= 48; y++) Arrays.fill(ink, y * WIDTH + 89, y * WIDTH + 108, (byte) 22);
        for (int y = 40; y <= 98; y++) ink[y * WIDTH + 90] = ink[y * WIDTH + 91] = 22;
        for (int dx = -10; dx <= 10; dx++)
            for (int center : new int[]{63, 77})
                for (int dy = -3; dy <= 3; dy++)
                    ink[(center + dy - Math.round(.6f * dx)) * WIDTH + 90 + dx] = 22;
        byte[] source = ink.clone();
        assertTrue((boolean) method.invoke(null, ink, source, WIDTH, HEIGHT, stroke, head, 16f));
        Object rounded = constructor.newInstance(209, 79, 102, 64, 84, 90f, 74f);
        var filter = OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class);
        filter.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(20, 83, 15.875f);
        var result = (List<?>) filter.invoke(null, ink, source, WIDTH, HEIGHT,
                List.of(head, rounded), List.of(staff));
        assertTrue(result.contains(rounded));
        assertFalse((boolean) method.invoke(null, ink, ink, WIDTH, HEIGHT, stroke, head, 16f));
        for (int y = 55; y <= 86; y++) Arrays.fill(source, y * WIDTH + 80, y * WIDTH + 101, (byte) 20);
        assertFalse((boolean) method.invoke(null, ink, source, WIDTH, HEIGHT, stroke, head, 16f));
        for (int y = 36; y <= 44; y++) Arrays.fill(ink, y * WIDTH + 94, y * WIDTH + 103, (byte) 255);
        assertFalse((boolean) method.invoke(null, ink, ink.clone(), WIDTH, HEIGHT, stroke, head, 16f));
    }

    @Test public void isolatedCutNeedsAColumnAndTwoClearWings() {
        int w = 110, h = 128;
        byte[] ink = new byte[w*h];
        Arrays.fill(ink, (byte) 245);
        for (int dx = -10; dx <= 10; dx++)
            for (int dy = -3; dy <= 3; dy++)
                ink[(76 + dy - Math.round(dx * .45f))*w + 50 + dx] = 34;
        assertFalse(StemStrokeEvidence.singleDownCut(ink, w, h, 60, 32, 16));
        for (int y = 32; y <= 88; y++) ink[y*w + 50] = 55;
        assertTrue(StemStrokeEvidence.singleDownCut(ink, w, h, 60, 32, 16));
        for (int dy = -6; dy <= 6; dy++) Arrays.fill(ink, (76+dy)*w + 51, (76+dy)*w + 93, (byte) 40);
        assertFalse(StemStrokeEvidence.singleDownCut(ink, w, h, 60, 32, 16));
    }

    @Test public void dotNeedsBothTheMaskAndADarkCore() {
        int w = 112, h = 120;
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(ink, (byte) 240);
        for (int y=48; y<=54; y++) Arrays.fill(labels, y*w+56, y*w+63, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(StemStrokeEvidence.printedDot(labels, ink, w, h, 40, 54, 16));
        for (int y=48; y<=54; y++) Arrays.fill(ink, y*w+56, y*w+63, (byte) 88);
        assertTrue(StemStrokeEvidence.printedDot(labels, ink, w, h, 40, 54, 16));
        Arrays.fill(labels, (byte) 0);
        assertFalse(StemStrokeEvidence.printedDot(labels, ink, w, h, 40, 54, 16));
    }

    private static ScoreNoteTiming.RhythmGroup pulse(float position, int step, int stem, int beams) {
        var group = new ScoreNoteTiming.RhythmGroup(position);
        group.add(new ScoreNoteEvent(0, position, step, 0, 1, .5f, false, beams == 0 ? 1 : 0,
                beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, 30).withStemDirection(stem));
        return group;
    }

    @Test public void opposingSecondSharesOnlyACompleteDottedPulse() {
        var groups = new java.util.ArrayList<>(List.of(pulse(.08f, 3, 1, 0), pulse(.45f, 4, 1, 0),
                pulse(.53f, 3, -1, 1), pulse(.67f, 2, -1, 1), pulse(.83f, 3, -1, 1)));
        var advances = ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 3);
        org.junit.Assert.assertArrayEquals(new double[]{1.5, 0, .5, .5, .5}, advances, 0);
        org.junit.Assert.assertNull(ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 4.5));
        groups.set(2, pulse(.53f, 3, 1, 1));
        org.junit.Assert.assertNull(ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 3));
    }

    @Test public void sharedTremoloRequiresPrintedSpaceAndExactClosure() {
        var g = new ScoreNoteTiming.RhythmGroup(.04f);
        int cut = NoteOrnament.withTremolo(0, 1);
        for (int value = 1; value <= 2; value++)
            g.add(new ScoreNoteEvent(0, .04f, 3 * value, 0, 1, .5f, false, 1,
                    0, 2, value, 1, 0, cut, 30).withStemDirection(-1));
        var groups = List.of(g, pulse(.5f, 1, -1, 0), pulse(.73f, 1, -1, 1),
                pulse(.82f, 1, -1, 1), pulse(.91f, 1, -1, 1));
        org.junit.Assert.assertArrayEquals(new double[]{3, 1.5, .5, .5, .5},
                ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 6), 0);
        org.junit.Assert.assertNull(ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 4.5));
    }

}
