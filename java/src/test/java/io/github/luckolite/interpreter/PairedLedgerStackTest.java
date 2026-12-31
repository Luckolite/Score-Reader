// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedLedgerStackTest {
    private static final int W = 220, H = 220;
    private final byte[] ink = new byte[W*H], mask = new byte[W*H];

    public PairedLedgerStackTest() {
        Arrays.fill(ink, (byte)255);
    }

    private void line(int y, int r) {
        for (int v = y-1; v <= y+1; v++) {
            Arrays.fill(ink, v*W+100-r, v*W+101+r, (byte)0);
            Arrays.fill(mask, v*W+100-r, v*W+101+r, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private Object oval(int y, int r) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(3*r*r, 100-r, 100+r, y-r, y+r, 100f, (float)y);
    }

    private int step(int y, int r, int estimate) throws Exception {
        var frame = new OmrScoreInterpreter.Staff(36,100,16);
        frame.count = 2;
        frame.index = 1;
        var head = oval(y,r);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("ledgerStack",
                byte[].class, byte[].class, byte[].class, int.class, int.class, head.getClass(),
                OmrScoreInterpreter.Staff.class, int.class);
        method.setAccessible(true);
        return (int) method.invoke(null, mask, ink, ink.clone(), W, H, head, frame, estimate);
    }

    @Test public void compressedLedgerStackRequiresLabelledRungs() throws Exception {
        line(110, 12);
        line(122, 12);
        assertEquals(-5, step(129, 7, -3));
        assertEquals(-4, step(122, 7, -3));
        assertEquals(-3, step(127, 7, -3));
        Arrays.fill(mask, (byte)0);
        assertEquals(-3, step(129, 7, -3));
    }

    @Test public void wideSpacingNeedsBroadHeadsAndSpaceBelow() throws Exception {
        line(120, 17);
        line(140, 17);
        assertEquals(-5, step(150, 11, -6));
        assertEquals(-6, step(150, 7, -6));
        assertEquals(-4, step(140, 11, -4));
    }

    private Object note(int y, int r, int step) throws Exception {
        var e = new ScoreNoteEvent(0, .2f, step, 1, 2, .6f, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 18);
        var ctor = Class.forName(OmrScoreInterpreter.class.getName()+"$DetectedNote")
                .getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(e, oval(y, r), 16f);
    }

    @Test public void suppressOnlyHollowStripeBetweenFullOctaveHeads() throws Exception {
        line(115, 10);
        line(127, 10);
        var notes = new ArrayList<>(List.of(note(105,7,0), note(120,5,-2), note(147,7,-7)));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("removeLedgerCrossings",
                List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, notes, ink, ink.clone(), W, H);
        assertEquals(2, notes.size());
        for (int v = 117; v <= 123; v++) line(v, 5);
        notes.add(note(120,5,-2));
        method.invoke(null, notes, ink, ink.clone(), W, H);
        assertEquals(3, notes.size());
    }

    private int opposed(byte[] original, boolean includeLower) throws Exception {
        var frame = new OmrScoreInterpreter.Staff(114,178,16);
        frame.count = 2;
        frame.index = 0;
        var head = oval(78,7);
        var m = OmrScoreInterpreter.class.getDeclaredMethod("pairedTrebleLedger",
                byte[].class, byte[].class, byte[].class, int.class, int.class, head.getClass(),
                OmrScoreInterpreter.Staff.class, OmrScoreInterpreter.Staff.class, List.class);
        m.setAccessible(true);
        return (int)m.invoke(null, mask, ink, original, W, H, head, frame, frame,
                includeLower ? List.of(head, oval(107,10)) : List.of(head));
    }

    @Test public void compactUpperAttackRequiresItsOwnStemAndBothLedgers() throws Exception {
        line(78,11);
        line(92,11);
        line(114,43);
        for (int row = 101; row <= 112; row++) {
            Arrays.fill(mask,row*W+91,row*W+110,OmrMeasurePostProcessor.NOTEHEAD);
            Arrays.fill(ink,row*W+91,row*W+110,(byte)0);
        }
        byte[] stemless = ink.clone();
        for (int row = 48; row <= 78; row++) Arrays.fill(ink,row*W+105,row*W+108,(byte)0);
        assertEquals(12, opposed(ink.clone(),true));
        assertEquals(0, opposed(stemless,true));
        assertEquals(0, opposed(ink.clone(),false));
        assertEquals(0, opposed(ink,true));
        var incomplete = ink.clone();
        for (int row=91; row<=93; row++) Arrays.fill(incomplete,row*W+88,row*W+113,(byte)255);
        assertEquals(0, opposed(incomplete,true));
        Arrays.fill(mask, (byte)0);
        assertEquals(0, opposed(ink.clone(),true));
    }

    @Test public void distantTangentNeedsBothPrintedStaffs() throws Exception {
        var frame = new OmrScoreInterpreter.Staff(114,178,16);
        frame.count = 2;
        frame.index = 0;
        var head = oval(78,7);
        var m = OmrScoreInterpreter.class.getDeclaredMethod("unprojectedUpperRules",
                OmrScoreInterpreter.Staff.class, head.getClass(), byte[].class, byte[].class,
                int.class, int.class, float.class);
        m.setAccessible(true);
        for (int y=114; y<=178; y+=16) line(y,96);
        var raw = ink.clone();
        var fit = (float[])m.invoke(null,frame,head,ink,raw,W,H,226f);
        assertNotNull(fit);
        assertEquals(178,fit[0],1);
        assertEquals(16,fit[1],.5);
        assertNull(m.invoke(null,frame,head,ink,raw,W,H,188f));
        Arrays.fill(raw,(byte)255);
        assertNull(m.invoke(null,frame,head,ink,raw,W,H,226f));
    }
}
