// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PianoScanEvidenceTest {
    private static Object make(Class<?> parent, String name, Object... args) throws Exception {
        var ctor = Arrays.stream(parent.getDeclaredClasses()).filter(c -> c.getSimpleName().equals(name))
                .findFirst().orElseThrow().getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    private Object note(int x, boolean cross) throws Exception {
        var event = new ScoreNoteEvent(0, x / 300f, 4, 0, 2, .5f, false, 0, 1, 2, 0);
        if (cross) event = event.withKind(ScoreNoteEvent.Kind.UNPITCHED);
        var head = make(OmrScoreInterpreter.class, "Component", 150, x-10, x+10, 73, 87, (float)x, 80f);
        return make(OmrScoreInterpreter.class, "DetectedNote", event, head, 16f);
    }

    @Test public void tiedEighthIgnoresUnpitchedPredecessor() throws Exception {
        var m = TieContinuationAnalysis.class.getDeclaredMethod("inclinedHeldTie", byte[].class,
                byte[].class, byte[].class, int.class, int.class, List.class, int.class);
        m.setAccessible(true);
        assertEquals(-1, m.invoke(null, new byte[48000], new byte[48000], new byte[48000],
                300, 160, List.of(note(60, true), note(220, false)), 1));
    }

    @Test public void bothNumeralHalvesNeedIndependentPairedInk() {
        byte[] gray = new byte[64 * 200], labels = new byte[gray.length];
        Arrays.fill(gray, (byte)255);
        var crop = new MeterChangeDetector.Crop(8, 10, 32, 74, 10, 16f);
        for (int y = 10; y < 74; y++) {
            for (int x = 13; x < 25; x++) {
                int p = y * 64 + x;
                gray[p] = gray[p + 6400] = 0;
                labels[p] = labels[p + 6400] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        assertTrue(KeySignatureChanges.repeatedMeterInk(labels, gray, 64, 200, crop, 100));
        assertFalse(KeySignatureChanges.repeatedMeterInk(labels, gray, 64, 200, crop, 0));
        Arrays.fill(gray, 142 * 64, gray.length, (byte)255);
        assertFalse(KeySignatureChanges.repeatedMeterInk(labels, gray, 64, 200, crop, 100));
    }

    @Test public void twoHollowCountersRejectTheApparentCrossAtTheirJoin() throws Exception {
        var m = LedgerSpaceOwnership.class.getDeclaredMethod("stackedCounters", byte[].class,
                int.class, int.class, int.class, int.class, float.class);
        m.setAccessible(true);
        byte[] gray = new byte[64 * 64];
        Arrays.fill(gray, (byte)255);
        for (int i = -7; i <= 7; i++) gray[(32+i)*64+32+i] = gray[(32+i)*64+32-i] = 0;
        assertEquals(false, m.invoke(null, gray, 64, 64, 32, 32, 16f));
        for (int sign : new int[]{1, -1}) {
            for (int y = 6; y <= 11; y++)
                gray[(32+sign*y)*64+25] = gray[(32+sign*y)*64+39] = 0;
            for (int y = 14; y <= 16; y++) gray[(32+sign*y)*64+32] = 0;
        }
        assertEquals(true, m.invoke(null, gray, 64, 64, 32, 32, 16f));
    }

    private record Head(int owner, float x, float y, int staffIndex, int staffCount)
            implements PrintedSlurOwners.Location {}

    @Test public void contactRootMustBelongToTheActualShaftScan() throws Exception {
        byte[] raw = new byte[128 * 128];
        Arrays.fill(raw, (byte)255);
        for (int y = 40; y <= 44; y++) raw[y*128+40] = 0;
        var frame = new PrintedBeamShaftPixels.Frame(new Object(), raw, 128, 128, 0, n -> {}, true);
        var cols = List.of(new PrintedBeamShafts.Column(40, 44));
        var scan = new PrintedBeamShaftPixels.Scan(frame, 40, 40, 40, 44, 1, cols, new int[]{0,1,1,1,1});
        var shaft = new PrintedBeamShafts.Shaft(40, 40, 40, 44, 1, cols, scan);
        var lane = make(PrintedBeamSource.class, "Lane", 0, null, null, null, Map.of(), Map.of());
        var binding = make(PrintedBeamSource.class, "Binding", lane, 110f, 10f);
        var m = Arrays.stream(PrintedBeamSource.class.getDeclaredMethods())
                .filter(f -> f.getName().equals("headContact") && f.getParameterCount() == 9)
                .findFirst().orElseThrow();
        m.setAccessible(true);
        int[] point = new int[2];
        assertEquals(true, m.invoke(null, raw, 128, 128, new Head(0, 40, 40, 0, 1), shaft,
                10f, new PrintedBeamSource.Work(1000000), binding, point));
        assertArrayEquals(new int[]{40,41}, point);
    }
}
