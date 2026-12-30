// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

/** Restore dotted entrances when independent parts show the same compact dot and written staff break. */
final class DottedCompoundEntrances {
    private DottedCompoundEntrances() {}

    private record Lane(int measure, int staff, int count) {}
    private record Candidate(int index, Lane lane, float position, int direction) {}
    private record Dot(int x, int y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        if (raw == null || gray == null || raw == gray || raw.length != (long) w * h || gray.length != raw.length
                || rows.size() < 3 || score.notes().size() > 4096 || score.rests().size() < 2) return score;
        var notes = score.notes();
        int pianoTop = MixedStaffBrace.independentBassLimit(rows, score, raw, gray, w, h);
        var source = score.clockContextSource();
        var blocked = new BitSet();
        var beams = score.beamSource().resolve();
        for (var group : beams.groups()) for (var col : group.columns()) col.owners().forEach(blocked::set);
        for (var col : beams.detachedColumns()) col.owners().forEach(blocked::set);
        var candidates = new ArrayList<Candidate>();
        for (var rest : score.rests()) {
            int m = rest.measureIndex();
            if (m < 0 || m >= score.measures().size() || (m == 0 && score.openingPickup())
                    || rest.staffCount() < 3 || rest.durationBeats() != .5 || rest.positionInMeasure() < .53f) continue;
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= m) meter = change;
            var bar = score.measures().get(m);
            if (meter == null || meter.numerator() != 6 || meter.denominator() != 8 || bar.cadenceQuarterBeats() != 0)
                continue;
            var row = rows.stream().filter(s -> s.index() == rest.staffIndex() && s.count() == rest.staffCount()
                    && s.top() >= bar.top() * h && s.bottom() <= bar.bottom() * h).findFirst().orElse(null);
            if (row == null || row.gap() < 9 || row.gap() > 24) continue;
            var line = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == m && n.staffIndex() == rest.staffIndex()
                        && n.staffCount() == rest.staffCount()) line.add(i);
            }
            if (line.size() < 4 || line.size() > 12) continue;
            float first = line.stream().map(i -> notes.get(i).positionInMeasure()).min(Float::compare).orElse(1f);
            if (first > .22f) continue;
            var a = new LoopedDownFlags.Ink(gray, w, h, row.gap());
            var b = new LoopedDownFlags.Ink(raw, w, h, row.gap());
            for (int index : line) {
                var note = notes.get(index);
                if (note.positionInMeasure() - first > .025f || !plain(note, pianoTop) || blocked.get(index)
                        || source.ownsNote(index)) continue;
                int x = Math.round(w * (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()));
                int y = Math.round(h * note.pageY());
                var firstDot = dot(a, x, y);
                var otherDot = dot(b, x, y);
                if (firstDot == null || otherDot == null || Math.abs(firstDot.x() - otherDot.x()) > a.dx(.25)
                        || Math.abs(firstDot.y() - otherDot.y()) > a.dx(.23)) continue;
                if (line.stream().anyMatch(other -> other != index && aliases(notes.get(other), bar, w, h, a, firstDot)))
                    continue;
                boolean up = OpposedCompoundAttacks.quarterStroke(a, x, y, -1)
                        && OpposedCompoundAttacks.quarterStroke(b, x, y, -1);
                boolean down = OpposedCompoundAttacks.quarterStroke(a, x, y, 1)
                        && OpposedCompoundAttacks.quarterStroke(b, x, y, 1);
                if (up == down || (note.stemDirection() != 0 && note.stemDirection() != (up ? 1 : -1))) continue;
                candidates.add(new Candidate(index, new Lane(m, note.staffIndex(), note.staffCount()),
                        note.positionInMeasure(), up ? 1 : -1));
            }
        }
        var directions = new HashMap<Lane, Integer>();
        for (var c : candidates) directions.merge(c.lane(), c.direction() > 0 ? 1 : 2, (a, b) -> a | b);
        var changed = new HashSet<Integer>();
        var revised = new ArrayList<>(notes);
        for (var c : candidates) {
            boolean opposed = directions.get(c.lane()) == 3;
            boolean support = candidates.stream().anyMatch(peer -> peer.lane().measure() == c.lane().measure()
                    && peer.lane().count() == c.lane().count() && peer.lane().staff() != c.lane().staff()
                    && Math.abs(c.position() - peer.position()) < .065f
                    && (opposed || directions.get(peer.lane()) == 3));
            if (!support) continue;
            var note = notes.get(c.index());
            if (note.augmentationDots() == 1 && note.beamCount() == 0 && note.stemDirection() == c.direction()) continue;
            revised.set(c.index(), note.withBeamDotsAndStem(0, 1, c.direction(), 1));
            changed.add(c.index());
        }
        if (changed.isEmpty()) return score;
        var owners = IntStream.range(0, notes.size()).boxed().toList();
        return score.withNotes(revised, owners)
                .withClockContextSource(source.withoutNoteObservations(changed));
    }

    private static boolean plain(ScoreNoteEvent n, int pianoTop) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.staffIndex() < pianoTop)
                && n.tupletDivisor() == 1 && n.augmentationDots() <= 1
                && n.unbeamedDurationBeats() <= 1 && n.beamCount() <= 1 && (n.beamCount() == 1 || n.unbeamedDurationBeats() == 1)
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && NoteOrnament.tremoloBeams(n.articulations()) == 0;
    }

    private static boolean aliases(ScoreNoteEvent other, MeasureRegion bar, int width, int height,
            LoopedDownFlags.Ink ink, Dot dot) {
        float ox = width * (bar.left() + (bar.right() - bar.left()) * other.positionInMeasure());
        return Math.abs(ox - dot.x()) <= ink.dx(.58)
                && Math.abs(height * other.pageY() - dot.y()) <= ink.dx(.52);
    }

    private static Dot dot(LoopedDownFlags.Ink ink, int x, int y) {
        Dot best = null;
        int bestStrength = 0;
        int radius = Math.max(1, (int) (.12f * ink.gap())), outer = ink.dx(.32);
        int area = (2 * radius + 1) * (2 * radius + 1);
        for (int u = x + ink.dx(1.0); u <= x + ink.dx(2.64); u++) {
            for (int v = y - ink.dx(.70); v <= y + ink.dx(.70); v++) {
                if (!ink.dark(u, v, 150)) continue;
                int core = 0, edge = 0;
                for (int k = -radius; k <= radius; k++) {
                    core += ink.band(v + k, u - radius, u + radius, 150);
                    if (ink.dark(u - outer, v + k, 150)) edge++;
                    if (ink.dark(u + outer, v + k, 150)) edge++;
                }
                edge += ink.band(v - outer, u - radius, u + radius, 150);
                edge += ink.band(v + outer, u - radius, u + radius, 150);
                if (core < .88f * area || edge > 2 * radius + 2) continue;
                int ledgerLeft = u - ink.dx(1.02), ledgerRight = u - ink.dx(.31);
                int rule = Math.max(ink.band(v - 1, ledgerLeft, ledgerRight, 118),
                        Math.max(ink.band(v, ledgerLeft, ledgerRight, 118), ink.band(v + 1, ledgerLeft, ledgerRight, 118)));
                if (rule > .60 * (ledgerRight - ledgerLeft + 1)) continue;
                if (best != null && (Math.abs(best.x() - u) > ink.dx(.62) || Math.abs(best.y() - v) > ink.dx(.62)))
                    return null;
                int strength = 2 * core - edge;
                if (strength > bestStrength) {
                    best = new Dot(u, v);
                    bestStrength = strength;
                }
            }
        }
        return best;
    }
}
