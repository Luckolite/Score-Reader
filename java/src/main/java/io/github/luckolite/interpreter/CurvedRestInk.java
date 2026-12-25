// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Curved quarter rests end in a compact foot. Wide rest blocks have no note shaft. */
final class CurvedRestInk {
    private CurvedRestInk() {}
    record Mark(int x, int y, int value) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (w < 6L * h || w > 4608 || gray == null || source == null || gray.length != (long) w * h
                || source.length != gray.length || staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1
                || !score.rests().isEmpty() || score.notes().stream().noneMatch(n -> n.stemDirection() == 0
                && n.beamCount() == 0 && n.staffStep() >= 3 && n.staffStep() <= 6)) return score;
        var staff = staffs.get(0);
        float g = staff.gap();
        if (g < 12 || g > 32 || staff.top() < g || staff.top() + 5 * g >= h) return score;
        var marks = scan(gray, source, w, staff.top(), g);
        if (marks.stream().filter(m -> m.value == 1).count() < 2) return score;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var rests = new ArrayList<ScoreRestEvent>();
        int pos = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            var region = score.measures().get(m);
            float left = region.left() * w, span = (region.right() - region.left()) * w;
            var candidates = marks.stream().filter(mark -> mark.x > left + g && mark.x < left + span - g).toList();
            int start = pos;
            while (pos < score.notes().size() && score.notes().get(pos).measureIndex() == m) pos++;
            var aliases = new ArrayList<Integer>();
            for (int i = start; i < pos; i++) {
                var n = score.notes().get(i);
                if (n.stemDirection() != 0 || n.beamCount() != 0 || n.tiedFromPrevious() || n.augmentationDots() != 0
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.unbeamedDurationBeats() != 1)
                    continue;
                float x = left + n.positionInMeasure() * span;
                for (var mark : candidates) {
                    if (Math.abs(x - mark.x) < (mark.value == 1 ? .6f : 1.5f) * g
                            && Math.abs(n.pageY() * h - mark.y) < .48f * g
                            && (mark.value != 4 || pos == start + 1 && candidates.size() == 1)) {
                        aliases.add(i);
                        break;
                    }
                }
            }
            if (!aliases.isEmpty()) {
                for (var mark : candidates) {
                    float x = (mark.x - left) / span, y = (float) mark.y / h;
                    if (mark.value == 4 && candidates.size() == 1)
                        rests.add(ScoreRestEvent.fullMeasure(m, x, y, .5f * g / h, 0, 1));
                    else if (mark.value <= 2) rests.add(new ScoreRestEvent(m, x, y,
                            (mark.value == 1 ? 2 : .5f) * g / h, 0, 1, mark.value));
                }
            }
            for (int i = start; i < pos; i++) if (!aliases.contains(i)) {
                var note = score.notes().get(i);
                if (!aliases.isEmpty() && note.followingRestBeats() == 0) {
                    int next = i + 1;
                    while (next < pos && aliases.contains(next)) next++;
                    float limit = next < pos ? score.notes().get(next).positionInMeasure() : 1;
                    float following = 0;
                    for (var mark : candidates) {
                        float fraction = (mark.x - left) / span;
                        if (fraction > note.positionInMeasure() && fraction < limit) following += mark.value;
                    }
                    if (following > 0 && following <= 3) note = note.withFollowingRest(following);
                }
                kept.add(note);
                owners.add(i);
            }
        }
        if (pos != score.notes().size() || rests.isEmpty() || kept.isEmpty()) return score;
        return score.withNotes(kept, owners).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
    }

    static List<Mark> scan(byte[] gray, byte[] raw, int w, float top, float g) {
        var out = new ArrayList<Mark>();
        for (int x = Math.round(3 * g); x < w - 3 * g; x++) {
            int y = Math.round(top + 2.56f * g);
            if ((gray[y * w + x] & 255) < 155 && curl(gray, w, x, y, g) && curl(raw, w, x, y, g)) {
                out.add(new Mark(x, y, 1));
                x += Math.round(g);
                continue;
            }
            for (int direction = -1; direction <= 1; direction += 2) {
                int base = Math.round(top + (direction < 0 ? 2 : 1) * g);
                if ((gray[(base + direction * Math.round(.23f * g)) * w + x] & 255) >= 155
                        || !block(gray, w, x, base, direction, g) || !block(raw, w, x, base, direction, g)) continue;
                out.add(new Mark(x, Math.round(base + direction * .23f * g), direction < 0 ? 2 : 4));
                x += Math.round(2 * g);
                break;
            }
        }
        return out;
    }

    private static boolean curl(byte[] pixels, int w, int x, int y, float g) {
        int foot = 0, clear = 0;
        for (int j = -Math.round(.32f * g); j <= .88f * g; j++) {
            int p = (y + j) * w + x;
            int hits = 0;
            for (int i = -Math.round(.53f * g); i <= .53f * g; i++) if ((pixels[p + i] & 255) < 155) hits++;
            if (Math.abs(j) < .3f * g && hits > .79f * g) foot++;
            if (j > .63f * g && hits == 0) clear++;
        }
        if (foot < .21f * g || clear < .13f * g) return false;
        int upper = 0, lower = 0, count = 0;
        for (int j = Math.round(.78f * g); j < 1.35f * g; j++) {
            int p = (y - j) * w + x;
            int sum = 0, hits = 0;
            for (int i = -Math.round(.65f * g); i < 1.85f * g; i++) {
                if ((pixels[p + i] & 255) < 155) { sum += i; hits++; }
            }
            if (hits < .07f * g || hits > .62f * g) continue;
            int center = sum / hits;
            if (center < 0 || center > 1.64f * g) continue;
            if (count == 0) lower = center;
            upper = center;
            count++;
        }
        return count > .40f * g && upper - lower > .26f * g;
    }

    private static boolean block(byte[] pixels, int w, int x, int y, int direction, float g) {
        int rows = 0, clear = 0;
        for (int j = -Math.round(.66f * g); j <= .77f * g; j++) {
            if (Math.abs(j) < .14f * g) continue;
            int p = (y + direction * j) * w + x;
            int hits = 0;
            for (int i = -Math.round(1.14f * g); i <= 1.14f * g; i++) if ((pixels[p + i] & 255) < 155) hits++;
            if (j > 0 && j <= .54f * g && hits > 2.17f * g
                    && (pixels[p - Math.round(2.1f * g)] & 255) >= 155
                    && (pixels[p + Math.round(2.1f * g)] & 255) >= 155) rows++;
            if ((j < 0 || j > .58f * g) && hits < .06f * g) clear++;
        }
        return rows >= .13f * g && clear >= .53f * g;
    }
}
