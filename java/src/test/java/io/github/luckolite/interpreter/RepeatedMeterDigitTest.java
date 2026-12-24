// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedMeterDigitTest {
    private static final ScoreMeterChange FOUR = new ScoreMeterChange(0, 4, 4);
    private static final ScoreMeterChange HALF = new ScoreMeterChange(0, 4, 2);

    private ScoreMeterChange read(String text, boolean reverse, boolean weak, boolean erased)
            throws Exception {
        var scene = IndependentMeterCopiesTest.scene(text, "");
        var tight = scene.copies().get(0);
        var wide = new MeterCopyFontEvidence.Copy(0,
                new MeterChangeDetector.Crop(260, 84, 302, 162, 90, 16));
        var bytes = scene.gray();
        int w = IndependentMeterCopiesTest.W;
        if (erased)
            for (int y = 104; y <= 108; y++)
                java.util.Arrays.fill(bytes, y*w+240, y*w+310, (byte) 255);
        var matcher = new MeterFontMatcher(IndependentMeterCopiesTest.FONT);
        return MeterCopyFontEvidence.resolve(0, Set.of(FOUR, HALF),
                reverse ? List.of(wide, tight) : List.of(tight, wide), bytes,
                w, IndependentMeterCopiesTest.H, (p, width, height, mid, line, gap) -> {
                    var r = matcher.read(p, width, height, mid, line, gap);
                    return new MeterGlyphMatcher.Reading(r.text(), weak ? .5f : r.topScore(), r.bottomScore());
                });
    }

    @Test public void identicalDigitsResolveTheDenominatorRegardlessOfOrder() throws Exception {
        assertEquals(FOUR, read("4/4", false, false, false));
        assertEquals(FOUR, read("4/4", true, false, false));
    }

    @Test public void conflictingDigitsIncompleteRailsAndWeakReadingsAbstain() throws Exception {
        for (String text : List.of("4/2", "3/4", "2/4", "2/2", ""))
            assertNull(text, read(text, false, false, false));
        assertNull(read("4/4", false, true, false));
        assertNull(read("4/4", false, false, true));
    }
}
