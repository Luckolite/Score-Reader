// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HollowLedgerThirdTest {
    private static final int WIDTH = 200, HEIGHT = 300, X = 88, GAP = 18;

    @Test
    public void upperSpaceCanLoseTheHeadMaskToItsSlur() throws Exception {
        byte[] ink = page(73, false);
        assertEquals(13, recover(ink, ink.clone(), 73, false));
    }

    @Test
    public void ledgerHeadKeepsItsIndependentUpstem() throws Exception {
        byte[] ink = page(100, true);
        assertEquals(10, recover(ink, ink.clone(), 100, true));
    }

    @Test
    public void aMissingOriginalUpstemOrLedgerCannotCreateAPartner() throws Exception {
        byte[] ink = page(73, false);
        byte[] original = ink.clone();
        Arrays.fill(original, 0, WIDTH * 40, (byte) 255);
        assertEquals(0, recover(ink, original, 73, false));
        original = ink.clone();
        for (int y = 61; y <= 63; y++) {
            Arrays.fill(original, y * WIDTH + X + 11, y * WIDTH + X + 19, (byte) 255);
            Arrays.fill(original, y * WIDTH + X - 19, y * WIDTH + X - 10, (byte) 255);
        }
        assertEquals(0, recover(ink, original, 73, false));
    }

    @Test
    public void filledOrUnstemmedLowerNoteCannotSupplyAnOpposedVoice() throws Exception {
        byte[] ink = page(100, true);
        byte[] original = ink.clone();
        for (int y = 92; y <= 108; y++)
            Arrays.fill(original, y * WIDTH + X - 8, y * WIDTH + X + 9, (byte) 0);
        assertEquals(0, recover(ink, original, 100, true));
        Arrays.fill(ink, WIDTH * 112, ink.length, (byte) 255);
        assertEquals(0, recover(ink, ink.clone(), 100, true));
    }

    private static byte[] page(int y, boolean line) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int cy : new int[] {y, y - 20})
            for (int dy = -9; dy <= 9; dy++)
                for (int dx = -10; dx <= 10; dx++) {
                    float r = dx * dx / 100f + dy * dy / 81f;
                    if (r >= .36f && r <= 1.05f) ink[(cy + dy) * WIDTH + X + dx] = 0;
                }
        int ledger = y - (line ? 18 : 11);
        for (int row = ledger - 1; row <= ledger + 1; row++)
            Arrays.fill(ink, row * WIDTH + X - 17, row * WIDTH + X + 18, (byte) 0);
        for (int row = y - 69; row <= y - 20; row++)
            Arrays.fill(ink, row * WIDTH + X + 9, row * WIDTH + X + 11, (byte) 0);
        for (int row = y; row < y + 62; row++)
            Arrays.fill(ink, row * WIDTH + X - 10, row * WIDTH + X - 8, (byte) 0);
        return ink;
    }

    private static int recover(byte[] ink, byte[] raw, int y, boolean labeled) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var heads = new ArrayList<>();
        heads.add(ctor.newInstance(260, X - 10, X + 10, y - 9, y + 9, (float) X, (float) y));
        if (labeled)
            heads.add(ctor.newInstance(260, X - 10, X + 10, y - 29, y - 11, (float) X, y - 20f));
        var upper = new OmrScoreInterpreter.Staff(100, 172, GAP);
        var lower = new OmrScoreInterpreter.Staff(210, 282, GAP);
        lower.index = 1;
        upper.count = lower.count = 2;
        var method = HollowChordRecovery.class.getDeclaredMethod("recoverHollowLedgerThirds",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                List.class, List.class, List.class);
        method.setAccessible(true);
        var result = (Map<?, ?>) method.invoke(null, new byte[ink.length], ink, raw, WIDTH, HEIGHT,
                List.of(upper, lower), heads, new ArrayList<>());
        if (result.isEmpty()) return 0;
        assertEquals(1, result.size());
        assertEquals(2, heads.size());
        return (int) result.get(heads.get(1));
    }

    @Test
    public void independentUpperHoldDoesNotLengthenTheBeamedHead() throws Exception {
        byte[] ink = page(100, true);
        for (int y = 92; y <= 108; y++)
            Arrays.fill(ink, y * WIDTH + X - 8, y * WIDTH + X + 9, (byte) 0);
        var pair = repairValues(ink, ink.clone());
        assertEquals(2f, pair.get(0).unbeamedDurationBeats(), 0f);
        assertEquals(1, pair.get(0).augmentationDots());
        assertEquals(1, pair.get(1).beamCount());
        assertEquals(0, pair.get(1).augmentationDots());
        for (int y : new int[] {52, 80, 125}) {
            byte[] altered = ink.clone();
            Arrays.fill(altered, WIDTH * (y - 6), WIDTH * (y + 7), (byte) (y == 80 ? 0 : 255));
            assertEquals(1f, repairValues(ink, altered).get(0).unbeamedDurationBeats(), 0f);
            assertEquals(1f, repairValues(altered, ink).get(0).unbeamedDurationBeats(), 0f);
        }
    }

    private static List<ScoreNoteEvent> repairValues(byte[] ink, byte[] raw) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var make = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        make.setAccessible(true);
        var notes = new ArrayList<>(List.of(
                new ScoreNoteEvent(0, .2f, 10, 0, 2, 80f / HEIGHT, false, 1, 0, 2, 1).withStemDirection(1),
                new ScoreNoteEvent(0, .2f, 8, 0, 2, 100f / HEIGHT, false, 0, 1, 2, 0).withStemDirection(-1)));
        var printed = new ArrayList<>();
        for (int y : new int[] {80, 100}) {
            var head = ctor.newInstance(260, X - 10, X + 10, y - 9, y + 9, (float) X, (float) y);
            printed.add(make.newInstance(notes.get(printed.size()), head, (float) GAP));
        }
        var repair = LedgerSpaceOwnership.class.getDeclaredMethod("restoreOpposedHollowValues",
                List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        repair.setAccessible(true);
        repair.invoke(null, printed, notes, ink, raw, WIDTH, HEIGHT);
        return notes;
    }
}
