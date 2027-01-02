// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original miniature groups with light shafts and independently dark ornaments. */
public class FadedGraceOwnershipTest {
    static final int W = 300, H = 240;
    byte[] gray = new byte[W * H], labels = new byte[W * H];

    public FadedGraceOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
    }

    void rect(int l, int r, int t, int b, int v) {
        for (int y = t; y <= b; y++) for (int x = l; x <= r; x++) gray[y * W + x] = (byte) v;
    }

    void line(int ax, int ay, int bx, int by, int r, int v) {
        int steps = Math.max(Math.abs(bx - ax), Math.abs(by - ay));
        for (int i = 0; i <= steps; i++) {
            int x = Math.round(ax + (bx - ax) * i / (float) steps),
                    y = Math.round(ay + (by - ay) * i / (float) steps);
            rect(x - r, x + r, y - r, y + r, v);
        }
    }

    Object head(int cx, int cy, int halfW, int halfH, int area) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(
                area, cx - halfW, cx + halfW, cy - halfH, cy + halfH, (float) cx, (float) cy);
    }

    ScoreNoteEvent event(int x, int beams, int staff) {
        return new ScoreNoteEvent(
                0, x / (float) W, 3, staff, 1, .5f, false, 0, beams, 2, beams == 0 ? 1 : 0);
    }

    List<ScoreNoteEvent> mark(List<Object> heads, List<ScoreNoteEvent> src, String method)
            throws Exception {
        return mark(heads, src, method, false);
    }

    List<ScoreNoteEvent> mark(List<Object> heads, List<ScoreNoteEvent> src, String method, boolean withLabels)
            throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var dc = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var ctor = dc.getDeclaredConstructor(ScoreNoteEvent.class, hc, float.class);
        ctor.setAccessible(true);
        var detected = new ArrayList<>();
        for (int i = 0; i < heads.size(); i++)
            detected.add(ctor.newInstance(src.get(i), heads.get(i), 16f));
        var events = new ArrayList<>(src);
        var m = withLabels
                ? ScoreMethodLookup.in(FilledHeadContours.class, GraceNoteOwnership.class).getDeclaredMethod(
                        method, byte[].class, byte[].class, int.class, int.class, List.class, List.class)
                : ScoreMethodLookup.in(FilledHeadContours.class, GraceNoteOwnership.class).getDeclaredMethod(
                        method, byte[].class, int.class, int.class, List.class, List.class);
        m.setAccessible(true);
        if (withLabels) m.invoke(null, labels, gray, W, H, detected, events);
        else m.invoke(null, gray, W, H, detected, events);
        return events;
    }

    List<ScoreNoteEvent> paired(
            int beams, boolean stemA, boolean stemB, int principalArea, int principalStaff)
            throws Exception {
        if (stemA) rect(106, 107, 110, 150, 180);
        if (stemB) rect(130, 131, 113, 157, 180);
        for (int x = 106; x <= 131; x++)
            for (int b = 0; b < beams; b++) {
                int y = 110 + Math.round((x - 106) * .125f) + b * 9;
                rect(x, x, y, y + 3, 30);
            }
        return mark(
                List.of(
                        head(100, 150, 6, 4, 85),
                        head(124, 157, 6, 4, 85),
                        head(162, 150, 10, 7, principalArea)),
                List.of(event(100, 0, 0), event(124, 2, 0), event(162, 0, principalStaff)),
                "markPairedGraces");
    }

    boolean grace(ScoreNoteEvent n) {
        return (n.articulations() & NoteOrnament.GRACE) != 0;
    }

    @Test
    public void paleAttachedPairUsesIndependentDoubleBeam() throws Exception {
        var e = paired(2, true, true, 240, 0);
        assertTrue(grace(e.get(0)));
        assertTrue(grace(e.get(1)));
        assertEquals(2, e.get(0).beamCount());
        assertEquals(0, e.get(0).unbeamedDurationBeats(), 0);
        assertFalse(grace(e.get(2)));
    }

    @Test
    public void oneBeamDoesNotBecomeDoubleGrace() throws Exception {
        assertFalse(grace(paired(1, true, true, 240, 0).get(0)));
    }

    @Test
    public void missingOwnShaftIsRejected() throws Exception {
        assertFalse(grace(paired(2, false, true, 240, 0).get(0)));
    }

    @Test
    public void equallySmallPrincipalDoesNotProveGrace() throws Exception {
        assertFalse(grace(paired(2, true, true, 90, 0).get(0)));
    }

    @Test
    public void principalOnDifferentStaffCannotOwnGroup() throws Exception {
        assertFalse(grace(paired(2, true, true, 240, 1).get(0)));
    }

    @Test
    public void rawPixelsRemainUnchanged() throws Exception {
        paired(2, true, true, 240, 0);
        byte[] before = gray.clone();
        paired(2, true, true, 240, 0);
        assertArrayEquals(before, gray);
    }

    List<ScoreNoteEvent> solitary(boolean slash, boolean flag, int distance, boolean shaft)
            throws Exception {
        if (shaft) rect(100, 101, 85, 120, 180);
        if (flag) line(100, 85, 109, 101, 1, 30);
        if (slash) line(94, 106, 111, 89, 1, 30);
        return mark(
                List.of(head(96, 120, 5, 4, 65), head(96 + distance, 115, 10, 7, 240)),
                List.of(event(96, 0, 0), event(96 + distance, 0, 0)),
                "markSlashedGracePrefixes");
    }

    @Test
    public void paleShortSlashedFlagIsGraceAndEighth() throws Exception {
        var e = solitary(true, true, 36, true);
        assertTrue(grace(e.get(0)));
        assertEquals(1, e.get(0).beamCount());
        assertFalse(grace(e.get(1)));
    }

    @Test
    public void slightlyWidePrefixNeedsSlashProof() throws Exception {
        assertTrue(grace(solitary(true, true, 48, true).get(0)));
    }

    @Test
    public void missingSlashDoesNotGainGraceTiming() throws Exception {
        assertFalse(grace(solitary(false, true, 48, true).get(0)));
    }

    @Test
    public void slashWithoutFlagIsRejected() throws Exception {
        assertFalse(grace(solitary(true, false, 36, true).get(0)));
    }

    @Test
    public void detachedSlashFlagWithoutShaftIsRejected() throws Exception {
        assertFalse(grace(solitary(true, true, 36, false).get(0)));
    }

    @Test
    public void distantPrincipalIsRejected() throws Exception {
        assertFalse(grace(solitary(true, true, 70, true).get(0)));
    }

    private List<ScoreNoteEvent> markTwoPlanes(String method, List<Object> heads,
            List<ScoreNoteEvent> notes, byte[] original) throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var dc = Class.forName(OmrScoreInterpreter.class.getName()+"$DetectedNote");
        var ctor = dc.getDeclaredConstructor(ScoreNoteEvent.class,hc,float.class);
        ctor.setAccessible(true);
        var observed = new ArrayList<>();
        for (int i=0; i<heads.size(); i++)
            observed.add(ctor.newInstance(notes.get(i),heads.get(i),16f));
        var events = new ArrayList<>(notes);
        var m = ScoreMethodLookup.in(FilledHeadContours.class, GraceNoteOwnership.class).getDeclaredMethod(method,byte[].class,byte[].class,
                int.class,int.class,List.class,List.class,byte[].class);
        m.setAccessible(true);
        m.invoke(null,labels,gray,W,H,observed,events,original);
        return events;
    }

    @Test public void roundedAfterPairRequiresTwoRailsOnBothPlanes() throws Exception {
        rect(108,109,106,150,190);
        rect(131,132,106,150,190);
        rect(108,132,106,109,30);
        byte[] single = gray.clone();
        rect(108,132,115,118,30);
        var heads = List.of(head(64,150,12,9,300),head(100,150,8,6,140),head(123,150,8,6,139));
        var src = List.of(event(64,0,0),event(100,1,0),event(123,1,0));
        var ok = markTwoPlanes("markPairedGraces",heads,src,gray.clone());
        assertEquals(2,ok.get(1).beamCount());
        assertEquals(2,ok.get(2).beamCount());
        assertTrue(grace(ok.get(1)) && grace(ok.get(2)));
        var partial = markTwoPlanes("markPairedGraces",heads,src,single);
        assertFalse(grace(partial.get(1)) || grace(partial.get(2)));
    }

    @Test public void lightPrefixShaftNeedsThePrintedDiagonal() throws Exception {
        rect(104,105,85,120,190);
        line(104,85,113,101,1,30);
        var flagOnly = gray.clone();
        line(98,106,115,89,1,30);
        var heads = List.of(head(96,120,8,7,170),head(132,115,12,9,360));
        var src = List.of(event(96,1,0),event(132,0,0));
        var prefix = markTwoPlanes("markSlashedGracePrefixes",heads,src,gray.clone()).get(0);
        assertTrue(grace(prefix));
        assertEquals(1,prefix.stemDirection());
        var resolve = FilledHeadContours.class.getDeclaredMethod("resolveWrittenStem",
                ScoreNoteEvent.class,int.class,Class.forName(OmrScoreInterpreter.class.getName()+"$TailChordAttack"));
        resolve.setAccessible(true);
        assertEquals(1,((ScoreNoteEvent)resolve.invoke(null,prefix,0,null)).stemDirection());
        assertEquals(-1,((ScoreNoteEvent)resolve.invoke(null,prefix,-1,null)).stemDirection());
        assertTrue((prefix.articulations() & NoteOrnament.GRACE_SLASH) != 0);
        assertFalse(grace(markTwoPlanes("markSlashedGracePrefixes",heads,src,flagOnly).get(0)));
    }
}
