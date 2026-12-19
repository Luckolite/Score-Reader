// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Guard against a damaged top digit collapsing the opening bar to one beat. */
final class OpeningQuarterEvidence {
    private OpeningQuarterEvidence() {}

    static List<ScoreMeterChange> filter(List<ScoreMeterChange> readings, List<ScoreNoteEvent> notes) {
        var single = new ScoreMeterChange(0, 1, 4);
        if (!readings.contains(single)) return readings;
        // A single voice can contain chords. Count each column once and
        // ignore grace notes, tuplets and notes without explicit beam evidence.
        int[] sixteenths = new int[4];
        float[] last = {-1f, -1f, -1f, -1f};
        for (var note : notes) {
            int bar = note.measureIndex();
            if (bar > 1 || note.staffCount() != 2 || note.beamCount() < 1
                    || note.beamCount() > 2 || note.tupletDivisor() > 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            int lane = 2 * bar + note.staffIndex();
            if (note.positionInMeasure() - last[lane] < .04f) continue;
            last[lane] = note.positionInMeasure();
            sixteenths[lane] += note.beamCount() == 1 ? 2 : 1;
        }
        // Require more than twice the proposed bar length, corroborated
        // independently by both staves in the next measure.
        if (Math.max(sixteenths[0], sixteenths[1]) <= 8
                || Math.min(sixteenths[2], sixteenths[3]) <= 8) return readings;
        return readings.stream().filter(m -> !m.equals(single)).toList();
    }
}

