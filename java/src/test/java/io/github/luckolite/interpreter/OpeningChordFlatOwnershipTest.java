// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic accidental ink carried by three simultaneous heads. */
public final class OpeningChordFlatOwnershipTest {
    private static final int WIDTH = 190, HEIGHT = 220;
    private static final float GAP = 16;
    private static final byte GLYPH = OmrMeasurePostProcessor.CLEF_OR_KEY;

    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] prepared = new byte[WIDTH * HEIGHT];
    private final byte[] source = new byte[WIDTH * HEIGHT];

    public OpeningChordFlatOwnershipTest() {
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(source, (byte) 255);
    }

    @Test
    public void twoFlatsAndNaturalBelongToOneChord() throws Exception {
        assertEquals(2, detect(true, false));
    }

    @Test
    public void bothRastersMustKeepTheNatural() throws Exception {
        assertEquals(0, detect(false, false));
    }

    @Test
    public void aStaggeredNoteDoesNotCloseTheChord() throws Exception {
        assertEquals(0, detect(true, true));
    }

    private int detect(boolean sourceNatural, boolean staggered) throws Exception {
        Class<?> root = OmrScoreInterpreter.class;
        Class<?> component = nested(root, "Component");
        Class<?> staff = nested(root, "Staff");
        Class<?> candidate = nested(root, "AccidentalCandidate");
        Class<?> glyph = nested(root, "SignatureGlyph");
        var candidateCtor = cons(candidate, component, byte.class);
        var glyphCtor = cons(glyph, float.class, int.class, float.class, component);
        var staffObject = cons(staff, float.class, float.class, float.class)
                .newInstance(96f, 160f, GAP);

        var lowerFlat = flat(component, 66, 128);
        var upperFlat = flat(component, 83, 104);
        var natural = natural(component, 90, 160);
        if (!sourceNatural) {
            for (int y = 137; y <= 183; y++)
                for (int x = 84; x <= 96; x++) source[y * WIDTH + x] = (byte) 255;
        }
        var run = new ArrayList<>();
        var recognized = new LinkedHashMap<>();
        for (var flat : List.of(lowerFlat, upperFlat)) {
            float x = centerX(component, flat);
            run.add(glyphCtor.newInstance(x, ScoreNoteEvent.ACCIDENTAL_FLAT, Float.NaN, null));
            recognized.put(candidateCtor.newInstance(flat, GLYPH), x);
        }
        recognized.put(candidateCtor.newInstance(natural, GLYPH), centerX(component, natural));
        var upperHead = head(component, 100, 104);
        var middleHead = head(component, 100, 128);
        var lowerHead = head(component, staggered ? 114 : 100, 160);
        var owners = new IdentityHashMap<>();
        var method = EnsembleKeySignatures.class.getDeclaredMethod("openingChordOwnsFlatPair",
                byte[].class, byte[].class, byte[].class, int.class, int.class, List.class,
                List.class, staff, float.class, List.class, Map.class, Map.class);
        method.setAccessible(true);
        boolean close = (Boolean) method.invoke(null, labels, prepared, source, WIDTH, HEIGHT,
                List.of(upperHead, middleHead, lowerHead), List.of(staffObject), staffObject, 100f,
                run, recognized, owners);
        assertEquals(close, !owners.isEmpty());
        if (close) {
            assertSame(upperFlat, owners.get(upperHead));
            assertSame(lowerFlat, owners.get(middleHead));
            assertFalse(owners.containsKey(lowerHead));
        }
        return owners.size();
    }

    private Object flat(Class<?> component, int x, int pitch) throws Exception {
        fill(x, x + 2, pitch - 28, pitch + 7);
        for (int y = pitch - 7; y <= pitch + 7; y++)
            for (int xx = x + 2; xx <= x + 12; xx++) {
                double radius = Math.pow((xx - x - 3) / 9d, 2) + Math.pow((y - pitch) / 7d, 2);
                if (radius <= 1 && radius >= .35) fill(xx, xx, y, y);
            }
        return body(component, x, x + 12, pitch - 28, pitch + 7);
    }

    private Object natural(Class<?> component, int x, int pitch) throws Exception {
        fill(x - 5, x - 4, pitch - 22, pitch + 9);
        fill(x + 4, x + 5, pitch - 9, pitch + 22);
        fill(x - 4, x + 4, pitch - 9, pitch - 7);
        fill(x - 4, x + 4, pitch + 7, pitch + 9);
        return body(component, x - 5, x + 5, pitch - 22, pitch + 22);
    }

    private void fill(int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                int at = y * WIDTH + x;
                labels[at] = GLYPH;
                prepared[at] = 0;
                source[at] = 0;
            }
    }

    private Object body(Class<?> component, int left, int right, int top, int bottom) throws Exception {
        int count = 0, sx = 0, sy = 0;
        int minX = right, minY = bottom, maxX = left, maxY = top;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                if (labels[y * WIDTH + x] != GLYPH) continue;
                count++;
                sx += x;
                sy += y;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        return component(component, count, minX, maxX, minY, maxY, sx / (float) count, sy / (float) count);
    }

    private static Object head(Class<?> component, int left, int y) throws Exception {
        return component(component, 260, left, left + 19, y - 8, y + 8, left + 9.5f, y);
    }

    private static Object component(Class<?> type, int count, int left, int right, int top, int bottom,
            float x, float y) throws Exception {
        return cons(type, int.class, int.class, int.class, int.class, int.class, float.class, float.class)
                .newInstance(count, left, right, top, bottom, x, y);
    }

    private static float centerX(Class<?> component, Object glyph) throws Exception {
        var method = component.getDeclaredMethod("centerX");
        method.setAccessible(true);
        return (Float) method.invoke(glyph);
    }

    private static Class<?> nested(Class<?> root, String name) throws Exception {
        return Class.forName(root.getName() + "$" + name);
    }

    private static Constructor<?> cons(Class<?> type, Class<?>... args) throws Exception {
        var constructor = type.getDeclaredConstructor(args);
        constructor.setAccessible(true);
        return constructor;
    }

    @Test public void alignedLocalFlatsRequireIncompatiblePrintedIntervals() throws Exception {
        var upper = column(0, 4, false);
        var lower = column(1, 3, false);
        assertNotNull(upper);
        assertNotNull(lower);
        var different = upper.getClass().getDeclaredMethod("contradicts", upper.getClass());
        different.setAccessible(true);
        assertEquals(true, different.invoke(upper, lower));
        assertEquals(false, different.invoke(lower, column(0, 3, false)));
        assertEquals(false, different.invoke(upper, column(0, 3, false)));
        assertNull(column(1, 3, true));
    }

    @Test public void adjacentThirdContradictsAFourthOnlyWithBothHeads() throws Exception {
        var upper = column(0, 3, false);
        var lower = column(1, 2, false);
        assertNotNull(lower);
        var different = upper.getClass().getDeclaredMethod("contradicts", upper.getClass());
        different.setAccessible(true);
        assertEquals(true, different.invoke(upper, lower));
        assertEquals(false, different.invoke(column(0, 2, false), lower));
        assertNull(column(1, 2, true));
        assertNull(column(1, 1, false));
    }

    @Test public void onlyTwoAlignedInterlockingPairsCanOwnTheSameFourth() throws Exception {
        var first = column(0, 3, false, 8);
        var second = column(1, 3, false, 8);
        assertNotNull(first);
        assertNotNull(second);
        var shared = first.getClass().getDeclaredMethod("sharedChord", first.getClass());
        shared.setAccessible(true);
        assertEquals(true, shared.invoke(first, second));
        assertEquals(false, shared.invoke(first, first));
        assertEquals(false, shared.invoke(first, column(1, 3, false)));
        assertEquals(false, shared.invoke(first, column(1, 3, true, 8)));
        assertEquals(false, shared.invoke(column(0, 3, false), column(1, 3, false)));
    }

    private Object column(int index, int steps, boolean missingHead) throws Exception {
        return column(index, steps, missingHead, 17);
    }

    private Object column(int index, int steps, boolean missingHead, int spacing) throws Exception {
        return column(index, steps, missingHead, spacing, false, false);
    }

    @Test public void compactOwnersNeedVerifiedRestAndBothBodies() throws Exception {
        assertNull(column(0, 3, false, 17, true, false));
        assertNotNull(column(0, 3, false, 17, true, true));
        assertNull(column(0, 3, true, 17, true, true));
    }

    private Object column(int index, int steps, boolean missingHead, int spacing,
            boolean compact, boolean afterRest) throws Exception {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(source, (byte) 255);
        Class<?> root = OmrScoreInterpreter.class;
        Class<?> component = nested(root, "Component");
        Class<?> staff = nested(root, "Staff");
        var row = cons(staff, float.class, float.class, float.class).newInstance(96f, 160f, GAP);
        var field = staff.getDeclaredField("index");
        field.setAccessible(true);
        field.setInt(row, index);
        var owner = cons(nested(root, "AccidentalCandidate"), component, byte.class);
        var glyph = cons(nested(root, "SignatureGlyph"), float.class, int.class, float.class, component);
        var run = new ArrayList<>();
        var recognized = new LinkedHashMap<>();
        var heads = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int y = 136 - i * steps * 8;
            var ink = flat(component, 83 - (1 - i) * spacing, y);
            float x = centerX(component, ink);
            run.add(glyph.newInstance(x, ScoreNoteEvent.ACCIDENTAL_FLAT, Float.NaN, null));
            recognized.put(owner.newInstance(ink, GLYPH), x);
            heads.add(compact ? component(component, 100, 100, 110, y - 5, y + 5, 105f, y)
                    : head(component, 100, y));
            fill(100, 119, y - 6, y + 6);
            if (missingHead && i == 1)
                for (int line = y - 6; line <= y + 6; line++)
                    Arrays.fill(source, line * WIDTH + 100, line * WIDTH + 120, (byte) 255);
        }
        var read = EnsembleKeySignatures.class.getDeclaredMethod("localFlatColumn", byte[].class, byte[].class, byte[].class,
                int.class, List.class, staff, float.class, List.class, Map.class, boolean.class);
        read.setAccessible(true);
        return read.invoke(null, labels, prepared, source, WIDTH, heads, row, 100f, run, recognized, afterRest);
    }

    @Test public void interleavedChordNeedsBothPrintedFlatCounters() throws Exception {
        smallFlat(87, 70);
        smallFlat(84, 82);
        assertEquals(2, recoveredFourth(false));
        assertEquals(0, recoveredFourth(true));
        byte[] saved = source.clone();
        Arrays.fill(source, 67 * WIDTH, 72 * WIDTH, (byte) 255);
        assertEquals(0, recoveredFourth(false));
        System.arraycopy(saved, 0, source, 0, source.length);
        fill(85, 89, 80, 83);
        assertEquals(0, recoveredFourth(false));
    }

    private void smallFlat(int x, int y) {
        fill(x, x, y - 13, y + 4);
        fill(x + 1, x + 5, y - 4, y - 3);
        fill(x + 4, x + 5, y - 2, y + 1);
        fill(x + 2, x + 4, y + 2, y + 2);
        fill(x + 1, x + 2, y + 3, y + 3);
    }

    @Test public void wideSharpPairRequiresBothPrintedCrossbars() throws Exception {
        wideSharp(86, 70);
        wideSharp(72, 82);
        assertEquals(2, recoveredSigns(false, true));
        assertEquals(0, recoveredSigns(true, true));
        Arrays.fill(source, 82 * WIDTH, 94 * WIDTH, (byte) 255);
        assertEquals(0, recoveredSigns(false, true));
    }

    @Test public void twoSharpsInSignatureOrderDoNotBecomeLocal() throws Exception {
        wideSharp(72, 70);
        wideSharp(86, 82);
        assertEquals(0, recoveredSigns(false, true));
    }

    private void wideSharp(int x, int y) {
        for (int side : new int[]{-1, 1}) {
            fill(x + 2 * side, x + 2 * side, y - 11, y + 11);
            for (int dx = -6; dx <= 6; dx++) {
                int row = y + Math.round(side * 4 - dx * .45f);
                fill(x + dx, x + dx, row - 1, row + 1);
            }
        }
    }

    private int recoveredFourth(boolean keyed) throws Exception {
        return recoveredSigns(keyed, false);
    }

    private int recoveredSigns(boolean keyed, boolean sharp) throws Exception {
        return recoveredSigns(keyed, sharp, false, false);
    }

    @Test public void largerOpeningFourthCanFollowARestOnOneStaff() throws Exception {
        var part = nested(OmrScoreInterpreter.class, "Component");
        flat(part, 74, 70);
        assertEquals(0, recoveredSigns(true, false, true, false));
        flat(part, 67, 94);
        assertEquals(2, recoveredSigns(true, false, true, false));
        assertEquals(0, recoveredSigns(true, false, true, true));
        Arrays.fill(prepared, WIDTH * 44, WIDTH * 60, (byte) 255);
        assertEquals(0, recoveredSigns(true, false, true, false));
        System.arraycopy(source, 0, prepared, 0, source.length);
        Arrays.fill(source, WIDTH * 88, WIDTH * 102, (byte) 255);
        assertEquals(0, recoveredSigns(true, false, true, false));
    }

    private int recoveredSigns(boolean keyed, boolean sharp, boolean delayed, boolean header) throws Exception {
        var root = OmrScoreInterpreter.class;
        var type = nested(root, "Component");
        var note = cons(nested(root, "DetectedNote"), ScoreNoteEvent.class, type, float.class);
        List<Object> notes = new ArrayList<>();
        int i = 0;
        for (int y : delayed ? new int[]{162, 70, 94} : new int[]{70, 162, 82}) {
            int staff = y > 100 ? 1 : 0;
            var event = new ScoreNoteEvent(1, .12f, y == 70 ? 7 : 4, staff, 2, (float)y / HEIGHT, false);
            var head = component(type, 53, 95, 105, y - 4, y + 4, delayed && staff == 1 ? 50 : 100 + .1f * i++, y);
            notes.add(note.newInstance(event, head, delayed ? GAP : 8f));
        }
        var members = new ExactComponentMembers.Collector(source, labels, WIDTH, HEIGHT,
                new ExactComponentMembers.Budget(1000000, 1000000), new ExactComponentMembers.Budget(1000000, 1000000));
        var scan = ComponentExtraction.class.getDeclaredMethod("findComponents", byte[].class, int.class, int.class, byte.class,
                byte[].class, IdentityHashMap.class, ExactComponentMembers.Collector.class);
        scan.setAccessible(true);
        var signs = scan.invoke(null, labels, WIDTH, HEIGHT, GLYPH, source, null, members);
        assertTrue(members.seal(new ExactComponentMembers.Budget(1000000, 1000000)));
        var method = StackedAccidentalEvidence.class.getDeclaredMethod("addOpeningDyadSigns", List.class, List.class,
                ExactComponentMembers.Collector.class, List.class, List.class, Map.class, byte[].class, byte[].class,
                byte[].class, int.class, int.class, Map.class, Map.class);
        method.setAccessible(true);
        var flats = new IdentityHashMap<>();
        var sharps = new IdentityHashMap<>();
        var result = sharp ? sharps : flats;
        method.invoke(null, notes, signs, members, keyed ? List.of(new ScoreKeyChange(1, -2)) : List.of(),
                header ? signs : List.of(), Map.of(), labels, prepared, source, WIDTH, HEIGHT, flats, sharps);
        assertTrue((sharp ? flats : sharps).isEmpty());
        if (!result.isEmpty()) {
            var first = result.keySet().iterator().next();
            var owner = nested(root, "WrittenAccidentalChoice");
            var ctor = Arrays.stream(owner.getDeclaredConstructors())
                    .filter(c -> c.getParameterCount() == 6).findFirst().orElseThrow();
            ctor.setAccessible(true);
            boolean counts = ctor.getParameterTypes()[3] == int.class;
            var previous = ctor.newInstance(ScoreNoteEvent.ACCIDENTAL_NATURAL, result.get(first), first,
                    counts ? 1 : List.of(result.get(first)), counts ? 1 : List.of(first), false);
            var guarded = new IdentityHashMap<>();
            method.invoke(null, notes, signs, members, List.of(), List.of(), Map.of(first, previous),
                    labels, prepared, source, WIDTH, HEIGHT, guarded, guarded);
            assertTrue(guarded.isEmpty());
        }
        return result.size();
    }


    @Test public void restMustShareBothOwnedFlatBodies() throws Exception {
        assertTrue(flatRest(85, .25, false, false));
        assertFalse(flatRest(58, .25, false, false));
        assertFalse(flatRest(85, .125, false, false));
        assertFalse(flatRest(85, .25, true, false));
        assertFalse(flatRest(85, .25, false, true));
    }

    private boolean flatRest(float x, double duration, boolean ambiguous, boolean erased) throws Exception {
        return flatRest(x, duration, ambiguous, erased, -1, null);
    }

    @Test public void ambiguousRestNeedsBothSpinesAndAlignedIndependentInk() throws Exception {
        assertTrue(flatRest(85, .25, true, false, 83, null));
        assertFalse(flatRest(85, .25, true, false, 62, null));
        assertFalse(flatRest(85, .25, true, false, 83, source));
        assertFalse(flatRest(85, .25, true, false, 83, prepared));
        assertFalse(flatRest(85, .25, true, true, 83, null));
        assertFalse(flatRest(58, .25, true, false, 83, null));
    }

    private boolean flatRest(float x, double duration, boolean ambiguous, boolean erased,
            int otherSpine, byte[] erasedOther) throws Exception {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(source, (byte) 255);
        Class<?> root = OmrScoreInterpreter.class;
        Class<?> component = nested(root, "Component");
        var detected = cons(nested(root, "DetectedNote"), ScoreNoteEvent.class, component, float.class);
        var choice = cons(nested(root, "WrittenAccidentalChoice"), int.class, Object.class, Object.class,
                int.class, int.class, boolean.class);
        var claims = new IdentityHashMap<>();
        var notes = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int y = 136 - 24*i;
            var ink = flat(component, 75 + 8*i, y);
            var head = head(component, 100, y);
            fill(100, 119, y - 6, y + 6);
            int mark = ScoreNoteEvent.ACCIDENTAL_FLAT;
            var event = new ScoreNoteEvent(0, 110f/WIDTH, 3 + 3*i, 1, 2, (float) y/HEIGHT, false, 0, 0, mark);
            notes.add(detected.newInstance(event, head, GAP));
            claims.put(head, choice.newInstance(mark, ink, head, 1, 1, ambiguous && i == 1));
        }
        if (otherSpine >= 0) {
            flat(component, otherSpine, 48);
            fill(100, 119, 42, 54);
            var event = new ScoreNoteEvent(0, 110f/WIDTH, 6, 0, 2, 48f/HEIGHT, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FLAT);
            notes.add(detected.newInstance(event, head(component, 100, 48), GAP));
            if (erasedOther != null) Arrays.fill(erasedOther, 20 * WIDTH, 40 * WIDTH, (byte) 255);
        }
        if (erased) Arrays.fill(source, 84 * WIDTH, 106 * WIDTH, (byte) 255);
        var rest = new ScoreRestEvent(0, x/WIDTH, 124f/HEIGHT, 46f/HEIGHT, 1, 2, duration);
        var read = InlineSharpEvidence.class.getDeclaredMethod("chordFlatsOwnRest", ScoreRestEvent.class, List.class,
                List.class, Map.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        read.setAccessible(true);
        return (Boolean) read.invoke(null, rest, List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, claims, labels, prepared, source, WIDTH, HEIGHT);
    }
}
