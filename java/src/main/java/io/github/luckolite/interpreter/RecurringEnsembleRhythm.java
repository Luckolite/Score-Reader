// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Use independently printed repetitions to resolve conflicting rhythmic evidence. */
final class RecurringEnsembleRhythm {
    private RecurringEnsembleRhythm() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        if (score.notes().size() > 1024 || lines.size() < 4 || lines.size() > 16
                || ink == null || ink.length != (long) w * h) return score;
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (line.count() != lines.size() || line.index() != i || !(line.gap() >= 9 && line.gap() <= 32))
                return score;
        }
        return pairedHook(openingHalves(score, ink, w, h, lines), ink, w, h, lines);
    }

    private static ScorePageInterpretation openingHalves(ScorePageInterpretation s, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        if (s.firstMeasureNumber() > 1 || s.openingPickup() || s.measures().isEmpty() || s.meterChanges().isEmpty())
            return s;
        var meter = s.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 2 || meter.denominator() != 2) return s;
        var bar = s.measures().get(0);
        int size = lines.size();
        float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
        var notes = new ArrayList<>(s.notes());
        var removed = new BitSet();
        var marks = new BitSet();
        var clock = s.clockContextSource();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < s.rests().size(); i++) {
            var r = s.rests().get(i);
            if (r.measureIndex() != 0) { rests.add(r); continue; }
            int staff = r.staffIndex();
            if (staff < 0 || staff >= size || r.staffCount() != size || clock.ownsRest(i, 0)) return s;
            var line = lines.get(staff);
            float gap = line.gap(), y = r.pageY() * h;
            if (r.durationBeats() == 1 && r.positionInMeasure() * span < gap
                    && r.pageHeight() * h > 2.4 * gap && Math.abs(y - line.top() - 2 * gap) < gap) {
                if (marks.get(staff)) return s;
                marks.set(staff);
            } else if (r.durationBeats() != .5 || y >= line.top() - gap && y <= line.bottom() + gap
                    || r.pageHeight() * h > 2.5 * gap) return s;
            removed.set(i);
        }
        if (marks.cardinality() < 3) return s;
        int repaired = 0, fragment = -1;
        float[] centers = {-1, -1};
        for (int staff = 0; staff < size; staff++) {
            var line = lines.get(staff);
            float gap = line.gap();
            var row = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++)
                if (notes.get(i).measureIndex() == 0 && notes.get(i).staffIndex() == staff) row.add(i);
            // One part can split the repeated cut sign into a stemless head
            // instead of the tall rest seen on the other parts.
            if (row.size() == 3 && !marks.get(staff) && fragment < 0) {
                int id = row.get(0);
                var n = notes.get(id);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != size || n.crossStaffBeam()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                        || n.stemDirection() != 0 || n.beamCount() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.staffStep() < 3 || n.staffStep() > 5 || n.positionInMeasure()*span > gap
                        || n.augmentationDots() != 0 || n.articulations() != 0 || clock.ownsNote(id)
                        || !EnsembleRestInk.cutSign(ink,w,h,Math.round(left+n.positionInMeasure()*span),
                                Math.round(line.top()),gap)) return s;
                fragment = row.remove(0);
            }
            if (row.size() != 2) return s;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            for (int k = 0; k < 2; k++) {
                int id = row.get(k);
                var n = notes.get(id);
                float x = left + span * n.positionInMeasure();
                if (centers[k] < 0) centers[k] = x;
                if (n.staffCount() != size || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.augmentationDots() != 0
                        || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n) || clock.ownsNote(id)
                        || n.followingRestBeats() != 0 || n.leadingRestBeats() != (k == 0 && marks.get(staff) ? 1 : 0)
                        || Math.abs(x - centers[k]) > .6 * gap || x - left < 2 * gap) return s;
                if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 2) {
                    if (k != 0 || n.beamCount() != 1 || ++repaired > 1 || !open(ink, w, h, x, n.pageY() * h, gap))
                        return s;
                    n = n.withBeamAndStem(0, n.stemDirection(), 2);
                }
                notes.set(id, n.withLeadingRest(0));
            }
        }
        float tolerance = lines.get(0).gap();
        if (centers[1] - centers[0] < 2 * tolerance) return s;
        for (var r : s.rests()) if (r.measureIndex() == 0 && r.durationBeats() == .5
                && Math.abs(left + span * r.positionInMeasure() - centers[0]) > tolerance) return s;
        if (fragment >= 0) {
            var drop = new BitSet();
            drop.set(fragment);
            notes.remove(fragment);
            return s.withNotes(notes,IntStream.range(0,s.notes().size()).filter(i -> !drop.get(i)).boxed().toList())
                    .withRests(rests).withClockContextSource(clock.withoutUnownedNotes(drop).withoutRestAliases(removed));
        }
        return s.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(clock.withoutRestAliases(removed));
    }

    private static boolean open(byte[] gray, int w, int h, float x, float y, float gap) {
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int rows = 0;
        for (int j = Math.round(y - .32f * gap); j < y + .32f * gap; j++) {
            int clear = 0, flank = 0;
            for (int i = Math.round(x - .65f * gap); i <= x + .65f * gap; i++) {
                if (Math.abs(i - x) < .24f * gap && (gray[j * w + i] & 255) > 190) clear++;
                if ((gray[j * w + i] & 255) < 135) flank |= i < x ? 1 : 2;
            }
            if (flank == 3 && clear > .2 * gap) rows++;
        }
        return rows >= .25 * gap;
    }

    private static ScorePageInterpretation pairedHook(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (score.beamSource().groups().size() < 2
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return score;
        var examples = new ArrayList<ScoreBeamSource.ResolvedGroup>();
        var candidates = new ArrayList<ScoreBeamSource.ResolvedGroup>();
        var notes = score.notes();
        beams: for (var group : score.beamSource().resolve().groups()) {
            var rails = group.source().bridges();
            if (rails.size() != 2 || rails.get(1) != 1 || !group.source().hooks().isEmpty()
                    || rails.get(0) != 7 && rails.get(0) != 3) continue;
            for (int k = 0; k < 3; k++) {
                var col = group.columns().get(k);
                if (!col.usable() || col.owners().size() != 1 || col.source().members().size() != 1) continue beams;
                int id = col.owners().get(0);
                var n = notes.get(id);
                if ((n.beamCount() != (k == 2 ? 1 : Integer.bitCount(rails.get(0)))
                        && !(k == 1 && rails.get(0) == 7 && n.beamCount() == 2))
                        || n.augmentationDots() != (k == 2 ? 1 : 0) || score.clockContextSource().ownsNote(id))
                    continue beams;
            }
            (rails.get(0) == 7 ? examples : candidates).add(group);
        }
        if (examples.isEmpty() || candidates.isEmpty()) return score;
        var lines = new HashMap<Long, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            lines.computeIfAbsent((long) n.measureIndex() << 32 | n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) lines.remove((long) r.measureIndex() << 32 | r.staffIndex());
        for (var line : lines.values()) line.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var edited = new ArrayList<>(notes);
        var source = score.beamSource();
        var beams = new ArrayList<>(source.groups());
        boolean changed = false;
        for (var group : candidates) for (var example : examples) {
            var n = notes.get(group.columns().get(0).owners().get(0));
            var m = notes.get(example.columns().get(0).owners().get(0));
            if (n.staffIndex() != m.staffIndex() || n.measureIndex() == m.measureIndex()) continue;
            var a = lines.get((long) n.measureIndex() << 32 | n.staffIndex());
            var b = lines.get((long) m.measureIndex() << 32 | m.staffIndex());
            if (!matches(notes, a, b, group, example) || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.measureIndex() == 0 && score.openingPickup()) continue;
            var bar = score.measures().get(n.measureIndex());
            if (bar.cadenceQuarterBeats() != 0 || !threeStripes(ink, w, h, bar, n, notes.get(a.get(1)),
                    staffs.get(n.staffIndex()).gap())) continue;
            // A triple bridge can lose its final stripe at one stem only.
            // Require the three printed beams in both copies before restoring it.
            int end = b.get(1);
            if (notes.get(end).beamCount() == 2) {
                if (m.measureIndex() < 0 || m.measureIndex() >= score.measures().size()
                        || !threeStripes(ink,w,h,score.measures().get(m.measureIndex()),m,notes.get(end),
                                staffs.get(n.staffIndex()).gap())) continue;
                edited.set(end,notes.get(end).withBeamCount(3));
            }
            for (int k = 0; k < 2; k++) {
                int id = group.columns().get(k).owners().get(0);
                edited.set(id, notes.get(id).withBeamCount(3));
            }
            var g = group.source();
            beams.set(source.groups().indexOf(g), new ScoreBeamSource.Group(g.id(), g.columns(), List.of(7, 1), g.hooks()));
            changed = true;
            break;
        }
        return !changed ? score : score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withBeamSource(new ScoreBeamSource(beams, source.detachedColumns(), source.noteOrigins()))
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean threeStripes(byte[] ink, int w, int h, MeasureRegion bar,
            ScoreNoteEvent a, ScoreNoteEvent b, float gap) {
        int dir = a.stemDirection();
        if (dir == 0 || b.stemDirection() != dir) return false;
        float span = w * (bar.right() - bar.left());
        float left = w * bar.left() + span * a.positionInMeasure() + dir * .55f * gap;
        float right = w * bar.left() + span * b.positionInMeasure() + dir * .55f * gap;
        float y = h * (a.pageY() + b.pageY()) * .5f;
        if (left < 0 || right >= w || right - left < gap || right - left > gap * 5
                || y < 6 * gap || y + 6 * gap >= h) return false;
        int hits = 0;
        for (int x = Math.round(left); x <= right; x++) {
            int streak = 0, count = 0;
            for (int j = Math.round(gap * 1.5f); j < 5.8f * gap; j++) {
                if ((ink[(Math.round(y) - dir * j) * w + x] & 255) < 145) streak++;
                else {
                    if (streak >= .30 * gap && streak <= .85 * gap) count++;
                    streak = 0;
                }
            }
            if (count == 3) hits++;
        }
        return hits > .45 * (right - left);
    }

    private static boolean matches(List<ScoreNoteEvent> notes, List<Integer> a, List<Integer> b,
            ScoreBeamSource.ResolvedGroup group, ScoreBeamSource.ResolvedGroup example) {
        if (a == null || b == null || a.size() != b.size() || a.size() < 4 || a.size() > 16) return false;
        double span = 0;
        for (int j = 0; j < a.size(); j++) {
            var x = notes.get(a.get(j));
            var y = notes.get(b.get(j));
            if (x.kind() != ScoreNoteEvent.Kind.PITCHED || y.kind() != ScoreNoteEvent.Kind.PITCHED
                    || x.visualSize() != ScoreNoteEvent.VisualSize.FULL || y.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || x.staffStep() != y.staffStep() || x.stemDirection() != y.stemDirection()
                    || Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .035
                    || x.augmentationDots() != y.augmentationDots() || x.tiedFromPrevious() || y.tiedFromPrevious()
                    || x.crossStaffBeam() || y.crossStaffBeam() || x.tupletDivisor() != 1 || y.tupletDivisor() != 1
                    || x.leadingRestBeats() != 0 || y.leadingRestBeats() != 0 || x.followingRestBeats() != 0
                    || y.followingRestBeats() != 0 || ScoreNoteTiming.grace(x) || ScoreNoteTiming.grace(y)) return false;
            if (j < 3) {
                if (group.columns().get(j).owners().get(0).intValue() != a.get(j)
                        || example.columns().get(j).owners().get(0).intValue() != b.get(j)) return false;
            } else if (ScoreNoteTiming.writtenDurationBeats(x) != ScoreNoteTiming.writtenDurationBeats(y)) return false;
            span += j == 1 && y.beamCount() == 2 ? .125 : ScoreNoteTiming.writtenDurationBeats(y);
        }
        return span == 4;
    }
}
