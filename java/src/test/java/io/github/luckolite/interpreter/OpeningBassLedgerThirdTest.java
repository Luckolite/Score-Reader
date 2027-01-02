// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpeningBassLedgerThirdTest {
    private static final int W = 780, H = 560, X = 332;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    private void line(int x, int y, int w, int h, byte label) {
        for (int r = y; r < y + h; r++) {
            Arrays.fill(labels, r * W + x, r * W + x + w, label);
            Arrays.fill(ink, r * W + x, r * W + x + w, (byte) 32);
        }
    }

    private void head(int x, int y) {
        for (int dy = -10; dy <= 10; dy++) {
            int radius = (int) Math.round(10 * Math.sqrt(1 - dy * dy / 110.0));
            line(x - radius + dy / -3, y + dy, 2 * radius + 1, 1, OmrMeasurePostProcessor.NOTEHEAD);
        }
    }

    private List<Integer> pitches(boolean sourceLedger, int stem) {
        Arrays.fill(ink, (byte) 235);
        Arrays.fill(labels, (byte) 0);
        for (int top : new int[] {100, 400}) {
            for (int i = 0; i < 5; i++)
                line(25, top + 18 * i - 1, 730, 3, OmrMeasurePostProcessor.STAFF);
        }
        line(X - 10, 364, 3, stem, OmrMeasurePostProcessor.STEM_OR_REST);
        head(X, 365);
        head(X, 390);
        line(X - 18, 374, 37, 4, OmrMeasurePostProcessor.SYMBOL);
        byte[] original = ink.clone();
        if (!sourceLedger) {
            for (int y = 374; y < 378; y++) {
                Arrays.fill(original, y * W + X - 18, y * W + X - 10, (byte) 235);
                Arrays.fill(original, y * W + X + 10, y * W + X + 19, (byte) 235);
            }
        }
        var bars = List.of(new MeasureRegion(.04f, .36f, .17f, .85f),
                new MeasureRegion(300f / W, .95f, .17f, .85f));
        return OmrScoreInterpreter.analyze(labels, ink, W, H, bars, original).notes().stream()
                .filter(n -> n.staffIndex() == 1).map(ScoreNoteEvent::staffStep).sorted().toList();
    }

    @Test public void admittedHeadStillUsesItsSharedLedgerAndShaft() {
        assertEquals(List.of(9, 11), pitches(true, 92));
    }

    @Test public void unconfirmedLedgerDoesNotCreateAThird() {
        assertEquals(List.of(9), pitches(false, 92));
    }

    @Test public void shortStemPreservesTheStaffEstimate() {
        assertEquals(List.of(9, 12), pitches(true, 57));
    }
    @Test public void onlyAnUnflaggedLedgerStackUsesItsLowerChordShaft() throws Exception {
        assertEquals(2, ledgerPair(false, false, false));
        assertEquals(0, ledgerPair(true, false, false));
        assertEquals(0, ledgerPair(false, true, false));
        assertEquals(0, ledgerPair(false, false, true));
    }

    private int ledgerPair(boolean flag, boolean missingLedger, boolean noBase) throws Exception {
        Arrays.fill(ink, (byte) 235);
        Arrays.fill(labels, (byte) 0);
        for (int i = 0; i < 5; i++) line(25, 279 + 16 * i, 730, 3, OmrMeasurePostProcessor.STAFF);
        line(X - 11, 256, 3, 120, OmrMeasurePostProcessor.STEM_OR_REST);
        line(X - 19, 263, 39, 3, OmrMeasurePostProcessor.SYMBOL);
        for (int center : new int[]{256, 272, 328}) {
            for (int dy = -8; dy <= 8; dy++) {
                int radius = (int) Math.round(12 * Math.sqrt(1 - dy * dy / 76.0));
                line(X - radius, center + dy, radius * 2 + 1, 1, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        if (flag) line(X - 10, 366, 33, 9, OmrMeasurePostProcessor.SYMBOL);
        byte[] original = ink.clone();
        if (missingLedger) for (int y = 263; y <= 265; y++) {
            Arrays.fill(original, y * W + X - 19, y * W + X - 12, (byte) 235);
            Arrays.fill(original, y * W + X + 13, y * W + X + 20, (byte) 235);
        }
        var owner = new OmrScoreInterpreter.Staff(280, 344, 16);
        owner.count = 2;
        owner.index = 1;
        var type = OmrScoreInterpreter.class;
        var component = Class.forName(type.getName() + "$Component");
        var make = component.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var parent = make.newInstance(670, X - 12, X + 12, 248, 280, (float) X, 264f);
        var base = make.newInstance(335, X - 12, X + 12, 320, 336, (float) X, 328f);
        var split = MergedHeadGroups.class.getDeclaredMethod("ledgerThirdOnBareShaft", byte[].class, byte[].class,
                byte[].class, int.class, int.class, component, owner.getClass(), List.class,
                ExactComponentMembers.Collector.class, java.util.IdentityHashMap.class);
        split.setAccessible(true);
        var attacks = new java.util.IdentityHashMap<>();
        var parts = (List<?>) split.invoke(null, labels, ink, original, W, H, parent, owner,
                noBase ? List.of(parent) : List.of(parent, base), null, attacks);
        assertEquals(parts.isEmpty() ? 0 : 3, attacks.size());
        return parts.size();
    }
}
