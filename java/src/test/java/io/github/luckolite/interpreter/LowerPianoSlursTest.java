// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class LowerPianoSlursTest {
    private static final int W = 480, H = 450;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 124, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(236, 300, 16, 1, 2));

    private static ScorePageInterpretation score(boolean bass) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreSlurPages.Anchor>>();
        for (int i = 0; i < (bass ? 4 : 8); i++) {
            float x = 90 + i * (bass ? 72 : 32);
            notes.add(new ScoreNoteEvent(0, x/W, bass ? -2 : 2, bass ? 1 : 0, 2,
                    (bass ? 316f : 108f)/H, false, 0, bass ? 0 : 2, 2, bass ? 1 : 0, 1, 0, 0)
                    .withStemDirection(bass ? 1 : -1));
            origins.add(Optional.of(new ScoreSlurPages.Anchor(2, i + 17)));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of()).withSlurSource(new ScoreSlurSource(List.of(), origins));
    }

    private static byte[] page(boolean bass, int rise) {
        byte[] bytes = new byte[W * H];
        Arrays.fill(bytes, (byte) 215);
        int span = bass ? 216 : 224;
        for (int x = 90; x <= 90 + span; x++) {
            float t = (x - 90f) / span;
            int y = Math.round((bass ? 332 : 174) + rise * 4 * t * (1 - t));
            for (int row = y - 1; row <= y + 1; row++) bytes[row * W + x] = 100;
        }
        return bytes;
    }

    @Test public void retainsBothKindsOfPhraseAndTheirOriginalNoteAndClockOwners() {
        for (boolean bass : new boolean[]{false, true}) {
            var score = score(bass);
            byte[] ink = page(bass, 24);
            var fixed = LowerPianoSlurs.apply(score, ink, ink.clone(), W, H, STAFFS);
            assertEquals(1, fixed.slurSource().candidates().size());
            var span = fixed.slurSource().candidates().get(0);
            assertEquals(new ScoreSlurPages.Anchor(2, 17), span.start());
            assertEquals(new ScoreSlurPages.Anchor(2, bass ? 20 : 24), span.end());
            assertEquals(ScoreSlurSpan.Placement.BELOW, span.placement());
            assertSame(score.clockContextSource(), fixed.clockContextSource());
            assertEquals(score.notes(), fixed.notes());
            assertSame(fixed, LowerPianoSlurs.apply(fixed, ink, ink.clone(), W, H, STAFFS));
        }
    }

    @Test public void rejectsStraightBrokenAndSinglePlaneArcs() {
        var score = score(true);
        var ink = page(true, 24);
        var line = page(true, 0);
        var broken = ink.clone();
        for (int y = 315; y < 375; y++) Arrays.fill(broken, y*W + 122, y*W + 151, (byte) 220);
        assertSame(score, LowerPianoSlurs.apply(score, line, line.clone(), W, H, STAFFS));
        assertSame(score, LowerPianoSlurs.apply(score, ink, broken, W, H, STAFFS));
        assertSame(score, LowerPianoSlurs.apply(score, broken, ink, W, H, STAFFS));
        assertSame(score, LowerPianoSlurs.apply(score, ink, ink, W, H, STAFFS));
        assertSame(score, LowerPianoSlurs.apply(score, ink, ink.clone(), W, H, List.of()));
    }
}
