// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Distinguish a quarter rest from a flagged note before a late entrance. */
final class RestBeforeEntrance {
    private RestBeforeEntrance() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange initial, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (gray == null || gray.length != (long) w * h || score.rests().isEmpty()) return score;
        ArrayList<ScoreNoteEvent> fixed = null;
        ArrayList<ScoreRestEvent> rests = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var entrance = finalSixteenth(score, n, initial, gray, w, h, staffs);
            if (entrance != null) {
                if (fixed == null) {
                    fixed = new ArrayList<>(notes);
                    rests = new ArrayList<>(score.rests());
                }
                fixed.set(i, n.withBeamCount(2).withLeadingRest(entrance.onset()));
                rests.add(entrance.rest());
                continue;
            }
            if (n.stemDirection() != 0 || (n.beamCount() != 1 && n.beamCount() != 2) || n.leadingRestBeats() <= 0
                    || n.followingRestBeats() <= 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.staffCount() != staffs.size()
                    || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap();
            float span = w * (bar.right() - bar.left());
            int x = Math.round(bar.left() * w + span * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            if (!hook(gray, w, h, x, y, gap)) continue;
            int next = -1;
            for (int j = 0; j < notes.size(); j++) {
                var other = notes.get(j);
                if (j == i || other.staffIndex() != n.staffIndex() || other.measureIndex() != n.measureIndex()) continue;
                if (next >= 0 || other.stemDirection() == 0 || other.positionInMeasure() <= n.positionInMeasure()
                        || other.positionInMeasure() < .7f || other.leadingRestBeats() != 0
                        || other.followingRestBeats() != 0 || other.tupletDivisor() != 1) {
                    next = -1;
                    break;
                }
                next = j;
            }
            if (next < 0) continue;
            var attack = notes.get(next);
            double before = 0, after = 0;
            for (var rest : score.rests()) {
                if (rest.measureIndex() != n.measureIndex() || rest.staffIndex() != n.staffIndex()) continue;
                if (rest.isFullMeasure() || rest.positionInMeasure() >= attack.positionInMeasure()
                        || Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * span < gap) {
                    before = -1;
                    break;
                }
                if (rest.positionInMeasure() < n.positionInMeasure()) before += rest.durationBeats();
                else after += rest.durationBeats();
            }
            if (before != n.leadingRestBeats() || after != n.followingRestBeats()) continue;
            float silence = (float) (before + 1 + after);
            if (n.measureIndex() == 0 && score.openingPickup()) continue;
            float length = initial == null ? 4 : initial.quarterBeats();
            for (var meter : score.meterChanges())
                if (meter.measureIndex() <= n.measureIndex()) length = meter.quarterBeats();
            if (silence + ScoreNoteTiming.writtenDurationBeats(attack) != length) continue;
            if (fixed == null) {
                fixed = new ArrayList<>(notes);
                rests = new ArrayList<>(score.rests());
            }
            fixed.set(i, null);
            fixed.set(next, attack.withLeadingRest(silence));
            rests.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(), n.pageY(), gap * 2 / h,
                    n.staffIndex(), n.staffCount(), 1));
        }
        if (fixed == null) return score;
        var keep = new ArrayList<Integer>();
        for (int i = 0; i < fixed.size(); i++) if (fixed.get(i) != null) keep.add(i);
        fixed.removeIf(java.util.Objects::isNull);
        // The existing rest indices own clock observations. Append new rests.
        return score.withNotes(fixed, keep).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withRestCount(rests.size()));
    }

    private record Entrance(ScoreRestEvent rest, float onset) {}

    // A cropped upstem may show just one hook. Its preceding sixteenth rest
    // and an uninterrupted eighth-note line can still close the last beat.
    private static Entrance finalSixteenth(ScorePageInterpretation score, ScoreNoteEvent n,
            ScoreMeterChange initial, byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (n.positionInMeasure() < .8 || n.beamCount() != 1 || n.stemDirection() != 1
                || n.leadingRestBeats() < .5 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                || n.boundaryTies() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                || n.augmentationDots() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                || n.staffIndex() != 0 || n.staffCount() < 2 || n.staffCount() != staffs.size()
                || n.measureIndex() == 0 && score.openingPickup()) return null;
        int bar = n.measureIndex();
        if (bar < 0 || bar >= score.measures().size()) return null;
        var region = score.measures().get(bar);
        if (region.cadenceQuarterBeats() != 0) return null;
        var meter = initial;
        for (var change : score.meterChanges()) if (change.measureIndex() <= bar) meter = change;
        if (meter == null || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6)
            return null;
        var line = new ArrayList<ScoreNoteEvent>();
        for (var other : score.notes()) {
            if (other.staffIndex() == 0 && other != n && (other.measureIndex() == bar
                    || other.measureIndex() == bar + 1 && other.tiedFromPrevious())) return null;
            if (other.measureIndex() != bar || other.staffIndex() != 1) continue;
            if (other.staffCount() != n.staffCount() || other.beamCount() != 1 || other.augmentationDots() != 0
                    || other.tupletDivisor() != 1 || other.crossStaffBeam() || ScoreNoteTiming.grace(other)
                    || other.leadingRestBeats() != 0 || other.followingRestBeats() != 0) return null;
            line.add(other);
        }
        int last = meter.numerator() * 2 - 1;
        if (line.size() != last + 1) return null;
        line.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float start = line.get(0).positionInMeasure(), end = line.get(last).positionInMeasure();
        float step = (end - start) / last;
        if (step < .7f / line.size() || step > 1.1f / line.size()
                || Math.abs(n.positionInMeasure() - end - step * .5f) > .17f * step) return null;
        for (int i = 1; i < last; i++)
            if (Math.abs(line.get(i).positionInMeasure() - start - step * i) > step * .12) return null;
        // An earlier quarter rest can already contribute to the recorded
        // silence. Count it only once and only at a whole-beat onset in the
        // independently spaced accompaniment.
        boolean anchor = false;
        int quarters = 0;
        for (var r : score.rests()) {
            if (r.measureIndex() != bar || r.staffIndex() != 0) continue;
            if (r.durationBeats() == 1 && !r.isFullMeasure()) {
                int beat = Math.round((r.positionInMeasure()-start)/(2*step));
                if (beat < 0 || beat >= meter.numerator()-1 || (quarters & (1 << beat)) != 0
                        || Math.abs(r.positionInMeasure()-start-2*beat*step) > step*.12) return null;
                quarters |= 1 << beat;
            } else {
                if (anchor || r.durationBeats() != .5 || Math.abs(r.positionInMeasure()-end+step) > step*.12)
                    return null;
                anchor = true;
            }
        }
        if (n.leadingRestBeats() != .5 + Integer.bitCount(quarters)) return null;
        float gap = staffs.get(0).gap();
        float x = w * (region.left() + (region.right() - region.left()) * end);
        float y = n.pageY() * h + (n.staffStep() - 4) * gap * .5f;
        if (!anchor || n.pageY() * h > 3.4f * gap || !shortRest(gray, w, h, x, y, gap)) return null;
        var rest = new ScoreRestEvent(bar, end, (y + .5f * gap) / h, 3 * gap / h, 0, n.staffCount(), .25);
        return new Entrance(rest, meter.numerator() - .25f);
    }

    // Test the two broad lobes and the thin descending tail between the staff rules.
    private static boolean shortRest(byte[] gray, int w, int h, float x, float y, float gap) {
        if (!(gap >= 10 && gap <= 40 && x >= 2 * gap && x < w - 2 * gap
                && y >= gap && y < h - 2 * gap)) return false;
        float[] centers = new float[3];
        int radius = Math.round(gap * 1.25f);
        for (int i = 0; i < 3; i++) {
            int hits = 0;
            for (int row = Math.round(y + (i - .7f) * gap); row <= y + (i - .3f) * gap; row++) {
                int count = 0, sum = 0;
                for (int d = -radius; d <= radius; d++) {
                    if ((gray[row * w + Math.round(x) + d] & 255) >= 160) continue;
                    count++;
                    sum += d;
                }
                if (i < 2 ? count < .76f * gap || count > 1.45f * gap : count < .10f * gap || count > .42f * gap)
                    continue;
                centers[i] += sum / (gap * count);
                hits++;
            }
            if (hits < gap * .24f) return false;
            centers[i] /= hits;
        }
        float shift = centers[0] - centers[1];
        return Math.abs(centers[0]) < .35 && shift > .1 && shift < .45
                && centers[2] > centers[1] && centers[2] - centers[1] < .55f;
    }


    // The two lobes are joined by a narrow diagonal. A vertical shaft or
    // continuous filled body is not sufficient.
    private static boolean hook(byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 10 && gap <= 40) || x < gap || x + gap >= w || y < gap || y + 2 * gap >= h) return false;
        int narrow = 0, broad = 0;
        float first = 0, last = 0;
        for (int i = Math.round(gap * .3f); i <= Math.round(gap * 1.3f); i++) {
            int count = 0, sum = 0;
            for (int j = -Math.round(.85f * gap); j <= .35f * gap; j++) {
                if ((g[(y + i) * w + x + j] & 255) >= 175) continue;
                count++;
                sum += j;
            }
            if (count == 0) return false;
            float center = sum / (count * gap);
            if (i < .94f * gap && count <= .3f * gap && center < -.07f && center > -.6f) {
                if (narrow == 0) first = center;
                last = center;
                narrow++;
            }
            if (i >= gap && count >= .48f * gap && center < -.2f) broad++;
        }
        return narrow >= .32f * gap && broad >= .14f * gap && last - first > .1f;
    }
}
