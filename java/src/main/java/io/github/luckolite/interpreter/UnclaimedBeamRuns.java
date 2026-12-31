// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Recover whole runs from independently visible stems when no beam anchors survived. */
final class UnclaimedBeamRuns {
    private UnclaimedBeamRuns() {}

    private record Column(List<Integer> owners, float x, float y, float far, int levels, boolean centered) {}
    private record Tip(int x, int y) {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] ink, byte[] raw, int w, int h) {
        var source = score.beamSource();
        var notes = score.notes();
        if (w < 1 || h < 1 || ink == null || raw == null || raw == ink || ink.length != (long) w * h || raw.length != ink.length
                || notes.size() > 4096 || source.noteOrigins().size() != notes.size()) return score;
        if (notes.stream().noneMatch(n -> n.staffCount() == 1 && n.beamCount() > 0)) return score;
        int page = -1;
        for (var o : source.noteOrigins()) if (o.isPresent()) {
            if (page >= 0 && page != o.get().pageIndex()) return score;
            page = o.get().pageIndex();
        }
        if (page < 0) return score;
        var rests = new HashSet < Integer>();
        for (var rest : score.rests()) rests.add(rest.measureIndex());
        var bars = new LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                bars.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (var e : bars.entrySet()) {
            var row = e.getValue();
            if (row.size() < 3 || row.size() > 24 || row.stream().anyMatch(i -> source.noteOrigins().get(i).isPresent()
                    || notes.get(i).staffCount() != 1 || notes.get(i).staffIndex() != 0)
                    || rests.contains(e.getKey())) continue;
            var bar = score.measures().get(e.getKey());
            float gap = (bar.bottom() - bar.top()) * h / 8.2f;
            if (!(gap >= 9 && gap <= 32)) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var recovered = run(notes, row, bar, gap, ink, raw, w, h, page);
            if (recovered != null) groups.addAll(recovered);
        }
        if (groups.isEmpty()) return score;
        var merged = PrintedBeamSource.supplement(source, ScoreBeamSource.capture(page, notes.size(), groups, List.of()), page);
        return merged.groups().size() == source.groups().size() + groups.size() ? score.withBeamSource(merged) : score;
    }

    private static List<ScoreBeamSource.Group> run(List<ScoreNoteEvent> notes, List<Integer> row,
            MeasureRegion bar, float g, byte[] ink, byte[] raw, int w, int h, int page) {
        float span = (bar.right() - bar.left()) * w;
        var cols = new ArrayList<Column>();
        int direction = 0;
        boolean triplet = notes.get(row.get(0)).tupletDivisor() == 3;
        for (int j = 0; j < row.size(); ) {
            int i = row.get(j++);
            var n = notes.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.augmentationDots() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (triplet && cols.size() == 3 && j == row.size() && n.beamCount() == 0
                    && n.tupletDivisor() == 1 && (n.positionInMeasure() - notes.get(row.get(j - 2)).positionInMeasure()) * span > g)
                break;
            if (n.tupletDivisor() != (triplet ? 3 : 1) || n.tupletNormalNotes() != (triplet ? 2 : 1)) return null;
            float x = bar.left() * w + n.positionInMeasure() * span, y = n.pageY() * h;
            if (!(x > 2 * g && x < w - 2 * g && y > 2 * g && y < h - 2 * g)) return null;
            if (!cols.isEmpty() && x - cols.get(cols.size() - 1).x < .65f * g) {
                var c = cols.remove(cols.size() - 1);
                if (triplet || c.centered || c.owners.size() != 1 || Math.abs(x - c.x) > .23f * g || Math.abs(y - c.y) < g) return null;
                if (direction != 0 && n.stemDirection() == -direction && c.levels == 2 && n.beamCount() < 2
                        && (y - c.y) * direction > 2 * g) {
                    cols.add(c);
                    continue;
                }
                if (n.stemDirection() != direction || n.beamCount() != c.levels || c.levels != 1) return null;
                cols.add(new Column(List.of(c.owners.get(0), i), (x + c.x) / 2, direction > 0 ? Math.min(y, c.y) : Math.max(y, c.y),
                        direction > 0 ? Math.max(y, c.y) : Math.min(y, c.y), 1, false));
                continue;
            }
            if (n.beamCount() < 1 || n.beamCount() > 2) return null;
            boolean center = n.stemDirection() == 0;
            if (center && (!ScoreSharedUnison.heads(ink, w, x, y, g) || !ScoreSharedUnison.heads(raw, w, x, y, g))) return null;
            if (!center) {
                if (direction != 0 && direction != n.stemDirection()) return null;
                direction = n.stemDirection();
            }
            cols.add(new Column(List.of(i), x, y, y, n.beamCount(), center));
        }
        if (direction == 0 || cols.isEmpty()) return null;
        // Read only complete, uniform patterns. A centered shaft belongs to a
        // double head, and the opposite voice at a shared attack stays independent.
        boolean stacked = cols.stream().allMatch(c -> c.owners.size() == 2 && c.levels == 1);
        boolean shared = cols.stream().anyMatch(Column::centered);
        int length = stacked ? 2 : triplet || shared ? 3 : 4;
        if (triplet && (stacked || shared) || cols.size() % length != 0 || triplet && cols.size() != 3 || !triplet && cols.size() < length * 2) return null;
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int j = 0; j < cols.size(); j += length) {
            var run = cols.subList(j, j + length);
            for (int i = 0; i < length; i++) {
                var c = run.get(i);
                int expected = stacked || triplet || shared && i == 0 ? 1 : 2;
                if (c.levels != expected || c.centered != (shared && i != 1)) return null;
            }
            if (!visible(run, ink, w, h, g, direction) || !visible(run, raw, w, h, g, direction)) return null;
            var columns = run.stream().map(c -> new ScoreBeamSource.Column(c.owners.stream()
                    .map(i -> new ScoreBeamSource.Anchor(page, i)).toList())).toList();
            var bridges = shared ? List.of(1, 3) : Collections.nCopies(length - 1, stacked || triplet ? 1 : 3);
            groups.add(new ScoreBeamSource.Group("unclaimed-run:" + page + ":" + run.get(0).owners.get(0), columns, bridges, List.of()));
        }
        return groups;
    }

    private static boolean visible(List<Column> run, byte[] ink, int w, int h, float g, int dir) {
        var a = tip(run.get(0), ink, w, h, g, dir);
        var b = tip(run.get(run.size() - 1), ink, w, h, g, dir);
        if (a == null || b == null || b.x <= a.x || Math.abs(b.y - a.y) > .8f * (b.x - a.x)) return false;
        float slope = (b.y - a.y)/(float)(b.x - a.x);
        // The ends of the printed rail must be visible, even if a longer run
        // could also fit these nominal durations.
        if (continues(ink, w, h, a, slope, g, -1) || continues(ink, w, h, b, slope, g, 1)) return false;
        Tip prev = a;
        for (int k = 1; k < run.size(); k++) {
            var c = run.get(k);
            var t = k == run.size() - 1 ? b : tip(c, ink, w, h, g, dir);
            // A mark above an interior stem can touch its tip. Accept the crossing
            // only when the shaft reaches both independently established rails.
            if (t != null && k < run.size() - 1 && c.levels == 2 && run.get(k - 1).levels == 2 && run.get(k + 1).levels == 2 && dir * (a.y + slope * (t.x - a.x) - t.y) > .6f * g
                    && dir * (a.y + slope * (t.x - a.x) - t.y) < 1.5f * g)
                t = new Tip(t.x, Math.round(a.y + slope * (t.x - a.x)));
            if (t == null || Math.abs(t.y - a.y - slope * (t.x - a.x)) > .6f * g || t.x - prev.x < 1.25f * g || t.x - prev.x > 4 * g) return false;
            int count = Math.min(c.levels, run.get(k - 1).levels);
            int margin = Math.round(.25f * g), hits = 0, second = 0, total = 0;
            for (int x = prev.x + margin; x <= t.x - margin; x++) {
                int y = Math.round(a.y + slope * (x - a.x));
                if (thick(ink, w, h, x, y, g)) hits++;
                if (thick(ink, w, h, x, y + dir * Math.round(g * .79f), g)) second++;
                total++;
            }
            if (hits < .85f * total || (count == 2 ? second < .85f * total : second > .35f * total)) return false;
            prev = t;
        }
        return true;
    }

    private static boolean continues(byte[] ink, int w, int h, Tip t, float slope, float g, int side) {
        int hits = 0;
        for (int i = Math.round(g * .32f); i <= Math.round(g * .82f); i++)
            if (thick(ink, w, h, t.x + side * i, Math.round(t.y + side * i * slope), g)) hits++;
        return hits >= .35f * g;
    }

    private static boolean thick(byte[] ink, int w, int h, int x, int y, float g) {
        int radius = Math.round(.32f * g), dark = 0;
        if (y < radius || y >= h - radius) return false;
        for (int i = y - radius; i <= y + radius; i++)if ((ink[i * w + x]&255) < 155) dark++;
        return dark >= .32f * g;
    }

    private static Tip tip(Column c, byte[] ink, int w, int h, float g, int dir) {
        int x = Math.round(c.x+(c.centered ? 0 : dir * .52f * g)), y = Math.round(c.y);
        int reach = Math.round(10 * g), start = -Math.round(Math.abs(c.far - c.y)) + Math.round(.25f * g);
        int best = 0, bx = 0;
        int margin = Math.round(.2f * g);
        for (int dx = -margin; dx <= margin; dx++) {
            int misses = 0, d = start;
            for (; d <= reach; d++) {
                int row = y - dir * d;
                if (row < 0 || row >= h) break;
                int q = row * w + x + dx;
                if (Math.min(ink[q]&255, Math.min(ink[q - 1]&255, ink[q + 1]&255)) < 200) misses = 0;
                else if (++misses == 2) break;
            }
            if (d > best && d <= reach) {
                best = d;
                bx = x + dx;
            }
        }
        return best < 2.4f * g ? null : new Tip(bx, Math.round(y - dir * (best - 2 - .24f * g)));
    }
}
