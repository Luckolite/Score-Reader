// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recheck unresolved cancellations using both staff rasters and nearby stem alignments. */
final class NaturalCancellation {
    private NaturalCancellation() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (gray == null || raw == null || gray == raw || staffs.size() != 2 || notes.size() > 1024
                || score.keyChanges().isEmpty()) return score;
        ArrayList<ScoreNoteEvent> updated = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() >= 2
                    || n.staffStep() < 0 || n.staffStep() > 8
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            int midi = ScoreTiePitchGuard.midi(n, score.keyChanges());
            if (midi == Integer.MIN_VALUE || midi == ScoreTiePitchGuard.writtenMidi(n.diatonicPitchIdentity(),
                    ScoreNoteEvent.ACCIDENTAL_NATURAL, 0) + 12 * n.octaveShift() + n.harmonicSemitones()) continue;
            var bar = score.measures().get(n.measureIndex());
            float x = w * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left()));
            float gap = staffs.get(n.staffIndex()).gap();
            if (!confirmed(gray, raw, w, h, x, n.pageY() * h, gap)) continue;
            if (updated == null) updated = new ArrayList<>(notes);
            updated.set(i, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
        }
        if (updated == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(updated, owners).withClockContextSource(score.clockContextSource());
    }

    static boolean confirmed(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        if (gap < 10 || gap > 32) return false;
        int center = -1, support = 0;
        for (int shift = -1; shift <= 1; shift++) {
            for (int scale = -1; scale <= 1; scale++) {
                int hit = PrintedNaturalStrokes.find(gray, raw, w, h,
                        x, y + shift * .10f * gap, gap * (1 + scale * .08f));
                if (hit < 0) {
                    if (shift == 0 && scale == 1 && support == 0) return false;
                    continue;
                }
                if (center >= 0 && Math.abs(hit - center) > .20f * gap) return false;
                center = hit;
                support++;
            }
        }
        return support >= 4;
    }
}
