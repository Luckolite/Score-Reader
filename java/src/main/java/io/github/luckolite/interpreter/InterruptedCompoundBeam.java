// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** A dotted pulse in several parts can locate a rest inside a continuous beam. */
final class InterruptedCompoundBeam {
    private InterruptedCompoundBeam() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        int count = lines.size();
        if (count < 4 || count > 8 || page.notes().size() > 1024 || page.meterChanges().size() != 1
                || ink == null || w <= 0 || h <= 0 || ink.length != (long) w * h) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 6 || meter.denominator() != 8) return page;
        for (int i = 0; i < count; i++) {
            var line = lines.get(i);
            if (line.index() != i || line.count() != count || !(line.gap() >= 10 && line.gap() <= 26)) return page;
        }
        var raster = new Raster(ink, w, h);
        if (page.notes().size() < 4) return page;
        var rows = new java.util.TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            rows.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var occupied = new BitSet();
        for (var r : page.rests()) if (r.measureIndex() >= 0 && r.measureIndex() < page.measures().size())
            occupied.set(r.measureIndex());
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var removed = new BitSet();
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= page.measures().size() || (m == 0 && page.openingPickup())
                    || page.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var bar = page.measures().get(m);
            float span = (bar.right() - bar.left()) * w;
            if (!(span > 0)) continue;
            var pulse = new Pulse(raster, lines, bar.left() * w, span);
            if (!pulse.solo(page, entry.getValue()) && (occupied.get(m) || !pulse.read(page, entry.getValue())))
                continue;
            for (var row : pulse.support) {
                for (int k = 0; k < 3; k++) {
                    int index = row.get(k);
                    var n = notes.get(index);
                    notes.set(index, n.withBeamDotsAndStem(k == 2 ? 1 : 0, k == 0 ? 1 : 0, n.stemDirection(),
                            k == 2 ? 0 : 1));
                }
            }
            removed.or(pulse.aliases);
            int id = pulse.lead.get(pulse.lead.size() - 3);
            var second = notes.get(id);
            if (pulse.lead.size() == 3) notes.add(second.withBeamDotsAndStem(1, 0, 1, 0).withPositionInMeasure(pulse.first)
                    .withArticulations(0).withFollowingRest(0));
            notes.set(id, second.withBeamDotsAndStem(1, 0, 1, 0).withFollowingRest(.25f));
            int shortNote = pulse.lead.get(pulse.lead.size() - 2);
            notes.set(shortNote, notes.get(shortNote).withBeamCount(2));
            int close = pulse.lead.get(pulse.lead.size() - 1);
            notes.set(close, notes.get(close).withBeamDotsAndStem(0, 1, 1, 1));
            rests.add(new ScoreRestEvent(m, pulse.rest, second.pageY() - lines.get(second.staffIndex()).gap() / h,
                    2f * lines.get(second.staffIndex()).gap() / h, second.staffIndex(), count, .25));
        }
        if (rests.size() == page.rests().size()) return page;
        var owners = new ArrayList<Integer>();
        for (int j = 0; j < notes.size(); j++) if (!removed.get(j)) owners.add(j);
        owners.sort(Comparator.comparingInt((Integer i) -> notes.get(i).measureIndex())
                .thenComparingDouble(i -> notes.get(i).positionInMeasure()));
        var edited = owners.stream().map(notes::get).toList();
        owners.replaceAll(i -> i < page.notes().size() ? i : -1);
        return page.withNotes(edited, owners).withRests(rests)
                .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
    }

    private static final class Pulse {
        final Raster g;
        final List<PlayingTechniqueDetector.Staff> lines;
        final float left, span;
        final BitSet aliases = new BitSet();
        final List<List<Integer>> support = new ArrayList<>();
        List<Integer> lead;
        float first, rest;

        Pulse(Raster raster, List<PlayingTechniqueDetector.Staff> lines, float left, float span) {
            g = raster;
            this.lines = lines;
            this.left = left;
            this.span = span;
        }

        // A lone active part has no shared onset grid. Require all four heads,
        // a printed terminal dot and a local double beam at the third shaft.
        boolean solo(ScorePageInterpretation page, List<Integer> ids) {
            if (ids.size() < 4 || ids.size() > lines.size() + 3) return false;
            var notes = page.notes();
            var active = new ArrayList<Integer>();
            for (int id : ids) {
                var n = notes.get(id);
                if (n.stemDirection() == 0 && n.beamCount() == 0) continue;
                if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.stemDirection() != 1 || n.crossStaffBeam() || n.tupletDivisor() != 1
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                        || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                        || page.clockContextSource().ownsNote(id)) return false;
                active.add(id);
            }
            if (active.size() != 4) return false;
            active.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a = notes.get(active.get(0));
            var b = notes.get(active.get(1));
            var c = notes.get(active.get(2));
            var d = notes.get(active.get(3));
            for (int id : ids) {
                var n = notes.get(id);
                if (n.staffIndex() == a.staffIndex() && (n.stemDirection() == 0 || n.staffStep() != a.staffStep()
                        || n.writtenAccidental() != 2 || n.augmentationDots() > (n == d ? 1 : 0))) return false;
                if (n.staffIndex() != a.staffIndex() && n.stemDirection() != 0) return false;
            }
            for (var r : page.rests())
                if (r.measureIndex() == a.measureIndex() && r.staffIndex() == a.staffIndex()) return false;
            if (a.beamCount() != 1 || b.beamCount() != 2 || c.beamCount() != 1
                    || d.beamCount() != 0 || d.unbeamedDurationBeats() != 1) return false;
            float gap = lines.get(a.staffIndex()).gap(), y = d.pageY() * g.h;
            if ((b.positionInMeasure() - a.positionInMeasure()) * span < 2 * gap
                    || (c.positionInMeasure() - b.positionInMeasure()) * span < 3 * gap
                    || (d.positionInMeasure() - c.positionInMeasure()) * span < 1.7 * gap) return false;
            float x = left + c.positionInMeasure() * span;
            rest = (b.positionInMeasure() + c.positionInMeasure()) * .5f;
            if (!g.dot(left + d.positionInMeasure() * span, y, gap, d.staffStep())
                    || !g.interrupted(left + a.positionInMeasure() * span, x, left + rest * span, y, gap)) return false;
            lead = active;
            return true;
        }

        // In an ensemble the matching accompaniment can supply the missing
        // downbeat, provided a head and stem also survive on the leading row.
        boolean read(ScorePageInterpretation page, List<Integer> ids) {
            int size = lines.size();
            if (ids.size() < 3 * size || ids.size() > 4 * size + 2) return false;
            var parts = new ArrayList<List<Integer>>();
            for (int k = 0; k < size; k++) parts.add(new ArrayList<>());
            var notes = page.notes();
            for (int i : ids) {
                var n = notes.get(i);
                int k = n.staffIndex();
                if (k < 0 || k >= size || n.staffCount() != size || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.boundaryTies() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || page.clockContextSource().ownsNote(i)) return false;
                var line = lines.get(k);
                if (k == size - 1 && n.pageY() * g.h > line.bottom() + line.gap() * 1.4
                        && g.dynamic(n, line, left + span * n.positionInMeasure())) aliases.set(i);
                else parts.get(k).add(i);
            }
            float middle = 0, end = 0;
            for (int k = 0; k < size; k++) {
                var row = parts.get(k);
                row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                if (row.size() < 3) return false;
                var a = notes.get(row.get(0));
                var b = notes.get(row.get(1));
                var c = notes.get(row.get(2));
                float gap = lines.get(k).gap();
                if (row.size() != 3 || b.positionInMeasure() < .42f || a.positionInMeasure() > .2f || c.augmentationDots() == 1) {
                    if (lead != null) return false;
                    lead = row;
                    continue;
                }
                for (int index : row) {
                    var n = notes.get(index);
                    if (ScoreNoteTiming.grace(n) || n.unbeamedDurationBeats() > 1
                            || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
                }
                if (a.positionInMeasure() > .2 || b.positionInMeasure() > .72 || c.positionInMeasure() < .8
                        || a.staffStep() != b.staffStep() || a.tiedFromPrevious() || c.tiedFromPrevious()
                        || a.beamCount() > 1 || c.beamCount() > 2
                        || b.beamCount() > 1 && !g.bareStem(left + b.positionInMeasure() * span, b.pageY() * g.h, gap, b.stemDirection())
                        || b.augmentationDots() > 0 || c.augmentationDots() > 0
                        || a.stemDirection() == 0 || b.stemDirection() == 0 || c.stemDirection() == 0
                        || !g.dot(left + span * a.positionInMeasure(), a.pageY() * g.h, gap, a.staffStep())) return false;
                if (!support.isEmpty() && (Math.abs(first - a.positionInMeasure()) * span > gap * .55
                        || Math.abs(middle - b.positionInMeasure()) * span > gap * .55
                        || Math.abs(end - c.positionInMeasure()) * span > gap * .55)) return false;
                first = a.positionInMeasure();
                middle = b.positionInMeasure();
                end = c.positionInMeasure();
                support.add(row);
            }
            if (lead == null || support.size() < 3) return false;
            var last = notes.get(lead.get(lead.size() - 1));
            float gap = lines.get(last.staffIndex()).gap();
            if (Math.abs(middle - last.positionInMeasure()) * span > .55 * gap
                    || last.augmentationDots() > 1 || last.beamCount() > 1 || last.unbeamedDurationBeats() > 1) return false;
            float close = left + last.positionInMeasure() * span;
            if ((last.augmentationDots() != 1 || last.beamCount() != 0)
                    && (!g.dot(close, last.pageY() * g.h, gap, last.staffStep())
                    || !g.bareStem(close, last.pageY() * g.h, gap, 1))) return false;
            for (int id : lead) {
                var n = notes.get(id);
                if (n.staffStep() != last.staffStep() && (ScoreNoteTiming.grace(n) || n.stemDirection() == 0)
                        && n.positionInMeasure() > first && n.positionInMeasure() < middle) aliases.set(id);
            }
            lead.removeIf(aliases::get);
            int count = lead.size();
            if (count < 3 || count > 4) return false;
            for (int i = 0; i < count; i++) {
                var n = notes.get(lead.get(i));
                if (n.staffStep() != last.staffStep() || n.tiedFromPrevious() || n.stemDirection() != 1
                        || (i < count - 1 && n.augmentationDots() > 0 && (i != count - 3
                        || n.augmentationDots() != 1 || g.dot(left + span * n.positionInMeasure(), n.pageY() * g.h,
                                gap, n.staffStep())))
                        || i < count - 1 && n.beamCount() != (i == count - 2 ? 2 : 1)
                        || ScoreNoteTiming.grace(n) || n.writtenAccidental() != 2) return false;
            }
            float second = notes.get(lead.get(count - 3)).positionInMeasure();
            float third = notes.get(lead.get(count - 2)).positionInMeasure();
            if (count == 4 && Math.abs(first - notes.get(lead.get(0)).positionInMeasure()) * span > .6 * gap
                    || (second - first) * span < 2 * gap || (third - second) * span < 3 * gap
                    || (middle - third) * span < 1.7 * gap) return false;
            rest = (second + third) * .5f;
            for (int id : ids) {
                if (!aliases.get(id)) continue;
                var n = notes.get(id);
                if (n.staffIndex() != last.staffIndex()) continue;
                float dy = (last.pageY() - n.pageY()) * g.h / gap;
                boolean ornament = ScoreNoteTiming.grace(n) && dy > .55 && dy < 1.7
                        && Math.abs(n.positionInMeasure() - rest) * span < gap;
                boolean beam = n.stemDirection() == 0 && dy > 2.3 && dy < 3.8
                        && Math.abs(n.positionInMeasure() - third) * span < gap;
                if (!ornament && !beam) return false;
            }
            return g.interrupted(left + first * span, left + third * span, left + rest * span,
                    last.pageY() * g.h, gap);
        }
    }

    private record Raster(byte[] ink, int w, int h) {
        boolean dark(float x, float y) {
            int i = Math.round(x), j = Math.round(y);
            return i >= 0 && i < w && j >= 0 && j < h && (ink[j * w + i] & 255) < 150;
        }

        // A dynamic below the bottom staff has either a loop without a ledger
        // or two thin arms opening away from a joined tip.
        boolean dynamic(ScoreNoteEvent n, PlayingTechniqueDetector.Staff line, float x) {
            float gap = line.gap(), y = n.pageY() * h;
            if (n.positionInMeasure() < .18 && (ScoreNoteTiming.grace(n) || n.stemDirection() == 0)) {
                for (float j = .7f; j < 1.25f; j += .08f)
                    if (dark(x - gap * .8f, line.bottom() + j * gap)) return false;
                if (!dark(x, y) || !dark(x, y - gap)) return false;
                for (float dx = .5f; dx <= 1; dx += .1f) {
                    float right = x + dx * gap;
                    if (!dark(right, y - gap) && dark(right, y - .6f * gap)
                            && dark(right, y - 1.4f * gap)) return true;
                }
                return false;
            }
            if (n.positionInMeasure() <= .93 || n.stemDirection() != 0 || !dark(x - .8f * gap, y)) return false;
            for (float j = -.15f; j <= .25f; j += .08f) {
                float tip = y + j * gap, right = x + .85f * gap;
                if (!dark(right, tip) && dark(right, tip - gap * .36f)
                        && dark(right, tip + gap * .36f) && dark(x, tip)) return true;
            }
            return false;
        }

        // Slur or staff intersections can register as flags. A clear shaft
        // with white space beside its tip rules out a flag on that side.
        boolean bareStem(float x, float y, float gap, int dir) {
            for (float dx = .3f; dx < .84f; dx += .05f) {
                int shaft = 0, clear = 0;
                for (float j = .6f; j < 3.2f; j += .1f) {
                    float at = y - dir * j * gap;
                    if (dark(x + dir * dx * gap, at)) shaft++;
                    if (j > 1.7f && !dark(x + (dir * dx + .5f) * gap, at)) clear++;
                }
                if (shaft >= 21 && clear >= 8) return true;
            }
            return false;
        }

        boolean dot(float x, float y, float gap, int step) {
            if ((step & 1) == 0) y -= gap * .5f;
            for (float dy = -.1f; dy < .21f; dy += .1f)
                for (float dx = 1.1f; dx <= 1.55f; dx += .1f) {
                    float a = x + dx * gap, b = y + dy * gap;
                    if (dark(a, b) && dark(a - .1f * gap, b) && dark(a + .1f * gap, b)
                            && !dark(a - .45f * gap, b) && !dark(a + .45f * gap, b)) return true;
                }
            return false;
        }

        boolean interrupted(float first, float third, float rest, float y, float gap) {
            int head = 0, shaft = 0, rail = 0, mark = 0;
            for (float t = -.4f; t <= .41f; t += .08f)
                if (dark(first + t * gap, y)) head++;
            for (float dx = .28f; dx <= .85f; dx += .06f) {
                int hits = 0;
                for (float j = .5f; j <= 3; j += .125f) if (dark(first + dx * gap, y - j * gap)) hits++;
                shaft = Math.max(shaft, hits);
            }
            for (float dy = 2.7f; dy <= 3.8f; dy += .1f) {
                int hits = 0;
                for (int x = 1; x <= 10; x++)
                    if (dark(first + (third - first) * x / 10, y - dy * gap)
                            && dark(first + (third - first) * x / 10, y - (dy + .35f) * gap)) hits++;
                rail = Math.max(rail, hits);
            }
            for (int i = -5; i <= 5; i++)
                if (dark(rest + i * .1f * gap, y - gap) && dark(rest + i * .1f * gap, y)) mark++;
            int hook = 0;
            for (float dx = -.5f; dx <= .1f; dx += .1f)
                if (dark(third + dx * gap, y - 2.3f * gap) && dark(third + dx * gap, y - 2.55f * gap))
                    hook++;
            return head >= 8 && shaft >= 18 && rail >= 8 && mark >= 2 && hook >= 3;
        }
    }
}
