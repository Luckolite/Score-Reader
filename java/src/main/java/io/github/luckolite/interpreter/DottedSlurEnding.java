// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** A slur ending on a dotted quarter can mimic both a beam and a harmonic touch. */
final class DottedSlurEnding {
    private DottedSlurEnding() {}

    private record Lane(int measure, int staff, int count) {}

    static List<ScoreNoteEvent> recover(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] ink, int width, int height) {
        if (ink == null || width < 1 || height < 1 || (long) width * height != ink.length
                || notes.size() < 4 || staffs.isEmpty()) return notes;
        var lanes = new HashMap<Lane, List<Integer>>();
        for (var n : notes)
            if (n.beamCount() == 1 && n.augmentationDots() == 1 && n.stemDirection() > 0)
                lanes.putIfAbsent(new Lane(n.measureIndex(), n.staffIndex(), n.staffCount()), new ArrayList<>());
        if (lanes.isEmpty()) return notes;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.stemDirection() < 0) continue;
            var row = lanes.get(new Lane(n.measureIndex(), n.staffIndex(), n.staffCount()));
            if (row != null) row.add(i);
        }
        ArrayList<ScoreNoteEvent> result = null;
        for (var row : lanes.values()) {
            if (row.size() != 4) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a = notes.get(row.get(0));
            var b = notes.get(row.get(1));
            var c = notes.get(row.get(2));
            var d = notes.get(row.get(3));
            if (!plain(a, 1, 0) || !plain(b, 2, 0) || !plain(c, 1, 0) || !plain(d, 1, 1)
                    || a.measureIndex() < 0 || a.measureIndex() >= measures.size()
                    || (a.staffStep() & 1) != 0 || (d.staffStep() & 1) != 0) continue;
            float shortSpace = c.positionInMeasure() - b.positionInMeasure();
            if (shortSpace <= 0 || b.positionInMeasure() - a.positionInMeasure() < 1.4f * shortSpace
                    || d.positionInMeasure() - c.positionInMeasure() < shortSpace
                    || d.positionInMeasure() < .42f || d.positionInMeasure() > .67f) continue;
            var bar = measures.get(a.measureIndex());
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != a.staffIndex() || staff.count() != a.staffCount()
                        || gap < 9 || gap > 40 || !aligned(staff, a, height) || !aligned(staff, d, height))
                    continue;
                float span = (bar.right() - bar.left()) * width;
                float x = bar.left() * width + span * a.positionInMeasure();
                float end = bar.left() * width + span * d.positionInMeasure();
                if (!dot(ink, width, height, x, a.pageY() * height, gap)
                        || !dot(ink, width, height, end, d.pageY() * height, gap)
                        || !bareStem(ink, width, height, end, d.pageY() * height, gap)) continue;
                if (result == null) result = new ArrayList<>(notes);
                result.set(row.get(0), a.withBeamDotsAndStem(1, 1, 1));
                result.set(row.get(3), d.withBeamDotsAndStem(0, 1, 1, 1));
                break;
            }
        }
        return result == null ? notes : List.copyOf(result);
    }

    private static boolean plain(ScoreNoteEvent n, int beams, int dots) {
        return n.beamCount() == beams && n.augmentationDots() == dots && n.stemDirection() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.unbeamedDurationBeats() == 0
                && n.octaveShift() == 0 && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static boolean aligned(PlayingTechniqueDetector.Staff staff, ScoreNoteEvent n, int height) {
        return Math.abs(staff.bottom() - n.staffStep() * .5f * staff.gap() - n.pageY() * height)
                < .40f * staff.gap();
    }

    // Exclude the upper rail. In small scans its ink can merge with the top of the dot.
    private static boolean dot(byte[] ink, int w, int h, float x, float y, float gap) {
        int left = Math.round(x + .82f * gap), right = Math.round(x + 2f * gap);
        int top = Math.round(y - .76f * gap), bottom = Math.round(y - .20f * gap);
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        int l = right, r = left, t = bottom, b = top, count = 0;
        for (int j = top; j <= bottom; j++) {
            for (int i = left; i <= right; i++) {
                if ((ink[j * w + i] & 255) >= 145) continue;
                l = Math.min(l, i);
                r = Math.max(r, i);
                t = Math.min(t, j);
                b = Math.max(b, j);
                count++;
            }
        }
        return l > left && r < right && b < bottom && count > .07f * gap * gap
                && r - l < .61f * gap && b - t < .59f * gap
                && count > .55f * (r - l + 1) * (b - t + 1);
    }

    private static boolean bareStem(byte[] ink, int w, int h, float x, float y, float gap) {
        int left = Math.round(x - .5f * gap), right = Math.round(x + 1.6f * gap);
        int top = Math.round(y - 3.72f * gap), bottom = Math.round(y - 2.2f * gap);
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        int longest = 0;
        for (int i = left; i <= right; i++) {
            int count = 0;
            for (int j = top; j <= bottom; j++)
                if ((ink[j * w + i] & 255) < 145) count++;
            if (i < x + .26f * gap || i > x + .79f * gap) {
                if (count > .18f * gap) return false;
            } else longest = Math.max(longest, count);
        }
        return longest > .8f * gap;
    }
}
