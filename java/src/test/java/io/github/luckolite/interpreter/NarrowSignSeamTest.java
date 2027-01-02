// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class NarrowSignSeamTest {
    private static final int W = 148, H = 128;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void mark(int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                labels[y * W + x] = 3;
                gray[y * W + x] = 0;
            }
    }

    private static ExactComponentMembers.Budget budget() {
        return new ExactComponentMembers.Budget(1000000, 1000000);
    }

    private static Object call(String name, Object... args) throws Exception {
        var method = Arrays.stream(ScoreMethodLookup.in(ChordAccidentalEvidence.class, ComponentExtraction.class).getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Object make(String type, Object... args) throws Exception {
        var constructor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + type)
                .getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }

    private int pair(boolean evidence, boolean lower, boolean rival) throws Exception {
        Arrays.fill(gray, (byte) 255);
        mark(42, 26, 44, 55);
        mark(44, 41, 55, 44);
        mark(53, 44, 56, 50);
        mark(45, 50, 54, 53);
        mark(59, 52, 62, 80);
        mark(68, 62, 71, 90);
        mark(59, 62, 71, 65);
        mark(59, 77, 71, 80);
        mark(54, 52, 60, 53);
        var raw = gray.clone();
        if (!evidence)
            for (int y = 39; y <= 55; y++) Arrays.fill(raw, y * W + 45, y * W + 57, (byte) 255);
        var pair = new ExactComponentMembers.CollectorPair(raw, labels, W, H,
                budget(), budget(), budget(), budget());
        var marks = (List<?>) call("findComponents", labels, W, H, (byte) 3, raw, null, pair.second);
        pair.seal(budget(), budget());
        assertEquals(1, marks.size());
        var candidate = make("AccidentalCandidate", marks.get(0), (byte) 3);
        var staff = new OmrScoreInterpreter.Staff(36, 84, 12);
        var high = make("Component", 150, 77, 93, 42, 53, 85f, 47f);
        var low = make("Component", 150, 77, 93, 66, 77, 85f, 71f);
        var heads = new ArrayList<>(List.of(high));
        if (lower) heads.add(low);
        if (rival) heads.add(make("Component", 130, 77, 94, 43, 54, 86f, 48f));
        var owners = new IdentityHashMap<Object, OmrScoreInterpreter.WrittenAccidentalChoice>();
        call("staggeredFlatNatural", labels, gray, raw, W, H, candidate, heads,
                List.of(staff), staff, owners, pair.second);
        if (!owners.isEmpty()) {
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, owners.get(high).accidental());
            assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, owners.get(low).accidental());
        }
        return owners.size();
    }

    @Test public void gapBetweenSeparateContours() throws Exception {
        assertEquals(2, pair(true, true, false));
    }

    @Test public void incompleteOrAmbiguousPairsRemainUnassigned() throws Exception {
        assertEquals(0, pair(false, true, false));
        assertEquals(0, pair(true, false, false));
        assertEquals(0, pair(true, true, true));
    }

    @Test public void retainOnlyAFlatSupportedByBothPlanes() throws Exception {
        Arrays.fill(gray, (byte) 255);
        mark(42, 26, 44, 55);
        mark(44, 41, 55, 44);
        mark(53, 44, 56, 50);
        mark(45, 50, 54, 53);
        var marks = (List<?>) call("findComponents", labels, W, H, (byte) 3);
        assertEquals(1, marks.size());
        var seed = make("AccidentalCandidate", marks.get(0), (byte) 3);
        var staff = new OmrScoreInterpreter.Staff(36, 84, 12);
        var joined = new ArrayList<>();
        byte[] blank = new byte[gray.length];
        Arrays.fill(blank, (byte) 255);
        call("retainFlatSeeds", labels, gray, blank, W, H, List.of(seed), joined, List.of(staff));
        assertTrue(joined.isEmpty());
        for (int i = 0; i < 2; i++)
            call("retainFlatSeeds", labels, gray, gray.clone(), W, H, List.of(seed), joined, List.of(staff));
        assertEquals(List.of(seed), joined);
    }
}
