// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedStaffAccentTest {
    private static final int W = 420, H = 320;

    private static NoteArticulationDetector.Anchor head(int x, int y, int staff) {
        int top = staff == 0 ? 40 : 210;
        return new NoteArticulationDetector.Anchor(x, y, 20, staff, null, top, top + 80, staff, 2);
    }

    private static byte[] paper() {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 225);
        return image;
    }

    private static void wedge(byte[] image, int tip, int y, int length) {
        for (int i = 0; i <= length; i++) {
            int spread = Math.round(i * .2f);
            for (int dy = -1; dy <= 1; dy++) {
                image[(y + spread + dy) * W + tip - i] = 105;
                image[(y - spread + dy) * W + tip - i] = 105;
            }
        }
    }

    private static int[] read(byte[] prepared, byte[] raw, NoteArticulationDetector.Anchor... notes) {
        int[] marks = new int[notes.length];
        NoteArticulationDetector.pairedStaffAccents(List.of(notes), marks, prepared, raw, W, H);
        return marks;
    }

    @Test public void acceptsRepeatedWideMarksAcrossStavesAndKeepsTheChordTogether() {
        var page = paper();
        wedge(page, 122, 160, 37);
        wedge(page, 222, 185, 37);
        for (int y = 165; y <= 184; y++) page[y * W + 209] = 65;
        assertArrayEquals(new int[]{1, 1, 1, 0}, read(page.clone(), page,
                head(100, 120, 0), head(101, 95, 0), head(200, 220, 1), head(265, 220, 1)));
    }

    @Test public void rejectsMissingArmEvidenceLongWedgesAndUnpairedMarks() {
        var page = paper();
        wedge(page, 122, 160, 37);
        var other = page.clone();
        wedge(page, 222, 185, 37);
        var a = head(100, 120, 0);
        var b = head(200, 220, 1);
        assertArrayEquals(new int[]{0, 0}, read(page, other, a, b));
        wedge(other, 222, 185, 65);
        assertArrayEquals(new int[]{0, 0}, read(other.clone(), other, a, b));
        assertArrayEquals(new int[]{0}, read(page.clone(), page, a));
    }

    @Test public void doesNotClaimAChevronWithOpposingOwners() {
        var page = paper();
        wedge(page, 122, 160, 37);
        wedge(page, 222, 185, 37);
        int[] marks = read(page.clone(), page, head(100, 120, 0), head(100, 210, 1), head(200, 220, 1));
        assertEquals(0, marks[0]);
        assertEquals(0, marks[1]);
    }
    @Test public void sharesTheHeadWithoutMovingTheShortVoiceOrItsAccent() {
        var page = paper();
        wedge(page, 122, 160, 37);
        wedge(page, 222, 185, 37);
        var first = new ScoreNoteEvent(0, 100f/W, 0, 0, 2, 120f/H, false, 0, 0, 2, 1, 1, 0, 0);
        var held = new ScoreNoteEvent(0, 200f/W, 7, 1, 2, 220f/H, false, 0, 0, 2, 1, 1, 0, 0)
                .withStemDirection(1);
        var shortVoice = new ScoreNoteEvent(0, 200f/W, 7, 1, 2, 220f/H, false, 0, 2, 2, 0, 1, 0, 0)
                .withStemDirection(-1);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(first, shortVoice, held), 1, List.of(), List.of());
        var staffs = List.of(new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(210, 290, 20, 1, 2));
        var result = NoteArticulationDetector.restorePairedStaffAccents(score, page.clone(), page, W, H, staffs);
        assertSame(score.clockContextSource(), result.clockContextSource());
        assertEquals(List.of(first.withArticulations(1), shortVoice, held.withArticulations(1)), result.notes());
    }
}
