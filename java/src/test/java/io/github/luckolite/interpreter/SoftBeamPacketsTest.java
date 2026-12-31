// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoftBeamPacketsTest {
    private static ScoreBeamSource.Column column(int id) {
        return new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(4, id)));
    }

    private static ScorePageInterpretation read(int length, int broken, boolean timed, ScoreBeamSource source) {
        int w = 420, h = 164;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            int x = 20 + i * 34;
            var note = new ScoreNoteEvent(0, x / (float) w, 3, 0, 1, 120f / h, false, 0,
                    timed ? 2 : 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
            notes.add(timed ? note.withTupletRatio(3, 2) : note);
            for (int y = 39; y <= 120; y++) gray[w * y + x + 11] = 0;
            if ((i + 1) % length == 0 || i == broken) continue;
            for (int y = 38; y <= 62; y++)
                Arrays.fill(gray, w * y + x + 11, w * y + x + 45, (byte) (Math.abs(y - 50) < 3 ? 68 : 24));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(source);
        return RepeatedBeamedTriplets.apply(score, null, gray, w, h, new ScoreMeterChange(0, 2, 4));
    }

    @Test public void joinsPrimaryFragmentsAndAllocatesMissingOrigins() {
        var fragment = new ScoreBeamSource.Group("left", List.of(column(1), column(2)), List.of(1), List.of());
        var other = new ScoreBeamSource.Group("right", List.of(column(3), column(4)), List.of(1), List.of());
        var origins = new ArrayList<>(ScoreBeamSource.capture(4, 12, List.of(), List.of()).noteOrigins());
        origins.set(0, Optional.empty());
        var output = read(6, -1, false, new ScoreBeamSource(List.of(fragment, other), List.of(), origins));
        var beams = output.beamSource();
        assertEquals(2, beams.groups().size());
        for (var group : beams.groups()) assertEquals(List.of(3, 3, 3, 3, 3), group.bridges());
        assertEquals(4, beams.noteOrigins().get(0).orElseThrow().pageIndex());
        assertEquals(12, new HashSet<>(beams.noteOrigins()).size());
        assertEquals(12, output.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
    }

    @Test public void keepsAlreadyTimedTripletsSeparate() {
        var original = ScoreBeamSource.capture(4, 12, List.of(), List.of());
        var beams = read(3, -1, true, original).beamSource();
        assertEquals(4, beams.groups().size());
        for (var group : beams.groups()) assertEquals(List.of(3, 3), group.bridges());
        assertEquals(beams, read(3, -1, true, beams).beamSource());
        assertEquals(original, read(6, 2, true, original).beamSource());
        assertEquals(original, read(12, -1, true, original).beamSource());
    }

    @Test public void refusesExistingCrossingAndDetachedClaims() {
        var crossing = new ScoreBeamSource.Group("across", List.of(column(5), column(6)), List.of(1), List.of());
        var source = ScoreBeamSource.capture(4, 12, List.of(crossing), List.of());
        assertEquals(source, read(6, -1, true, source).beamSource());
        var detached = ScoreBeamSource.capture(4, 12, List.of(), List.of(column(3), column(7)));
        assertEquals(detached, read(6, -1, true, detached).beamSource());
    }
}
