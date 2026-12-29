// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;

public final class GeometricSubdivisionFloorTest {
    @Test public void twoEighthNotesDoNotLengthenFiveWrittenSixteenths() {
        int[] beams = {2, 1, 1, 2, 2, 2, 2};
        var values = applyFloor(beams);
        assertArrayEquals(new double[]{.25, .5, .5, .25, .25, .25, .25}, values, 1e-6);
    }

    @Test public void aPrintedMajorityCanStillCorrectAContradictedNarrowSlot() {
        int[] beams = {1, 1, 1, 2, 2, 1, 1};
        var values = applyFloor(beams);
        assertArrayEquals(new double[]{.5, .5, .5, .5, .5, .5, .5}, values, 1e-6);
    }

    @Test public void differentShortValuesDoNotFormACommonOpposingSubdivision() {
        int[] beams = {2, 1, 3, 1, 3, 2, 1};
        var values = applyFloor(beams);
        assertArrayEquals(new double[]{.5, .5, .5, .5, .5, .5, .5}, values, 1e-6);
    }

    private static double[] applyFloor(int[] beams) {
        var voice = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < beams.length; i++)
            voice.add(new ScoreNoteEvent(0, .08f + i * .135f, i, 0, 1, .4f, false, 0, beams[i]));
        var groups = ScoreNoteTiming.rhythmGroups(voice);
        double[] values = groups.stream().mapToDouble(ScoreNoteTiming.RhythmGroup::writtenDuration).toArray();
        ScoreRhythmGeometry.raiseToGeometricSubdivisionFloor(groups, values, 4);
        return values;
    }
}
