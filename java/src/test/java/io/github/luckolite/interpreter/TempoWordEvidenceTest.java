// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TempoWordEvidenceTest {
    private static final int W = 500, H = 260;
    private static final List<PlayingTechniqueDetector.Staff> STAFF =
            List.of(new PlayingTechniqueDetector.Staff(80, 128, 12, 0, 1));

    private static PlayingTechniqueDetector.Word word(String text, int x, int y) {
        return new PlayingTechniqueDetector.Word(text, (x-12f)/W, y/(float)H, (x+12f)/W, (y+18f)/H);
    }

    private static byte[] paper(PlayingTechniqueDetector.Word... words) {
        byte[] gray = new byte[W*H];
        Arrays.fill(gray, (byte) 255);
        for (var w : words) {
            int x = Math.round(w.left()*W), y = Math.round(w.top()*H);
            for (int j = y+1; j < y+16; j++)
                for (int i = x+2; i < x+23; i+=5) gray[j*W+i] = (byte) 180;
        }
        return gray;
    }

    private static List<PlayingTechniqueDetector.Word> filter(
            List<PlayingTechniqueDetector.Word> words, byte[] prepared, byte[] original, int... xs) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : xs) notes.add(new ScoreNoteEvent(0, x/(float)W, 0, 0, 1, 128f/H, false, 0, 0, 0, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .2f, .7f)), notes);
        return PrintedTempoExpressionEvidence.supportedTempoWords(words, score, STAFF, prepared, original, W, H);
    }

    @Test public void requireOpticalSupportOnEitherPlane() {
        var rate = word("rit.", 200, 30);
        var restore = word("a tempo", 300, 30);
        var other = word("caption", 380, 30);
        var words = List.of(rate, restore, other);
        assertEquals(List.of(other), filter(words, paper(), paper()));
        assertSame(words, filter(words, paper(rate), paper(restore)));
        assertSame(words, filter(words, null, null));
        assertSame(words, filter(words, paper(rate, restore), null));
    }

    @Test public void needSeparatePrintedSyllablesOnDistinctNoteColumnsBelowStaff() {
        var a = word("la", 120, 154);
        var b = word("mi", 175, 154);
        var c = word("rall.", 230, 154);
        var d = word("sol", 285, 154);
        var above = word("rit.", 230, 40);
        var gray = paper(a, b, c, d, above);
        var words = List.of(a, b, c, d, above);
        assertEquals(List.of(a, b, d, above), filter(words, gray, gray, 120, 175, 230, 285));
        assertSame(words, filter(words, gray, gray, 120, 175, 230, 360));
        assertSame(words, filter(words, gray, gray, 120, 175, 195, 285));
        assertSame(words, filter(words, paper(b, c, d, above), null, 120, 175, 230, 285));
        var duplicates = List.of(a, a, a, c);
        assertSame(duplicates, filter(duplicates, gray, null, 120, 175, 230, 285));
    }

    @Test public void isolatedInterstaffTempoWordsAreNotALyricLine() {
        var a = word("accel.", 120, 154);
        var b = word("rit.", 175, 154);
        var c = word("rall.", 230, 154);
        var d = word("a tempo", 285, 154);
        var terms = List.of(a, b, c, d);
        assertSame(terms, filter(terms, paper(a, b, c, d), null, 120, 175, 230, 285));
    }
}
