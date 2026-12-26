// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** A short dark cap and descending curved tail can identify an undotted handwritten eighth rest. */
final class RepeatedCurvedEighthRests {
    private RepeatedCurvedEighthRests() {}

    private record Slice(double depth, double center, double radius) {}
    private static final List<Slice> TAIL = List.of(
            new Slice(.60, .28, .58), new Slice(1.03, .25, .57),
            new Slice(1.45, .10, .56), new Slice(1.85, -.09, .68),
            new Slice(2.25, -.36, .72), new Slice(2.65, -.57, .68),
            new Slice(2.95, -.71, .65));

    private record Cap(int x, int y, int width, int support) {}
    private record Lane(int index, int count) {}
    private record Mark(int measure, Lane lane, float position, float y, float height) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int width, int height, List<PlayingTechniqueDetector.Staff> rows) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || rows.size() < 3 || score.measures().size() < 2
                || score.measures().size() > 64 || score.notes().size() > 4096) return score;
        var marks = new ArrayList<Mark>();
        var meter = inherited;
        for (int m = 0; m < score.measures().size(); m++) {
            for (var change : score.meterChanges()) if (change.measureIndex() == m) meter = change;
            var bar = score.measures().get(m);
            if (meter == null || meter.numerator() != 6 || meter.denominator() != 8
                    || (m == 0 && score.openingPickup()) || bar.cadenceQuarterBeats() != 0) continue;
            int measure = m;
            for (var row : rows) {
                float g = row.gap();
                if (row.count() < 3 || g < 9 || g > 24 || row.top() < bar.top() * height
                        || row.bottom() > bar.bottom() * height) continue;
                var notes = score.notes().stream().filter(n -> n.measureIndex() == measure
                        && n.staffIndex() == row.index() && n.staffCount() == row.count()
                        && n.kind() == ScoreNoteEvent.Kind.PITCHED
                        && n.pageY() * height > row.top() - 2 * g
                        && n.pageY() * height < row.bottom() + 2 * g && !ScoreNoteTiming.grace(n)).toList();
                if (notes.size() < 3 || notes.size() > 16) continue;
                if (score.rests().stream().anyMatch(r -> r.measureIndex() == measure
                        && r.staffIndex() == row.index() && r.staffCount() == row.count()
                        && r.positionInMeasure() > .5f)) continue;
                float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
                float last = notes.stream().map(ScoreNoteEvent::positionInMeasure).max(Float::compare).orElse(0f);
                if (last < .76f || span < 9 * g) continue;
                int l = Math.round(left + .55f * span);
                int r = Math.round(Math.min(left + .85f * span, left + last * span - 1.25f * g));
                int t = Math.round(row.bottom() - 3.65f * g), b = Math.round(row.bottom() - .25f * g);
                var a = caps(new LoopedDownFlags.Ink(gray, width, height, g), l, r, t, b);
                var source = caps(new LoopedDownFlags.Ink(raw, width, height, g), l, r, t, b);
                Cap match = null;
                boolean multiple = false;
                for (var cap : a) {
                    if (source.stream().noneMatch(p -> Math.abs(p.x() - cap.x()) <= .46f * g
                            && Math.abs(p.y() - cap.y()) <= .28f * g)) continue;
                    float head = cap.x() - .5f * cap.width();
                    if (notes.stream().anyMatch(n -> Math.abs(left + span * n.positionInMeasure() - head) < 1.05f * g
                            && n.pageY() * height >= cap.y() - .75f * g
                            && n.pageY() * height <= cap.y() + 3.12f * g)) continue;
                    if (match != null && (Math.abs(match.x() - cap.x()) > .85f * g
                            || Math.abs(match.y() - cap.y()) > .65f * g)) {
                        multiple = true;
                        break;
                    }
                    if (match == null || cap.support() > match.support()) match = cap;
                }
                if (match == null || multiple) continue;
                float x = (match.x() - .38f * match.width() - left) / span;
                marks.add(new Mark(m, new Lane(row.index(), row.count()), x,
                        (match.y() + 1.2f * g) / height, 2.75f * g / height));
            }
        }
        var repeated = new HashMap<Lane, Integer>();
        var paired = marks.stream().filter(a -> marks.stream().anyMatch(b -> a.measure() == b.measure()
                && a.lane().count() == b.lane().count() && a.lane().index() != b.lane().index()
                && Math.abs(a.position() - b.position()) < .135f)).toList();
        for (var mark : paired) repeated.merge(mark.lane(), 1, Integer::sum);
        var rests = new ArrayList<>(score.rests());
        paired.stream().filter(m -> repeated.get(m.lane()) >= 2)
                .sorted(Comparator.comparingInt(Mark::measure).thenComparingInt(m -> m.lane().index()))
                .map(m -> new ScoreRestEvent(m.measure(), m.position(), m.y(), m.height(),
                        m.lane().index(), m.lane().count(), .5))
                .forEach(rests::add);
        if (rests.size() == score.rests().size()) return score;
        return score.withRests(rests).withClockContextSource(score.clockContextSource().withRestCount(rests.size()));
    }

    private static List<Cap> caps(LoopedDownFlags.Ink ink, int left, int right, int top, int bottom) {
        if (left < 2 || top < 2 || right <= left || bottom <= top || right + ink.dx(2) >= ink.w()
                || bottom + ink.dx(3.1) >= ink.h()) return List.of();
        var found = new ArrayList<Cap>();
        int minWidth = (int) Math.ceil(.85 * ink.gap()), maxWidth = (int) Math.floor(2.9 * ink.gap());
        for (int y = top; y < bottom; y++) {
            int x = left;
            while (x < right) {
                while (x < right && !ink.dark(x, y, 112)) x++;
                int start = x;
                while (x < right && ink.dark(x, y, 112)) x++;
                int width = x - start;
                if (width < minWidth || width > maxWidth || start == left || x == right
                        || Math.max(ink.band(y - 1, start, x - 1, 112), ink.band(y + 1, start, x - 1, 112))
                            < .65f * width) continue;
                int support = tail(ink, x - 1, y, 1);
                if (support < 5) support = tail(ink, x - 1, y, .98);
                if (support >= 5) found.add(new Cap(x - 1, y, width, support));
            }
        }
        return found;
    }

    private static int tail(LoopedDownFlags.Ink ink, int x, int y, double scale) {
        int supporting = 0, upper = 0, bend = Integer.MIN_VALUE, tip = Integer.MAX_VALUE;
        for (int i = 0; i < TAIL.size(); i++) {
            var section = TAIL.get(i);
            int row = y + ink.dx(section.depth() * scale);
            int middle = x + Math.round((float) (section.center() * ink.gap()));
            int radius = ink.dx(section.radius());
            int columns = 0, sum = 0;
            for (int u = middle - radius; u <= middle + radius; u++) {
                int hits = 0;
                for (int v = row - 1; v <= row + 1; v++) if (ink.dark(u, v, 150)) hits++;
                if (hits >= 2) {
                    columns++;
                    sum += u;
                }
            }
            if (columns == 0 || columns > ink.dx(.45)) continue;
            int center = Math.round((float) sum / columns);
            supporting++;
            if (i < 3) {
                upper++;
                bend = Math.max(bend, center);
            }
            if (i >= 4) tip = Math.min(tip, center);
        }
        return upper >= 2 && tip != Integer.MAX_VALUE && bend - tip >= .38 * ink.gap() ? supporting : 0;
    }
}
