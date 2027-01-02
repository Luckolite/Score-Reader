// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertSame;

public final class ResolvedLedgerOwnershipTest {
    private static final int WIDTH = 240, HEIGHT = 230, GAP = 10, X = 106;
    private final byte[] raw = new byte[WIDTH * HEIGHT];
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final OmrScoreInterpreter.Staff ordinary = new OmrScoreInterpreter.Staff(44, 84, GAP);
    private final OmrScoreInterpreter.Staff recovered = new OmrScoreInterpreter.Staff(126, 166, GAP);

    public ResolvedLedgerOwnershipTest() {
        Arrays.fill(raw, (byte) 245);
        for (int y = 44; y <= 84; y += GAP) rule(y, 20, 210);
        for (int y = 126; y <= 166; y += GAP) rule(y, 20, 210);
        var physical = new SelectedMeasureOrigins.PhysicalMember(
                recovered, new int[]{126, 136, 146, 156, 166}, GAP, 20, 210, 0, null);
        physical.resolvedRegions.put(new MeasureRegion(.08f, .88f, .39f, .82f), true);
        recovered.locallyResolvedFrame = physical;
    }

    @Test public void aPaddedMeasureCannotCaptureAnAdjacentLedgerHead() throws Exception {
        rule(94, X - 8, X + 8);
        rule(104, X - 8, X + 8);
        assertSame(ordinary, select(106, raw.clone()));
    }

    @Test public void acceptsAHeadInsideTheRecoveredStaff() throws Exception {
        assertSame(recovered, select(136, raw.clone()));
    }

    @Test public void independentlyPrintedLedgerCanTransferOwnership() throws Exception {
        rule(106, X - 8, X + 8);
        rule(116, X - 8, X + 8);
        assertSame(recovered, select(106, raw.clone()));
        byte[] disputed = raw.clone();
        Arrays.fill(disputed, 116 * WIDTH, 117 * WIDTH, (byte) 245);
        assertSame(ordinary, select(106, disputed));
    }

    private OmrScoreInterpreter.Staff select(int y, byte[] prepared) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        var head = constructor.newInstance(21, X - 4, X + 4, y - 2, y + 2, (float) X, (float) y);
        var method = PhysicalStaffOwnership.class.getDeclaredMethod(
                "localRegionStaff", List.class, component, OmrScoreInterpreter.Staff.class,
                byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (OmrScoreInterpreter.Staff) method.invoke(
                null, List.of(recovered), head, ordinary, labels, raw, prepared, WIDTH, HEIGHT);
    }

    private void rule(int y, int left, int right) {
        Arrays.fill(raw, y * WIDTH + left, y * WIDTH + right + 1, (byte) 24);
        Arrays.fill(labels, y * WIDTH + left, y * WIDTH + right + 1, OmrMeasurePostProcessor.STAFF);
    }
}
