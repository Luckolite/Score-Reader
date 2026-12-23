// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Resolve the last attack from the barline only when the spatial clock
 * would extend its complete written value into the next measure. */
final class ClosingAttack {
    private ClosingAttack() {}

    static double align(ScorePageInterpretation score, ScoreNoteEvent target,
            List<ScoreNoteEvent> notes, double span, double onset) {
        if (score == null || span < 1.5 || span > 6 || span * 2 != Math.rint(span * 2)
                || target.tupletDivisor() != 1 || target.beamCount() > 2 || target.stemDirection() == 0) return onset;
        double length = ScoreNoteTiming.writtenDurationBeats(target);
        double start = span - length;
        if (!(start >= 0 && onset > start + .0001 && onset <= start + Math.min(.5, .5 * length) + .0001)
                || target.positionInMeasure() * span < start - .16
                || target.positionInMeasure() * span > start + .7 * length || !plain(target)) return onset;
        int bar = target.measureIndex();
        if (bar < 0 || bar >= score.measures().size() || bar == 0 && score.openingPickup()
                || score.measures().get(bar).cadenceQuarterBeats() != 0
                || FreeTimeCadenza.spans(score).containsKey(bar)) return onset;
        for (var n : ScoreNoteTiming.measureNotes(target, score.notes()))
            if (ScoreNoteTiming.grace(n)) return onset;
        for (var n : ScoreNoteTiming.measureVoice(bar + 1, target, score.notes()))
            if (n.tiedFromPrevious() && n.staffStep() == target.staffStep()) return onset;
        var voice = ScoreNoteTiming.measureVoice(target, notes);
        if (voice.size() > 48 || onset * 8 != Math.rint(onset * 8)) return onset;
        // A tuplet or a separately established shorter value can already fit.
        // Do not feed beatInMeasure back through the duration resolver.
        if (!ScoreNoteTiming.hasIndependentDuration(target, notes)) {
            var groups = ScoreNoteTiming.rhythmGroups(voice);
            if (ScoreRhythmGeometry.implicitDottedTripletDurations(groups, span) != null) return onset;
            double[] repaired = ScoreWrittenDurationRepair.stabilizedDurations(groups, span);
            for (int i = 0; i < groups.size(); i++)
                if (groups.get(i).contains(target) && repaired[i] != length) return onset;
        }
        boolean support = false;
        for (var n : voice) {
            if (n == target) continue;
            double gap = target.positionInMeasure() - n.positionInMeasure();
            if (Math.abs(gap) <= .025) {
                if (!plain(n) || n.stemDirection() != target.stemDirection()
                        || ScoreNoteTiming.writtenDurationBeats(n) != length) return onset;
                support = true;
                continue;
            }
            if (n.stemDirection() * target.stemDirection() < 0) {
                if (length == span) support = true;
                continue;
            }
            if (gap < 0 || ScoreNoteTiming.voiceBeatInMeasure(n, notes, span) >= start - .0001) return onset;
            support = true;
        }
        return support ? start : onset;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && !ScoreNoteTiming.grace(n) && NoteOrnament.tremoloBeams(n.articulations()) == 0
                && n.followingRestBeats() == 0 && n.leadingRestBeats() == 0;
    }
}
