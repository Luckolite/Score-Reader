// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Validate a printed treble clef above the bass in a three-staff system. */
final class InteriorTrebleClef {
    private InteriorTrebleClef() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() == 2) return returns(score, labels, gray, w, h, staffs.get(1));
        if (staffs.size() != 3 || score.measures().isEmpty() || gray == null || labels == null
                || gray.length != (long) w * h || labels.length != gray.length) return score;
        var staff = staffs.get(1);
        float gap = staff.gap();
        if (staff.index() != 1 || staff.count() != 3 || !(gap >= 8 && gap <= 40)) return score;
        int middle = 0;
        for (var n : score.notes()) {
            if (n.staffCount() != 3) return score;
            if (n.staffIndex() != 1) continue;
            if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.octaveShift() != 0) return score;
            middle++;
        }
        if (middle < 2) return score;
        float left = score.measures().get(0).left() * w;
        int start = Math.max(0, Math.round(left - 4 * gap));
        int end = Math.min(w, start + Math.round(4 * gap));
        if (!treble(labels, gray, w, h, start, end, staff.top(), gap)) return score;
        var changed = new ArrayList<>(score.notes());
        var owners = new ArrayList<Integer>(changed.size());
        for (int i = 0; i < changed.size(); i++) {
            var n = changed.get(i);
            if (n.staffIndex() == 1) changed.set(i, n.withClef(ScoreNoteEvent.CLEF_TREBLE));
            owners.add(i);
        }
        return score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
    }

    // Follow the long upper loop into the lower, left-sweeping bowl and tail.
    // Retain only foreground also identified as clef or key ink.
    private static boolean treble(byte[] labels, byte[] gray, int w, int h,
            int start, int end, float top, float gap) {
        if (start >= end || top < 2 * gap || top + 5 * gap >= h) return false;
        var center = new float[7];
        for (int band = 0; band < 7; band++) {
            int from = Math.round(top + (band - 2) * gap), to = Math.round(top + (band - 1) * gap);
            int count = 0, sum = 0;
            for (int y = from; y < to; y++)
                for (int x = start; x < end; x++) {
                    int i = y * w + x;
                    if (labels[i] != OmrMeasurePostProcessor.CLEF_OR_KEY || (gray[i] & 255) >= 180) continue;
                    count++;
                    sum += x - start;
                }
            if (count < (band == 1 ? .05f : .12f) * gap * gap || count > 2.2f * gap * gap) return false;
            center[band] = sum / (gap * count);
        }
        return center[0] > center[3] + .4f && center[1] > center[3] + .35f
                && center[5] > center[3] && center[6] < center[0];
    }
    // An inline G clef between the first two attacks can repeat after a return
    // to bass at the preceding barline. Require a recognized octave transition,
    // a matching printed G and the separate F curl on each return.
    private record Octave(int first, int second, int measure, int center) {}

    static ScorePageInterpretation returns(ScorePageInterpretation score, byte[] labels, byte[] gray,
            int w, int h, PlayingTechniqueDetector.Staff staff) {
        float g = staff.gap();
        if (score.measures().size() < 2 || score.measures().size() > 64 || !(g >= 10 && g <= 32)
                || staff.index() != 1 || staff.count() != 2 || labels == null || gray == null
                || gray.length != (long) w * h || labels.length != gray.length
                || staff.top() < 2 * g || staff.bottom() + 2 * g >= h) return score;
        var notes = score.notes();
        var groups = new ArrayList<Octave>();
        Octave anchor = null;
        int prior = -1;
        for (int i = 0; i + 2 < notes.size(); i++) {
            var a = notes.get(i);
            int m = a.measureIndex();
            if (a.staffIndex() != 1 || a.staffCount() != 2 || m <= prior || m >= score.measures().size()) continue;
            prior = m;
            var bar = score.measures().get(m);
            float span = w * (bar.right() - bar.left());
            if (a.positionInMeasure() > .35f || a.beamCount() != 0) continue;
            int b = i + 1;
            while (b < notes.size() && notes.get(b).staffIndex() != 1) b++;
            int c = b + 1;
            while (c < notes.size() && notes.get(c).staffIndex() != 1) c++;
            if (c >= notes.size()) continue;
            var z = notes.get(b);
            var t = notes.get(c);
            if (z.measureIndex() != m || t.measureIndex() != m || z.beamCount() != 0
                    || z.clefBottomDiatonic() != a.clefBottomDiatonic() || t.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                    || Math.abs(Math.abs(a.pageY() - z.pageY()) * h - 3.5f * g) > .32f * g
                    || Math.abs(a.positionInMeasure() - z.positionInMeasure()) * span > .4f * g) continue;
            float separation = (t.positionInMeasure() - z.positionInMeasure()) * span;
            if (separation < g * 3 || separation > g * 6) continue;
            int center = Math.round(bar.left() * w + z.positionInMeasure() * span + separation * .5f);
            var group = new Octave(i, b, m, center);
            if (a.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS) anchor = group;
            else if (m > 0 && Math.abs(a.staffStep()-z.staffStep()) == 7 && a.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE) groups.add(group);
        }
        if (anchor == null || groups.isEmpty()) return score;
        var changes = new java.util.BitSet();
        var removed = new java.util.BitSet();
        var clock = score.clockContextSource();
        for (var pair : groups) {
            int m = pair.measure();
            var prev = score.measures().get(m - 1);
            var bar = score.measures().get(m);
            if (Math.abs(prev.right() - bar.left()) * w > 2 * g || pair.measure() < anchor.measure()
                    || clock.ownsNote(pair.first()) || clock.ownsNote(pair.second())
                    || !sameTreble(labels, gray, w, anchor.center(), pair.center(),
                            Math.round(staff.bottom() - 2 * g), g)) continue;
            int center = bassCurl(gray, w, Math.round((prev.right() + bar.left()) * .5f * w), Math.round(staff.top() + 1.4f * g), g);
            if (center < 0) continue;
            changes.set(pair.first());
            changes.set(pair.second());
            for (int j = pair.first() - 1; j >= 0; j--) {
                var n = notes.get(j);
                if (n.measureIndex() < m - 1) break;
                if (n.staffIndex() != 1 || n.measureIndex() != m - 1 || clock.ownsNote(j)) continue;
                float x = w * (prev.left() + n.positionInMeasure() * (prev.right() - prev.left()));
                if (Math.abs(x - center) < .9f * g && n.staffStep() >= 2 && n.staffStep() <= 8
                        && n.stemDirection() == 0 && !n.tiedFromPrevious()) removed.set(j);
            }
        }
        if (changes.isEmpty()) return score;
        // After repeated returns to bass, the final courtesy clef can straddle the barline.
        // Require the same bulb and descending tail, and two unowned stemless fragments.
        int last = score.measures().size() - 1;
        var end = score.measures().get(last);
        int center = bassCurl(gray, w, Math.round(end.right() * w), Math.round(staff.top() + 1.4f * g), g);
        if (center > 0) {
            int first = -1, second = -1;
            for (int j = notes.size() - 1; j >= 0; j--) {
                var n = notes.get(j);
                if (n.measureIndex() != last) break;
                if (n.staffIndex() != 1) continue;
                float x = w * (end.left() + n.positionInMeasure() * (end.right() - end.left()));
                if (Math.abs(x - center) > .65f * g || n.stemDirection() != 0 || n.tiedFromPrevious()
                        || n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE || clock.ownsNote(j)
                        || n.beamCount() != 0 || n.staffStep() < 5 || n.staffStep() > 8) break;
                if (second < 0) second = j;
                else {
                    first = j;
                    break;
                }
            }
            if (first >= 0 && Math.abs(notes.get(first).staffStep() - notes.get(second).staffStep()) == 1) {
                removed.set(first);
                removed.set(second);
            }
        }
        var edited = new ArrayList<ScoreNoteEvent>(notes.size());
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) {
            if (removed.get(i)) continue;
            var n = notes.get(i);
            edited.add(changes.get(i) ? n.withClef(ScoreNoteEvent.CLEF_BASS) : n);
            owners.add(i);
        }
        return score.withNotes(edited, owners).withClockContextSource(clock.withoutUnownedNotes(removed));
    }

    static boolean sameTreble(byte[] labels, byte[] ink, int w, int anchor, int candidate, int y, float g) {
        if (y < 3.5f * g || y + 3.5f * g >= ink.length / w) return false;
        if (anchor < g || anchor >= w - g || candidate < 1.6f * g || candidate >= w - 1.6f * g) return false;
        int stride = Math.max(1, Math.round(g * .1f));
        for (int dx = -5; dx <= 5; dx++)
            for (int dy = -2; dy <= 2; dy++) {
                int overlap = 0, equal = 0, known = 0, repeat = 0;
                for (int row = -15; row <= 15; row++)
                    for (int col = -4; col <= 4; col++) {
                        int k = Math.round(y + row * .2f * g) * w + Math.round(col * .2f * g);
                        int a = k + anchor, b = k + candidate + (dy * w + dx) * stride;
                        boolean left = (ink[a] & 255) < 165, right = (ink[b] & 255) < 165;
                        if (left == right) equal++;
                        if (left && right) overlap++;
                        if (labels[a] == OmrMeasurePostProcessor.CLEF_OR_KEY) known++;
                        if (labels[b] == OmrMeasurePostProcessor.CLEF_OR_KEY) repeat++;
                    }
                if (equal >= 210 && overlap >= 85 && known >= 28 && repeat >= 20) return true;
            }
        return false;
    }

    // The bulb has clear paper on both sides, between the two edges of the bowl.
    // Below it, the tail sweeps from right to left across two successive spaces.
    static int bassCurl(byte[] ink, int w, int right, int y, float g) {
        for (int x = right + Math.round(.4f * g); x >= right - 2f * g; x--) {
            if (x <= 1.2f * g || x + 1.2f * g >= w) continue;
            int bowl = 0, tail = 0;
            for (int d = -3; d <= 3; d++) {
                int k = (y + d) * w + x;
                if ((ink[k - Math.round(g)] & 255) < 165
                        && (ink[k - Math.round(g * .48f)] & 255) >= 165
                        && (ink[k] & 255) < 165 && (ink[k + Math.round(g * .45f)] & 255) >= 165
                        && (ink[k + Math.round(g)] & 255) < 165) bowl++;
                int first = k + w * Math.round(g), second = k + w * Math.round(1.9f * g);
                if ((ink[first + Math.round(.65f * g)] & 255) < 165
                        && (ink[first - Math.round(.35f * g)] & 255) >= 165
                        && (ink[second - Math.round(.28f * g)] & 255) < 165
                        && (ink[second + Math.round(.72f * g)] & 255) >= 165) tail++;
            }
            if (bowl >= 4 && tail >= 4) return x;
        }
        return -1;
    }

}
