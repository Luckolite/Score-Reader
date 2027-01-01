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
