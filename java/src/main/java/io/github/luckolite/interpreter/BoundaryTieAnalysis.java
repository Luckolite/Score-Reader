// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class BoundaryTieAnalysis {
    private BoundaryTieAnalysis() {}

    /**
     * Keep both page-edge shoulders as evidence; assembly must still match pitch and continuity.
     */
    static List<ScoreNoteEvent> markBoundaryTieEvidence(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> notes,
            int measureCount) {
        if (gray == null || gray.length != (long) width * height) return notes;
        var arcs = new ArrayList<BoundaryArc>();
        var result = new ArrayList<>(notes);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED) continue;
            int evidence = 0;
            if (note.measureIndex() != 0 && note.measureIndex() != measureCount - 1) continue;
            boolean first = true, last = true, chord = false;
            for (var other : notes)
                if (other.measureIndex() == note.measureIndex()
                        && other.staffIndex() == note.staffIndex()
                        && other.staffCount() == note.staffCount()) {
                    if (other.positionInMeasure() < note.positionInMeasure() - .018f) first = false;
                    else if (other.positionInMeasure() > note.positionInMeasure() + .018f) last = false;
                    else if (other.staffStep() != note.staffStep()
                            && Math.abs(other.positionInMeasure() - note.positionInMeasure()) <= .018f)
                        chord = true;
                }
            for (int end = 0; end < 2; end++) {
                boolean outgoing = end == 1;
                boolean atEdge = outgoing
                        ? note.measureIndex() == measureCount - 1 && last && note.followingRestBeats() == 0
                        : note.measureIndex() == 0 && first && note.leadingRestBeats() == 0;
                if (!atEdge) continue;
                var d = detected.get(i);
                for (int side : new int[] {-1, 1}) {
                    var ink = chord && note.kind() == ScoreNoteEvent.Kind.PITCHED
                            ? new SystemTieInk() : null;
                    var shoulder = new BoundaryShoulder(labels, gray, width, height, d, detected, outgoing, ink);
                    if (!TieArcEvidence.hasSystemEndTieArc(labels, gray, width, height, d, outgoing, side, shoulder))
                        continue;
                    int bit = (side < 0 ? 1 : 2) << (2 * end);
                    evidence |= bit;
                    if (ink != null) arcs.add(new BoundaryArc(i, bit, d, ink));
                }
            }
            if (evidence != 0) result.set(i, note.withBoundaryTies(evidence));
        }
        for (var arc : arcs)
            for (var owner : arcs)
                if (owner.ownsSharedInk(arc)) {
                    var event = result.get(arc.index());
                    result.set(arc.index(), event.withBoundaryTies(event.boundaryTies() & ~arc.bit()));
                    break;
                }
        return result;
    }
}
