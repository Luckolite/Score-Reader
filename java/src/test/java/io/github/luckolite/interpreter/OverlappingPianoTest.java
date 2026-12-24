// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OverlappingPianoTest {
    private static PlayingTechniqueDetector.Word box(int left, int top, int right, int bottom) {
        return new PlayingTechniqueDetector.Word("p", left / 320f, top / 320f, right / 320f, bottom / 320f);
    }

    private static byte[] paper() {
        byte[] gray = new byte[320 * 320];
        Arrays.fill(gray, (byte) 255);
        draw(gray, 100);
        return gray;
    }

    private static void draw(byte[] gray, int left) {
        for (int y = 166; y < 188; y++)
            for (int x = 0; x < 18; x++)
                if (x < 5 || y < 180 && (y < 170 || y > 175 || x > 13))
                    gray[y * 320 + left + x] = 0;
    }

    private static ScoreDynamicsDetector.Detection detect(byte[] gray, PlayingTechniqueDetector.Word loose) {
        return ScoreDynamicsDetector.detectDirectionCore(
                List.of(loose, box(104, 165, 122, 190)),
                List.of(new PlayingTechniqueDetector.Staff(20, 60, 10, 0, 3),
                        new PlayingTechniqueDetector.Staff(120, 160, 10, 1, 3),
                        new PlayingTechniqueDetector.Staff(220, 260, 10, 2, 3)),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new ScoreNoteEvent(0, 116 / 320f, 4, 1, 3, .4375f, false, 0, 0, 2, 1)),
                gray, 320, 320, gray, false);
    }

    @Test public void twoCropsOfOneBodyKeepOnlyTheActualColumn() {
        var result = detect(paper(), box(101, 167, 118, 188));
        assertEquals(1, result.changes().size());
        assertEquals(116 / 320f, result.changes().get(0).positionInMeasure(), 0);
        assertFalse(result.events().stream().anyMatch(e -> e.eventId().contains("printed-absolute-dynamic")));
    }

    @Test public void cropTouchingUpperStaffStillBelongsToUpperAttack() {
        var result = detect(paper(), box(95, 161, 126, 188));
        assertEquals(1, result.changes().size());
        assertEquals(1, result.changes().get(0).staffIndex());
    }

    @Test public void repeatedMarkAndItsUnresolvedEvidenceRemain() {
        var gray = paper();
        draw(gray, 65);
        var result = detect(gray, box(65, 166, 83, 188));
        assertEquals(2, result.changes().size());
        assertTrue(result.events().stream().anyMatch(e -> e.eventId().contains("printed-absolute-dynamic")));
    }

    @Test public void continuingInkDoesNotJustifyMerging() {
        var gray = paper();
        for (int y = 160; y < 170; ++y) gray[y * 320 + 108] = 0;
        assertEquals(2, detect(gray, box(101, 167, 118, 188)).changes().size());
    }

    @Test public void boxTouchingRuleCannotBorrowALowerAttack() {
        var gray = paper();
        var tight = box(100, 166, 118, 188);
        var wide = box(95, 159, 127, 188);
        for (var boxes : List.of(List.of(tight, wide), List.of(wide, tight))) {
            var result = ScoreDynamicsDetector.detectDirectionCore(boxes,
                    List.of(new PlayingTechniqueDetector.Staff(20, 60, 10, 0, 3),
                            new PlayingTechniqueDetector.Staff(120, 160, 10, 1, 3),
                            new PlayingTechniqueDetector.Staff(220, 260, 10, 2, 3)),
                    List.of(new MeasureRegion(0, 1, 0, 1)),
                    List.of(new ScoreNoteEvent(0, 116 / 320f, 4, 2, 3, .75f, false, 0, 0, 2, 1)),
                    gray, 320, 320, gray, false);
            assertEquals(1, result.changes().size());
            assertEquals(1, result.changes().get(0).staffIndex());
            assertTrue(result.events().stream().anyMatch(e -> e.eventId().contains("printed-absolute-dynamic")));
        }
    }
}
