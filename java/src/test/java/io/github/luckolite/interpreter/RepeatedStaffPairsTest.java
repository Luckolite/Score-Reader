// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RepeatedStaffPairsTest {
    private static final int W = 720, H = 1500;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H], raw = new byte[W * H];
    private final List<Integer> cuts = List.of(45, 190, 335, 480, 670);
    private final List<SystemRun> systems = new ArrayList<>();

    private StaffRun staff(int y) {
        return new StaffRun(y, y + 40, 10, 45, 670, cuts, 0);
    }

    public RepeatedStaffPairsTest() {
        Arrays.fill(raw, (byte) 245);
        Arrays.fill(gray, (byte) 235);
        for (int top = 50; top <= 1050; top += 250) {
            var pair = new SystemRun(staff(top));
            if (top == 550) {
                systems.add(pair);
                systems.add(new SystemRun(staff(top + 85)));
                systems.add(new SystemRun(staff(top + 125)));
                continue;
            }
            pair.lastStaff = staff(top + 105);
            pair.bottom = pair.lastStaff.bottom();
            pair.members.add(pair.lastStaff);
            systems.add(pair);
        }
        for (int top : new int[]{550, 655}) {
            for (int y = top; y <= top + 40; y += 10) {
                for (int x = 45; x <= 670; x++) ink(x, y, STAFF);
            }
        }
        for (int x : cuts) for (int y = 550; y <= 695; y++) ink(x, y, STEM_OR_REST);
    }

    private void ink(int x, int y, byte label) {
        raw[y * W + x] = gray[y * W + x] = 75;
        labels[y * W + x] = label;
    }

    @Test public void onlyRemoveShortSymbolBetweenRegularSystemsWithoutNoteheads() {
        var cue = new SystemRun(new StaffRun(220, 244, 6, 120, 158, List.of(120, 158), 0));
        var anchor = new SystemRun(staff(1300));
        anchor.lastStaff = staff(1405);
        anchor.members.add(anchor.lastStaff);
        anchor.bottom = anchor.lastStaff.bottom();
        systems.add(anchor);
        systems.add(1, cue);
        for (int x = 120; x <= 158; x++) ink(x, 230, SYMBOL);
        ink(150, 232, NOTEHEAD);
        RepeatedStaffPairs.recover(systems, labels, gray, raw, W, H, null);
        assertTrue(systems.contains(cue));
        ink(150, 232, SYMBOL);
        RepeatedStaffPairs.recover(systems, labels, gray, raw, W, H, null);
        assertFalse(systems.contains(cue));
    }

    @Test public void repeatedSeamConnectsAlignedBarsButNotWideBlankSpace() {
        var upper = new SystemRun(staff(550));
        var lower = staff(655);
        for (int x : cuts) for (int y = 620; y < 635; y++)
            raw[y * W + x] = gray[y * W + x] = (byte) 255;
        assertTrue(RepeatedStaffPairs.interrupted(upper, lower, gray, raw, W, H));
        for (int y = 590; y < 655; y++) raw[y * W + 190] = (byte) 255;
        assertFalse(RepeatedStaffPairs.interrupted(upper, lower, gray, raw, W, H));
        for (int x : cuts) for (int y = 598; y < 642; y++)
            raw[y * W + x] = gray[y * W + x] = (byte) 255;
        assertFalse(RepeatedStaffPairs.interrupted(upper, lower, gray, raw, W, H));
    }

    @Test public void fragmentedStaffRebuiltFromIndependentPrintedFrame() {
        RepeatedStaffPairs.recover(systems, labels, gray, raw, W, H, new SelectedMeasureOrigins());
        assertEquals(5, systems.size());
        var repaired = systems.get(2);
        assertEquals(2, repaired.members.size());
        assertEquals(cuts, repaired.boundaries);
        assertEquals(550, repaired.top);
        assertEquals(695, repaired.bottom);
    }

    @Test public void noteAliasesRequireBothRecoveredOwners() {
        var frames = new ArrayList<SelectedMeasureOrigins.PhysicalMember>();
        for (int top : new int[]{550, 655}) {
            int[] rails = {top, top + 10, top + 20, top + 30, top + 40};
            frames.add(new SelectedMeasureOrigins.PhysicalMember(staff(top), rails, 10, 45, 670, 0, null));
        }
        var decoded = new ArrayList<OmrScoreInterpreter.Staff>();
        for (int y : new int[]{550, 655, 678}) {
            var fragment = new OmrScoreInterpreter.Staff(y, y + 32, 8);
            fragment.index = decoded.size();
            fragment.count = 3;
            decoded.add(fragment);
        }
        frames.get(0).recoveredStaffPair = true;
        RepeatedStaffPairs.resolveFragments(decoded, List.of(frames));
        assertEquals(3, decoded.size());
        frames.get(1).recoveredStaffPair = true;
        RepeatedStaffPairs.resolveFragments(decoded, List.of(frames));
        assertEquals(2, decoded.size());
        assertEquals(2, decoded.get(0).count);
        assertEquals(1, decoded.get(1).index);
        assertEquals(695, decoded.get(1).bottom, 0);
    }

    @Test public void labelOnlyConnectorCannotMergeIndependentRows() {
        for (int x : cuts) for (int y = 594; y < 651; y++) raw[y * W + x] = (byte) 245;
        RepeatedStaffPairs.recover(systems, labels, gray, raw, W, H, null);
        assertEquals(7, systems.size());
    }

    @Test public void missingStaffLabelsCannotBeInventedFromNeighborSpacing() {
        for (int y = 655; y <= 695; y++) Arrays.fill(labels, y * W, (y + 1) * W, (byte) 0);
        RepeatedStaffPairs.recover(systems, labels, gray, raw, W, H, null);
        assertEquals(7, systems.size());
    }
}
