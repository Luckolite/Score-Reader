// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class CaptionTempoTest {
    private static TempoUnitNoteTest.Page equation(boolean dash) {
        var p = new TempoUnitNoteTest.Page();
        p.rect(184, 62, 4, 27, (byte) 5);
        if (dash) {
            p.erase(130, 70, 22, 15);
            p.rect(131, 76, 22, 4, (byte) 5);
            p.rect(82, 60, 4, 31, (byte) 5);
            p.rect(197, 60, 4, 31, (byte) 5);
        } else {
            p.rect(215, 62, 18, 27, (byte) 5);
            p.rect(99, 92, 91, 2, (byte) 5);
        }
        return p;
    }

    private static List<ScoreTempoChange> read(TempoUnitNoteTest.Page p, String text) {
        var word =
                new PlayingTechniqueDetector.Word(
                        text, 70f / p.w, 35f / p.h, 275f / p.w, 103f / p.h);
        return TempoChangeDetector.detectWithWords(
                List.of(),
                List.of(word),
                p.gray,
                p.w,
                p.h,
                List.of(new MeasureRegion(.15f, .95f, .38f, .68f, 0)));
    }

    private static List<MeasureNumberReconciler.NumberToken> fromPdf(
            TempoUnitNoteTest.Page p, String... values) {
        var numbers = new java.util.ArrayList<TablatureDecoder.Word>();
        for (String value : values)
            numbers.add(new TablatureDecoder.Word(value, 164f / p.w, 62f / p.h, 188f / p.w, 89f / p.h));
        return TempoChangeDetector.withPrintedDigits(
                List.of(), List.of(), numbers, p.gray, p.w, p.h,
                List.of(new MeasureRegion(.04f, .95f, 0, .12f),
                        new MeasureRegion(.03f, .68f, .38f, .68f)));
    }

    @Test
    public void nativeDigitsRequireCompleteEquationAndUniqueValue() {
        var p = equation(false);
        assertEquals(61, fromPdf(p, "61", "61").get(0).value());
        assertEquals(1, fromPdf(p, "61", "61").size());
        assertTrue(fromPdf(p, "61", "67").isEmpty());
        assertTrue(fromPdf(p, "6", "1", "61b", "061").isEmpty());
        p.erase(130, 70, 22, 15);
        assertTrue(fromPdf(p, "61").isEmpty());
        p = equation(false);
        p.erase(95, 41, 30, 57);
        assertTrue(fromPdf(p, "61").isEmpty());
    }

    @Test
    public void headingInkAnchorsOnlyTheCaptionedMark() {
        var p = equation(false);
        float midBar = fromPdf(p, "61").get(0).annotationLeft();
        assertTrue(midBar > .17f);
        for (int x = 20; x <= 75; x += 14) p.rect(x, 63, 8, 23, (byte) 5);
        assertEquals(.03f, fromPdf(p, "61").get(0).annotationLeft(), .0001f);
        p.erase(16, 62, 60, 25);
        assertEquals(midBar, fromPdf(p, "61").get(0).annotationLeft(), .0001f);
    }

    @Test
    public void opticalEvidenceSurvivesNativePageNumbers() {
        var p = equation(false);
        var optical = new MeasureNumberReconciler.NumberToken(71, .32f, .23f, .38f, .35f);
        var pdf = new TablatureDecoder.Word("61", 164f / p.w, 62f / p.h, 188f / p.w, 89f / p.h);
        assertEquals(List.of(optical), TempoChangeDetector.withPrintedDigits(
                List.of(optical), List.of(), List.of(pdf), p.gray, p.w, p.h,
                List.of(new MeasureRegion(.03f, .68f, .38f, .68f))));
    }


    @Test
    public void adjacentInstructionKeepsBoundedTempo() {
        var p = equation(false);
        assertEquals(List.of(new ScoreTempoChange(0, 0, 61, 1)), read(p, "J=61 Con moto"));
        p.erase(130, 70, 22, 15);
        assertTrue(read(p, "J=61 Con moto").isEmpty());
    }

    @Test
    public void printedDashRequiresBeatAndAlignedNumerals() {
        var p = equation(true);
        assertEquals(List.of(new ScoreTempoChange(0, 0, 61, 1)), read(p, "Andante (d–61.)"));
        assertTrue(read(p, "Parts (1–61.)").isEmpty());
        assertTrue(read(p, "Andante (d–61–68)").isEmpty());
        p.erase(97, 41, 30, 57);
        assertTrue(read(p, "Andante (d–61.)").isEmpty());
    }
}
