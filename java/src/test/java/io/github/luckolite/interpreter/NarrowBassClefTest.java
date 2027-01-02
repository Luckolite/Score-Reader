// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic fragments with independent printed dots and a descending tail. */
public class NarrowBassClefTest {
    private Object construct(String name, Object... args) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name);
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    private boolean recognizes(
            int scale,
            boolean upper,
            boolean lower,
            boolean tail,
            int lowerOffset,
            int width,
            int bodyTop)
            throws Exception {
        int w = 320 * scale, h = 200 * scale;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int line = 0; line < 5; line++) rect(gray, w, scale, 20, 80 + 16 * line, 280, 1);
        rect(gray, w, scale, 100, bodyTop, width, 26);
        if (upper) rect(gray, w, scale, 126, 86, 5, 5);
        if (lower) rect(gray, w, scale, 126 + lowerOffset, 102, 5, 5);
        if (tail) rect(gray, w, scale, 102, 117, 5, 14);
        // The model retained only the right body fragment; printed evidence is checked separately.
        var body =
                construct(
                        "Component",
                        150 * scale * scale,
                        100 * scale,
                        (100 + width) * scale - 1,
                        bodyTop * scale,
                        (bodyTop + 26) * scale - 1,
                        (100 + width * .5f) * scale,
                        (bodyTop + 13f) * scale);
        var staff = construct("Staff", 80f * scale, 144f * scale, 16f * scale);
        var method =
                BassClefHeaders.class.getDeclaredMethod(
                        "rawBassClef",
                        body.getClass(),
                        byte[].class,
                        int.class,
                        int.class,
                        staff.getClass());
        method.setAccessible(true);
        return (boolean) method.invoke(null, body, gray, w, h, staff);
    }

    private void rect(byte[] image, int width, int scale, int x, int y, int w, int h) {
        for (int yy = y * scale; yy < (y + h) * scale; yy++)
            for (int xx = x * scale; xx < (x + w) * scale; xx++) image[yy * width + xx] = 0;
    }

    @Test
    public void narrowBodyWithBothPrintedDotsAndTailIsStillABassClef() throws Exception {
        assertTrue(recognizes(1, true, true, true, 0, 18, 82));
        assertTrue(recognizes(2, true, true, true, 0, 18, 82));
    }

    @Test
    public void missingEitherDotCannotChangeTheClef() throws Exception {
        assertFalse(recognizes(1, false, true, true, 0, 18, 82));
        assertFalse(recognizes(1, true, false, true, 0, 18, 82));
    }

    @Test
    public void punctuationBesideABodyWithoutTailIsRejected() throws Exception {
        assertFalse(recognizes(1, true, true, false, 0, 18, 82));
    }

    @Test
    public void DotsMustAlignVertically() throws Exception {
        assertFalse(recognizes(1, true, true, true, 8, 18, 82));
    }

    @Test
    public void isolatedNarrowStrokeCannotEstablishAClef() throws Exception {
        assertFalse(recognizes(1, true, true, true, 0, 9, 82));
    }

    @Test
    public void bodyMustStartNearTheTopStaffRule() throws Exception {
        assertFalse(recognizes(1, true, true, true, 0, 18, 98));
    }

    private java.util.List<ScoreNoteEvent> splitOpening(boolean upperDot, boolean tail,
            float curlPosition) throws Exception {
        int w = 320, h = 200;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y <= 144; y += 16) rect(gray, w, 1, 88, y, 218, 1);
        rect(gray, w, 1, 97, 83, 23, 8);
        rect(gray, w, 1, 117, 86, 11, 25);
        if (upperDot) rect(gray, w, 1, 133, 86, 5, 5);
        rect(gray, w, 1, 133, 102, 5, 5);
        if (tail) rect(gray, w, 1, 101, 117, 6, 14);
        var curl = construct("Component", 120, 96, 111, 82, 94, 104f, 88f);
        var body = construct("Component", 265, 111, 127, 82, 122, 119f, 102f);
        var noteHead = construct("Component", 145, 185, 202, 119, 132, 193f, 125f);
        var before = new ScoreNoteEvent(0, curlPosition, 7, 0, 1, 88f/h,
                false, 0, 0, 2, 4);
        var genuine = new ScoreNoteEvent(0, .5f, 2, 0, 1, 125f/h,
                false, 0, 1, 2, 0);
        var staff = construct("Staff", 80f, 144f, 16f);
        var notes = java.util.List.of(construct("DetectedNote",before,curl,16f),
                construct("DetectedNote",genuine,noteHead,16f));
        var method = PrintedClefChanges.class.getDeclaredMethod("applyPrintedClefs",
                java.util.List.class,java.util.List.class,java.util.List.class,
                byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        var result = (java.util.List<?>) method.invoke(null,notes,java.util.List.of(staff),
                java.util.List.of(body),labels,gray,w,h);
        var getter = notes.get(0).getClass().getDeclaredMethod("event");
        getter.setAccessible(true);
        var events = new java.util.ArrayList<ScoreNoteEvent>();
        for (var item : result) events.add((ScoreNoteEvent) getter.invoke(item));
        return events;
    }

    @Test public void proofOfSplitOpeningFClefConsumesItsFalseNote() throws Exception {
        var notes = splitOpening(true,true,.04f);
        assertEquals(1,notes.size());
        assertEquals(18,notes.get(0).clefBottomDiatonic());
        assertEquals(2,notes.get(0).staffStep());
    }

    @Test public void unsupportedAdjacentHeadKeepsItsOriginalPitchOwnership() throws Exception {
        assertEquals(2,splitOpening(false,true,.04f).size());
        assertEquals(2,splitOpening(true,false,.04f).size());
        assertEquals(2,splitOpening(true,true,.22f).size());
    }

    private boolean attacksOwnInk(boolean bar, boolean through, int dx, int measure) throws Exception {
        int w = 300;
        var gray = new byte[w * 210];
        Arrays.fill(gray, (byte) 255);
        var staff = construct("Staff", 80f, 144f, 16f);
        var owners = java.lang.reflect.Array.newInstance(staff.getClass(), 2);
        for (int i = 0; i < 2; i++) java.lang.reflect.Array.set(owners, i, staff);
        var box = bar ? construct("Component", 145, 145, 155, 80, 144, 150f, 112f)
                : construct("Component", 315, 137, 163, 80, 126, 150f, 103f);
        rect(gray, w, 1, 149, 80, 2, through ? 88 : 32);
        var notes = new java.util.ArrayList<Object>();
        for (int i = 0; i < 2; i++) {
            int x = (bar ? 130 + i * 40 : 140) + i * dx;
            int y = bar ? 120 : 136 + i * 32;
            var head = construct("Component", 180, x - 10, x + 10, y - 7, y + 7, (float) x, (float) y);
            rect(gray, w, 1, x - 10, y - 7, 21, 15);
            var event = new ScoreNoteEvent(i * measure, .5f, (144 - y) / 8, 0, 1, y / 210f, false, 0, bar ? 1 : 0);
            notes.add(construct("DetectedNote", event, head, 16f));
        }
        var check = ScoreMethodLookup.in(BassClefHeaders.class, PrintedClefChanges.class).getDeclaredMethod(bar ? "crowdedClefBar" : "chordOwnsSplitCurl",
                box.getClass(), staff.getClass(), java.util.List.class, owners.getClass(), byte[].class, int.class);
        check.setAccessible(true);
        return (boolean) check.invoke(null, box, staff, notes, owners, gray, w);
    }

    @Test public void aDividedCurlNeedsInkIndependentOfTheChordStem() throws Exception {
        assertTrue(attacksOwnInk(false, true, 0, 0));
        assertFalse(attacksOwnInk(false, false, 0, 0));
        assertFalse(attacksOwnInk(false, true, 16, 0));
    }

    @Test public void aNarrowBarCannotBorrowBowlsAcrossTwoBeamedAttacks() throws Exception {
        assertTrue(attacksOwnInk(true, true, 0, 1));
        assertFalse(attacksOwnInk(true, false, 0, 1));
        assertFalse(attacksOwnInk(true, true, 16, 1));
        assertFalse(attacksOwnInk(true, true, 0, 0));
    }
}
