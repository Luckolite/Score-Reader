// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class MergedBassClefDotTest {
    private static final int W = 320, H = 210;

    private static void rect(byte[] raster, byte value, int x, int y, int w, int h) {
        for (int row = y; row < y + h; row++)
            Arrays.fill(raster, row * W + x, row * W + x + w, value);
    }

    private static boolean recover(boolean secondDot, boolean divider, boolean printedBridge)
            throws Exception {
        var gray = new byte[W * H];
        var labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y <= 144; y += 16) rect(gray, (byte) 0, 30, y, 250, 1);
        rect(gray, (byte) 0, 98, 82, 23, 26);
        rect(labels, OmrMeasurePostProcessor.CLEF_OR_KEY, 98, 82, 23, 26);
        rect(gray, (byte) 0, 102, 117, 5, 14);
        rect(gray, (byte) 0, 126, 86, 5, 5);
        if (secondDot) rect(gray, (byte) 0, 126, 102, 5, 5);
        // The optical mask's box extends to the right dot even though the paper separates it.
        if (printedBridge) rect(gray, (byte) 0, 119, 103, 11, 2);
        if (divider) rect(gray, (byte) 0, 140, 80, 2, 65);
        var type = OmrScoreInterpreter.class;
        var component = Class.forName(type.getName() + "$Component");
        var staff = Class.forName(type.getName() + "$Staff");
        var componentCtor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        var staffCtor = staff.getDeclaredConstructor(float.class, float.class, float.class);
        componentCtor.setAccessible(true);
        staffCtor.setAccessible(true);
        var merged = componentCtor.newInstance(232, 98, 130, 82, 130, 111f, 100f);
        var frame = staffCtor.newInstance(80f, 144f, 16f);
        var head = componentCtor.newInstance(145, 185, 202, 119, 132, 193f, 125f);
        var event = new ScoreNoteEvent(0, .5f, 2, 0, 1, 125f / H, false, 0, 0, 2, 4);
        var detected = Class.forName(type.getName() + "$DetectedNote");
        var ctor = detected.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        ctor.setAccessible(true);
        var note = ctor.newInstance(event, head, 16f);
        var apply = PrintedClefChanges.class.getDeclaredMethod("applyPrintedClefs", java.util.List.class,
                java.util.List.class, java.util.List.class, byte[].class, byte[].class, int.class, int.class);
        apply.setAccessible(true);
        var result = (java.util.List<?>) apply.invoke(null, java.util.List.of(note),
                java.util.List.of(frame), java.util.List.of(merged), labels, gray, W, H);
        org.junit.Assert.assertEquals(1, result.size());
        var getter = detected.getDeclaredMethod("event");
        getter.setAccessible(true);
        return ((ScoreNoteEvent) getter.invoke(result.get(0))).clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS;
    }

    @Test public void detachedPrintedDotsRemainVisibleInsideTheSemanticEnvelope() throws Exception {
        assertTrue(recover(true, true, false));
    }

    @Test public void aMissingDotOrDividerCannotEstablishTheBassReturn() throws Exception {
        assertFalse(recover(false, true, false));
        assertFalse(recover(true, false, false));
    }

    @Test public void requiresPrintedPaperBetweenTheClefAndDots() throws Exception {
        assertFalse(recover(true, true, true));
    }
}
