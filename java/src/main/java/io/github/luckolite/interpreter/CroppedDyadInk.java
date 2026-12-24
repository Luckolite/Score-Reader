// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Dyads whose upper stem or flag is cut off at the top of the supplied image. */
final class CroppedDyadInk {
    private CroppedDyadInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange initial,
            byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.isEmpty() || gray == null || gray.length != (long) w * h) return score;
        var staff = staffs.get(0);
        float gap = staff.gap();
        if (!(gap >= 10 && gap <= 40 && staff.top() <= .5f * gap)) return score;
        var original = score.notes();
        // Only the first space below the top rail is partly clipped. Require
        // another recognized head there before completing any open chord.
        if (original.stream().noneMatch(n -> n.staffIndex() == 0 && n.staffStep() == 7
                && n.pageY() * h < gap && n.stemDirection() == 0 && n.beamCount() > 0)) return score;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < original.size(); i++) {
            var n = original.get(i);
            if (n.staffIndex() == 0)
                rows.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var added = new HashMap<Integer, ScoreNoteEvent>();
        var changed = new HashSet<Integer>();
        var notes = new ArrayList<>(original);
        for (var row : rows.entrySet()) {
            int bar = row.getKey();
            if (bar == 0 && score.openingPickup() || bar < 0 || bar >= score.measures().size()) continue;
            var region = score.measures().get(bar);
            if (region.top() * h > gap || region.cadenceQuarterBeats() != 0
                    || score.rests().stream().anyMatch(r -> r.staffIndex() == 0 && r.measureIndex() == bar)) continue;
            var meter = initial;
            for (var m : score.meterChanges()) if (m.measureIndex() <= bar) meter = m;
            if (meter == null || row.getValue().size() > 40) continue;
            var ids = row.getValue();
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            resolve(notes, ids, region, gap, staff.top(), gray, w, h, meter.quarterBeats(), added, changed);
        }
        if (added.isEmpty() && changed.isEmpty()) return score;
        var owners = new ArrayList<Integer>();
        var out = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) {
            out.add(notes.get(i));
            owners.add(i);
            if (added.containsKey(i)) {
                out.add(added.get(i));
                owners.add(-1);
            }
        }
        return score.withNotes(out, owners).withClockContextSource(
                score.clockContextSource().withoutNoteObservations(changed).afterNoteInsertions(owners));
    }

    private record Column(int lower, int upper, int x, boolean clipped, double duration) {}

    private static void resolve(List<ScoreNoteEvent> notes, List<Integer> ids, MeasureRegion bar, float gap,
            float top, byte[] gray, int w, int h, float beats, Map<Integer, ScoreNoteEvent> added,
            HashSet<Integer> changed) {
        var columns = new ArrayList<Column>();
        float scale = (bar.right() - bar.left()) * w;
        double span = 0;
        int recovered = -1;
        float upperY = top + .5f * gap;
        for (int i = 0; i < ids.size();) {
            int lower = ids.get(i++), upper = -1;
            var first = notes.get(lower);
            if (i < ids.size() && (notes.get(ids.get(i)).positionInMeasure() - first.positionInMeasure()) * scale < .5f * gap) {
                upper = ids.get(i++);
                if (notes.get(upper).staffStep() < first.staffStep()) {
                    int t = lower;
                    lower = upper;
                    upper = t;
                }
            }
            var low = notes.get(lower);
            int x = Math.round(bar.left() * w + low.positionInMeasure() * scale);
            if (unsafe(low) || low.stemDirection() == 0 || !columns.isEmpty()
                    && x - columns.get(columns.size() - 1).x < 1.5f * gap) return;
            double duration = ScoreNoteTiming.writtenDurationBeats(low);
            boolean cropped = false;
            if (upper < 0) {
                if (recovered >= 0 || low.stemDirection() != 1 || low.unbeamedDurationBeats() != 2
                        || low.beamCount() != 0 || low.staffStep() < 0 || low.staffStep() > 4
                        || !shaft(gray, w, h, x, upperY, low.pageY() * h, gap)
                        || !hollow(gray, w, h, x, Math.round(upperY), gap)) return;
                recovered = lower;
            } else {
                var high = notes.get(upper);
                if (unsafe(high) || low.staffCount() != high.staffCount() || high.staffStep() - low.staffStep() < 2) return;
                if (high.stemDirection() == 0 && high.pageY() * h < gap && high.staffStep() == 7
                        && low.stemDirection() == 1 && low.beamCount() <= 1 && high.beamCount() > 0 && high.beamCount() <= 2
                        && low.augmentationDots() == 0 && high.augmentationDots() == 0
                        && shaft(gray, w, h, x, high.pageY() * h, low.pageY() * h, gap)) {
                    if (duration != 1 && duration != .5) return;
                    cropped = true;
                    duration = 1;
                } else if (high.stemDirection() != low.stemDirection()
                        || ScoreNoteTiming.writtenDurationBeats(high) != duration) return;
            }
            columns.add(new Column(lower, upper, x, cropped, duration));
            span += duration;
        }
        // If two adjacent eighths are needed, require both printed advances
        // to be shorter than the next quarter, plus a unique fit to the bar.
        int split = -1;
        if (span == beats + 1) {
            for (int i = 0; i + 3 < columns.size(); i++) {
                var a = columns.get(i);
                var b = columns.get(i + 1);
                var c = columns.get(i + 2);
                var d = columns.get(i + 3);
                int left = b.x - a.x, right = c.x - b.x;
                if (!a.clipped || !b.clipped || c.duration != 1 || Math.abs(left - right) > .25 * left
                        || Math.max(left, right) > .86 * (d.x - c.x)) continue;
                if (split >= 0) return;
                split = i;
            }
            if (split < 0) return;
        } else if (span != beats) return;
        // A beam observed on a lower member must also fit the proposed split.
        for (int i = 0; i < columns.size(); i++) {
            var c = columns.get(i);
            if (c.clipped && notes.get(c.lower).beamCount() > 0
                    && (split < 0 || i < split || i > split + 1)) return;
        }
        if (recovered >= 0) {
            var n = notes.get(recovered);
            added.put(recovered, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), 7, 0,
                    n.staffCount(), upperY / h, false, n.augmentationDots(), 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                    .withStemDirection(1).withClef(n.clefBottomDiatonic()));
        }
        for (int i = 0; i < columns.size(); i++) {
            var c = columns.get(i);
            if (!c.clipped) continue;
            boolean eighth = split >= 0 && (i == split || i == split + 1);
            for (int j : new int[]{c.lower, c.upper}) {
                notes.set(j, notes.get(j).withBeamAndStem(eighth ? 1 : 0, 1, eighth ? 0 : 1));
                changed.add(j);
            }
        }
    }

    private static boolean unsafe(ScoreNoteEvent n) {
        return n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                || n.articulations() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0;
    }

    private static boolean shaft(byte[] g, int w, int h, int x, float top, float bottom, float gap) {
        int lo = Math.round(top), hi = Math.round(bottom - .25f * gap);
        if (x < gap || x + gap >= w || lo < 0 || hi >= h || hi - lo < gap) return false;
        for (int col = x + Math.round(.4f * gap); col <= x + .86f * gap; col++) {
            int ink = 0;
            for (int y = lo; y <= hi; y++) if ((g[y * w + col] & 255) < 180) ink++;
            if (ink >= .9f * (hi - lo + 1)) return true;
        }
        return false;
    }

    private static boolean hollow(byte[] g, int w, int h, int x, int y, float gap) {
        int r = Math.round(.27f * gap);
        if (y < r || y + r >= h) return false;
        int dx = Math.round(.34f * gap), dy = Math.round(.22f * gap);
        for (int d : new int[]{-1, 1}) {
            int mid = (y + d * dy) * w + x;
            if ((g[mid + d * dx] & 255) >= 160 || (g[mid - d * dx] & 255) < 185) return false;
        }
        int open = 0;
        for (int j = -r; j <= r; j++) {
            int mid = (y + j) * w + x - Math.round(j * .45f);
            int left = 0, right = 0;
            if ((g[mid] & 255) < 180) continue;
            for (int d = Math.round(.26f * gap); d <= .8f * gap; d++) {
                if ((g[mid - d] & 255) < 180) left++;
                if ((g[mid + d] & 255) < 180) right++;
            }
            if (left >= .12f * gap && right >= .12f * gap) open++;
        }
        return open >= .32f * gap;
    }
}
