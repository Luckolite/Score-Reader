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
                    || n.staffStep() < -6 || n.staffStep() > 14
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
            boolean bottom = (n.staffStep() == -1 || n.staffStep() == 0)
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && pairedTails(gray, raw, w, h, Math.round(x), Math.round(n.pageY()*h), gap);
            if (!bottom && !confirmed(gray, raw, w, h, x, n.pageY() * h, gap)
                    && !repeatedSharp(notes, i, gray, raw, w, h, w * (bar.right() - bar.left()), x, gap))
                continue;
            if (!bottom && (n.staffStep() < 0 || n.staffStep() > 8)
                    && !pairedNatural(notes, n, gap, w * (bar.right() - bar.left()))) continue;
            if (updated == null) updated = new ArrayList<>(notes);
            updated.set(i, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
        }
        if (updated == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(updated, owners).withClockContextSource(score.clockContextSource());
    }

    // A clipped or tilted natural at the bottom rule can lose one of the
    // inner rails. Both exposed tails and both compact bars must survive.
    static boolean exposedNatural(byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 10 && gap <= 32) || x < 3*gap || x >= w || y < 2*gap || y+2*gap >= h) return false;
        int margin = Math.round(.29f*gap);
        for (int left = x-Math.round(2.45f*gap); left <= x-1.55f*gap; left++) {
            if (!tail(g, w, left, y, gap, -1)) continue;
            for (int right = left+Math.round(.43f*gap); right <= Math.min(x-gap*.92f, left+.82f*gap); right++) {
                if (!tail(g, w, right, y, gap, 1)) continue;
                int center = (left+right)/2;
                int open = 0;
                for (int j = -Math.round(gap*.24f); j <= .24f*gap; j++)
                    if ((g[(y+j)*w+center]&255) > 195) open++;
                if (open < .19f*gap) continue;
                boolean pair = true;
                for (int dir = -1; dir <= 1; dir += 2) {
                    int rows = 0;
                    for (int j = Math.round(.23f*gap); j <= .82f*gap; j++) {
                        int base = (y+dir*j)*w;
                        if ((g[base+left-margin]&255) < 165 || (g[base+right+margin]&255) < 165) continue;
                        int ink = 0;
                        for (int i = left; i <= right; i++) if ((g[base+i]&255) < 165) ink++;
                        if (ink >= .77f*(right-left+1)) rows++;
                    }
                    if (rows < gap*.14f) pair = false;
                }
                if (pair) return true;
            }
        }
        return false;
    }

    private static boolean tail(byte[] g, int w, int x, int y, float gap, int dir) {
        int hits = 0, opp = 0, samples = 0;
        for (int j = Math.round(.95f*gap); j <= 1.74f*gap; j++) {
            int base = (y+dir*j)*w+x;
            if ((g[base]&255)<165 || (g[base-1]&255)<165 || (g[base+1]&255)<165) hits++;
            int opposite = (y-dir*j)*w+x;
            if ((g[opposite]&255)<165 || (g[opposite-1]&255)<165 || (g[opposite+1]&255)<165) opp++;
            samples++;
        }
        return hits >= .68f*samples && opp <= .28f*samples;
    }


    private static boolean pairedTails(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        int support = 0;
        for (int i = -3; i <= 3; i++) {
            float scale = gap*(1 + i*.04f);
            if (exposedNatural(gray, w, h, x, y, scale) && exposedNatural(raw, w, h, x, y, scale)
                    && ++support == 2) return true;
        }
        return false;
    }

    // Ledger lines can mimic a crossbar. Require a separately marked
    // octave on the same chord in addition to the local two-raster proof.
    private static boolean pairedNatural(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float gap, float span) {
        for (var peer : notes) {
            if (peer.measureIndex() == n.measureIndex() && peer.staffIndex() == n.staffIndex()
                    && peer.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(peer)
                    && peer.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && Math.abs(peer.staffStep() - n.staffStep()) == 7
                    && Math.abs(peer.positionInMeasure() - n.positionInMeasure()) * span < .45f * gap)
                return true;
        }
        return false;
    }

    // An off-centre head can shift the search across a staff rule. The previous
    // attack on the same written step provides a second estimate of the row.
    static boolean repeatedSharp(List<ScoreNoteEvent> notes, int index, byte[] gray, byte[] raw,
            int w, int h, float span, float x, float gap) {
        var current = notes.get(index);
        if (current.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || current.beamCount() == 0
                || current.staffStep() < 0 || current.staffStep() > 8 || current.stemDirection() == 0) return false;
        for (int i = index - 1; i >= 0 && index - i <= 16; i--) {
            var prior = notes.get(i);
            if (prior.measureIndex() != current.measureIndex()) break;
            if (prior.staffIndex() != current.staffIndex() || prior.staffStep() != current.staffStep()) continue;
            float dx = (current.positionInMeasure() - prior.positionInMeasure()) * span;
            float dy = Math.abs(prior.pageY() - current.pageY()) * h;
            return prior.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && prior.beamCount() == current.beamCount() && prior.stemDirection() == current.stemDirection()
                    && prior.clefBottomDiatonic() == current.clefBottomDiatonic()
                    && dx > gap * 2 && dx < gap * 12 && dy > gap * .07f && dy < gap * .23f
                    && confirmed(gray, raw, w, h, x, prior.pageY() * h, gap);
        }
        return false;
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
