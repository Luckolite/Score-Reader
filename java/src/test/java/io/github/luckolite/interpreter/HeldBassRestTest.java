// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeldBassRestTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(110, 190, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScorePageInterpretation score(boolean voice) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            notes.add(new ScoreNoteEvent(m, .25f, 4, 0, 2, 150f/H, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withClef(ScoreNoteEvent.CLEF_TREBLE));
            notes.add(new ScoreNoteEvent(m, .25f, 6, 1, 2, 360f/H, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(m, .75f, 5, 1, 2, 370f/H, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS)
                    .withStemDirection(voice ? -1 : 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .46f, .05f, .94f),
                new MeasureRegion(.48f, .84f, .05f, .94f)), notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)));
    }

    private static byte[] page(boolean stem, boolean once) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{110, 340})
            for (int i = 0; i < 5; i++) Arrays.fill(g, (top+i*20)*W, (top+i*20+2)*W, (byte) 0);
        for (int x : new int[]{285, 855}) {
            for (int i = -12; i <= 12; i++) for (int j = -14; j <= 14; j++) {
                double k = j + .6 * i;
                double ellipse = i * i / 144.0 + k * k / 100.0;
                if (ellipse <= 1 && ellipse > .36) g[(360+j)*W + x+i] = 0;
            }
            for (int y = 360; y < 430; y++) g[y*W+x-11] = 0;
            if (x == 855 && once) continue;
            for (int y = -11; y <= 10; y++) for (int i = -5; i <= 5; i++)
                g[(370+y)*W+x+270-y+i] = 0;
            for (int y = 377; y < (stem ? 443 : 396); y++) for (int i = -3; i <= 3; i++)
                g[y*W+x+257+i] = 0;
        }
        return g;
    }

    @Test public void independentlyConfirmedOpenHeadsAndHooksRestoreTheClosingRest() {
        var fixed = HeldBassRest.apply(score(false), page(false, false), W, H, STAFFS);
        assertEquals(4, fixed.notes().size());
        assertEquals(2, fixed.rests().size());
        assertEquals(2, fixed.clockContextSource().restCount());
        assertEquals(4, fixed.clockContextSource().noteCount());
    }

    @Test public void aLoneHookOrActualShaftMustNotBecomeARest() {
        var s = score(false);
        assertSame(s, HeldBassRest.apply(s, page(false, true), W, H, STAFFS));
        assertSame(s, HeldBassRest.apply(s, page(true, false), W, H, STAFFS));
        var voice = score(true);
        assertSame(voice, HeldBassRest.apply(voice, page(false, false), W, H, STAFFS));
    }
}
