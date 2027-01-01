// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedRuleOwnershipTest {
    private static final int W = 960, H = 220;
    private final byte[] labels = new byte[W * H], raw = new byte[W * H], gray = new byte[W * H];

    public PairedRuleOwnershipTest() {
        Arrays.fill(raw, (byte) 245);
        Arrays.fill(gray, (byte) 245);
        for (int top : new int[]{40, 130})
            for (int y = top; y <= top + 40; y += 10) ink(40, 920, y, y, STAFF);
        for (int x : new int[]{40, 240, 860, 920}) rule(x);
    }

    private void ink(int x, int r, int y, int b, byte label) {
        for (; y <= b; y++) {
            Arrays.fill(raw, y * W + x, y * W + r + 1, (byte) 110);
            Arrays.fill(gray, y * W + x, y * W + r + 1, (byte) 80);
            Arrays.fill(labels, y * W + x, y * W + r + 1, label);
        }
    }

    private void rule(int x) { ink(x, x, 40, 170, STEM_OR_REST); }

    private List<Integer> review(List<Integer> upper, List<Integer> lower, List<Integer> cuts) {
        var row = new SystemRun(new StaffRun(40, 80, 10, 40, 920, upper, 0));
        row.lastStaff = new StaffRun(130, 170, 10, 40, 920, lower, 0);
        row.bottom = 170;
        row.members.add(row.lastStaff);
        row.boundaries = cuts;
        reviewPairedBars(List.of(row), labels, gray, raw, W, H);
        return row.boundaries;
    }

    @Test public void finiteBarsSurvivePartialLabelsOnEitherStaff() {
        var all = List.of(40, 240, 860, 920);
        // Retain only the semantic connector. Both real strokes are still visible.
        for (int x : new int[]{440, 640}) {
            ink(x, x, 40, 170, SYMBOL);
            ink(x, x, 90, 120, STEM_OR_REST);
        }
        assertEquals(List.of(40, 240, 440, 640, 860, 920), review(all, all, all));
    }

    @Test public void absentSourceOrExtendedStemCannotAddACut() {
        var cuts = List.of(40, 240, 860, 920);
        rule(440);
        for (int y = 81; y < 130; y++) raw[y * W + 440] = (byte) 245;
        ink(640, 640, 20, 190, STEM_OR_REST);
        assertEquals(cuts, review(cuts, cuts, cuts));
    }

    @Test public void clefShaftNeedsIndependentBarEvidence() {
        var agree = List.of(40, 240, 860, 920);
        var extra = List.of(40, 240, 540, 860, 920);
        ink(537, 543, 39, 83, CLEF_OR_KEY);
        assertEquals(agree, review(extra, agree, extra));
        assertEquals(extra, review(extra, extra, extra));
        rule(540);
        assertEquals(extra, review(extra, agree, extra));
    }

    @Test public void threeRestFlagsNeedAFootAndAnEmptyPeer() {
        var agree = List.of(40, 240, 860, 920);
        var extra = List.of(40, 240, 540, 860, 920);
        for (int k = 0; k < 3; k++) {
            int post = 546 - 2 * k, y = 45 + k * 10;
            ink(post - 8, post, y - 2, y + 2, STEM_OR_REST);
            ink(post - 2, post, y, y + 8, STEM_OR_REST);
        }
        assertEquals(extra, review(extra, agree, extra));
        ink(538, 540, 72, 79, STEM_OR_REST);
        assertEquals(agree, review(extra, agree, extra));
        assertEquals(extra, review(extra, extra, extra));
        ink(540, 540, 130, 170, STEM_OR_REST);
        assertEquals(extra, review(extra, agree, extra));
    }

    @Test public void twoFlagRestMayAlignWithAStemButNotAnIndependentRule() {
        var agree = List.of(40, 240, 860, 920);
        var extra = List.of(40, 240, 540, 860, 920);
        ink(538, 546, 52, 58, STEM_OR_REST);
        ink(542, 544, 59, 62, STEM_OR_REST);
        ink(535, 543, 63, 68, STEM_OR_REST);
        ink(539, 541, 69, 79, STEM_OR_REST);
        assertEquals(agree, review(extra, agree, extra));
        ink(537, 537, 136, 170, STEM_OR_REST);
        assertEquals(extra, review(extra, agree, extra));
        ink(535, 546, 126, 133, NOTEHEAD);
        assertEquals(agree, review(extra, agree, extra));
        ink(541, 541, 130, 170, STEM_OR_REST);
        assertEquals(extra, review(extra, agree, extra));
    }

    @Test public void stemThroughGutterEndingInBeamIsNotARule() {
        var agree = List.of(40, 240, 860, 920);
        var extra = List.of(40, 240, 540, 860, 920);
        ink(540, 540, 80, 175, STEM_OR_REST);
        ink(537, 543, 76, 83, NOTEHEAD);
        assertEquals(extra, review(agree, extra, extra));
        ink(505, 575, 174, 178, STEM_OR_REST);
        assertEquals(agree, review(agree, extra, extra));
    }

    @Test public void bothSignaturePreviewsAndDoubleRuleRequired() {
        var cuts = List.of(40, 240, 860, 920);
        // The rails end without a second closing stroke after the preview.
        for (int y = 40; y <= 170; y++) {
            raw[y * W + 920] = gray[y * W + 920] = (byte) 245;
            labels[y * W + 920] = 0;
        }
        ink(880, 889, 45, 65, CLEF_OR_KEY);
        assertEquals(cuts, review(cuts, cuts, cuts));
        rule(867);
        assertEquals(cuts, review(cuts, cuts, cuts));
        ink(880, 889, 135, 155, CLEF_OR_KEY);
        assertEquals(List.of(40, 240, 860), review(cuts, cuts, cuts));
        ink(900, 910, 145, 155, NOTEHEAD);
        assertEquals(cuts, review(cuts, cuts, cuts));
    }
}
