// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedRestTailTest {
    private static final int W = 320, H = 220;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(70, 150, 20, 0, 1));

    private void ink(int x, int direction, int end) {
        for (int v = -4; v <= end; v++) {
            for (int u = v <= 5 ? -5 : 8; u <= 11; u++)
                gray[(90 + v) * W + x + direction * u] = 0;
        }
    }

    private ScoreNoteEvent bulb() {
        return new ScoreNoteEvent(0, 50f / W, 6, 0, 1, 90f / H, false, 0, 2, 2, 0);
    }

    private ScoreNoteEvent bass(int x) {
        return new ScoreNoteEvent(0, x / (float) W, 0, 0, 1, 150f / H, false, 0, 0, 2, 2).withStemDirection(-1);
    }

    private ScorePageInterpretation page(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation page) {
        return RepeatedRestTail.apply(page, gray, W, H, staff);
    }

    @Test public void siblingOverHeldBassIsNotANewAttackOrRestInThatVoice() {
        Arrays.fill(gray, (byte) 255);
        ink(50, 1, 28);
        var p = page(bulb(), bass(60), bass(230));
        assertSame(p, apply(p));
        ink(220, 1, 28);
        var q = apply(p);
        assertEquals(List.of(bass(60), bass(230)), q.notes());
        assertEquals(2, q.clockContextSource().noteCount());
        assertTrue(q.rests().isEmpty());
    }

    @Test public void reflectedQuarterRestConfirmsPrecedingEighth() {
        Arrays.fill(gray, (byte) 255);
        ink(50, 1, 28);
        ink(110, -1, 28);
        var plain = page(bulb().withFollowingRest(1));
        assertSame(plain, apply(plain));
        var p = plain.withRests(List.of(new ScoreRestEvent(0, 100f / W, 100f / H, 32f / H, 0, 1, 1)));
        var q = apply(p);
        assertTrue(q.notes().isEmpty());
        assertEquals(2, q.rests().size());
        assertEquals(.5, q.rests().get(1).durationBeats(), 0);
        assertEquals(2, q.clockContextSource().restCount());
    }

    @Test public void repeatedHeadsWithStemsAndTiedOrMarkedNotesSurvive() {
        Arrays.fill(gray, (byte) 255);
        ink(50, 1, 60);
        ink(220, 1, 60);
        var p = page(bulb(), bass(60), bass(230));
        assertSame(p, apply(p));
        Arrays.fill(gray, (byte) 255);
        ink(50, 1, 28);
        ink(220, 1, 28);
        for (var n : List.of(bulb().withArticulations(4), bulb().withBoundaryTies(1), bulb().withStemDirection(1))) {
            var guarded = page(n, bass(60), bass(230));
            assertSame(guarded, apply(guarded));
        }
        var solitary = page(bulb(), bass(230));
        assertSame(solitary, apply(solitary));
    }
}
