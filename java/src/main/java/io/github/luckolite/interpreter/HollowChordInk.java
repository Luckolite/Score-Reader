// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Separate overlapping open heads only where each has a counter of its own. */
final class HollowChordInk {
    private HollowChordInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || score.measures().isEmpty() || labels == null || gray == null || labels.length != (long) w * h
                || gray.length != labels.length || score.notes().size() > 1024) return score;
        var row = score.notes();
        java.util.HashMap<Integer, ScoreNoteEvent> added = null;
        PitchContextReview.Hollow.Window[] counters = null;
        int checked = 0;
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() >= 2
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2 || n.augmentationDots() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.octaveShift() != 0 || ScoreNoteTiming.grace(n)) continue;
            var staff = staffs.get(n.staffIndex());
            float gap = staff.gap();
            if (staff.index() != n.staffIndex() || !(gap >= 5 && gap <= 32)) continue;
            boolean compact = gap < 12;
            if (!compact && n.staffStep() % 2 != 0) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            if (x < gap || x + gap >= w) continue;
            int direction = 0;
            if (compact) {
                int sy = Math.round(n.pageY() * h);
                int stem = n.stemDirection();
                if (Math.abs(stem) != 1 || span < 3 * gap || row.size() > 384
                        || x < 3 * gap || x + 3 * gap >= w || sy < 4 * gap || sy + 4 * gap >= h
                        || n.staffStep() < -2 || n.staffStep() > 10 || checked >= 96
                        || ambiguousColumn(row, n, span, gap)) continue;
                checked++;
                if (counters == null) counters = new PitchContextReview.Hollow.Window[2];
                if (counters[n.staffIndex()] == null)
                    counters[n.staffIndex()] = new PitchContextReview.Hollow.Window(gray, w, gap);
                float anchor = staff.bottom() - n.staffStep() * gap * .5f;
                if (Math.abs(sy - anchor) > gap * .4f) continue;
                direction = counters[n.staffIndex()].third(x, sy, anchor);
                if (direction == 0) continue;
                int middle = Math.round(anchor - direction * gap * .5f);
                int offset = Math.round(gap * 1.1f);
                if (middle < 3 * gap || middle + 3 * gap >= h
                        || !shaft(gray, w, h, x, middle - stem * offset, gap, stem, 15)
                        || shaft(gray, w, h, x, middle + stem * offset, gap, -stem, 15)) continue;
            }
            for (int d = -1; d <= 1; d += 2) {
                if (compact && direction != d) continue;
                int step = n.staffStep() + 2 * d;
                int y = Math.round(staff.bottom() - step * gap * .5f);
                if (step < -6 || step > 14 || y < gap || y + gap >= h
                        || Math.abs((n.pageY() * h - y) * d - gap) > .36f * gap
                        || !compact && !labeledCounter(labels, gray, w, h, x, y, gap, n.stemDirection() == -d ? -d : 0)) continue;
                if (occupied(row, n, step, span, gap) || added != null && occupied(added.values(), n, step, span, gap)) continue;
                int stem = n.stemDirection();
                if (stem == 0) stem = shaft(gray, w, h, x, y, gap, d, 14) ? d : 0;
                if (stem == 0) continue;
                if (added == null) added = new java.util.HashMap<>();
                added.put(i, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), step, n.staffIndex(),
                        n.staffCount(), (float) y / h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                        .withClef(n.clefBottomDiatonic()).withStemDirection(stem));
                break;
            }
        }
        int fragment = splitRim(score, labels, gray, w, h, staffs);
        if (added == null && fragment < 0) return score;
        var out = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < row.size(); i++) {
            if (i == fragment) continue;
            out.add(row.get(i));
            owners.add(i);
            if (added != null && added.containsKey(i)) {
                out.add(added.get(i));
                owners.add(-1);
            }
        }
        return score.withNotes(out, owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    // A detached rim can become a whole note spanning a short bar. Preserve
    // real second intervals by requiring blank paper where its outer rim belongs.
    private static int splitRim(ScorePageInterpretation score, byte[] labels, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (score.meterChanges().isEmpty() || score.openingPickup()) return -1;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.quarterBeats() >= 4) return -1;
        var bar = score.measures().get(0);
        float span = (bar.right() - bar.left()) * w;
        var row = score.notes();
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (n.measureIndex() != 0 || n.staffCount() != 2 || !n.compactOpening() || n.tiedFromPrevious()
                    || n.stemDirection() != 0 || n.unbeamedDurationBeats() != 4 || n.beamCount() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffIndex() < 0 || n.staffIndex() >= 2) continue;
            var staff = staffs.get(n.staffIndex());
            float gap = staff.gap();
            if (staff.index() != n.staffIndex() || !(gap >= 12 && gap <= 32)) continue;
            for (var owner : row) {
                int stem = owner.stemDirection();
                float offset = (owner.positionInMeasure() - n.positionInMeasure()) * span * stem;
                if (owner.measureIndex() != 0 || owner.staffIndex() != n.staffIndex()
                        || owner.unbeamedDurationBeats() != 2 || owner.staffStep() % 2 != 0
                        || owner.staffStep() - n.staffStep() != stem
                        || offset < .4f * gap || offset > .8f * gap) continue;
                int x = Math.round(bar.left() * w + owner.positionInMeasure() * span);
                int y = Math.round(staff.bottom() - owner.staffStep() * gap * .5f);
                if (x < 2 * gap || x + 2 * gap >= w || y < 2 * gap || y + 2 * gap >= h
                        || Math.abs((n.pageY() * h - y) * stem - .5f * gap) > .22f * gap
                        || !labeledCounter(labels, g, w, h, x, y, gap, 0)) continue;
                int ink = 0;
                for (int j = -3; j <= 3; j++) for (int k = 4; k <= 8; k++) {
                    int py = Math.round(n.pageY() * h + j * .1f * gap);
                    int px = Math.round(x - stem * (offset + k * .1f * gap));
                    if (py < 0 || py >= h || (g[py * w + px] & 255) < 170) ink++;
                }
                if (ink <= 5) return i;
            }
        }
        return -1;
    }

    private static boolean ambiguousColumn(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float span, float gap) {
        ScoreNoteEvent prior = null;
        for (var p : notes) {
            if (p == n || p.staffIndex() != n.staffIndex() || p.measureIndex() != n.measureIndex()) continue;
            float offset = (n.positionInMeasure() - p.positionInMeasure()) * span;
            if (Math.abs(offset) < 1.5f * gap) return true;
            if (offset < 0) continue;
            // Mixed durations at an earlier attack leave the owning voice uncertain.
            if (prior != null && Math.abs(p.positionInMeasure() - prior.positionInMeasure()) * span < .4f * gap
                    && (prior.unbeamedDurationBeats() != p.unbeamedDurationBeats()
                            || prior.beamCount() != p.beamCount())) return true;
            prior = p;
        }
        return false;
    }

    private static boolean occupied(Iterable<ScoreNoteEvent> notes, ScoreNoteEvent n, int step, float span, float gap) {
        for (var p : notes)
            if (p.staffIndex() == n.staffIndex() && p.measureIndex() == n.measureIndex()
                    && Math.abs(p.staffStep() - step) <= 1
                    && Math.abs(n.positionInMeasure() - p.positionInMeasure()) * span < 1.2f * gap) return true;
        return false;
    }

    private static boolean shaft(byte[] g, int w, int h, int x, int y, float gap, int d, int samples) {
        float end = y - d * .1f * samples * gap;
        if (end < 0 || end >= h) return false;
        for (int dx = Math.round(.42f * gap); dx <= .9f * gap; dx++) {
            int dark = 0;
            for (int i = 0; i < samples; i++)
                if ((g[(y - d * Math.round(.1f * i * gap)) * w + x + d * dx] & 255) < 170) dark++;
            if (dark >= samples - 2) return true;
        }
        return false;
    }

    private static boolean labeledCounter(byte[] labels, byte[] g, int w, int h, int x, int y, float gap, int stem) {
        int r = Math.round(.52f * gap), count = 0;
        for (int j = y - r; j <= y + r; j++)
            for (int i = x - r; i <= x + r; i++)
                if (labels[j * w + i] == OmrMeasurePostProcessor.NOTEHEAD) count++;
        int area = (2 * r + 1) * (2 * r + 1);
        // A staff rule sometimes takes most of the head labels. In that case
        // the original stem must run from this head through and past its peer.
        if (count < .22f * area && (count < .02f * area || stem == 0
                || !shaft(g, w, h, x, y, gap, stem, 22))) return false;
        int line = 0, radius = Math.round(.76f * gap);
        for (int i = x - radius; i <= x + radius; i++) if ((g[w * y + i] & 255) < 170) line++;
        if (line < .9f * (2 * radius + 1)) return false;
        int tolerance = Math.round(.12f * gap);
        for (int u = x - tolerance; u <= x + tolerance; u++)
            if (HollowStaffPitch.counter(g, w, u, y, gap)) return true;
        return false;
    }
}
