// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class FaintCompoundRunTest {
    private static final int W = 160, H = 300;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(64, 120, 14, 0, 2),
            new PlayingTechniqueDetector.Staff(196, 252, 14, 1, 2));

    private static ScorePageInterpretation source(boolean reserved) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < 3; i++) {
            notes.add(new ScoreNoteEvent(0, (31 + 35*i) / (float) W, 4, 0, 2, 92f / H,
                    false, 0, i == 2 ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        }
        var c = new ScoreBeamSource.Column(List.of(origins.get(0).get()));
        var beams = new ScoreBeamSource(List.of(), reserved ? List.of(c) : List.of(), origins);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .02f, .97f)),
                notes, 0, List.of(), List.of(), List.of(), List.of()).withBeamSource(beams);
    }

    private static byte[] raster() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte)255);
        for (int x : new int[]{40, 75, 110})
            for (int y = 42; y <= 92; y++) ink[y*W+x] = (byte) 213;
        for (int y = 42; y < 48; y++) {
            Arrays.fill(ink, y*W + 40, y*W + 111, (byte) 0);
            Arrays.fill(ink, (y+11)*W + 40, (y+11)*W + 76, (byte) 0);
        }
        return ink;
    }

    @Test public void detachedOrExtendedRailsStayUnclaimed() {
        var ink = raster();
        var linked = PrintedBeamCompletion.apply(source(false), ink, ink.clone(), W, H, STAFFS);
        assertEquals(List.of(3, 1), linked.beamSource().groups().get(0).bridges());
        assertEquals(source(false).notes(), linked.notes());
        assertTrue(PrintedBeamCompletion.apply(source(true), ink, ink.clone(), W, H, STAFFS)
                .beamSource().groups().isEmpty());
        var continuation = ink.clone();
        for (int y = 42; y < 48; y++) Arrays.fill(continuation, y*W+110, y*W+135, (byte) 0);
        assertTrue(PrintedBeamCompletion.apply(source(false), ink, continuation, W, H, STAFFS)
                .beamSource().groups().isEmpty());
    }
}
