// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PaleInlineFlatOwnershipTest {
    private static final int WIDTH = 170, HEIGHT = 155;
    private static final float GAP = 20;

    private static byte[] rules() {
        byte[] plane = new byte[WIDTH * HEIGHT];
        Arrays.fill(plane, (byte) 232);
        draw(plane, 25, 38, 48, 118, 95);
        draw(plane, 68, 69, 30, 132, 130);
        draw(plane, 88, 89, 30, 132, 130);
        return plane;
    }

    private static byte[] flat() {
        var plane = rules();
        draw(plane, 50, 99, 77, 79, 154);
        draw(plane, 81, 84, 78, 88, 83);
        draw(plane, 83, 92, 86, 89, 86);
        draw(plane, 91, 95, 83, 87, 91);
        draw(plane, 94, 97, 78, 84, 92);
        return plane;
    }

    @Test
    public void repeatedFlatNeedsPreparedBowlAndIndependentSourcePole() {
        var ink = flat();
        draw(ink, 50, 99, 77, 80, 38);
        draw(ink, 83, 92, 86, 93, 76);
        draw(ink, 91, 95, 83, 91, 91);
        var source = ink.clone();
        assertTrue(InlineSharpEvidence.shadedHeaderFlat(ink, source, WIDTH, HEIGHT, 86, 90, GAP));
        assertFalse(InlineSharpEvidence.shadedHeaderFlat(ink, ink, WIDTH, HEIGHT, 86, 90, GAP));
        draw(source, 51, 80, 77, 80, 232);
        assertFalse(InlineSharpEvidence.shadedHeaderFlat(ink, source, WIDTH, HEIGHT, 86, 90, GAP));
    }

    @Test
    public void paleSpineAndDarkBowlMustBothBePrinted() {
        assertTrue(proves(flat()));
        var noSpine = flat();
        draw(noSpine, 51, 72, 77, 79, 232);
        assertFalse(proves(noSpine));
        var noBowl = flat();
        draw(noBowl, 81, 95, 83, 89, 232);
        assertFalse(proves(noBowl));
    }

    @Test
    public void detachedBulbAndDiagonalDoNotBecomeAFlat() {
        assertFalse(proves(eighthRest()));
    }

    @Test
    public void sharedCallerAssignsOneFlatAndDropsOnlyItsCoincidentEighth() throws Exception {
        var prepared = flat();
        var r = recover(prepared, prepared.clone());
        assertEquals(1, r.owners().size());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, r.event().writtenAccidental());
        var own = new ScoreRestEvent(0, 82.5f / WIDTH, 87f / HEIGHT, 33f / HEIGHT, 0, 2, .5);
        var otherStaff = new ScoreRestEvent(0, 82.5f / WIDTH, 87f / HEIGHT, 33f / HEIGHT, 1, 2, .5);
        var otherColumn = new ScoreRestEvent(0, 100f / WIDTH, 87f / HEIGHT, 33f / HEIGHT, 0, 2, .5);
        assertTrue(r.owns(own));
        assertFalse(r.owns(otherStaff));
        assertFalse(r.owns(otherColumn));
        var ordinaryEighth = eighthRest();
        for (var rival : List.of(recover(ordinaryEighth, ordinaryEighth.clone()), recover(prepared, ordinaryEighth))) {
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, rival.event().writtenAccidental());
            assertFalse(rival.owns(own));
        }
    }

    private static byte[] eighthRest() {
        var rest = rules();
        draw(rest, 79, 85, 78, 84, 88);
        for (int y = 84; y <= 102; y++) {
            int x = 90 - (y - 84) / 2;
            draw(rest, y, y, x - 1, x + 1, 92);
        }
        return rest;
    }

    private static Recognition recover(byte[] prepared, byte[] source) throws Exception {
        var component = nested("Component");
        var noteClass = nested("DetectedNote");
        var ctor = noteClass.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        ctor.setAccessible(true);
        var notes = new ArrayList<>(List.of(
                ctor.newInstance(note(60), glyph(component, 225, 51, 70, 80, 92, 60, 86), GAP),
                ctor.newInstance(note(104), glyph(component, 225, 94, 114, 80, 92, 104, 86), GAP)));
        var accidental = glyph(component, 145, 77, 89, 80, 100, 82.5f, 87);
        var labels = new byte[WIDTH * HEIGHT];
        draw(labels, 50, 76, 77, 79, OmrMeasurePostProcessor.CLEF_OR_KEY);
        draw(labels, 80, 100, 77, 89, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var method = AccidentalPitchEvidence.class.getDeclaredMethod("recoverInlineSplitFlatBowls",
                List.class, List.class, Map.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var owners = (Map<?, ?>) method.invoke(null, notes, List.of(accidental), Map.of(),
                labels, prepared, source, WIDTH, HEIGHT);
        var accessor = noteClass.getDeclaredMethod("event");
        accessor.setAccessible(true);
        return new Recognition(notes, owners, (ScoreNoteEvent) accessor.invoke(notes.get(1)));
    }

    @Test
    public void twoStaggeredFlatsCanShareOneBowlComponent() throws Exception {
        byte[] ink = new byte[WIDTH * HEIGHT], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 2; i++) {
            int x = 84 - i * 19, y = 65 + i * 20;
            draw(ink, y - 38, y + 6, x, x + 3, 0);
            draw(ink, y - 11, y - 9, x, x + 15, 0);
            draw(ink, y - 10, y + 2, x + 12, x + 16, 0);
            draw(ink, y + 3, y + 4, x + 8, x + 13, 0);
            draw(ink, y + 5, y + 6, x, x + 9, 0);
        }
        draw(ink, 72, 74, 20, 140, 0);
        for (int i = 0; i < ink.length; i++)
            if (ink[i] == 0 && (i / WIDTH < 72 || i / WIDTH > 74))
                labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertEquals(2, recoverThird(labels, ink, ink.clone(), 2));
        assertEquals(0, recoverThird(labels, ink, ink.clone(), 3));
        byte[] broken = ink.clone();
        draw(broken, 76, 88, 76, 82, 255);
        assertEquals(0, recoverThird(labels, ink, broken, 2));
        assertEquals(0, recoverThird(labels, broken, ink, 2));
        draw(labels, 47, 73, 65, 68, 0);
        assertEquals(0, recoverThird(labels, ink, ink.clone(), 2));
    }

    private static int recoverThird(byte[] labels, byte[] prepared, byte[] source, int interval) throws Exception {
        var component = nested("Component");
        var noteClass = nested("DetectedNote");
        var ctor = noteClass.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        ctor.setAccessible(true);
        var notes = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int y = 65 + 20 * i;
            var event = new ScoreNoteEvent(0, .7f, i == 0 ? interval : 0, 0, 2, y / (float) HEIGHT,
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
            notes.add(ctor.newInstance(event, glyph(component, 225, 109, 130, y - 8, y + 8, 120f, (float) y), GAP));
        }
        var joined = glyph(component, 330, 77, 100, 27, 87, 88f, 58f);
        var method = AccidentalPitchEvidence.class.getDeclaredMethod("recoverInlineSplitFlatBowls",
                List.class, List.class, Map.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var result = (Map<?, ?>) method.invoke(null, notes, List.of(joined), Map.of(),
                labels, prepared, source, WIDTH, HEIGHT);
        var accessor = noteClass.getDeclaredMethod("event");
        accessor.setAccessible(true);
        for (var n : notes) assertEquals(result.isEmpty() ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                : ScoreNoteEvent.ACCIDENTAL_FLAT, ((ScoreNoteEvent) accessor.invoke(n)).writtenAccidental());
        return result.size();
    }

    private static ScoreNoteEvent note(float x) {
        return new ScoreNoteEvent(0, x / WIDTH, 0, 0, 2, 86f / HEIGHT,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    }

    private static Class<?> nested(String name) throws Exception {
        return Class.forName(OmrScoreInterpreter.class.getName() + "$" + name);
    }

    private static Object glyph(Class<?> type, Object... values) throws Exception {
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(values);
    }

    private record Recognition(List<?> notes, Map<?, ?> owners, ScoreNoteEvent event) {
        boolean owns(ScoreRestEvent rest) throws Exception {
            var method = AccidentalPitchEvidence.class.getDeclaredMethod("inlineSplitFlatOwnsEighthRest",
                    ScoreRestEvent.class, List.class, List.class, Map.class, int.class, int.class);
            method.setAccessible(true);
            return (boolean) method.invoke(null, rest, List.of(new MeasureRegion(0, 1, 0, 1)),
                    notes, owners, WIDTH, HEIGHT);
        }
    }
    private static boolean proves(byte[] plane) {
        return PrintedFlatGlyph.matchesPaleInlineFlat(plane, WIDTH, HEIGHT, 72, 50, 93, 105, GAP);
    }

    private static void draw(byte[] plane, int top, int bottom, int left, int right, int shade) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(plane, y * WIDTH + left, y * WIDTH + right + 1, (byte) shade);
    }
}
