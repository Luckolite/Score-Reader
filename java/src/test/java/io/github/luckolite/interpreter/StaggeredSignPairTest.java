// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic label and raster pairs for staggered signs joined by staff ink. */
public class StaggeredSignPairTest {
    private static Object call(String name, Object... args) throws Exception {
        for (var method : ScoreMethodLookup.in(
                ChordAccidentalEvidence.class,
                ComponentExtraction.class,
                FragmentedHeadRecovery.class).getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                method.setAccessible(true);
                return method.invoke(null, args);
            }
        }
        throw new NoSuchMethodError(name);
    }

    private static ExactComponentMembers.Budget budget() {
        return new ExactComponentMembers.Budget(100_000, 1_000_000);
    }

    private static int prop(Object record, String name) throws Exception {
        var method = record.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return ((Number) method.invoke(record)).intValue();
    }

    private static Map<Object, Object> detect(
            byte[] labels, byte[] gray, byte[] raw, int w, int h, float gap) throws Exception {
        return detect(labels, gray, raw, w, h, gap, false);
    }

    private static Map<Object, Object> detect(
            byte[] labels, byte[] gray, byte[] raw, int w, int h, float gap, boolean between) throws Exception {
        var pair = new ExactComponentMembers.CollectorPair(
                gray, labels, w, h, budget(), budget(), budget(), budget());
        var boxes = (List<?>) call("findComponents", labels, w, h, (byte) 3, gray, null, pair.second);
        pair.seal(budget(), budget());
        var heads = (List<?>) call("findComponents", labels, w, h, (byte) 2, gray, null, null);
        var staff = new OmrScoreInterpreter.Staff(45, 45 + 4 * gap, gap);
        var next = new OmrScoreInterpreter.Staff(79,119,10);
        if (between) staff = new OmrScoreInterpreter.Staff(-15,25,10);
        var found = new IdentityHashMap<Object, Object>();
        for (var box : boxes)
            call("opposingSigns", gray, raw, w, box, pair.second, heads, between ? List.of(staff, next) : List.of(staff), staff, found);
        return found;
    }

    private static final int WIDTH = 128, HEIGHT = 104;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] ink = new byte[WIDTH * HEIGHT];

    private void rect(int x, int y, int w, int h, int type) {
        for (int row = y; row < y + h; row++) {
            for (int col = x; col < x + w; col++) {
                labels[row * WIDTH + col] = (byte) type;
                ink[row * WIDTH + col] = 0;
            }
        }
    }

    private void mark(int x, int y, boolean sharp) {
        int rise = sharp ? 2 : -4;
        rect(x - 4, y - 13 + rise, 2, 27, 3);
        rect(x + 3, y - 13 - rise, 2, 27, 3);
        for (int dy : new int[]{-5, 5}) rect(x - 5, y + dy - 1, 11, 3, 3);
    }

    private void pair(boolean lowerSharp, boolean upperSharp, boolean lowerHead) {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(ink, (byte) 255);
        mark(44, 62, lowerSharp);
        mark(57, 42, upperSharp);
        rect(47, 51, 8, 3, 3);
        rect(66, 38, 13, 9, 2);
        if (lowerHead) rect(66, 58, 13, 9, 2);
    }

    private Map<Object, Object> read(byte[] source) throws Exception {
        return detect(labels, ink, source, WIDTH, HEIGHT, 10);
    }

    @Test public void bothOrdersResolveToTheCorrectOwners() throws Exception {
        for (boolean lowerSharp : new boolean[]{false, true}) {
            pair(lowerSharp, !lowerSharp, true);
            var marks = read(ink.clone());
            assertEquals("lower sharp " + lowerSharp, 2, marks.size());
            for (var e : marks.entrySet()) {
                boolean lower = prop(e.getKey(), "centerY") > 50;
                assertEquals(lower == lowerSharp ? 1 : 0, prop(e.getValue(), "accidental"));
            }
        }
    }

    @Test public void contradictoryPlaneAndMissingOwnerDefer() throws Exception {
        pair(true, false, false);
        assertTrue(read(ink.clone()).isEmpty());
        pair(true, false, true);
        var blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        assertTrue(read(blank).isEmpty());
        var merged = ink.clone();
        for (int y = 32; y < 52; y++) merged[y * WIDTH + 57] = 0;
        assertTrue(read(merged).isEmpty());
    }

    @Test public void matchingProfilesDoNotTriggerOpposingSigns() throws Exception {
        pair(true, true, true);
        assertTrue(read(ink.clone()).isEmpty());
    }

    @Test public void fadedUpperSharpTipRequiresContinuousInkInBothPlanes() throws Exception {
        pair(false, true, true);
        for (int y = 31; y <= 35; y++) Arrays.fill(labels, y * WIDTH + 53, y * WIDTH + 55, (byte) 0);
        assertEquals(2, read(ink.clone()).size());
        var broken = ink.clone();
        for (int y = 31; y <= 35; y++) Arrays.fill(broken, y * WIDTH + 53, y * WIDTH + 55, (byte) 255);
        assertTrue(read(broken).isEmpty());
    }

    @Test public void displacedLowerOwnerNeedsAContinuousShaft() throws Exception {
        pair(true, false, false);
        rect(70, 58, 13, 9, 2);
        assertTrue(read(ink.clone()).isEmpty());
        for (int i = 0; i <= 20; i++) rect(66 + Math.round(.2f * i), 42 + i, 2, 1, 1);
        assertEquals(2, read(ink.clone()).size());
    }

    @Test public void sideAttachedCoreNeedsOriginalInkAndOpenFlanks() throws Exception {
        Arrays.fill(ink, (byte) 240);
        rect(44, 56, 13, 9, 2);
        rect(45, 61, 2, 35, 1);
        rect(47, 72, 6, 7, 1);
        rect(53, 72, 6, 7, 2);
        assertEquals(1, restored(ink.clone()));
        var broken = ink.clone();
        Arrays.fill(broken, 75 * WIDTH, 80 * WIDTH, (byte) 240);
        assertEquals(0, restored(broken));
        rect(40, 72, 6, 7, 1);
        assertEquals(0, restored(ink.clone()));
    }

    private int restored(byte[] source) throws Exception {
        var heads = new ArrayList<>((List<?>) call("findComponents", labels, WIDTH, HEIGHT, (byte) 2, ink, null, null));
        var recovered = new ArrayList<>();
        var staff = new OmrScoreInterpreter.Staff(55, 95, 10);
        call("restoreSymbolOvals", heads, recovered, List.of(staff), labels, ink, source, WIDTH, HEIGHT);
        return recovered.size();
    }

    @Test public void shiftedSharpCounterNeedsOneCommonClearColumn() throws Exception {
        pair(false, true, true);
        byte[] source = ink.clone();
        for (int y = 40; y <= 44; y++) {
            int p = WIDTH*y+57;
            ink[p] = source[p] = 20;
            ink[p+1] = source[p+1] = 0;
        }
        assertEquals(2, read(source).size());
        for (int y = 40; y <= 44; y++) {
            int p = WIDTH*y+57;
            source[p-1] = 0;
            source[p+1] = (byte) 255;
        }
        assertTrue(read(source).isEmpty());
    }

    @Test public void gutterPairNeedsSharedShaftInBothPlanes() throws Exception {
        pair(false, true, true);
        byte[] blank = ink.clone();
        assertTrue(detect(labels, ink, blank, WIDTH, HEIGHT, 10, true).isEmpty());
        rect(66, 45, 2, 13, 1);
        assertTrue(detect(labels, ink, blank, WIDTH, HEIGHT, 10, true).isEmpty());
        assertEquals(2, detect(labels, ink, ink.clone(), WIDTH, HEIGHT, 10, true).size());
    }
}
