// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Resolve an isolated duration conflict using matching attacks in independently closed parts. */
final class ParallelBarValues {
    private ParallelBarValues() {}
    private record Row(int measure, int staff) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h) {
        var notes = score.notes();
        if (score.meterChanges().size() != 1 || notes.size() > 2048 || labels == null
                || w < 1 || h < 1 || labels.length != (long) w * h) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || meter.numerator() % 3 != 0) return score;
        double span = meter.quarterBeats();
        Map<Row, List<Integer>> rows = new HashMap<>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() < 3 || n.staffCount() > 16 || n.staffIndex() < 0 || n.staffIndex() >= n.staffCount() || n.measureIndex() < 0
                    || n.measureIndex() >= score.measures().size()) return score;
            if (n.measureIndex() == 0 && score.openingPickup()) continue;
            rows.computeIfAbsent(new Row(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        var flags = new HashMap<Row, Integer>();
        for (int index = 0; index < score.rests().size(); index++) {
            var r = score.rests().get(index);
            var key = new Row(r.measureIndex(), r.staffIndex());
            var row = rows.get(key);
            if (row == null) continue;
            // A flag can be labelled a second time as an eighth rest at the stem tip.
            if (r.durationBeats() == .5 && !r.isFullMeasure() && !flags.containsKey(key)
                    && index < score.clockContextSource().restCount() && !score.clockContextSource().ownsRest(index, 0)
                    && flagAlias(score, row, r, gray, w, h)) flags.put(key, index);
            else rows.remove(key);
        }
        rows.values().removeIf(ids -> !simple(notes, ids));
        Map<Integer, ScoreNoteEvent> edits = new HashMap<>();
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            var n = notes.get(row.get(0));
            if (flags.containsKey(entry.getKey()) || n.beamCount() != 0 || n.articulations() != 0 || duration(n) != 1
                    || sum(notes, row) != span + 1 || row.size() < 5 || n.positionInMeasure() > .16f
                    || score.clockContextSource().ownsNote(row.get(0))) continue;
            var main = notes.get(row.get(1));
            if (main.beamCount() == 0 || Math.abs(main.staffStep() - n.staffStep()) != 1) continue;
            for (var other : rows.entrySet()) {
                if (entry.getKey().staff != other.getKey().staff || other.getValue().size() != row.size()) continue;
                var peer = other.getValue();
                if (!ScoreNoteTiming.grace(notes.get(peer.get(0))) || sum(notes, peer) != span) continue;
                if (!sameFigure(notes, row, peer)) continue;
                var bar = score.measures().get(n.measureIndex());
                float width = w * (bar.right() - bar.left());
                int radius = Math.round((main.positionInMeasure() - n.positionInMeasure()) * width * .38f);
                if (radius < 5 || radius > 24) continue;
                int small = RepeatedGraceFigure.area(n, bar, labels, w, h, radius);
                int normal = RepeatedGraceFigure.area(main, bar, labels, w, h, radius);
                if (normal >= radius * radius && small >= normal * .18 && small < normal * .6)
                    edits.put(row.get(0), n.withArticulations(NoteOrnament.GRACE));
                break;
            }
        }
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        var removed = new java.util.BitSet();
        Map<Integer, ScoreNoteEvent> durations = new HashMap<>();
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            double delta = sum(revised, row) - span;
            if (delta != .25 && delta != .5 && delta != -.25) continue;
            int candidate = -1;
            for (int id : row) {
                var n = notes.get(id);
                double d = duration(n);
                if (!(d == 1 && delta == .5 || d == .75 && delta == .25 || d == .5 && delta == -.25)
                        || n.articulations() != 0 || score.clockContextSource().ownsNote(id)) continue;
                int votes = 0;
                boolean complete = false;
                for (int staff = 0; staff < n.staffCount(); staff++) {
                    if (staff == n.staffIndex()) continue;
                    var key = new Row(n.measureIndex(), staff);
                    if (flags.containsKey(key)) continue;
                    var peer = rows.get(key);
                    if (peer == null || sum(revised, peer) != span) continue;
                    int matched = agree(revised, row, peer, id, d - delta);
                    if (matched >= 3) {
                        votes++;
                        complete |= matched == row.size();
                    }
                }
                if (!(votes >= 2 && complete || delta < 0 && votes == 1
                        && repeatedStart(revised, rows, row, id))) continue;
                if (candidate >= 0) { candidate = -1; break; }
                candidate = id;
            }
            if (candidate >= 0) {
                var n = notes.get(candidate);
                if (flags.containsKey(entry.getKey())) {
                    if (delta != .5 || n.stemDirection() >= 0 || !hook(gray, w, h, n,
                            score.measures().get(n.measureIndex()),
                            score.rests().get(flags.get(entry.getKey())).pageHeight() * h)) continue;
                    removed.set(flags.get(entry.getKey()));
                }
                durations.put(candidate, n.withBeamDotsAndStem(1, delta < 0 ? 1 : 0, n.stemDirection(), 0));
            }
        }
        if (edits.isEmpty() && durations.isEmpty()) return score;
        edits.putAll(durations);
        edits.forEach(revised::set);
        if (!removed.isEmpty()) {
            var rests = new ArrayList<>(score.rests());
            for (int i = removed.length() - 1; i >= 0; i--) if (removed.get(i)) rests.remove(i);
            score = score.withRests(rests).withClockContextSource(score.clockContextSource()
                    .withoutRestAliases(removed).withRestCount(rests.size()));
        }
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(edits.keySet()));
    }

    private static boolean flagAlias(ScorePageInterpretation score, List<Integer> row, ScoreRestEvent r, byte[] gray, int w, int h) {
        var bar = score.measures().get(r.measureIndex());
        for (int i : row) {
            var n = score.notes().get(i);
            if (n.stemDirection() >= 0 || n.beamCount() != 1 || n.augmentationDots() != 0) continue;
            float dx = Math.abs(r.positionInMeasure() - n.positionInMeasure()) * (bar.right() - bar.left()) * w;
            float dy = (r.pageY() - n.pageY()) * h;
            float height = r.pageHeight() * h;
            if (height >= 8 && dx <= .27f * height && dy > 1.2f * height && dy < 2.2f * height
                    && hook(gray, w, h, n, bar, height)) return true;
        }
        return false;
    }

    private static boolean hook(byte[] gray, int w, int h, ScoreNoteEvent n, MeasureRegion bar, float height) {
        int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w);
        int y = Math.round(n.pageY() * h);
        for (int scale = 11; scale <= 15; scale++)
            for (int offset = -1; offset <= 1; offset++)
                if (OpeningPickupContent.downHook(gray, w, h, x + offset, y, height * scale / 20)) return true;
        return false;
    }

    private static boolean simple(List<ScoreNoteEvent> notes, List<Integer> row) {
        if (row.size() < 3 || row.size() > 24) return false;
        row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        float prior = -1;
        for (int i : row) {
            var n = notes.get(i);
            if (n.positionInMeasure() - prior < .025f || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.stemDirection() == 0 && n.beamCount() == 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.augmentationDots() > 1 || n.beamCount() > 2) return false;
            prior = n.positionInMeasure();
        }
        return true;
    }

    private static boolean sameFigure(List<ScoreNoteEvent> notes, List<Integer> a, List<Integer> b) {
        for (int j = 0; j < a.size(); j++) {
            var x = notes.get(a.get(j));
            var y = notes.get(b.get(j));
            if (x.staffStep() != y.staffStep() || x.stemDirection() != y.stemDirection()
                    || j > 0 && duration(x) != duration(y)
                    || Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .06f) return false;
        }
        return true;
    }

    private static double duration(ScoreNoteEvent n) {
        return ScoreNoteTiming.grace(n) ? 0 : ScoreNoteTiming.writtenDurationBeats(n);
    }

    private static double sum(List<ScoreNoteEvent> notes, List<Integer> ids) {
        double total = 0;
        for (int i : ids) total += duration(notes.get(i));
        return total;
    }

    private static int agree(List<ScoreNoteEvent> notes, List<Integer> row, List<Integer> peer, int target, double value) {
        int count = 0;
        boolean supported = false;
        double onset = 0;
        for (int i : row) {
            var a = notes.get(i);
            double d = i == target ? value : duration(a);
            double t = 0;
            for (int j : peer) {
                var b = notes.get(j);
                double len = duration(b);
                if (t == onset && d == len && Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .033f) {
                    count++;
                    if (i == target) supported = true;
                    break;
                }
                t += len;
            }
            onset += d;
        }
        return supported ? count : 0;
    }

    private static boolean repeatedStart(List<ScoreNoteEvent> notes, Map<Row, List<Integer>> rows,
            List<Integer> row, int target) {
        if (target != row.get(0) || row.size() < 4) return false;
        var first = notes.get(target);
        for (var entry : rows.entrySet()) {
            if (entry.getKey().staff != first.staffIndex() || entry.getKey().measure == first.measureIndex()) continue;
            var peer = entry.getValue();
            boolean matches = true;
            for (int j = 0; j < 3; j++) {
                var a = notes.get(row.get(j));
                var b = notes.get(peer.get(j));
                if (a.staffStep() != b.staffStep() || duration(b) != (j == 0 ? .75 : duration(a))
                        || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .05f) matches = false;
            }
            if (matches) return true;
        }
        return false;
    }
}
