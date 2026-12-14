// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

public class PrintedPedalColumnsTest {
    static ScoreNoteEvent note(float x) {
        return new ScoreNoteEvent(
                0,
                (x - 40) / 320,
                0,
                0,
                1,
                .32f,
                false,
                0,
                0,
                2,
                1,
                1,
                0,
                0,
                18,
                false,
                0,
                false,
                0,
                0,
                1,
                0,
                ScoreNoteEvent.Kind.PITCHED);
    }

    static boolean locate(List<ScoreNoteEvent> notes, int kind, boolean rail, int left, int right) {
        var gray = new byte[400 * 250];
        Arrays.fill(gray, (byte) 255);
        if (rail) for (int y = 60; y <= 100; y++) gray[y * 400 + 360] = 0;
        var score =
                new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .5f)), notes);
        var mark =
                new PrintedPedalGlyphs.OwnedMark(
                        new PrintedPedalGlyphs.Mark(kind, left, 130, right, 150, .8f),
                        new PlayingTechniqueDetector.Staff(60, 100, 10, 0, 1));
        return PrintedPedalColumns.locate(mark, score, gray, 400, 250).hook().isPresent();
    }

    @org.junit.Test
    public void originalColumnControls() {
        if (!locate(List.of(note(100), note(100.4f)), 1, false, 90, 130))
            throw new AssertionError("chord jitter");
        if (locate(List.of(note(100), note(120)), 1, false, 90, 130))
            throw new AssertionError("two attacks collapsed");
        if (locate(List.of(note(160)), 1, false, 90, 130))
            throw new AssertionError("remote note borrowed");
        if (!locate(List.of(note(100)), 2, true, 337, 357)) throw new AssertionError("bar release");
        if (locate(List.of(note(100)), 2, false, 337, 357))
            throw new AssertionError("missing bar accepted");
        if (locate(List.of(note(100)), 2, true, 300, 320))
            throw new AssertionError("interior star forced to end");
        System.out.println(
                "PASS 6 original column controls: chord jitter, distinct attacks, remote note, raw bar release, missing bar, interior star");
    }

    @org.junit.Test
    public void aSplitReleaseMustShareBothRastersAndAUniqueColumn() {
        int w = 320, h = 240;
        byte[] ink = new byte[w * h], word = new byte[48 * 30], star = new byte[29 * 29];
        Arrays.fill(ink, (byte) 255);
        Arrays.fill(word, (byte) 255);
        Arrays.fill(star, (byte) 255);
        for (int y = 0; y < 30; y++) for (int x = 0; x < 48; x++)
            if (x % 10 < 3 || y > 25 || (y < 4 && x < 16))
                ink[(122 + y) * w + 64 + x] = word[y * 48 + x] = 25;
        for (int k = 0; k < 8; k++) {
            int cx = 14 + (int) Math.round(11 * Math.cos(Math.PI * k / 4));
            int cy = 14 + (int) Math.round(11 * Math.sin(Math.PI * k / 4));
            for (int y = cy - 3; y <= cy + 3; y++) for (int x = cx - 3; x <= cx + 3; x++)
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= 9)
                    ink[(123 + y) * w + 196 + x] = star[y * 29 + x] = 25;
        }
        var detector = new PrintedPedalGlyphs(word, 48, 30, star, 29, 29);
        var staff = new PlayingTechniqueDetector.Staff(46, 110, 16, 1, 2);
        var regions = List.of(new MeasureRegion(0, 1, 0, 1));
        var notes = List.of(bass(80), bass(218));
        var result = detector.reconcileStaffContact(notes, regions, List.of(staff), ink, ink.clone(), w, h);
        org.junit.Assert.assertEquals(notes, result.notes());
        org.junit.Assert.assertEquals(2, result.marks().size());
        var score = new ScorePageInterpretation(regions, notes);
        var ambiguous = new ScorePageInterpretation(regions, List.of(bass(80), bass(202), bass(218)));
        for (var owned : result.marks()) {
            org.junit.Assert.assertTrue(PrintedPedalColumns.locate(owned, score, ink, w, h).hook().isPresent());
            org.junit.Assert.assertFalse(PrintedPedalColumns.locate(owned, ambiguous, ink, w, h).hook().isPresent());
        }
        var cut = ink.clone();
        for (int y = 123; y < 152; y++) Arrays.fill(cut, y * w + 196, y * w + 225, (byte) 255);
        org.junit.Assert.assertTrue(detector.reconcileStaffContact(
                notes, regions, List.of(staff), cut, ink, w, h).marks().isEmpty());
        org.junit.Assert.assertTrue(detector.reconcileStaffContact(
                notes, regions, List.of(staff), ink, cut, w, h).marks().isEmpty());
    }

    private static ScoreNoteEvent bass(int x) {
        return new ScoreNoteEvent(0, x / 320f, 0, 1, 2, 110 / 240f, false, 0, 0, 2, 1,
                1, 0, 0, 18, false, 0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED);
    }
}
