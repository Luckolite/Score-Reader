// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RegisteredOpeningFrameTest {
    private static final int W = 300, H = 240, X = 120, GAP = 12;
    private final OmrScoreInterpreter.Staff owner = new OmrScoreInterpreter.Staff(70, 110, 10);
    private final StaffPitchTrack track = StaffPitchTrack.linear(W, 160, GAP, 0);
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    public RegisteredOpeningFrameTest() {
        owner.pitchTrack = StaffPitchTrack.linear(W, 110, 10, 0);
        var frame = new SelectedMeasureOrigins.PhysicalMember(owner, null, 10, 10, W, 0, owner.pitchTrack);
        var span = new SelectedMeasureOrigins.StaffSpan(50, 176);
        var pitch = new SelectedMeasureOrigins.RegisteredPitch(track, List.of(span));
        frame.recoveredOpening = new SelectedMeasureOrigins.RecoveredOpening(190, pitch);
        frame.resolvedRegions.put(new MeasureRegion(.20f, .60f, .30f, .90f), true);
        owner.recoveredOpeningFrame = frame;
        Arrays.fill(ink, (byte) 240);
        for (int y = 112; y <= 160; y += GAP)
            Arrays.fill(ink, y * W, (y + 1) * W, (byte) 30);
        Arrays.fill(ink, 175 * W + X - 10, 175 * W + X + 11, (byte) 30);
    }

    @Test public void onlyTheMeasuredPrefixOwnsTheRhythmFrame() {
        var measured = OmrScoreInterpreter.beamStaffFrame(owner, new float[]{162, GAP}, W, X);
        assertEquals(160, measured.bottom, .01f);
        assertSame(track, measured.pitchTrack);
        assertSame(owner, OmrScoreInterpreter.beamStaffFrame(owner, new float[]{110, 10}, W, X));
        assertSame(owner, OmrScoreInterpreter.beamStaffFrame(owner, new float[]{160, GAP}, W, 205));
    }

    private Object lower(float y, byte[] raw) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        int cy = Math.round(y);
        Object head = constructor.newInstance(160, X - 8, X + 8, cy - 7, cy + 7, (float) X, y);
        var select = OmrScoreInterpreter.class.getDeclaredMethod("staffForHead", byte[].class, byte[].class,
                int.class, int.class, List.class, component);
        select.setAccessible(true);
        var chosen = select.invoke(null, labels, ink, W, H, List.of(owner), head);
        if (y > 160 + 2 * GAP) assertNull(chosen);
        else assertSame(owner, chosen);
        var recover = OmrScoreInterpreter.class.getDeclaredMethod("recoveredStaffHead", List.class, List.class,
                OmrScoreInterpreter.Staff.class, component, List.class, java.util.IdentityHashMap.class, byte[].class, byte[].class,
                byte[].class, int.class, int.class);
        recover.setAccessible(true);
        return recover.invoke(null, List.of(owner), List.of(owner), owner, head, List.of(head), new java.util.IdentityHashMap<>(), labels, ink, raw, W, H);
    }

    @Test public void ledgerSpaceNeedsASeparateShortRuleOnBothPlanes() throws Exception {
        var result = lower(182, ink.clone());
        assertNotNull(result);
        var phase = result.getClass().getDeclaredMethod("phase");
        phase.setAccessible(true);
        var frame = (float[]) phase.invoke(result);
        assertEquals(-3, Math.round(2 * (frame[0] - 182) / frame[1]));
        byte[] missing = ink.clone();
        Arrays.fill(missing, 175 * W, 176 * W, (byte) 240);
        assertNull(lower(182, missing));
        assertNull(lower(189, ink.clone()));
    }

    @Test public void projectedLedgerFollowsStaffNormalInBothDirections() {
        assertEquals(123, OmrScoreInterpreter.ledgerColumn(120, 170, 150, .14f, GAP));
        assertEquals(117, OmrScoreInterpreter.ledgerColumn(120, 130, 150, .14f, GAP));
        assertEquals(120, OmrScoreInterpreter.ledgerColumn(120, 170, 150, .35f, GAP));
    }
}
