// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class FaintConnectedStaffOwnershipTest {
    private static final int WIDTH = 520, HEIGHT = 560;
    private record Page(byte[] labels, byte[] gray) {}

    private static void ink(Page page, int x, int y, int label, int tone) {
        page.labels[y * WIDTH + x] = (byte)label;
        page.gray[y * WIDTH + x] = (byte)tone;
    }

    private static Page page(int upperGap, int lowerGap, int separation, boolean lowerHead,
            int tone, int connectedDividers) {
        var page = new Page(new byte[WIDTH * HEIGHT], new byte[WIDTH * HEIGHT]);
        Arrays.fill(page.gray, (byte)255);
        int upper = lowerHead && upperGap != lowerGap ? 90 : 100, lower = upper + 4 * upperGap + separation;
        for (int line = 0; line < 5; line++)
            for (int x = 20; x <= 500; x++) {
                ink(page, x, upper + line * upperGap, 4, tone);
                ink(page, x, lower + line * lowerGap, 4, tone);
            }
        for (int x : new int[]{20,170,340,500}) {
            for (int y = upper; y <= upper + 4 * upperGap; y++) ink(page,x,y,1,0);
            for (int y = lower; y <= lower + 4 * lowerGap; y++) ink(page,x,y,1,0);
            if (connectedDividers == 4 || connectedDividers == 1 && x == 170)
                for (int y = upper + 4 * upperGap + 1; y < lower; y++) ink(page,x,y,1,0);
        }
        int gap = lowerHead ? lowerGap : upperGap;
        int y = lowerHead ? lower + Math.round(gap * 2.5f) : upper + Math.round(gap * 2.5f);
        int rx = (int)Math.ceil(gap * .65f), ry = Math.round(gap * .45f);
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++)
                if (dx * dx / (double)(rx * rx) + dy * dy / (double)(ry * ry) <= 1)
                    ink(page,320+dx,y+dy,2,0);
        int shaft = 320 + (lowerHead ? rx - 1 : -rx + 1);
        int tip = y + (lowerHead ? -1 : 1) * Math.round(gap * 1.7f);
        for (int yy = Math.min(y,tip); yy <= Math.max(y,tip); yy++) {
            ink(page,shaft,yy,1,0); ink(page,shaft+1,yy,1,0);
        }
        return page;
    }

    @Test public void fadedAndMixedScaleRailsKeepSharedStaffMembership() {
        for (int[] gaps : new int[][]{{12,18,55},{16,16,60}})
            for (boolean lowerHead : new boolean[]{false,true})
                for (int tone : new int[]{145,180}) {
                    var page = page(gaps[0],gaps[1],gaps[2],lowerHead,tone,4);
                    var measures = OmrMeasurePostProcessor.process(page.labels,page.gray,WIDTH,HEIGHT);
                    var staffs = OmrScoreInterpreter.techniqueStaffs(page.labels,page.gray,WIDTH,HEIGHT,measures);
                    assertEquals(List.of("0/2","1/2"), staffs.stream().map(s->s.index()+"/"+s.count()).toList());
                    assertEquals(3, measures.size());
                    var notes = OmrScoreInterpreter.analyze(page.labels,page.gray,WIDTH,HEIGHT,measures).notes();
                    assertEquals(Arrays.toString(gaps)+" lower="+lowerHead+" tone="+tone,1,notes.size());
                    assertEquals(lowerHead ? 1 : 0,notes.get(0).staffIndex());
                    assertEquals(2,notes.get(0).staffCount());
                    assertEquals(3,notes.get(0).staffStep());
                }
    }

    @Test public void paleIndependentRowsAndLoneNarrowConnectorRemainSeparate() {
        for (int count : new int[]{0,1}) {
            var page = page(16,16,60,false,180,count);
            var measures = OmrMeasurePostProcessor.process(page.labels,page.gray,WIDTH,HEIGHT);
            var staffs = OmrScoreInterpreter.techniqueStaffs(page.labels,page.gray,WIDTH,HEIGHT,measures);
            assertEquals(List.of("0/1","0/1"),staffs.stream().map(s->s.index()+"/"+s.count()).toList());
        }
    }
}
