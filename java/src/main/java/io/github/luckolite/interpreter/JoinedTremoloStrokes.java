// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Two parallel strokes joining the shafts of a pair of printed half notes. */
final class JoinedTremoloStrokes {
    private JoinedTremoloStrokes() {}

    // Only a complete voice can override the spatial clock. The caller checks the meter.
    record Pulse(double onset, double span) {}

    static java.util.Map<ScoreNoteEvent, Pulse> pulses(java.util.List<ScoreNoteEvent> notes,
            ScoreTremoloSource source, java.util.Map<ScoreNoteEvent, Double> advances) {
        if (advances.isEmpty()) return java.util.Map.of();
        var pulses = new java.util.IdentityHashMap<ScoreNoteEvent, Pulse>();
        for (var pair : source.performanceResolution().resolved()) {
            var a = notes.get(pair.first().get(0));
            var b = notes.get(pair.second().get(0));
            if (!joined(pair.source(), a, b)
                    && !(pair.source().strokes() == 3 && pair.source().first().size() == 1
                    && pair.source().second().size() == 1 && endpoint(a) && endpoint(b)
                    && pair.source().clockPolicy() == ScoreTremoloSource.ClockPolicy.SHARED_DURATION
                    && a.stemDirection() == b.stemDirection())) continue;
            for (int dir : new int[] {a.stemDirection(), -a.stemDirection()}) {
                var lane = new java.util.ArrayList<ScoreNoteEvent>();
                for (var n : notes) {
                    if (n.staffIndex() != a.staffIndex() || n.staffCount() != a.staffCount()
                            || n.measureIndex() != a.measureIndex()) continue;
                    if (!regular(n)) {
                        lane.clear();
                        break;
                    }
                    if (n.stemDirection() == dir) lane.add(n);
                }
                if (!lane.isEmpty()) place(lane, advances, pulses);
            }
        }
        return pulses;
    }

    private static void place(java.util.ArrayList<ScoreNoteEvent> lane,
            java.util.Map<ScoreNoteEvent, Double> advances, java.util.Map<ScoreNoteEvent, Pulse> pulses) {
        lane.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        double[] starts = new double[lane.size()];
        float x = -1;
        double span = 0, duration = 0;
        for (int i = 0; i < lane.size(); i++) {
            var n = lane.get(i);
            double beats = advances.getOrDefault(n, ScoreNoteTiming.writtenDurationBeats(n));
            if (!Double.isFinite(beats) || beats <= 0) return;
            if (n.positionInMeasure() - x > .018f) {
                span += duration;
                duration = beats;
                x = n.positionInMeasure();
            } else if (beats != duration) return;
            starts[i] = span;
        }
        span += duration;
        for (int i = 0; i < lane.size(); i++) pulses.put(lane.get(i), new Pulse(starts[i], span));
    }

    static boolean joined(ScoreTremoloSource.Pair pair, ScoreNoteEvent a, ScoreNoteEvent b) {
        return pair.clockPolicy() == ScoreTremoloSource.ClockPolicy.SHARED_DURATION
                && pair.strokes() == 2 && pair.first().size() == 1 && pair.second().size() == 1
                && endpoint(a) && endpoint(b) && a.stemDirection() == b.stemDirection();
    }

    static boolean regular(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() != 0 && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    static boolean endpoint(ScoreNoteEvent n) {
        return regular(n)
                && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0 && n.augmentationDots() == 0
                && !n.tiedFromPrevious() && n.articulations() == 0;
    }

    static ScoreNoteEvent onStaff(ScoreNoteEvent n, ScoreNoteEvent owner, int step) {
        return new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), step, owner.staffIndex(),
                owner.staffCount(), n.pageY(), n.tiedFromPrevious(), n.augmentationDots(), n.beamCount(),
                n.writtenAccidental(), n.unbeamedDurationBeats(), n.tupletDivisor(), n.followingRestBeats(),
                n.articulations(), owner.clefBottomDiatonic(), n.crossStaffBeam(), n.leadingRestBeats(),
                n.compactOpening(), n.octaveShift(), n.boundaryTies(), n.tupletNormalNotes(),
                n.stemDirection(), n.kind(), n.visualSize(), n.harmonicSemitones(), n.openStringTouch());
    }

    static ScoreTremoloSource.Evidence detect(byte[] gray, byte[] raw, int w, int h, float gap,
            float x, float y, float rightX, float rightY, int stem) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) w * h
                || raw.length != gray.length || !(gap >= 9 && gap <= 36)
                || !(rightX - x >= gap * 2 && rightX - x <= gap * 5)
                || Math.abs(stem) != 1) return null;
        var a = PairedTremoloInk.stem(gray, w, h, x, y, gap, stem);
        var b = PairedTremoloInk.stem(gray, w, h, rightX, rightY, gap, stem);
        if (a == null || b == null
                || PairedTremoloInk.stem(raw, w, h, x, y, gap, stem) == null
                || PairedTremoloInk.stem(raw, w, h, rightX, rightY, gap, stem) == null
                || b.x() - a.x() < 2 * gap
                || Math.abs(a.endY() - b.endY()) > .48f * (b.x() - a.x())) return null;
        int margin = Math.round(.22f * gap);
        int top = Math.min(a.endY(), b.endY()) - (stem < 0 ? Math.round(1.8f * gap) : margin);
        int bottom = Math.max(a.endY(), b.endY()) + (stem > 0 ? Math.round(1.8f * gap) : margin);
        if (top < 0 || bottom >= h || !rails(gray, w, a, b, gap, stem, margin)
                || !rails(raw, w, a, b, gap, stem, margin)) return null;
        return new ScoreTremoloSource.Evidence(0, (float) a.x() / w, (float) top / h,
                (float) b.x() / w, (float) bottom / h);
    }

    private static boolean rails(byte[] pixels, int w, PairedTremoloInk.Stem a,
            PairedTremoloInk.Stem b, float gap, int step, int margin) {
        int span = b.x() - a.x(), total = span - 2 * margin + 1;
        int split = 0, joined = 0, sum = 0, low = Math.round(.39f * gap), high = Math.round(.85f * gap);
        for (int dx = margin; dx <= span - margin; dx++) {
            int y = a.endY() + Math.round((float) dx * (b.endY() - a.endY()) / span);
            int start = y * w + a.x() + dx;
            int i = -margin;
            while (i < margin && (pixels[start + step * i * w] & 255) >= 165) i++;
            if (i == margin) continue;
            int first = i;
            while (i <= 1.72f * gap && (pixels[start + step * i * w] & 255) < 165) i++;
            int end = i;
            while (i <= 1.72f * gap && (pixels[start + step * i * w] & 255) >= 165) i++;
            int second = i;
            while (i <= 1.72f * gap && (pixels[start + step * i * w] & 255) < 165) i++;
            if (end - first >= low && end - first <= high && second - end <= .32f * gap
                    && i - second >= low && i - second <= high) {
                split++;
                sum += end - first - (i - second);
            } else if (end - first >= gap && end - first <= 1.58f * gap) joined++;
        }
        return split >= .52f * total && split + joined >= .88f * total
                && Math.abs(sum) <= split * .16f * gap;
    }
}
