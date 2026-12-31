// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public final class EndingPhraseTest {
    private static ScorePlaybackDirection direction(int bar, ScorePlaybackDirection.Kind kind, int pass) {
        return new ScorePlaybackDirection(bar, kind, new ScorePlaybackDirection.Details(
                0, kind + "-" + bar, "", "", "written", 2, pass == 0 ? List.of() : List.of(pass),
                pass == 0 ? Optional.empty() : Optional.of(new ScoreAnchor(bar + 1, 0)),
                ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, "", List.of()));
    }

    private static ScorePageInterpretation page(boolean equal, boolean repeated) {
        var notes = new ArrayList<ScoreNoteEvent>();
        int[] steps = {1, 9, 7, 5, 4, 3, 8, 3, 8};
        float[] positions = {.1f, .4f, .6f, .78f, .91f, .1f, .4f, .1f, .4f};
        var origins = new ArrayList<Optional<ScoreSlurPages.Anchor>>();
        for (int i = 0; i < steps.length; i++) {
            int bar = i < 5 ? 0 : i < 7 ? 1 : 2;
            int step = i == 4 && equal ? 3 : steps[i];
            notes.add(new ScoreNoteEvent(bar, positions[i], step, 0, 1,
                    i < 5 ? .25f : .75f, false, 0, 2, 2, 0).withStemDirection(-1));
            origins.add(Optional.of(new ScoreSlurPages.Anchor(0, i)));
        }
        var bars = List.of(new MeasureRegion(.5f, .9f, .127f, .373f),
                new MeasureRegion(.1f, .5f, .627f, .873f), new MeasureRegion(.55f, .95f, .627f, .873f));
        var page = new ScorePageInterpretation(bars, notes, 1)
                .withSlurSource(new ScoreSlurSource(List.of(), origins));
        return !repeated ? page : page.withPlaybackDirections(List.of(
                direction(0, ScorePlaybackDirection.Kind.REPEAT_START, 0),
                direction(1, ScorePlaybackDirection.Kind.ENDING, 1),
                direction(2, ScorePlaybackDirection.Kind.REPEAT_END, 0),
                direction(2, ScorePlaybackDirection.Kind.ENDING, 2)));
    }

    @Test public void requireTwoRegisteredHooksOverDistinctClosingPitches() {
        var ink = new byte[600 * 400];
        for (var mode : List.of("complete", "no exit", "first only", "second only", "equal", "linear")) {
            Arrays.fill(ink, (byte) 255);
            if (!mode.equals("no exit"))
                for (int x = 396; x <= 540; x++) {
                    double t = (x - 396) / 144.;
                    int y = (int) Math.round(87 - 64 * t * (1 - t));
                    for (int j = 0; j < 3; j++) ink[(y + j) * 600 + x] = 0;
                }
            for (int anchor : new int[]{84, 354}) {
                if (anchor == 84 && mode.equals("second only") || anchor == 354 && mode.equals("first only")) continue;
                for (int i = 0; i <= 22; i++) {
                    int y = 281 + (int) Math.round((i - 11) * (i - 11) / 28.);
                    for (int j = 0; j < 4; j++) ink[(y + j) * 600 + anchor - i - 3] = 0;
                }
            }
            var source = page(mode.equals("equal"), !mode.equals("linear"));
            var result = PrintedTripletTransitionSlurs.endingPhrase(source, ink, 600, 400);
            if (!mode.equals("complete")) {
                assertSame(mode, source, result);
                continue;
            }
            assertEquals(1, result.slurSource().spans().size());
            var span = result.slurSource().spans().get(0);
            assertEquals(1, span.start().noteIndex());
            assertEquals(5, span.end().noteIndex());
            assertEquals(3, span.evidence().size());
            assertEquals(source.playbackDirections(), result.playbackDirections());
            assertSame(result, PrintedTripletTransitionSlurs.endingPhrase(result, ink, 600, 400));
        }
    }
}
