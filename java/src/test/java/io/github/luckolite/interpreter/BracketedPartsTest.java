// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

/** Separate instruments can share a left rule without sharing continuous interior rules. */
public class BracketedPartsTest {
    private static final int W = 880, H = 620;
    private final byte[] paper = new byte[W * H];
    private final List<SystemRun> systems = new ArrayList<>();

    private StaffRun staff(int y, int x, int middle) {
        return new StaffRun(y, y + 40, 10, x, 824, List.of(x, 207, middle, 580, 696, 824), 0);
    }

    private void prepare(int middle) {
        Arrays.fill(paper, (byte) 255);
        var lead = staff(40, 70, 356);
        var high = staff(272, 86, middle);
        var low = staff(477, 82, middle);
        var pair = new SystemRun(high);
        pair.lastStaff = low;
        pair.members.add(low);
        pair.bottom = low.bottom();
        systems.add(new SystemRun(lead));
        systems.add(pair);
        for (var row : List.of(lead, high, low)) {
            for (int y = row.top(); y <= row.bottom(); y += 10)
                Arrays.fill(paper, y * W + 72, y * W + 825, (byte) 0);
            for (int x : row.boundaries())
                for (int y = row.top(); y <= row.bottom(); y++) paper[y * W + x] = 0;
        }
        for (int y = lead.top(); y <= low.bottom(); y++) paper[y * W + 72] = 0;
    }

    @Test
    public void joinOnlyOnACommonRuleAndOrderedGrid() {
        prepare(357);
        var grid = systems.get(0).boundaries;
        joinBracketedParts(systems, paper, paper.clone(), W, H);
        assertEquals(1, systems.size());
        var group = systems.get(0);
        assertEquals(3, group.members.size());
        assertSame(group.lastStaff, group.members.get(2));
        assertEquals(517, group.bottom);
        assertEquals(grid, group.boundaries);
    }

    @Test
    public void vetoIndependentBarGrid() {
        prepare(391);
        joinBracketedParts(systems, paper, paper, W, H);
        assertEquals(2, systems.size());
    }

    @Test
    public void requireOriginalAndCorrectedGutters() {
        prepare(356);
        byte[] broken = paper.clone();
        for (int y = 117; y < 160; y++) broken[y * W + 72] = (byte) 255;
        joinBracketedParts(systems, paper, broken, W, H);
        joinBracketedParts(systems, broken, paper, W, H);
        assertEquals(2, systems.size());
    }

    @Test
    public void connectorMustContinueThroughThePair() {
        prepare(356);
        for (int y = 358; y < 409; y++) paper[y * W + 72] = (byte) 255;
        joinBracketedParts(systems, paper, paper, W, H);
        assertEquals(2, systems.size());
    }

    @Test
    public void alignedSoloSystemsRemainSeparate() {
        prepare(356);
        systems.set(1, new SystemRun(systems.get(1).firstStaff));
        joinBracketedParts(systems, paper, paper, W, H);
        assertEquals(2, systems.size());
    }
}
