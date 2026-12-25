// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RuledColumnsTest {
    private static List<List<Integer>> rows() {
        var rows = new ArrayList<List<Integer>>();
        for (int i = 0; i < 7; i++)
            rows.add(List.of(213 + i * 2, 423 - i * 2, 631 + i, 918 - i));
        return rows;
    }

    @Test public void acceptsSmallDriftAndRejectsLocalStems() {
        var rows = rows();
        rows.set(3, List.of(219, 344, 634, 915));
        rows.set(6, List.of(212, 308, 411, 637, 912));
        var found = OmrMeasurePostProcessor.ruledColumns(rows, 12, 68, 1000);
        assertEquals(5, found.size());
        assertEquals(68, (int) found.get(0));
        assertEquals(915, (int) found.get(4));
    }

    @Test public void distinctSystemAbstainsEvenWithOtherRowsInAgreement() {
        var rows = rows();
        rows.set(2, List.of(301, 510, 710, 917));
        assertTrue(OmrMeasurePostProcessor.ruledColumns(rows, 12, 68, 1000).isEmpty());
    }

    @Test public void noClosingColumnDoesNotTrimLastMeasure() {
        var rows = rows();
        rows.replaceAll(x -> x.subList(0, 3));
        assertTrue(OmrMeasurePostProcessor.ruledColumns(rows, 12, 68, 1000).isEmpty());
    }

    @Test public void conflictingNearbyColumnsStaySeparate() {
        var rows = rows();
        rows.replaceAll(x -> List.of(x.get(0), x.get(1), 465, x.get(2), x.get(3)));
        assertTrue(OmrMeasurePostProcessor.ruledColumns(rows, 12, 68, 1000).isEmpty());
    }
}
