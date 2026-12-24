// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original hollow chord drawings with a displaced lowest second. */
public final class HollowSecondChordTest {
    static final int W = 300, H = 270, G = 18;
    final byte[] gray = new byte[W * H], labels = new byte[W * H];

    HollowSecondChordTest(boolean filled) {
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {90, 108, 126}) oval(150, y, filled);
        oval(128, 135, filled);
        for (int y = 90; y <= 180; y++) {
            gray[y * W + 139] = 0;
            if (labels[y * W + 139] == 0) labels[y * W + 139] = 1;
        }
        // Segmentation joins the four printed ovals, without inventing new ink.
        for (int y = 90; y <= 135; y++) for (int x = 139; x <= 142; x++) labels[y * W + x] = 2;
    }

    public HollowSecondChordTest() {
        this(false);
    }

    void oval(int cx, int cy, boolean filled) {
        for (int y = cy - 9; y <= cy + 9; y++)
            for (int x = cx - 13; x <= cx + 13; x++) {
                double radius = Math.pow((x - cx) / 13d, 2) + Math.pow((y - cy) / 9d, 2);
                if (radius <= 1) {
                    labels[y * W + x] = 2;
                    if (filled || radius > .45) gray[y * W + x] = 0;
                }
            }
    }

    Object component(int left, int right, int top, int bottom) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(
                900, left, right, top, bottom, (left + right) / 2f, (top + bottom) / 2f);
    }

    Object staff() throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$Staff")
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(90f, 162f, 18f);
    }

    List<?> split() throws Exception {
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "splitStackedHeads",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        List.class,
                        List.class);
        method.setAccessible(true);
        return (List<?>)
                method.invoke(
                        null,
                        labels,
                        gray,
                        W,
                        H,
                        List.of(component(115, 163, 81, 144)),
                        List.of(staff()));
    }

    @Test
    public void fourHollowTonesSurviveFusedMask() throws Exception {
        assertEquals(4, split().size());
    }

    @Test
    public void fourFilledOvalsAlsoRemainFourTones() throws Exception {
        assertEquals(4, new HollowSecondChordTest(true).split().size());
    }

    @Test
    public void missingUpperOvalCannotBeInvented() throws Exception {
        for (int y = 81; y <= 99; y++)
            for (int x = 137; x <= 163; x++) gray[y * W + x] = (byte) 255;
        assertTrue(split().size() < 4);
    }

    @Test
    public void detachedNeighborCannotExtendHalfChordDotSearch() throws Exception {
        Arrays.fill(gray, (byte) 255);
        oval(150, 126, false);
        oval(128, 135, false);
        assertEquals(141, dotRight());
    }

    @Test
    public void sharedStemMovesDotSearchPastDisplacedPartner() throws Exception {
        assertEquals(163, dotRight());
    }

    int dotRight() throws Exception {
        Object a = component(115, 141, 126, 144), b = component(137, 163, 117, 135);
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "halfChordDotAnchor",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        a.getClass(),
                        List.class,
                        float.class);
        method.setAccessible(true);
        Object result = method.invoke(null, labels, gray, W, H, a, List.of(a, b), 18f);
        var right = result.getClass().getDeclaredMethod("maxX");
        right.setAccessible(true);
        return (int) right.invoke(result);
    }

    @Test
    public void sourceRasterAndLabelsArePreserved() throws Exception {
        byte[] g = gray.clone(), l = labels.clone();
        split();
        assertArrayEquals(g, gray);
        assertArrayEquals(l, labels);
    }

    @Test
    public void restFilteringKeepsDotBeyondDisplacedPartner() throws Exception {
        for (int y = 132; y <= 138; y++)
            for (int x = 174; x <= 180; x++)
                if ((x - 177) * (x - 177) + (y - 135) * (y - 135) <= 9) gray[y * W + x] = 0;
        Object head = component(115, 141, 126, 144), anchor = component(115, 163, 126, 144);
        var event = new ScoreNoteEvent(0, .4f, 0, 0, 1, .5f, false, 1, 0, 2, 2f);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Object note = ctor.newInstance(event, head, 18f);
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "dotsOutsideRests",
                        List.class,
                        type,
                        List.class,
                        List.class,
                        byte[].class,
                        int.class,
                        int.class,
                        List.class,
                        head.getClass(),
                        List.class);
        method.setAccessible(true);
        List<ScoreRestEvent> rests = List.of(new ScoreRestEvent(0, .8f, .5f, .1f, 0, 1));
        List<MeasureRegion> measures = List.of(new MeasureRegion(0, 1, 0, 1));
        assertEquals(
                1,
                method.invoke(
                        null, List.of(), note, rests, measures, gray, W, H, List.of(), anchor,
                        List.of()));
        assertEquals(
                0,
                method.invoke(
                        null, List.of(), note, rests, measures, gray, W, H, List.of(), head,
                        List.of()));
    }

    private List<?> splitCompact(boolean filled, boolean shaft, boolean darkInk) throws Exception {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        oval(123, 136, filled);
        oval(146, 145, filled);
        oval(123, 154, filled);
        if (shaft) for (int y = 96; y < 139; y++) {
            gray[y * W + 135] = 0;
            if (labels[y * W + 135] == 0) labels[y * W + 135] = 1;
        }
        if (!darkInk) Arrays.fill(gray, (byte) 255);
        var parent = component(110, 159, 127, 163);
        var frame = staff();
        var method = OmrScoreInterpreter.class.getDeclaredMethod(
                "splitCompactSecondTriad", byte[].class, byte[].class, int.class, int.class,
                parent.getClass(), frame.getClass(), ExactComponentMembers.Collector.class);
        method.setAccessible(true);
        var chord = method.invoke(null, labels, gray, W, H, parent, frame, null);
        if (chord == null) return List.of();
        var heads = chord.getClass().getDeclaredMethod("heads");
        heads.setAccessible(true);
        return (List<?>) heads.invoke(chord);
    }

    @Test
    public void compactDisplacedMiddleHeadSurvivesInFilledAndOpenChords() throws Exception {
        for (boolean filled : new boolean[] {true, false}) {
            var heads = splitCompact(filled, true, true);
            assertEquals(3, heads.size());
            var centerY = heads.get(0).getClass().getDeclaredMethod("centerY");
            centerY.setAccessible(true);
            assertEquals(136f, (float) centerY.invoke(heads.get(0)), 1f);
            assertEquals(145f, (float) centerY.invoke(heads.get(1)), 1f);
            assertEquals(154f, (float) centerY.invoke(heads.get(2)), 1f);
        }
    }

    @Test
    public void compactMaskWithoutARealShaftOrInkCannotSupplyThreeHeads() throws Exception {
        assertTrue(splitCompact(true, false, true).isEmpty());
        assertTrue(splitCompact(false, true, false).isEmpty());
    }

    @Test
    public void aCurvedSymbolCanExcludeItsDarkCoreButAThickBodyKeepsItsDot() throws Exception {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        int left = 165, right = 195, middle = (left + right) / 2;
        for (int x = left; x <= right; x++) {
            float offset = (x - middle) / 15f;
            int y = 130 + Math.round(6 * (1 - offset * offset));
            for (int row = y; row < y + 3; row++) {
                gray[row * W + x] = 0;
                labels[row * W + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        var head = component(130, 156, 124, 142);
        var bow = component(left, right, 130, 138);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("compactChordDotBows",
                List.class, byte[].class, byte[].class, int.class, head.getClass(), float.class);
        method.setAccessible(true);
        assertEquals(List.of(bow), method.invoke(null, List.of(bow), labels, gray, W, head, 18f));
        for (int y = 132; y <= 140; y++) for (int x = middle - 2; x <= middle + 2; x++) {
            gray[y * W + x] = 0;
            labels[y * W + x] = OmrMeasurePostProcessor.SYMBOL;
        }
        var connectedDot = component(left, right, 130, 140);
        assertEquals(List.of(), method.invoke(null, List.of(connectedDot), labels, gray, W, head, 18f));
    }

    @Test
    public void anInteriorTieNeedsItsOwnBowAndBothOwnedOuterTies() throws Exception {
        assertTrue(compactMiddleTie(true, 150));
        assertFalse(compactMiddleTie(false, 150));
        assertFalse(compactMiddleTie(true, 142));
    }

    private boolean compactMiddleTie(boolean bothOuterTies, int bowEnd) throws Exception {
        var from = List.of(component(96, 119, 126, 144), component(119, 142, 135, 153),
                component(96, 119, 144, 162));
        var to = List.of(component(155, 178, 126, 144), component(178, 201, 135, 153),
                component(155, 178, 144, 162));
        String owner = OmrScoreInterpreter.class.getName();
        var chord = Class.forName(owner + "$CompactSecondTriad").getDeclaredConstructor(List.class, int.class);
        chord.setAccessible(true);
        var detected = Class.forName(owner + "$DetectedNote").getDeclaredConstructor(
                ScoreNoteEvent.class, from.get(0).getClass(), float.class);
        detected.setAccessible(true);
        var event = Class.forName(owner + "$DetectedNote").getDeclaredMethod("event");
        event.setAccessible(true);
        var headOwners = new IdentityHashMap<Object, Object>();
        var notes = new ArrayList<>();
        for (var heads : List.of(from, to)) {
            var group = chord.newInstance(heads, 1);
            boolean later = heads == to;
            for (int i = 0; i < heads.size(); i++) {
                var head = heads.get(i);
                headOwners.put(head, group);
                var note = new ScoreNoteEvent(0, later ? .62f : .30f, 4 - i, 0, 1, .5f,
                        later && (i == 0 || bothOuterTies && i == 2), 0, 1,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
                notes.add(detected.newInstance(note, head, 18f));
            }
        }
        var owners = new IdentityHashMap<Object, Object>();
        owners.put(to.get(0), from.get(0));
        if (bothOuterTies) owners.put(to.get(2), from.get(2));
        var bows = Map.of(from.get(1), List.of(component(142, bowEnd, 148, 153)));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("retainCompactMiddleTies",
                List.class, Map.class, Map.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, notes, headOwners, bows, owners);
        boolean tied = ((ScoreNoteEvent) event.invoke(notes.get(4))).tiedFromPrevious();
        if (tied) assertSame(from.get(1), owners.get(to.get(1)));
        return tied;
    }
}
