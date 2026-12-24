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
            if (a.staffCount() >= 3 && pair.source().strokes() == 2
                    && pair.first().size() == 1 && pair.second().size() == 1
                    && pair.source().clockPolicy() == ScoreTremoloSource.ClockPolicy.SHARED_DURATION) {
                if (pulses.containsKey(a)) continue;
                var lane = new java.util.ArrayList<ScoreNoteEvent>();
                for (var n : notes) {
                    if (n.staffIndex() != a.staffIndex() || n.staffCount() != a.staffCount() || n.measureIndex() != a.measureIndex()) continue;
                    if (!singleLine(n, lane.isEmpty() ? n : lane.get(0))) {
                        lane.clear();
                        break;
                    }
                    lane.add(n);
                }
                if (!lane.isEmpty()) {
                    place(lane, advances, pulses);
                    continue;
                }
            }
            if (!joined(pair.source(), a, b)) continue;
            for (int dir : new int[] {a.stemDirection(), -a.stemDirection()}) {
                var lane = new java.util.ArrayList<ScoreNoteEvent>();
                for (var n : notes) {
                    if (n.staffIndex() != a.staffIndex() || n.staffCount() != a.staffCount()
                            || n.measureIndex() != a.measureIndex()) continue;
                    if (!regular(n) && !(pair.source().strokes() == 3 && trailingTie(n, a))) {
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
        double span = lane.get(0).leadingRestBeats(), duration = 0;
        for (int i = 0; i < lane.size(); i++) {
            var n = lane.get(i);
            if (n.followingRestBeats() > 0 && i + 1 != lane.size()) return;
            double beats = advances.getOrDefault(n, ScoreNoteTiming.writtenDurationBeats(n));
            if (!Double.isFinite(beats) || beats <= 0) return;
            if (n.positionInMeasure() - x > .018f) {
                span += duration;
                duration = beats;
                x = n.positionInMeasure();
            } else if (beats != duration) return;
            starts[i] = span;
        }
        span += duration + lane.get(lane.size() - 1).followingRestBeats();
        for (int i = 0; i < lane.size(); i++) pulses.put(lane.get(i), new Pulse(starts[i], span));
    }

    // The usual binary stroke test cannot separate rails joined by scan
    // blur. In a single ensemble line, require two dark bands with a
    // lighter gutter between them, and let the whole bar check the values.
    static ScorePageInterpretation ensemble(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int w, int h, java.util.List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() < 3 || !score.tremoloSource().pairs().isEmpty() || gray == null || raw == null
                || gray.length != (long) w * h || gray.length != raw.length) return score;
        var notes = score.notes();
        score = ParallelTremoloInk.recover(score, gray, w, h, staffs);
        if (!score.tremoloSource().pairs().isEmpty()) return score;
        int halves = 0;
        for (var n : notes)
            if (n.staffCount() >= 3 && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0 && ++halves >= 4)
                break;
        if (halves < 4) return score;
        var lines = new java.util.LinkedHashMap<Long, java.util.List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() < 3 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            long key = ((long) n.measureIndex() << 32) | (n.staffIndex() & 0xffffffffL);
            lines.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(i);
        }
        var pairs = new java.util.ArrayList<ScoreTremoloSource.Pair>();
        lines: for (var line : lines.values()) {
            if (line.size() < 2 || line.size() > 24) continue;
            var first = notes.get(line.get(0));
            int m = first.measureIndex();
            var bar = score.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0 || m == 0 && score.openingPickup()) continue;
            float span = 4;
            for (var meter : score.meterChanges()) if (meter.measureIndex() <= m) span = meter.quarterBeats();
            float gap = 0;
            for (var staff : staffs)
                if (staff.index() == first.staffIndex() && staff.count() == first.staffCount()
                        && staff.top() >= bar.top() * h && staff.bottom() <= bar.bottom() * h)
                    gap = staff.gap();
            if (!(gap >= 10 && gap <= 32)) continue;
            var local = new java.util.ArrayList<ScoreTremoloSource.Pair>();
            double beats = first.leadingRestBeats();
            float last = -1;
            int pending = -1;
            for (int i : line) {
                var n = notes.get(i);
                if (n.tiedFromPrevious() && (pending < 0
                        || n.diatonicPitchIdentity() == notes.get(pending).diatonicPitchIdentity())) continue lines;
                if (!singleLine(n.withoutIncomingTie(), first)
                        || n.positionInMeasure() <= last + .018f) continue lines;
                last = n.positionInMeasure();
                if (n.unbeamedDurationBeats() != 2 || n.beamCount() != 0) {
                    if (pending != -1) continue lines;
                    beats += ScoreNoteTiming.writtenDurationBeats(n);
                    continue;
                }
                if (pending == -1) {
                    pending = i;
                    continue;
                }
                var a = notes.get(pending);
                if (a.augmentationDots() != n.augmentationDots() || a.augmentationDots() > 1) continue lines;
                beats += ScoreNoteTiming.writtenDurationBeats(n);
                float x = bar.left() * w, width = (bar.right() - bar.left()) * w;
                var mark = blurred(gray, raw, w, h, gap, x + width * a.positionInMeasure(), a.pageY() * h,
                        x + width * n.positionInMeasure(), n.pageY() * h, n.stemDirection());
                if (mark == null) continue lines;
                local.add(new ScoreTremoloSource.Pair("ensemble:" + pending,
                        java.util.List.of(new ScoreTremoloSource.Anchor(0, pending)),
                        java.util.List.of(new ScoreTremoloSource.Anchor(0, i)), 2, java.util.List.of(mark),
                        ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
                pending = -1;
            }
            if (pending < 0 && beats == span) pairs.addAll(local);
        }
        if (pairs.size() < 2) return score;
        // An intervening, differently pitched attack in a single line
        // rules out the incoming tie inferred from a longer phrase slur.
        java.util.ArrayList<ScoreNoteEvent> revised = null;
        for (var pair : pairs) {
            int index = pair.second().get(0).noteIndex();
            var endpoint = notes.get(index);
            if (endpoint.tiedFromPrevious()) {
                if (revised == null) revised = new java.util.ArrayList<>(notes);
                revised.set(index, endpoint.withoutIncomingTie());
            }
        }
        var clock = score.clockContextSource();
        if (revised != null) {
            var owners = new java.util.ArrayList<Integer>(notes.size());
            for (int i = 0; i < notes.size(); i++) owners.add(i);
            score = score.withNotes(revised, owners);
        }
        return score.withTremoloSource(ScoreTremoloSource.capture(0, notes.size(), pairs))
                .withClockContextSource(clock);
    }

    private static boolean singleLine(ScoreNoteEvent n, ScoreNoteEvent first) {
        return n.staffCount() == first.staffCount() && n.tupletDivisor() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() != 0 && n.stemDirection() == first.stemDirection()
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && (n == first || n.leadingRestBeats() == 0) && n.followingRestBeats() == 0
                && !ScoreNoteTiming.grace(n) && NoteOrnament.tremoloBeams(n.articulations()) == 0;
    }

    private static ScoreTremoloSource.Evidence blurred(byte[] gray, byte[] raw, int w, int h, float gap,
            float x, float y, float rightX, float rightY, int stem) {
        if (rightX - x < 2 * gap || rightX - x > 7.5f * gap) return null;
        var a = PairedTremoloInk.stem(gray, w, h, x, y, gap, stem);
        var b = PairedTremoloInk.stem(gray, w, h, rightX, rightY, gap, stem);
        if (a == null || b == null || PairedTremoloInk.stem(raw, w, h, x, y, gap, stem) == null
                || PairedTremoloInk.stem(raw, w, h, rightX, rightY, gap, stem) == null) return null;
        int span = b.x() - a.x();
        if (span < 2 * gap || Math.abs(b.endY() - a.endY()) > .35f * span) return null;
        int depth = Math.round(1.65f * gap);
        int top = Math.min(a.endY(), b.endY()) - (stem < 0 ? depth : 0);
        int bottom = Math.max(a.endY(), b.endY()) + (stem > 0 ? depth : 0);
        if (top < 0 || bottom >= h) return null;
        int margin = Math.round(.3f * gap);
        for (byte[] image : new byte[][]{gray, raw}) {
            int good = 0;
            for (int dx = margin; dx <= span - margin; dx++) {
                int row = a.endY() + Math.round((float) dx * (b.endY() - a.endY()) / span);
                int pos = row * w + a.x() + dx;
                int near = image[pos + stem * w * Math.round(.38f * gap)] & 255;
                int far = image[pos + stem * w * Math.round(1.12f * gap)] & 255;
                if (near > 85 || far > 85) continue;
                for (int k = Math.round(.56f * gap); k <= .95f * gap; k++)
                    if ((image[pos + k * stem * w] & 255) > Math.max(near, far) + 40) {
                        good++;
                        break;
                    }
            }
            if (good < .70f * (span - 2 * margin + 1)) return null;
        }
        return new ScoreTremoloSource.Evidence(0, (float) a.x() / w, (float) top / h,
                (float) b.x() / w, (float) bottom / h);
    }

    static boolean joined(ScoreTremoloSource.Pair pair, ScoreNoteEvent a, ScoreNoteEvent b) {
        return pair.clockPolicy() == ScoreTremoloSource.ClockPolicy.SHARED_DURATION
                && (pair.strokes() == 2 || pair.strokes() == 3) && pair.first().size() == 1 && pair.second().size() == 1
                && endpoint(a) && endpoint(b) && a.stemDirection() == b.stemDirection();
    }

    static boolean regular(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() != 0 && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    static boolean counterVoice(ScoreTremoloSource.Pair pair, ScoreNoteEvent a, ScoreNoteEvent b,
            ScoreNoteEvent other) {
        return joined(pair, a, b) && other.stemDirection() == -a.stemDirection()
                && (pair.strokes() == 2 ? regular(other) : trailingTie(other, a));
    }

    private static boolean trailingTie(ScoreNoteEvent n, ScoreNoteEvent owner) {
        return n.tiedFromPrevious() && n.stemDirection() == -owner.stemDirection()
                && n.followingRestBeats() == .5 && n.beamCount() == 1 && n.augmentationDots() == 0
                && regular(n.withFollowingRest(0));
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
