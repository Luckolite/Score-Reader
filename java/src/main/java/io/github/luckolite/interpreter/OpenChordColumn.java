// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover a half-note chord when long rules have merged the lower counters. */
final class OpenChordColumn {
    private OpenChordColumn() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || w < 1 || h < 1 || gray == null || gray.length != (long) w * h
                || score.meterChanges().isEmpty() || score.notes().size() > 1024) return score;
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.beamCount() == 0 || n.stemDirection() != 0) continue;
            int bar = n.measureIndex();
            if (bar < 0 || bar >= score.measures().size()) continue;
            ScoreMeterChange meter = null;
            for (var m : score.meterChanges()) if (m.measureIndex() <= bar) meter = m;
            if (meter == null || meter.quarterBeats() != 2 || bar == 0 && score.openingPickup()) continue;
            var result = resolve(score, n, gray, w, h, staffs.get(n.staffIndex()));
            if (result != null) return result;
        }
        return score;
    }

    private static ScorePageInterpretation resolve(ScorePageInterpretation score, ScoreNoteEvent anchor,
            byte[] g, int w, int h, PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        if (!(gap >= 12 && gap <= 32) || staff.index() != anchor.staffIndex()) return null;
        var bar = score.measures().get(anchor.measureIndex());
        float span = (bar.right() - bar.left()) * w;
        for (var rest : score.rests()) if (rest.staffIndex() == anchor.staffIndex()
                && rest.measureIndex() == anchor.measureIndex()) return null;
        var row = new ArrayList<ScoreNoteEvent>();
        float center = 0;
        int shifted = 0;
        for (var n : score.notes()) {
            if (n.staffIndex() != anchor.staffIndex() || n.measureIndex() != anchor.measureIndex()) continue;
            if (Math.abs(n.positionInMeasure() - anchor.positionInMeasure()) * span > .6f * gap
                    || n.staffCount() != 2 || n.stemDirection() < 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.crossStaffBeam() || n.articulations() != 0 || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.clefBottomDiatonic() != anchor.clefBottomDiatonic() || ScoreNoteTiming.grace(n)) return null;
            if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.harmonicSemitones() != 0
                    || n.openStringTouch() != null || n.compactOpening()) return null;
            // A shared stem cannot move one inner note independently by octaves.
            if (n.octaveShift() != 0 && ++shifted > 1) return null;
            row.add(n);
            center += n.positionInMeasure();
        }
        if (row.size() < 3 || row.size() > 6) return null;
        center /= row.size();
        int x = Math.round(bar.left() * w + center * span);
        if (x < gap || x + 2 * gap >= w) return null;
        var rules = PrintedDirectionStaff.printedRules(g, w, h, x, staff.bottom(), gap);
        if (rules == null) return null;
        float bottom = rules[0];
        gap = rules[1];
        if (!(gap >= 12 && gap <= 32 && bottom >= 7 * gap && bottom + 4 * gap < h)
                || x < 2 * gap || x + 2 * gap >= w) return null;
        row.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::pageY));
        int start = Math.round(row.get(0).pageY() * h), end = Math.round(row.get(row.size()-1).pageY() * h);
        if (start < 2 * gap || end >= h || end - start < gap) return null;
        int shaft = -1;
        for (int dx = Math.round(.4f * gap); dx < gap; dx++) {
            int miss = 0;
            for (int y = start - Math.round(1.7f * gap); y <= end - gap; y++)
                if ((g[y*w + x + dx] & 255) > 155) miss++;
            if (miss < .12f * gap) { shaft = x + dx; break; }
        }
        if (shaft < 0) return null;
        x = shaft - Math.round(.62f * gap);
        var steps = new ArrayList<Integer>();
        for (int step = 8; step >= -6; step--) {
            int y = Math.round(bottom - step * gap * .5f);
            if (open(g, w, x, y, gap)) steps.add(step);
        }

        if (steps.size() != row.size() + 1) return null;
        int highest = Math.round(bottom - steps.get(0) * gap * .5f);
        if (highest < 1.5f * gap || start - highest < .85f * gap || start - highest > 2 * gap) return null;
        for (int y = highest - Math.round(gap); y < highest; y++)
            if ((g[y * w + shaft] & 255) >= 170) return null;
        for (int i = 1; i < steps.size(); i++) {
            if (steps.get(i - 1) - steps.get(i) < 2
                    || Math.abs(bottom - steps.get(i) * gap * .5f - row.get(i - 1).pageY() * h) > .5f * gap) return null;
        }
        var out = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var changed = new java.util.HashSet<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            int rank = row.indexOf(n);
            if (rank < 0) {
                out.add(n);
                owners.add(i);
                continue;
            }
            changed.add(i);
            for (int j = rank == 0 ? 0 : rank + 1; j <= rank + 1; j++) {
                int step = steps.get(j);
                out.add(new ScoreNoteEvent(n.measureIndex(), center, step, n.staffIndex(), 2,
                        (bottom - step * gap * .5f) / h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                        .withStemDirection(1).withClef(n.clefBottomDiatonic()));
                owners.add(j == 0 ? -1 : i);
            }
        }
        return score.withNotes(out, owners).withClockContextSource(score.clockContextSource()
                .withoutNoteObservations(changed).afterNoteInsertions(owners));
    }

    private static boolean open(byte[] g, int w, int x, int y, float gap) {
        for (int sign = -1; sign <= 1; sign += 2) {
            int edge = (y + sign * Math.round(.46f * gap)) * w + x;
            if ((g[edge + sign * Math.round(.12f * gap)] & 255) >= 170) return false;
            int light = 0, ink = 0;
            for (int i = 1; i <= 7; i++) for (int j = 2; j <= 8; j++) {
                int at = (y + sign * Math.round(j * .05f * gap)) * w;
                if ((g[at + x - sign * Math.round(i * .05f * gap)] & 255) > 170) light++;
                if ((g[at + x + sign * Math.round(i * .05f * gap)] & 255) < 170) ink++;
            }
            if (light < 6 || ink < 40) return false;
        }
        return true;
    }
}
