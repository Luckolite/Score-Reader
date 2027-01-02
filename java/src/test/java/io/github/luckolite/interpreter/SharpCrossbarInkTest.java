// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharpCrossbarInkTest {
    @Test public void requiresBothSpinesAndBothBarsInTheSourceAndDecoder() {
        byte[] ink = new byte[80 * 80], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = 15; y <= 65; y++) {
            for (int x = 30; x <= 50; x++) {
                int dx = Math.abs(x - 40), dy = Math.abs(y - 40);
                if (dx >= 4 && dx <= 6 || dy >= 6 && dy <= 12) {
                    ink[y * 80 + x] = 0;
                    labels[y * 80 + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                }
            }
        }
        assertTrue(WrittenAccidentalSelection.crossbarInk(labels, ink, ink.clone(), 80, 80, 40, 40, 20));
        assertFalse(WrittenAccidentalSelection.crossbarInk(new byte[ink.length], ink, ink, 80, 80, 40, 40, 20));
        byte[] oneSpine = ink.clone(), oneBar = ink.clone();
        for (int y = 15; y <= 65; y++) Arrays.fill(oneSpine, y*80+44, y*80+47, (byte) 255);
        for (int y = 46; y <= 52; y++) Arrays.fill(oneBar, y*80+30, y*80+51, (byte) 255);
        assertFalse(WrittenAccidentalSelection.crossbarInk(labels, ink, oneSpine, 80, 80, 40, 40, 20));
        assertFalse(WrittenAccidentalSelection.crossbarInk(labels, oneBar, ink, 80, 80, 40, 40, 20));
    }

    @Test public void staffRuleThroughSharpDoesNotCreateAnAttack() throws Exception {
        assertTrue(ownsLowerBar(true, true, true, true));
        assertFalse(ownsLowerBar(false, true, true, true));
        assertFalse(ownsLowerBar(true, false, true, true));
        assertFalse(ownsLowerBar(true, true, false, true));
        assertFalse(ownsLowerBar(true, true, true, false));
    }

    private boolean ownsLowerBar(boolean tips, boolean upperStroke, boolean bothPlanes, boolean solo)
            throws Exception {
        int w = 180, h = 180;
        byte[] gray = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(gray, (byte) 235);
        for (int y = -30; y <= 30; y++) {
            for (int x = -30; x <= 30; x++) {
                int at = (56 + y)*w + 50 + x;
                boolean spine = Math.abs(Math.abs(x)-5) <= 1;
                boolean bar = Math.abs(x) <= 10 && Math.abs(Math.abs(y + .35*x)-10) <= 4;
                if (spine || bar || Math.abs(y) <= 1) gray[at] = 25;
                if (bar && y > 0) labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                else if (spine && (tips || Math.abs(y) <= 18) || bar && upperStroke)
                    labels[at] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        byte[] raw = gray.clone();
        if (!bothPlanes)
            for (int y = 26; y <= 86; y++) Arrays.fill(raw, y*w+54, y*w+57, (byte)235);
        var owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var bar = ctor.newInstance(160, 40, 60, 59, 73, 50f, 66f);
        var note = ctor.newInstance(410, 68, 92, 46, 66, 80f, 56f);
        var detect = OpeningSignatureRuns.class.getDeclaredMethod("pairedSharpBars", byte[].class, byte[].class,
                byte[].class, int.class, int.class, java.util.List.class, java.util.List.class,
                java.util.List.class);
        detect.setAccessible(true);
        var first = new OmrScoreInterpreter.Staff(56,136,20);
        var second = new OmrScoreInterpreter.Staff(155,175,5);
        if (solo) second.count = 2;
        else first.count = 2;
        var result = detect.invoke(null, labels, gray, raw, w, h, java.util.List.of(note, bar),
                java.util.List.of(first, second),
                java.util.List.of(new MeasureRegion(.08f,.91f,.1f,.88f,0)));
        var rejected = result.getClass().getDeclaredMethod("fragments");
        var owns = result.getClass().getDeclaredMethod("owns", component, float.class);
        rejected.setAccessible(true);
        owns.setAccessible(true);
        return rejected.invoke(result).equals(java.util.List.of(bar)) && (boolean) owns.invoke(result, note, 20f);
    }
}
