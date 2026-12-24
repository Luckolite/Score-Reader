// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Two repeated detached tremolos can share their first attack with a held voice. */
final class TwinTremoloChords {
    private TwinTremoloChords() {}

    private record Duo(int first, int last, int topStep, int rightStep,
                       float x, float topY, FloatingTremoloStrokes.Mark mark) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] labels, byte[] ink, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || !score.tremoloSource().pairs().isEmpty()
                || inherited != null && inherited.quarterBeats() != 4
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)
                || ink == null || labels == null || ink.length != (long) w * h || labels.length != ink.length)
            return score;
        float gap = staffs.get(1).gap();
        if (!(gap >= 12 && gap <= 32)) return score;
        var notes = score.notes();
        var bars = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2) return score;
            if (n.staffIndex() == 1) bars.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var entry : bars.entrySet()) {
            int m = entry.getKey();
            var ids = entry.getValue();
            if (m < 0 || m >= score.measures().size() || ids.size() < 6 || ids.size() > 12
                    || m == 0 && score.openingPickup() || score.measures().get(m).cadenceQuarterBeats() != 0
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == m && r.staffIndex() == 1)) continue;
            ids.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var ends = new ArrayList<Integer>();
            for (int i = 0; i < ids.size(); i++) {
                var n = notes.get(ids.get(i));
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tiedFromPrevious() || i != 0 && n.boundaryTies() != 0 || n.articulations() != 0
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.augmentationDots() != 0 || n.octaveShift() != 0) { ends.clear(); break; }
                if (n.stemDirection() == 1 && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0) ends.add(i);
            }
            if (ends.size() != 2 || ends.get(1) != ids.size() - 1) continue;
            boolean ordered = true;
            for (int i = 1; i < ids.size(); i++) if (ids.get(i) < ids.get(i - 1)) ordered = false;
            if (!ordered) continue;
            var bar = score.measures().get(m);
            var a = read(notes, ids, 0, ends.get(0), bar, labels, ink, w, h, gap);
            if (a == null) continue;
            var b = read(notes, ids, ends.get(0) + 1, ends.get(1), bar, labels, ink, w, h, gap);
            if (b == null || a.topStep != b.topStep || a.rightStep != b.rightStep
                    || notes.get(a.first).staffStep() != notes.get(b.first).staffStep()
                    || Math.abs(a.mark.slope() - b.mark.slope()) > .12) continue;
            var right = notes.get(a.last);
            float rx = (bar.left() + (bar.right() - bar.left()) * right.positionInMeasure()) * w;
            boolean natural = right.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && StackedNaturalColumn.naturalBesideSixth(labels, ink, ink, w, h,
                            rx - gap, right.pageY() * h + .5f * gap, gap);
            var edited = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            var pairs = new ArrayList<ScoreTremoloSource.Pair>();
            int start = -1;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != m || n.staffIndex() != 1) {
                    edited.add(n);
                    owners.add(i);
                    continue;
                }
                Duo d = i <= a.last ? a : b;
                if (i == d.first) {
                    float position = (d.x / w - bar.left()) / (bar.right() - bar.left());
                    edited.add(n.withPositionInMeasure(position).withBeamDotsAndStem(0, 0, -1, 2));
                    owners.add(i);
                    start = edited.size();
                    edited.add(new ScoreNoteEvent(m, position, d.topStep, 1, 2, d.topY / h, false,
                            0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(n.clefBottomDiatonic())
                            .withStemDirection(1));
                    owners.add(-1);
                } else if (i == d.last) {
                    int end = edited.size();
                    var endNote = n.withStaffStep(d.rightStep);
                    if (natural && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        endNote = endNote.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                    edited.add(endNote);
                    owners.add(i);
                    var mark = d.mark;
                    var box = new ScoreTremoloSource.Evidence(0, mark.left() / (float) w, mark.top() / (float) h,
                            mark.right() / (float) w, mark.bottom() / (float) h);
                    pairs.add(new ScoreTremoloSource.Pair("detached:" + start,
                            List.of(new ScoreTremoloSource.Anchor(0, start)),
                            List.of(new ScoreTremoloSource.Anchor(0, end)), 3, List.of(box),
                            ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
                }
            }
            return score.withNotes(edited, owners)
                    .withTremoloSource(ScoreTremoloSource.capture(0, edited.size(), pairs))
                    .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
        }
        return score;
    }

    private static Duo read(List<ScoreNoteEvent> notes, List<Integer> ids, int from, int end,
            MeasureRegion bar, byte[] labels, byte[] ink, int w, int h, float gap) {
        if (end < from + 2) return null;
        var low = notes.get(ids.get(from));
        int next = from + 1;
        while (next < end && notes.get(ids.get(next)).staffStep() != low.staffStep() - 1) next++;
        if (next == end) return null;
        var fragment = notes.get(ids.get(next));
        var right = notes.get(ids.get(end));
        if (low.staffStep() != fragment.staffStep() + 1 || low.stemDirection() > 0
                || fragment.stemDirection() != 0 || fragment.beamCount() == 0
                || low.writtenAccidental() != fragment.writtenAccidental()
                || low.clefBottomDiatonic() != right.clefBottomDiatonic()) return null;
        float unit = (bar.right() - bar.left()) * w;
        float x = bar.left() * w + unit * (low.positionInMeasure() + fragment.positionInMeasure()) * .5f;
        float y = low.pageY() * h;
        if (x < 3 * gap || x + 3 * gap >= w || y < 6 * gap || y + 4 * gap >= h) return null;
        // Unrelated attacks must veto the repair. Only a faint, stemless
        // fragment below a held head can belong to the pedal lettering.
        for (int i = from + 1; i < end; i++) {
            if (i == next) continue;
            var n = notes.get(ids.get(i));
            float nx = bar.left() * w + unit * n.positionInMeasure(), ny = n.pageY() * h;
            if (Math.abs(nx - x) > 2.2f * gap || ny < y + 2.5f * gap || ny + gap >= h
                    || n.stemDirection() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || aperture(ink, w, nx, ny, gap) >= gap * gap * .02) return null;
            int total = 0, black = 0;
            for (int row = Math.round(ny - gap * .38f); row <= ny + gap * .38f; row++)
                for (int col = Math.round(nx - gap * .5f); col <= nx + gap * .5f; col++) {
                    if ((ink[row * w + col] & 255) < 145) black++;
                    total++;
                }
            if (black > total * .68) return null;
        }
        float bestY = y;
        for (float cy = y - gap / 4; cy <= y + gap / 4; cy += 1) {
            if (aperture(ink, w, x, cy, gap) > aperture(ink, w, x, bestY, gap)) bestY = cy;
        }
        y = bestY;
        float rx = bar.left() * w + unit * right.positionInMeasure();
        float ry = right.pageY() * h;
        if (x < 3 * gap || rx + 2 * gap >= w || y < 6 * gap || y + 3 * gap >= h
                || Math.abs(fragment.pageY() * h - y) > gap * .8 || rx - x < 4 * gap || rx - x > 9 * gap) return null;
        var mark = FloatingTremoloStrokes.find(labels, ink, w, h, Math.round(x - gap), Math.round(rx + gap),
                Math.round(y - 5 * gap), Math.round(y), gap);
        if (mark == null || mark.left() < x + .7 * gap || mark.right() > rx + .5 * gap) return null;
        int best = 0, step = 0;
        for (int k = 3; k <= 8; k++) {
            int evidence = aperture(ink, w, x, y - k * gap / 2, gap);
            if (evidence > best) { best = evidence; step = k; }
        }
        int offset = Math.round((y - ry) * 2 / gap);
        if (best < .05 * gap * gap || offset <= 0 || offset >= step || Math.abs(low.staffStep() + offset - right.staffStep()) > 1
                || aperture(ink, w, x, y, gap) < .035 * gap * gap
                || aperture(ink, w, rx, y - offset * gap / 2, gap) < .03 * gap * gap) return null;
        float top = y - step * gap / 2;
        float rightY = y - offset * gap / 2;
        if (DottedOpenChordInk.stem(ink, w, h, x, top - gap * 1.3f, top, gap, 1) < 0
                || DottedOpenChordInk.stem(ink, w, h, rx, rightY - gap * 1.3f, rightY, gap, 1) < 0
                || DottedOpenChordInk.stem(ink, w, h, x, y, y + gap * 2, gap, -1) < 0
                && DottedOpenChordInk.stem(ink, w, h, x, y, y + gap * 2, gap, 1) < 0) return null;
        return new Duo(ids.get(from), ids.get(end), low.staffStep() + step, low.staffStep() + offset,
                x, y - step * gap / 2, mark);
    }

    private static int aperture(byte[] ink, int width, float x, float y, float gap) {
        int hits = 0, flank = Math.round(.56f * gap);
        for (int row = Math.round(y - .28f * gap); row <= y + .28 * gap; row++)
            for (int col = Math.round(x - .36f * gap); col <= x + .36 * gap; col++) {
                int p = row * width + col;
                if ((ink[p] & 255) >= 155 && (ink[p - flank] & 255) < 145 && (ink[p + flank] & 255) < 145) hits++;
            }
        return hits;
    }
}
