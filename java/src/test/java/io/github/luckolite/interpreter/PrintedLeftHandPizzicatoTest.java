// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedLeftHandPizzicatoTest {
    private static final int W = 360, H = 240;

    private static ScoreNoteEvent note(int x) {
        return new ScoreNoteEvent(0, x / (float) W, -3, 0, 1, 100f / H, false, 0, 1)
                .withStemDirection(-1);
    }

    private static byte[] ink(boolean shaft, boolean vertical) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{60, 180, 300}) {
            if (shaft) for (int y = 100; y <= 153; y++) gray[y * W + x - 9] = 0;
            for (int a = -8; a <= 8; a++) for (int b = -2; b <= 2; b++) {
                gray[(164 + b) * W + x + a] = 0;
                if (vertical) gray[(164 + a) * W + x + b] = 0;
            }
        }
        return gray;
    }

    private static ScorePageInterpretation read(String text, byte[] source, ScoreNoteEvent... notes) {
        var bar = new MeasureRegion(0, 1, 10f / H, 141.2f / H);
        var score = new ScorePageInterpretation(List.of(bar), List.of(notes));
        var caption = new PlayingTechniqueDetector.Word(text, .35f, 170f / H, .66f, 200f / H);
        return PrintedLeftHandPizzicato.capture(score, List.of(caption), ink(true, true), source, W, H);
    }

    @Test public void startsAtCaptionAndRequiresEachSeparateCross() {
        var page = read("Left hand pizz.", ink(true, true), note(60), note(180), note(300));
        assertEquals(2, page.expressiveEvents().size());
        assertEquals(1, ScoreLeftHandPizzicato.owner(page.expressiveEvents().get(0), page.notes()));
        assertEquals(2, ScoreLeftHandPizzicato.owner(page.expressiveEvents().get(1), page.notes()));
        assertTrue(read("Left-hand pizzicato", ink(true, true), note(300)).expressiveEvents().isEmpty());
    }

    @Test public void noGenericPlusTempoOrModeSwitch() {
        for (String word : List.of("+", "pizz.", "120 + 8", "Left hand", "arco"))
            assertTrue(read(word, ink(true, true), note(180)).expressiveEvents().isEmpty());
    }

    @Test public void missingAxisOrShaftInSourceVetoesDetection() {
        assertTrue(read("Left hand pizz.", ink(false, true), note(180)).expressiveEvents().isEmpty());
        assertTrue(read("Left hand pizz.", ink(true, false), note(180)).expressiveEvents().isEmpty());
    }

    @Test public void ambiguousUnpitchedAndOppositeStemsAbstain() {
        byte[] source = ink(true, true);
        String text = "LEFT-HAND PIZZICATO";
        assertTrue(read(text, source, note(180), note(181)).expressiveEvents().isEmpty());
        assertTrue(read(text, source, note(180).withKind(ScoreNoteEvent.Kind.UNPITCHED)).expressiveEvents().isEmpty());
        assertTrue(read(text, source, note(180).withStemDirection(1)).expressiveEvents().isEmpty());
    }
}
