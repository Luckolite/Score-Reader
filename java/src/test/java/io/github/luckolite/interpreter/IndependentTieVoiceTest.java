// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original opposing shafts and note events; arc proof is still required separately. */
public class IndependentTieVoiceTest {
    static final int W = 1000, H = 200;
    final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public IndependentTieVoiceTest() {
        Arrays.fill(gray, (byte) 255);
    }

    Object make(String name, Object... args) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    Object note(
            int measure,
            int x,
            int pitch,
            float position,
            boolean up,
            boolean print,
            boolean dotted)
            throws Exception {
        int y = 80 - pitch * 7;
        if (print)
            for (int yy = up ? y - 45 : y; yy <= (up ? y : y + 45); yy++)
                for (int xx = x + (up ? 7 : -7); xx <= x + (up ? 8 : -6); xx++)
                    gray[yy * W + xx] = 0;
        Object head = make("Component", 150, x - 7, x + 7, y - 7, y + 7, (float) x, (float) y);
        var event =
                new ScoreNoteEvent(
                        measure,
                        position,
                        pitch,
                        0,
                        1,
                        y / (float) H,
                        false,
                        dotted ? 1 : 0,
                        0,
                        2,
                        1);
        return make("DetectedNote", event, head, 14f);
    }

    int previous(boolean opposite, boolean print, boolean reattack) throws Exception {
        var notes = new ArrayList<Object>();
        notes.add(note(0, 100, 0, .2f, false, true, true));
        if (reattack) notes.add(note(0, 155, 0, .4f, false, true, false));
        notes.add(note(0, 220, 2, .7f, opposite, print, false));
        notes.add(note(1, 300, 0, .1f, false, true, false));
        var m =
                SystemTieEvidence.class.getDeclaredMethod(
                        "previousSamePitch",
                        List.class,
                        int.class,
                        int.class,
                        byte[].class,
                        byte[].class,
                        int.class);
        m.setAccessible(true);
        return (int) m.invoke(null, notes, notes.size() - 1, W, labels, gray, H);
    }

    private Object shortNote(int x, int pitch, boolean up) throws Exception {
        Object n = note(0, x, pitch, x / (float) W, up, true, false);
        var type = n.getClass();
        var head = type.getDeclaredMethod("head");
        head.setAccessible(true);
        var event =
                new ScoreNoteEvent(
                        0,
                        x / (float) W,
                        pitch,
                        0,
                        1,
                        (80 - pitch * 7) / (float) H,
                        false,
                        0,
                        2,
                        2,
                        0);
        return make("DetectedNote", event, head.invoke(n), 14f);
    }

    private int shortPrevious(boolean opposing) throws Exception {
        var notes =
                List.of(
                        shortNote(100, 0, false),
                        shortNote(220, 2, opposing),
                        shortNote(300, 0, false));
        var m =
                SystemTieEvidence.class.getDeclaredMethod(
                        "previousSamePitch",
                        List.class,
                        int.class,
                        int.class,
                        byte[].class,
                        byte[].class,
                        int.class);
        m.setAccessible(true);
        return (int) m.invoke(null, notes, 2, W, labels, gray, H);
    }

    @Test
    public void shortVoiceCanTiePastOpposingAttack() throws Exception {
        assertEquals(0, shortPrevious(true));
    }

    @Test
    public void shortMelodyCannotSkipSameDirectionAttack() throws Exception {
        assertEquals(-1, shortPrevious(false));
    }

    @Test
    public void dottedVoiceCanContinueAcrossBarOverOpposingMovingVoice() throws Exception {
        assertEquals(0, previous(true, true, false));
    }

    @Test
    public void sameDirectionMelodyCannotBorrowOlderEndpoint() throws Exception {
        assertEquals(-1, previous(false, true, false));
    }

    @Test
    public void unprovedMiddleVoiceDoesNotAuthorizeTie() throws Exception {
        assertEquals(-1, previous(true, false, false));
    }

    @Test
    public void interveningSamePitchConsumesOldEndpoint() throws Exception {
        assertNotEquals(0, previous(true, true, true));
    }

    private int sustainBeforeRepeat(boolean opposed, boolean rawArc) throws Exception {
        var held = note(0, 100, 0, .1f, true, true, true);
        var repeat = note(0, 145, 0, .23f, !opposed, true, false);
        var arrival = note(1, 400, 0, .07f, false, true, true);
        var head = held.getClass().getDeclaredMethod("head");
        head.setAccessible(true);
        held = make("DetectedNote",
                new ScoreNoteEvent(0, .1f, 0, 0, 1, .4f, false, 1, 0, 2, 2),
                head.invoke(held), 14f);
        repeat = make("DetectedNote",
                new ScoreNoteEvent(0, .23f, 0, 0, 1, .4f, false, 0, 2, 2, 0),
                head.invoke(repeat), 14f);
        byte[] withoutArc = gray.clone();
        for (int i = 0; i <= 1800; i++) {
            double t = i / 1800.0;
            int x = 109 + (int) Math.round(282 * t);
            int y = 73 - (int) Math.round(13 * 4 * t * (1 - t));
            gray[y * W + x] = 0;
            gray[(y + 1) * W + x] = 0;
        }
        var method = TieContinuationAnalysis.class.getDeclaredMethod("tiedSustainBeforeOpposedRepeat",
                byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, int.class);
        method.setAccessible(true);
        return (int) method.invoke(null, labels, gray, rawArc ? gray.clone() : withoutArc,
                W, H, List.of(held, repeat, arrival), 2);
    }

    @Test public void opposedSamePitchAttackLeavesTheAcrossBarTieWithItsHeldVoice() throws Exception {
        assertEquals(0, sustainBeforeRepeat(true, true));
        assertEquals(-1, new IndependentTieVoiceTest().sustainBeforeRepeat(false, true));
        assertEquals(-1, new IndependentTieVoiceTest().sustainBeforeRepeat(true, false));
    }

    @Test
    public void longerOpposingChordShaftDoesNotHideShorterTiedVoice() throws Exception {
        for (int x : new int[] {107, 108, 307, 308})
            for (int y = 15; y <= 80; y++) gray[y * W + x] = 0;
        assertEquals(0, previous(true, true, false));
    }

    @Test
    public void ambiguousMiddleChordCannotProveIndependentVoice() throws Exception {
        for (int x : new int[] {213, 214}) for (int y = 66; y <= 112; y++) gray[y * W + x] = 0;
        assertEquals(-1, previous(true, true, false));
    }

    @Test public void aHighDetachedBowDiffersFromACloseTieShoulder() throws Exception {
        for (int row = 100; row <= 156; row += 14)
            Arrays.fill(gray, row * W + 20, row * W + 980, (byte) 0);
        Object first = note(0, 100, 0, .25f, false, false, true);
        Object last = note(0, 166, 0, .5f, false, false, true);
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 156, 14}, new float[] {W - 1, 156, 14}));
        var proof = TieContinuationAnalysis.class.getDeclaredMethod("highDetachedChordBow",
                byte[].class, int.class, int.class, StaffPitchTrack.class,
                first.getClass(), last.getClass(), float.class);
        proof.setAccessible(true);
        byte[] close = gray.clone();
        for (int x = 100; x <= 166; x++) {
            float t = (x - 100) / 66f;
            int bend = Math.round(13 * 4 * t * (1 - t));
            for (int y = 66 - bend; y <= 68 - bend; y++) gray[y * W + x] = 0;
            for (int y = 71 - bend; y <= 73 - bend; y++) close[y * W + x] = 0;
        }
        assertTrue(Boolean.TRUE.equals(proof.invoke(null, gray, W, H, track, first, last, 14f)));
        assertFalse(Boolean.TRUE.equals(proof.invoke(null, close, W, H, track, first, last, 14f)));
    }

    @Test public void wideHeldBowRemainsConnectedThroughCrossingInk() {
        byte[] straight = gray.clone();
        byte[] blank = gray.clone();
        for (int x = 106; x <= 440; x++) {
            float t = (x - 106) / 334f;
            int y = Math.round(103 + 21 * 4 * t * (1 - t));
            for (int row = y - 1; row <= y + 1; row++) gray[row * W + x] = 0;
            y = Math.round(103 + 18 * t);
            for (int row = y - 1; row <= y + 1; row++) straight[row * W + x] = 0;
        }
        for (int row = 92; row <= 142; row++)
            Arrays.fill(gray, row * W + 192, row * W + 199, (byte) 0);
        assertNotNull(DenseTieArcProof.findLongReturningBow(labels, gray, gray, W, H,
                100, 92, 450, 92, 16));
        assertNull(DenseTieArcProof.findLongReturningBow(labels, gray, blank, W, H,
                100, 92, 450, 92, 16));
        assertNull(DenseTieArcProof.findLongReturningBow(labels, straight, straight, W, H,
                100, 92, 450, 92, 16));
    }

    @Test public void sharedInkRequiresASeparateReturningStrokeBetweenHeads() {
        byte[] blank = gray.clone();
        byte[] oneWay = gray.clone();
        for (int x = 101; x <= 129; x++) {
            float t = (x - 101) / 28f;
            int row = Math.round(104 + 7 * 4 * t * (1 - t));
            gray[row * W + x] = 0;
            gray[(row + 1) * W + x] = 0;
            row = Math.round(104 + 8 * t);
            oneWay[row * W + x] = 0;
            oneWay[(row + 1) * W + x] = 0;
        }
        assertTrue(DenseTieArcProof.detachedShortReturn(labels, gray, W, H, 100, 130, 100, 16));
        assertFalse(DenseTieArcProof.detachedShortReturn(labels, blank, W, H, 100, 130, 100, 16));
        assertFalse(DenseTieArcProof.detachedShortReturn(labels, oneWay, W, H, 100, 130, 100, 16));
    }

    @Test public void slopingTieNeedsBothShouldersAndBothExposures() {
        for (int side : new int[]{-1, 1}) {
            Arrays.fill(gray, (byte)235);
            for (int x=100; x<=310; x++) {
                float t=(x-100)/210f;
                int y=Math.round(82+12*t+side*14*(.69f+5.2f*t*(1-t)));
                gray[y*W+x]=gray[(y+1)*W+x]=40;
            }
            assertTrue(TieContinuationAnalysis.inclinedReturn(gray,gray.clone(),W,H,100,82,310,94,14,side));
            byte[] broken=gray.clone();
            for (int y=0; y<H; y++) Arrays.fill(broken, y*W+120, y*W+167, (byte)235);
            assertFalse(TieContinuationAnalysis.inclinedReturn(gray,broken,W,H,100,82,310,94,14,side));
            assertFalse(TieContinuationAnalysis.inclinedReturn(gray,gray.clone(),W,H,100,82,310,94,14,-side));
        }
        Arrays.fill(gray, (byte)235);
        for (int x=100; x<=310; x++)
            for (int line=0; line<5; line++) gray[(68+line*14+Math.round((x-100)*.06f))*W+x]=32;
        assertFalse(TieContinuationAnalysis.inclinedReturn(gray,gray.clone(),W,H,100,82,310,94,14,1));
    }
}
