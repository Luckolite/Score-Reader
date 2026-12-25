// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** On shallow ledger runs a downstem can mask the attack and leave a dash as the apparent head. */
final class ShallowLedgerRun {
    private ShallowLedgerRun() {}

    record Head(int x, int y, int step, int top) {}
    record Line(int first, int last) {}

    static List<Head> heads(byte[] labels, byte[] gray, byte[] raw, int w, int h, float top, float g) {
        var heads = new ArrayList<Head>();
        if (w < 6L * h || w > 4608 || g < 10 || g > 28 || top < 3 * g || top + 5 * g >= h
                || labels == null || gray == null || raw == null || gray.length != (long) w * h
                || labels.length != gray.length || raw.length != gray.length) return heads;
        int start = -1;
        for (int i = Math.round(3 * g); i < w - 3 * g; i++) {
            int count = 0;
            for (int y = Math.round(top + .1f * g); y < top + 1.6f * g; y++)
                if (labels[y * w + i] == 1) count++;
            if (count >= Math.round(.6f * g)) {
                if (start < 0) start = i;
                continue;
            }
            if (start < 0) continue;
            int x = (start + i) / 2, thickness = i - start;
            start = -1;
            if (thickness >= .84f * g) continue;
            var a = read(gray, w, x, top, g, 163);
            if (a == null) continue;
            var b = read(raw, w, x, a.top, g, 190);
            if (b != null && b.step == a.step && Math.abs(a.y - b.y) < .23f * g) heads.add(a);
        }
        return heads;
    }

    static Head read(byte[] ink, int w, int x, float nominal, float g, int threshold) {
        if (nominal < .8f * g || nominal + 4.8f * g + 1 >= ink.length / w || x < 3 * g || x + 3 * g >= w) return null;
        int best = 0, top = 0;
        for (int y = Math.round(nominal - .77f * g); y <= nominal + .77f * g; y++) {
            int hits = 0;
            for (int row = 0; row < 5; row++) {
                int p = Math.round(y + row * g) * w + x;
                for (int i = -Math.round(2.5f * g); i <= 2.5f * g; i++)
                    if ((ink[p + i] & 255) < threshold) hits++;
            }
            if (hits > best) { best = hits; top = y; }
        }
        if (best < 13 * g) return null;
        int start = Math.round(top + .6f * g);
        outer: for (; start > 0; start--) {
            int p = start * w + x;
            for (int i = -Math.round(.26f * g); i <= Math.round(.26f * g); i++)
                if ((ink[p + i] & 255) < threshold) continue outer;
            break;
        }
        start++;
        if (start < 2 || top - start < 1.32f * g || top - start > 4 * g) return null;
        int count = 0, first = -1, last = 0, beginning = -1, widest = 0, core = 0;
        for (int y = start; y <= top; y++) {
            int l = 0, r = 0;
            for (int i = 1; i <= Math.round(1.24f * g); i++) {
                if ((ink[y * w + x - i] & 255) < threshold) l++;
                if ((ink[y * w + x + i] & 255) < threshold) r++;
            }
            if (y - start < .8f * g && l + r >= .50f * g) core++;
            if (y < Math.round(top - .24f * g) && l >= .23f * g && r >= .23f * g && l + r >= 1.12f * g) {
                if (beginning < 0) beginning = y;
                if (first < 0) widest = Math.max(widest, l + r);
            } else if (beginning >= 0) {
                if (y - beginning >= .19f * g) {
                    if (y - beginning > .82f * g || count > 0 && beginning - last > 1.35f * g) return null;
                    if (first < 0) first = beginning;
                    last = y;
                    count++;
                }
                beginning = -1;
            }
        }
        if (count < 1 || count > 2 || top - last > 1.2f * g || core < .39f * g) return null;
        boolean onLine = first - start < .61f * g && widest > 1.8f * g;
        if (!onLine && first - start < .89f * g) return null;
        return new Head(x, start + Math.round((onLine ? .60f : .37f) * g), 8 + 2 * count + (onLine ? 0 : 1), top);
    }
    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, byte[] source,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs, int page) {
        if (page < 0 || score.clockContextSource().noteCount() != score.notes().size()
                || !score.clockContextSource().voiceGroups().isEmpty() || staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1 || !score.beamSource().groups().isEmpty()
                || !score.beamSource().detachedColumns().isEmpty() || score.notes().size() < 3
                || score.notes().stream().filter(n -> n.staffStep() >= 8).count() < 2) return score;
        var staff = staffs.get(0);
        float g = staff.gap();
        var heads = heads(labels, gray, source, w, h, staff.top(), g);
        if (heads.size() < 6 || heads.size() > 64) return score;
        var notes = score.notes();
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        int pos = 0, runs = 0;
        var groups = new ArrayList<ScoreBeamSource.Group>();
        int begin = score.beamSource().noteOrigins().stream().flatMap(java.util.Optional::stream)
                .filter(a -> a.pageIndex() == page).mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1) + 1;
        if ((long) begin + notes.size() + heads.size() >= ScoreBeamSource.MAX_NOTES) return score;
        for (int m = 0; m < score.measures().size(); m++) {
            int start = pos;
            while (pos < notes.size() && notes.get(pos).measureIndex() == m) pos++;
            var bar = score.measures().get(m);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            var group = heads.stream().filter(p -> p.x >= left && p.x < left + span).toList();
            var prior = notes.subList(start, pos);
            if (runs >= 2 && group.isEmpty() && prior.size() == 1
                    && script(score.clockContextSource(), start, prior.get(0), gray, source, w, h, left, span, g)) continue;
            if (group.size() >= 3 && java.util.stream.IntStream.range(start, pos).noneMatch(score.clockContextSource()::ownsNote)
                     && group.size() <= 10 && !prior.isEmpty()
                    && prior.stream().allMatch(n -> n.stemDirection() <= 0 && n.articulations() == 0
                    && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && !n.crossStaffBeam()
                    && n.beamCount() > 0 && !n.tiedFromPrevious()
                    && n.augmentationDots() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.tupletDivisor() == 1 && n.boundaryTies() == 0 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && group.stream().anyMatch(p -> Math.abs(left + span * n.positionInMeasure() - p.x) < 1.14f * g))) {
                var found = readGroup(group, gray, source, w, h, g, m, left, span, prior.get(0).clefBottomDiatonic());
                if (!found.isEmpty()) {
                    var columns = new ArrayList<ScoreBeamSource.Column>();
                    var hooks = new ArrayList<ScoreBeamSource.Hook>();
                    for (var n : found) {
                        if (n.beamCount() > 0) {
                            var anchor = new ScoreBeamSource.Anchor(page, begin + edited.size());
                            if (n.beamCount() == 2) hooks.add(new ScoreBeamSource.Hook(
                                    columns.size(), 2, ScoreBeamSource.Direction.BACKWARD));
                            columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                        }
                        edited.add(n);
                        owners.add(-1);
                    }
                    groups.add(new ScoreBeamSource.Group("ledger-run-" + page + "-" + m, columns,
                            java.util.Collections.nCopies(columns.size() - 1, 1), hooks));
                    runs++;
                    continue;
                }
            }
            for (int i = start; i < pos; i++) {
                edited.add(notes.get(i));
                owners.add(i);
            }
        }
        if (runs < 2 || pos != notes.size()) return score;
        var revised = score.withNotes(edited, owners);
        var origins = new ArrayList<>(revised.beamSource().noteOrigins());
        for (int i = 0; i < owners.size(); i++)
            if (owners.get(i) < 0) origins.set(i, java.util.Optional.of(new ScoreBeamSource.Anchor(page, begin + i)));
        return revised.withBeamSource(new ScoreBeamSource(groups, List.of(), origins)).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(owners));
    }

    private static List<ScoreNoteEvent> readGroup(List<Head> row, byte[] gray, byte[] source, int w, int h,
            float g, int m, float left, float span, int clef) {
        int[] beams = new int[row.size()];
        int[] dots = new int[row.size()];
        int links = 0;
        for (int i = 0; i + 1 < row.size(); i++) {
            var a = row.get(i);
            var b = row.get(i + 1);
            if (b.x - a.x < 3.5f * g || b.x - a.x > 11 * g) return List.of();
            Line line = beam(gray, w, a, b, g);
            if (line == null) {
                if (i + 2 != row.size()) return List.of();
                continue;
            }
            beams[i] = Math.max(beams[i], 1);
            beams[i + 1] = 1;
            links++;
            if (dotted(gray, w, h, a, g) && dotted(source, w, h, a, g)
                    && hook(gray, w, b, line.last, g)) {
                dots[i] = 1;
                beams[i + 1] = 2;
            }
        }
        if (links == 0) return List.of();
        var out = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < row.size(); i++) {
            Head p = row.get(i);
            out.add(new ScoreNoteEvent(m, (p.x - left) / span, p.step, 0, 1, (float) p.y / h,
                    false, dots[i], beams[i], ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams[i] > 0 ? 0 : 1)
                    .withClef(clef).withStemDirection(-1));
        }
        return out;
    }

    static Line beam(byte[] ink, int w, Head a, Head b, float g) {
        if (Math.max(a.top, b.top) + 4.6f * g >= ink.length / w) return null;
        int best = 0;
        Line line = null;
        int radius = Math.round(.21f * g);
        for (int u = Math.round(a.top + .9f * g); u <= a.top + 4.2f * g; u++) {
            for (int v = Math.round(b.top + .9f * g); v <= b.top + 4.2f * g; v++) {
                if (Math.abs(u - v) > .31f * (b.x - a.x)) continue;
                int strong = 0;
                for (int i = 1; i <= 18; i++) {
                    int x = a.x + Math.round((b.x - a.x) * i / 19f);
                    int y = u + Math.round((v - u) * i / 19f);
                    int mass = 0;
                    for (int j = -radius; j <= radius; j++) if ((ink[(y+j)*w+x] & 255) < 112) mass++;
                    if (mass >= radius * 2 + 1) strong++;
                    if (i - strong > 4) break;
                }
                if (strong >= 14 && strong > best) {
                    line = new Line(u, v);
                    best = strong;
                }
            }
        }
        return line;
    }

    private static boolean dotted(byte[] ink, int w, int h, Head a, float g) {
        if (a.y < g || a.y + g >= h) return false;
        int found = 0;
        for (int j = -Math.round(.56f * g); j <= .75f * g; j++) {
            int count = 0, p = (a.y + j) * w + a.x;
            for (int i = Math.round(1.15f * g); i <= 2.5f * g; i++) if ((ink[p + i] & 255) < 149) count++;
            if (count >= .28f * g && count < .72f * g) found++;
        }
        return found >= .34f * g;
    }

    private static boolean hook(byte[] ink, int w, Head b, int end, float g) {
        for (int j = Math.round(.77f * g); j <= 1.34f * g; j++) {
            int found = 0;
            for (int i = Math.round(.3f * g); i <= 1.12f * g; i++) {
                int hits = 0;
                for (int dy = -2; dy <= 2; dy++)
                    if ((ink[(end - j + dy) * w + b.x - i] & 255) < 120) hits++;
                if (hits >= 4) found++;
            }
            if (found >= .62f * g) return true;
        }
        return false;
    }

    // A speculative dotted quarter cannot be owned by a word if the next
    // mark is an isolated dot. Check for connected neighbouring letters.
    private static boolean script(ScoreClockContextSource facts, int index, ScoreNoteEvent n,
            byte[] gray, byte[] raw, int w, int h, float left, float span, float g) {
        if (n.stemDirection() != 0 || n.augmentationDots() != 1 || n.beamCount() != 0
                || n.unbeamedDurationBeats() != 1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.articulations() != 0
                || n.positionInMeasure() > .3f || facts.ownsNote(index)
                || facts.printedValues().stream().noneMatch(p -> p.noteIndex() == index
                && p.route() == ScoreClockContextSource.ValueRoute.OPAQUE_DEFAULT)) return false;
        float x = left + span * n.positionInMeasure(), y = n.pageY() * h;
        for (var word : facts.partWords()) {
            var b = word.bounds();
            if (b.left() * w < left || b.right() * w > left + span || b.left() * w >= x
                    || x - b.left() * w > 4 * g || b.right() * w < x + 10 * g
                    || y < b.top() * h || y > b.bottom() * h
                    || word.text().chars().filter(Character::isLetter).count() < 6
                    || word.text().chars().noneMatch(Character::isWhitespace)) continue;
            if (letter(gray, w, h, Math.round(x), Math.round(y), g)
                    && letter(raw, w, h, Math.round(x), Math.round(y), g)) return true;
        }
        return false;
    }

    static boolean letter(byte[] pixels, int w, int h, int x, int y, float g) {
        if (x < 0 || x + 5 * g >= w || y < g || y + g >= h) return false;
        int run = 0;
        for (int i = Math.round(.86f * g); i < 4.2f * g; i++) {
            int count = 0;
            for (int j = -Math.round(.55f * g); j <= 0; j++)
                if ((pixels[(y + j) * w + x + i] & 255) < 149) count++;
            if (count >= .24f * g) {
                if (++run > g) return true;
            } else {
                if (run >= .25f * g) return false;
                run = 0;
            }
        }
        return false;
    }
    // A continuous primary beam excludes inserted silence between its attacks.
    // Check the neighbouring bar independently before using a bare closing stem.
    static void place(ScorePageInterpretation score,
            java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (score.openingPickup() || !score.meterChanges().isEmpty() || score.beamSource().groups().size() < 2
                || score.notes().size() > 64 || score.notes().stream().anyMatch(n -> n.staffCount() != 1)) return;
        var groups = score.beamSource().resolve().groups();
        if (groups.size() > 24) return;
        var rows = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        for (var r : score.rests()) rows.remove(r.measureIndex());
        var valid = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var group : groups) {
            var first = group.columns().get(0);
            if (!first.usable() || first.owners().size() != 1) continue;
            int start = first.owners().get(0);
            int bar = score.notes().get(start).measureIndex();
            var row = rows.get(bar);
            if (row != null && row.get(0) == score.notes().get(start) && connected(group, start, row)) valid.put(bar, row);
        }
        for (var entry : valid.entrySet()) {
            var row = entry.getValue();
            var next = valid.get(entry.getKey() + 1);
            if (next == null || row.size() == next.size()) continue;
            for (var run : List.of(row, next)) {
                double time = 0;
                for (var n : run) {
                    double duration = ScoreNoteTiming.writtenDurationBeats(n);
                    out.putIfAbsent(n, new GrandStaffPulseClock.Placement(time, duration, 4));
                    time += duration;
                }
            }
        }
    }

    static boolean connected(ScoreBeamSource.ResolvedGroup group, int start, List<ScoreNoteEvent> notes) {
        int count = group.columns().size();
        if (notes.size() < 3 || count > notes.size() || count < notes.size() - 1) return false;
        float x = -.1f;
        double sum = 0;
        int hooks = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffStep() < 10 || n.stemDirection() != -1 || n.positionInMeasure() - x < .06f
                    || n.positionInMeasure() > .91f || i == 0 && n.positionInMeasure() > .22f
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.tupletDivisor() != 1 || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)) return false;
            if (i < count) {
                var column = group.columns().get(i);
                if (!column.usable() || !column.owners().equals(List.of(start + i))
                        || i > 0 && group.bridgeMask(i - 1) != 1) return false;
                if (n.beamCount() == 2) {
                    if (i == 0 || notes.get(i - 1).augmentationDots() != 1
                            || !group.engravingHooks().contains(new ScoreBeamSource.Hook(i, 2,
                            ScoreBeamSource.Direction.BACKWARD))) return false;
                    hooks++;
                } else if (n.beamCount() != 1) return false;
                if (n.augmentationDots() != 0 && (n.augmentationDots() != 1 || i + 1 == count
                        || notes.get(i + 1).beamCount() != 2)) return false;
            } else if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0) return false;
            sum += ScoreNoteTiming.writtenDurationBeats(n);
            x = n.positionInMeasure();
        }
        return x > .6f && sum == 2 && hooks == group.engravingHooks().size();
    }
}
