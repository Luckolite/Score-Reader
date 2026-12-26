// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class PaleRuleFragmentTest {
    private enum Case { THROUGH, SEPARATED, DARK, ONE_SIDE, NO_TAIL, THIN_TAIL, CLOSE }

    @Test
    public void shadowCrossingAStaffRuleIsNotADetachedDot() {
        for (int gap : new int[] {10, 13, 17})
            for (int direction : new int[] {-1, 1})
                assertTrue(veto(gap, direction, Case.THROUGH));
    }

    @Test
    public void preserveTrueFaintOrDarkMarksAndPartialEvidence() {
        for (Case variant : Case.values())
            if (variant != Case.THROUGH) assertFalse(veto(13, 1, variant));
    }

    private static boolean veto(int gap, int direction, Case variant) {
        int width = 160, height = 160, x = 70, y = 70;
        byte[] source = new byte[width * height], labels = new byte[source.length];
        Arrays.fill(source, (byte) 237);
        int[] members = new int[12];
        for (int i = 0; i < members.length; i++) {
            int at = (y - direction * (i / 4)) * width + x - 2 + i % 4;
            members[i] = at;
            source[at] = (byte) (variant == Case.DARK ? 108 : 183);
        }
        int rule = (y + direction * 3) * width + x;
        Arrays.fill(labels, rule - 40, rule + (variant == Case.ONE_SIDE ? 1 : 40),
                OmrMeasurePostProcessor.STAFF);
        Arrays.fill(source, rule - 40, rule + 40, (byte) 149);
        for (int i = 1; i <= 10; i++) {
            if ((variant == Case.SEPARATED && i == 1) || (variant == Case.NO_TAIL && i > 3)) continue;
            int at = (y + direction * i) * width + x;
            int left = variant == Case.THIN_TAIL && i > 3 ? at : at - 2;
            Arrays.fill(source, left, at + 1, (byte) (i <= 3 ? 185 : 198));
        }
        var glyph = new NoteArticulationDetector.Glyph(x - 2, Math.min(y, y - direction * 2),
                x + 1, Math.max(y, y - direction * 2), members.length, members);
        int distance = variant == Case.CLOSE ? gap : gap * 2;
        var note = new NoteArticulationDetector.Anchor(x, y + direction * distance, gap, 0);
        return NoteArticulationDetector.paleRuleFragment(note, glyph, labels, source, width, height);
    }
}
