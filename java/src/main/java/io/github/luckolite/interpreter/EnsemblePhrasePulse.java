// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** A second part can confirm the rhythm of a moving voice over a whole-note pedal. */
final class EnsemblePhrasePulse {
    private EnsemblePhrasePulse() {}

    // A missing downbeat in one part must not shift its remaining quarters.
    // Every attack column needs independent support in at least two parts.
    static void quarterColumns(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, Placement> out) {
        if (beats < 3 || beats > 4 || row.size() < 2 * beats || row.size() > 32) return;
        int count = row.get(0).staffCount();
        if (count < 4 || count > 8) return;
        float first = 1, last = 0;
        for (var n : row) {
            if (n.staffCount() != count || n.beamCount() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                    || n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
                    || n.augmentationDots() != 0 && (n.augmentationDots() != 1 || n.unbeamedDurationBeats() != 2)) return;
            first = Math.min(first, n.positionInMeasure());
            last = Math.max(last, n.positionInMeasure());
        }
        float step = (last - first) / (beats - 1);
        if (!(first < .26f && last > .68f && step >= .18f && step <= .42f)) return;
        int[] columns = new int[beats], coverage = new int[beats];
        float[] centers = new float[count * beats];
        java.util.Arrays.fill(centers, -1);
        int excluded = 0;
        for (var r : rests) excluded |= 1 << r.staffIndex();
        for (var n : row) {
            int part = 1 << n.staffIndex();
            float q = (n.positionInMeasure() - first) / step;
            int beat = Math.round(q);
            if (Math.abs(beat - q) > .30f || beat + n.unbeamedDurationBeats() + n.augmentationDots() > beats
                    || n.tiedFromPrevious() && beat > 0) return;
            int index = n.staffIndex() * beats + beat;
            if (centers[index] >= 0 && Math.abs(q - centers[index]) > .08f) return;
            if (centers[index] < 0) centers[index] = q;
            columns[beat] |= part;
            for (int t = beat; t < beat + n.unbeamedDurationBeats() + n.augmentationDots(); t++)
                coverage[t] |= part;
            if (n.unbeamedDurationBeats() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tiedFromPrevious() || out.containsKey(n)) excluded |= part;
        }
        int eligible = ~excluded & ~columns[0], complete = columns[0];
        for (int i = 0; i < beats; i++) {
            if (Integer.bitCount(columns[i]) < 2) return;
            complete &= coverage[i];
            if (i > 0) eligible &= columns[i];
        }
        if (complete == 0 || Integer.bitCount(eligible) != 1) return;
        for (var n : row) if ((eligible & (1 << n.staffIndex())) != 0) {
            int beat = Math.round((n.positionInMeasure() - first) / step);
            out.put(n, new Placement(beat, 1, beats));
        }
    }

    // Repeated quarter-eighth pairs form an independent line in compound
    // meter. The longer attacks may also coincide with dotted rests in
    // other parts. Require those shared anchors before restoring a lost flag.
    static void compound(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int pulses,
            Map<ScoreNoteEvent, Placement> out) {
        if (pulses < 3 || pulses > 6 || row.size() < 2 * pulses || row.size() > 256
                || row.get(0).staffCount() < 3 || rests.size() < 2) return;
        var parts = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : row) {
            if (n.staffCount() != row.get(0).staffCount()) return;
            if (!ScoreNoteTiming.grace(n)) parts.computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(n);
        }
        closingPulse(parts, rests, pulses * 1.5f, out);
        for (var r : rests) parts.remove(r.staffIndex());
        float span = pulses * 1.5f;
        parts: for (var line : parts.values()) {
            if (line.size() != 2 * pulses) continue;
            line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            int repairs = 0, anchors = 0;
            for (int i = 0; i < line.size(); i++) {
                var n = line.get(i);
                if (n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.crossStaffBeam()
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.stemDirection() == 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.leadingRestBeats() != 0
                        || n.followingRestBeats() != 0 || out.containsKey(n)
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue parts;
                float x = n.positionInMeasure();
                if (i % 2 == 0) {
                    if (duration(n) != 1 || Math.abs(x * pulses - i / 2) > .4) continue parts;
                    int first = -1;
                    for (var r : rests) {
                        if (r.durationBeats() != 1.5 || Math.abs(x - r.positionInMeasure()) > .028f) continue;
                        if (first == -1) first = r.staffIndex();
                        else if (first != r.staffIndex()) {
                            anchors++;
                            break;
                        }
                    }
                } else {
                    var a = line.get(i - 1);
                    float next = i + 1 == line.size() ? 1 : line.get(i + 1).positionInMeasure();
                    if (n.stemDirection() != a.stemDirection() || (x - a.positionInMeasure()) * pulses < .38f
                            || (next - x) * pulses < .16f || x - a.positionInMeasure() < .8f * (next - x)) continue parts;
                    if (duration(n) != .5 && (duration(n) != 1 || ++repairs > 1)) continue parts;
                }
            }
            if (anchors < 2) continue;
            for (int i = 0; i < line.size(); i++)
                out.put(line.get(i), new Placement(1.5 * (i / 2) + i % 2, i % 2 == 0 ? 1 : .5, span));
        }
    }


    // Six evenly spaced sixteenths per beat in two independently printed
    // parts establish a shared sextuplet grid even if one numeral was missed.
    private static void parallelSixes(Map<Integer, List<ScoreNoteEvent>> parts, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, Placement> out) {
        var runs = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var entry : parts.entrySet()) {
            var part = entry.getValue();

            if (part.size() < 24 || part.size() > 26
                    || rests.stream().anyMatch(r -> r.staffIndex() == entry.getKey())) continue;
            var line = new ArrayList<>(part);
            line.removeIf(n -> n.stemDirection() == 0);
            if (line.size() != 24) continue;
            line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            float first = line.get(0).positionInMeasure();
            float step = (line.get(23).positionInMeasure() - first) / 23;
            if (first > .14f || step < .035f || step > .044f) continue;
            int doubles = 0;
            for (int i = 0; i < line.size(); i++) {
                var n = line.get(i);
                if (n.stemDirection() != line.get(0).stemDirection()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.tiedFromPrevious() || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                        || n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tupletDivisor() != 1 && n.durationScale() != 2.0 / 3
                        || Math.abs(n.positionInMeasure() - first - i * step) > .30f * step) {
                    doubles = 0;
                    break;
                }
                if (n.beamCount() == 2) doubles++;
            }
            if (doubles >= 21) runs.put(entry.getKey(), line);
        }
        for (var e : runs.entrySet()) {
            var line = e.getValue();
            var peer = runs.get(e.getKey() + 1);
            if (peer == null) continue;
            boolean aligned = true;
            for (int i = 0; i < 24; i++)
                if (Math.abs(line.get(i).positionInMeasure() - peer.get(i).positionInMeasure()) > .011f)
                    aligned = false;
            if (!aligned) continue;
            for (var candidate : parts.values()) restGap(candidate, rests, line, out);
            for (int i = 0; i < 24; i++) {
                var pulse = new Placement(i / 6.0, 1.0 / 6, 4);
                out.put(line.get(i), pulse);
                out.put(peer.get(i), pulse);
            }
        }
    }


    // Sparse parts need not inherit the small position error of a
    // snapped tuplet. Require every intervening rest on the same grid.
    private static void restGap(List<ScoreNoteEvent> line, List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> grid, Map<ScoreNoteEvent, Placement> out) {
        if (line.size() < 2 || line.size() > 8) return;
        line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var first = line.get(0);
        var last = line.get(line.size() - 1);
        double beat = ScoreNoteTiming.writtenDurationBeats(first);
        for (var n : line) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                    || n.stemDirection() == 0) return;
            if (n != last && (Math.abs(n.positionInMeasure() - grid.get(0).positionInMeasure()) > .012f
                    || n.stemDirection() != first.stemDirection() || ScoreNoteTiming.writtenDurationBeats(n) != beat))
                return;
        }
        if (last.followingRestBeats() != 0) return;
        var gap = new ArrayList<ScoreRestEvent>();
        for (var rest : rests) if (rest.staffIndex() == first.staffIndex()) gap.add(rest);
        if (gap.size() < 2 || gap.size() > 6) return;
        gap.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
        for (var rest : gap) {
            if (rest.isFullMeasure() || rest.durationBeats() <= 0 || !onGrid(grid, beat, rest.positionInMeasure())) return;
            beat += rest.durationBeats();
        }
        double length = ScoreNoteTiming.writtenDurationBeats(last);
        if (beat + length == 4 && onGrid(grid, beat, last.positionInMeasure()))
            out.put(last, new Placement(beat, length, 4));
    }

    private static boolean onGrid(List<ScoreNoteEvent> grid, double beat, float x) {
        int index = (int) Math.round(beat * 6);
        return index >= 0 && index < grid.size() && index == beat * 6
                && Math.abs(grid.get(index).positionInMeasure() - x) < .012f;
    }


    // A complete line fixes the opening beat even when the header takes up
    // part of the bar. Require every attack and every trailing rest to agree.
    private static void alignedEighths(Map<Integer, List<ScoreNoteEvent>> parts,
            List<ScoreRestEvent> rests, Map<ScoreNoteEvent, Placement> out, ScorePageInterpretation score) {
        for (var entry : parts.entrySet()) {
            var clock = entry.getValue();
            if (clock.size() != 8 || rests.stream().anyMatch(r -> r.staffIndex() == entry.getKey())
                    || !eighthRun(clock, 0, out)) continue;
            double start = clock.get(0).positionInMeasure();
            double step = (clock.get(7).positionInMeasure() - start) / 7;
            if (start > .17 || step < .10 || step > .14) continue;
            boolean regular = true;
            for (int i = 0; i < 8; i++)
                if (Math.abs(clock.get(i).positionInMeasure() - start - i * step) > step * .25) regular = false;
            if (!regular) continue;
            for (var part : parts.entrySet()) {
                var line = part.getValue();
                int size = line.size();
                if (size < 3 || size > 7 || line.get(size - 1).followingRestBeats() == 0) continue;
                var tail = rests.stream().filter(r -> r.staffIndex() == part.getKey())
                        .sorted(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure)).toList();
                if (tail.isEmpty() || !eighthRun(line, tail.get(0).durationBeats(), out)) continue;
                int slot = 0;
                while (slot < size && Math.abs(line.get(slot).positionInMeasure()
                        - clock.get(slot).positionInMeasure()) <= step * .18) slot++;
                if (slot < size) continue;
                for (var r : tail) {
                    if (slot >= 8 || r.isFullMeasure() || r.staffCount() != line.get(0).staffCount()
                            || r.durationBeats() != .5 && r.durationBeats() != 1 && r.durationBeats() != 2
                            || Math.abs(r.positionInMeasure() - clock.get(slot).positionInMeasure()) > step * .36) {
                        slot = -1;
                        break;
                    }
                    slot += (int) (2 * r.durationBeats());
                }
                if (slot != 8 || subdivided(line, score)) continue;
                for (int i = 0; i < size; i++)
                    out.put(line.get(i), new Placement(i * .5, .5, 4));
            }
        }
    }

    // Only the shorter part is being retimed. A pair of sixteenths or a
    // printed subdivision on that part may indicate an omitted rest.
    private static boolean subdivided(List<ScoreNoteEvent> line, ScorePageInterpretation score) {
        for (int i = 1; i < line.size(); i++)
            if (line.get(i - 1).beamCount() == 2 && line.get(i).beamCount() == 2) return true;
        if (score == null || score.beamSource().groups().isEmpty()) return false;
        // Retain ambiguous ownership too. An edit can leave two notes with
        // the same printed origin, which a resolved column cannot disambiguate.
        var origins = score.beamSource().noteOrigins();
        var anchors = new java.util.HashSet<ScoreBeamSource.Anchor>();
        for (int i = 0; i < origins.size(); i++) {
            var owner = score.notes().get(i);
            for (var n : line)
                if (owner == n) {
                    origins.get(i).ifPresent(anchors::add);
                    break;
                }
        }
        if (anchors.isEmpty()) return false;
        for (var group : score.beamSource().groups()) {
            if (group.tupletMark() == null && group.hooks().isEmpty()
                    && group.bridges().stream().allMatch(mask -> mask == 1)) continue;
            for (var column : group.columns())
                for (var member : column.members())
                    if (anchors.contains(member)) return true;
        }
        return false;
    }

    private static boolean eighthRun(List<ScoreNoteEvent> line, double tail,
            Map<ScoreNoteEvent, Placement> out) {
        int singles = 0;
        for (int i = 0; i < line.size(); i++) {
            var n = line.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != (i + 1 == line.size() ? tail : 0)
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.stemDirection() == 0
                    || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 0 || out.containsKey(n)) return false;
            if (n.beamCount() == 1) singles++;
        }
        return singles * 2 >= line.size();
    }

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, Map<ScoreNoteEvent, Placement> out) {
        place(row, rests, out, null);
    }

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, Placement> out, ScorePageInterpretation score) {
        if (row.size() < 9 || row.size() > 256 || row.get(0).staffCount() < 3) return;
        int count = row.get(0).staffCount();
        var parts = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : row) {
            if (n.staffCount() != count) return;
            parts.computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(n);
        }
        if (!rests.isEmpty()) alignedEighths(parts, rests, out, score);
        if (row.size() >= 48) parallelSixes(parts, rests, out);
        for (var r : rests) parts.remove(r.staffIndex());
        parts.values().removeIf(p -> p.size() < 4 || p.size() > 16 || p.stream().anyMatch(n ->
                n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0));
        for (var part : parts.values()) part.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var e : parts.entrySet()) {
            closeDottedPhrase(e.getValue(), parts, out);
            var line = new ArrayList<>(e.getValue());
            if (!line.removeIf(n -> n.unbeamedDurationBeats() == 4 && n.beamCount() == 0
                    && n.stemDirection() == 0 && n.positionInMeasure() < .25f)
                    || line.size() + 1 != e.getValue().size() || line.size() < 4) continue;
            for (int dir : new int[]{-1, 1}) {
                var peer = parts.get(e.getKey() + dir);
                if (peer == null) continue;
                if (mirror(line, peer, out) || response(line, peer, parts, out)) break;
            }
        }
    }

    // A lost final flag leaves a quarter crossing a barline even though
    // the parallel part has the same attacks and complete written values.
    private static void closeDottedPhrase(List<ScoreNoteEvent> line, Map<Integer, List<ScoreNoteEvent>> parts,
            Map<ScoreNoteEvent, Placement> out) {
        if (line.size() < 4) return;
        int last = line.size() - 1;
        var end = line.get(last);
        if (end.positionInMeasure() < .8f || end.unbeamedDurationBeats() != 1 || end.beamCount() != 0
                || end.stemDirection() == 0 || end.augmentationDots() != 0 || end.tiedFromPrevious()
                || end.boundaryTies() != 0 || line.get(last - 1).augmentationDots() != 1) return;
        double beats = 0;
        float previous = -1;
        for (var n : line) {
            if (n.positionInMeasure() - previous < .05f || n.stemDirection() == 0) return;
            previous = n.positionInMeasure();
            beats += ScoreNoteTiming.writtenDurationBeats(n);
        }
        if (beats != 4.5) return;
        peers: for (var peer : parts.values()) {
            if (peer == line || peer.size() != line.size() || peer.get(last).beamCount() != 1
                    || peer.get(last).augmentationDots() != 0) continue;
            for (int i = 0; i <= last; i++) {
                var n = line.get(i);
                var p = peer.get(i);
                if (Math.abs(n.positionInMeasure() - p.positionInMeasure()) > .035f || p.stemDirection() == 0
                        || i < last && ScoreNoteTiming.writtenDurationBeats(n) != ScoreNoteTiming.writtenDurationBeats(p))
                    continue peers;
            }
            out.put(end, new Placement(3.5, .5, 4));
            return;
        }
    }

    private static boolean mirror(List<ScoreNoteEvent> line, List<ScoreNoteEvent> peer,
            Map<ScoreNoteEvent, Placement> out) {
        if (peer.size() < line.size() || peer.size() > line.size() + 1 || !complete(peer)) return false;
        int shift = line.get(0).staffStep() - peer.get(0).staffStep();
        double beat = 0;
        int i = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var p : peer) {
            double value = duration(p);
            if (i < line.size() && aligned(line.get(i), p)) {
                var n = line.get(i++);
                if (n.staffStep() - p.staffStep() != shift || duration(n) != value
                        && !(i == 1 && value == 2 && duration(n) == 3 && n.stemDirection() != 0)) return false;
                plan.put(n, new Placement(beat, value, 4));
            } else if (i == 0 || i == line.size() || value > .5) return false;
            beat += value;
        }
        if (i != line.size()) return false;
        out.putAll(plan);
        return true;
    }

    // The answering phrase and its neighbor start on an independently closed
    // part's sustained attack and repeat the rhythm that precedes that attack.
    private static boolean response(List<ScoreNoteEvent> line, List<ScoreNoteEvent> peer,
            Map<Integer, List<ScoreNoteEvent>> parts, Map<ScoreNoteEvent, Placement> out) {
        int size = line.size();
        if (line.get(0).positionInMeasure() < .38f || line.get(size - 1).positionInMeasure() < .82f
                || line.stream().mapToDouble(EnsemblePhrasePulse::duration).sum() != 2) return false;
        var echo = peer;
        if (echo.size() != size) return false;
        int shift = line.get(0).staffStep() - echo.get(0).staffStep();
        for (int i = 0; i < size; i++) {
            var n = line.get(i);
            var p = echo.get(i);
            if (!aligned(n, p) || n.staffStep() - p.staffStep() != shift || n.beamCount() < 1
                    || n.beamCount() != p.beamCount() || n.augmentationDots() != 0 || p.augmentationDots() != 0
                    || i > 0 && n.positionInMeasure() - line.get(i - 1).positionInMeasure() < .03) return false;
        }
        outer: for (var part : parts.values()) {
            if (part.size() != size + 1 || !aligned(part.get(size), line.get(0))
                    || duration(part.get(size)) != 2 || !complete(part)) continue;
            for (int i = 0; i < size; i++) if (duration(part.get(i)) != duration(line.get(i))) continue outer;
            double beat = 2;
            for (int i = 0; i < size; i++) {
                var placement = new Placement(beat, duration(line.get(i)), 4);
                out.put(line.get(i), placement);
                out.put(echo.get(i), placement);
                beat += placement.duration();
            }
            return true;
        }
        return false;
    }

    // Two complete parallel endings establish the last dotted beat. A short
    // flag or an extra dot in a peer must also explain its entire clock error.
    private static void closingPulse(Map<Integer, List<ScoreNoteEvent>> parts, List<ScoreRestEvent> rests,
            float span, Map<ScoreNoteEvent, Placement> out) {
        if (parts.size() < 3) return;
        var anchors = new ArrayList<ScoreNoteEvent>();
        var clocks = new HashMap<Integer, Double>();
        lines: for (var line : parts.values()) {
            if (line.size() < 2) continue;
            line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            float previous = -1;
            double clock = 0;
            for (var n : line) {
                if (n.positionInMeasure() - previous < .025f || n.tupletDivisor() != 1
                        || n.stemDirection() == 0 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED) continue lines;
                previous = n.positionInMeasure();
                clock += duration(n);
            }
            var last = line.get(line.size() - 1);
            double tail = 0;
            var prior = line.get(line.size() - 2);
            for (var r : rests) if (r.staffIndex() == last.staffIndex()) {
                if (r.isFullMeasure() || r.positionInMeasure() >= prior.positionInMeasure()
                        && r.positionInMeasure() <= previous) continue lines;
                clock += r.durationBeats();
                if (r.positionInMeasure() > previous) tail += r.durationBeats();
            }
            if (clock == span && tail == .5 && duration(last) == 1
                    && duration(prior) == 3) anchors.add(last);
            if (tail == .5 && clock == span - .5 || tail == 0 && clock == span + .25) clocks.put(last.staffIndex(), clock);
        }
        if (anchors.isEmpty()) return;
        var anchor = anchors.get(0);
        var lead = parts.get(anchor.staffIndex());
        var hold = lead.get(lead.size() - 2);
        // Three matching printed rests can fix the end of the pulse even
        // if only one of the preceding quarters has a clear stem tip.
        if (anchors.size() == 1) {
            float end = -1;
            int copies = 0;
            for (var rest : rests) {
                var line = parts.get(rest.staffIndex());
                if (line == null || line.size() < 2 || rest.durationBeats() != .5) continue;
                var last = line.get(line.size() - 1);
                if (rest.positionInMeasure() <= last.positionInMeasure()) continue;
                if (last != anchor && clocks.getOrDefault(last.staffIndex(), -1d) != span - .5) continue;
                var prior = line.get(line.size() - 2);
                if (!aligned(last, anchor) || !aligned(prior, hold) || duration(prior) != 3
                        || last.followingRestBeats() != .5f || last.tiedFromPrevious() || last.boundaryTies() != 0
                        || last != anchor && (duration(last) != .5 || last.beamCount() != 1)
                        || end >= 0 && Math.abs(end - rest.positionInMeasure()) > .022f) return;
                if (end < 0) end = rest.positionInMeasure();
                copies++;
            }
            int expected = 1;
            for (double clock : clocks.values()) if (clock == span - .5) expected++;
            if (copies < 3 || copies != expected) return;
        }
        for (var peer : anchors) {
            var other = parts.get(peer.staffIndex());
            if (!aligned(peer, anchor) || !aligned(other.get(other.size() - 2), hold)) return;
        }
        for (var line : parts.values()) {
            if (line.size() < 2) continue;
            var last = line.get(line.size() - 1);
            var prior = line.get(line.size() - 2);
            double clock = clocks.getOrDefault(last.staffIndex(), -1d);
            if (clock == span - .5 && duration(last) == .5 && aligned(last, anchor)
                    && duration(prior) == 3 && aligned(prior, hold))
                out.put(last, new Placement(span - 1.5, 1, span));
            if (clock == span + .25 && line.size() >= 3 && duration(last) == 3
                    && duration(prior) == .75 && prior.beamCount() == 1 && prior.augmentationDots() == 1
                    && last.staffStep() == prior.staffStep() && last.positionInMeasure() < anchor.positionInMeasure()
                    && aligned(line.get(line.size() - 3), hold) && duration(line.get(line.size() - 3)) == 1)
                out.put(prior, new Placement(span - 3.5, .5, span));
        }
    }

    private static boolean complete(List<ScoreNoteEvent> row) {
        double beats = 0;
        float x = -1;
        if (row.get(0).positionInMeasure() > .25f) return false;
        for (var n : row) {
            if (n.positionInMeasure() - x < .03) return false;
            beats += duration(n);
            x = n.positionInMeasure();
        }
        return beats == 4;
    }

    private static boolean aligned(ScoreNoteEvent a, ScoreNoteEvent b) {
        return Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .022;
    }

    private static double duration(ScoreNoteEvent n) {
        return ScoreNoteTiming.writtenDurationBeats(n);
    }
}
