// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class DottedCompoundEntrancesTest {
    private static final int WIDTH = 440;
    private static final int HEIGHT = 400;
    private static final int ATTACK_X = 76;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(55, 103, 12, 0, 3),
            new PlayingTechniqueDetector.Staff(162, 210, 12, 1, 3),
            new PlayingTechniqueDetector.Staff(270, 318, 12, 2, 3));

    private static ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (var r : ROWS.subList(0, 2)) {
            notes.add(note(r.index(), 6, r.top() + 12, ATTACK_X, 1, 0));
            notes.add(note(r.index(), 1, r.top() + 43, ATTACK_X + 2, 0, 0));
            notes.add(note(r.index(), 5, r.top() + 18, 235, 1, 1));
            notes.add(note(r.index(), 3, r.top() + 30, 378, 1, 1));
            rests.add(new ScoreRestEvent(0, .67f, (r.top() + 25) / HEIGHT, .073f, r.index(), 3, .5));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .90f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8))).withRests(rests);
    }

    private static ScoreNoteEvent note(int staff, int step, float y, int x, int stem, int flags) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, step, staff, 3, y / HEIGHT, false)
                .withBeamAndStem(flags, stem, 1 - flags);
    }

    private static byte[] image(boolean dots, boolean lowerLedgerTip) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (var row : ROWS.subList(0, 2)) {
            draw(pixels, ATTACK_X, Math.round(row.top() + 12), -1, dots, false);
            draw(pixels, ATTACK_X + 2, Math.round(row.top() + 43), 1, dots,
                    lowerLedgerTip && row.index() == 0);
        }
        return pixels;
    }

    private static void draw(byte[] pixels, int x, int y, int direction, boolean dot, boolean ledgerTip) {
        for (int depth = 0; depth <= 26; depth++) pixels[(y + direction * depth) * WIDTH + x + 5] = 0;
        if (!dot) return;
        int left = ledgerTip ? x + 2 : x + 18;
        for (int v = y - 3; v <= y; v++)
            Arrays.fill(pixels, v * WIDTH + left, v * WIDTH + x + 22, (byte) 0);
    }

    @Test public void recoversSeparateDotsInTheOpposedVoices() {
        var original = score();
        var changed = DottedCompoundEntrances.apply(original, null, image(true, false), image(true, false),
                WIDTH, HEIGHT, ROWS);
        for (int i : new int[]{0, 1, 4, 5}) assertEquals(1, changed.notes().get(i).augmentationDots());
        assertEquals(-1, changed.notes().get(1).stemDirection());
        assertEquals(original.rests(), changed.rests());
    }

    @Test public void aProtrudingLedgerAndUncorroboratedInkAreNotDots() {
        var original = score();
        var changed = DottedCompoundEntrances.apply(original, null, image(true, true), image(true, true),
                WIDTH, HEIGHT, ROWS);
        assertEquals(0, changed.notes().get(1).augmentationDots());
        assertEquals(1, changed.notes().get(0).augmentationDots());
        assertSame(original, DottedCompoundEntrances.apply(original, null, image(true, false), image(false, false),
                WIDTH, HEIGHT, ROWS));
    }
}
