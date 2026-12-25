// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover paired voices from independently drawn open counters and bare stems. */
final class OpposedOpenDyads {
    private OpposedOpenDyads() {}

    record Eye(int x, int y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1 || gray == null || source == null
                || gray.length != (long) w * h || source.length != gray.length || w < 6L * h || w > 4608
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()
                || score.meterChanges().size() != 1 || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).numerator() != 3 || score.meterChanges().get(0).denominator() != 4)
            return score;
        var staff = staffs.get(0);
        float g = staff.gap();
        if (g < 10 || g > 32 || Math.abs(staff.bottom() - staff.top() - 4 * g) > .3f * g || staff.top() < 2 * g
                || staff.bottom() + 2 * g >= h) return score;
        var edits = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var notes = score.notes();
        int pos = 0, held = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            var bar = score.measures().get(m);
            int start = pos;
            while (pos < notes.size() && notes.get(pos).measureIndex() == m) pos++;
            if (repeated(notes, start, pos, bar, g, w, h, gray, source, edits, owners)) continue;
            var old = start < pos ? notes.get(start) : null;
            var eyes = pos - start > 1 || old != null && (old.tiedFromPrevious() || old.beamCount() != 0
                    || old.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                    ? List.<Eye > of() : find(gray, source, w, h, staff, bar);
            if (eyes.size() == 2 && (old == null || eyes.stream().anyMatch(p ->
                    Math.abs(p.y - old.pageY() * h) < .45f * g && Math.abs(p.x
                            - (bar.left() + old.positionInMeasure() * (bar.right() - bar.left())) * w) < .7f * g))) {
                held++;
                float x = ((eyes.get(0).x + eyes.get(1).x) * .5f / w - bar.left()) / (bar.right() - bar.left());
                for (var eye : eyes) {
                    int step = step(gray, w, staff, eye);
                    int direction = eye == eyes.get(0) ? 1 : -1;
                    if (old != null && Math.abs(old.pageY() * h - eye.y) < .45f * g) {
                        edits.add(old.withBeamDotsAndStem(0, 1, direction, 2).withPositionInMeasure(x));
                        owners.add(start);
                    } else {
                        edits.add(new ScoreNoteEvent(m, x, step, 0, 1, (float) eye.y / h, false, 1, 0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(direction));
                        owners.add(-1);
                    }
                }
            } else for (int i = start; i < pos; i++) {
                edits.add(notes.get(i));
                owners.add(i);
            }
        }
        if (held == 0 || pos != notes.size() || edits.size() <= notes.size()) return score;
        var changed = new java.util.HashSet<Integer>();
        for (int i = 0; i < owners.size(); i++) {
            int original = owners.get(i);
            if (original >= 0 && notes.get(original) != edits.get(i)) changed.add(original);
        }
        var updated = score.withNotes(edits, owners)
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed).afterNoteInsertions(owners));
        return restPair(updated, staff, gray, source, w, h);
    }

    private static int step(byte[] img, int w, PlayingTechniqueDetector.Staff staff, Eye eye) {
        float g = staff.gap();
        int best = 0, offset = 0;
        for (int j = -Math.round(.28f * g); j <= .28f * g; j++) {
            int hits = 0;
            for (int k = 0; k < 5; k++) {
                int y = Math.round(staff.bottom() - k * g) + j;
                for (int x = eye.x - Math.round(3 * g); x < eye.x + 3 * g; x++)
                    if ((img[y * w + x] & 255) < 160) hits++;
            }
            if (hits > best) {
                best = hits;
                offset = j;
            }
        }

        return Math.round((staff.bottom() + offset - eye.y) * 2 / g);
    }

    static List<Eye> find(byte[] gray, byte[] raw, int w, int h, PlayingTechniqueDetector.Staff staff,
            MeasureRegion bar) {
        float g = staff.gap();
        int left = Math.max(Math.round(bar.left() * w + g), Math.round(3 * g));
        int right = Math.min(Math.round(bar.right() * w - g), w - Math.round(4 * g));
        var eyes = new ArrayList<Eye>();
        for (int y = Math.round(staff.top()); y <= staff.bottom(); y++) {
            for (int a = left; a < right; a++) {
                int row = y * w;
                if ((gray[row + a] & 255) < 130 || (gray[row + a - 1] & 255) >= 130) continue;
                int b = a;
                while (b < right && (gray[row + b] & 255) >= 130) b++;
                int x = (a + b) / 2;
                if (b - a > 1.75f * g || b - a < .90f * g
                        || !shell(gray, w, a, b, y, g) || !shell(raw, w, a, b, y, g)) continue;
                var candidate = new Eye(x, y);
                if (!dot(gray, w, candidate, g)
                        || !shaft(gray, w, h, candidate, g, -1) && !shaft(gray, w, h, candidate, g, 1)) continue;
                boolean duplicate = false;
                for (var p : eyes) if (Math.abs(p.y - y) < .59f * g && Math.abs(p.x - x) < .55f * g) duplicate = true;
                if (!duplicate) eyes.add(new Eye(x, y));
                if (eyes.size() > 2) return List.of();
            }
        }
        if (eyes.size() != 2) return List.of();
        var upper = eyes.get(0);
        var lower = eyes.get(1);
        if (Math.abs(upper.x - lower.x) > .72f * g || lower.y - upper.y < .93f * g
                || !shaft(gray, w, h, upper, g, -1) || !shaft(gray, w, h, lower, g, 1)
                || !dot(raw, w, upper, g) || !dot(raw, w, lower, g)
                || !shaft(raw, w, h, upper, g, -1) || !shaft(raw, w, h, lower, g, 1)) return List.of();
        return eyes;
    }

    private static boolean shell(byte[] img, int w, int a, int b, int y, float g) {
        int margin = Math.round(.17f * g);
        for (int i = 0; i < margin; i++)
            if ((img[y * w + a - 1 - i] & 255) >= 152 || (img[y * w + b + i] & 255) >= 152) return false;
        for (int d = -1; d <= 1; d += 2) {
            int cap = 0;
            for (int j = 1; j <= .73f * g; j++) {
                int ink = 0;
                for (int i = a; i < b; i++) if ((img[(y + d * j) * w + i] & 255) < 152) ink++;
                cap = Math.max(cap, ink);
            }
            if (cap < .69f * (b - a)) return false;
        }
        return true;
    }

    private static boolean shaft(byte[] img, int w, int h, Eye eye, float g, int sign) {
        int path = 0;
        for (int j = Math.round(.69f * g); j < 2.20f * g; j++) {
            int y = eye.y + sign * j;
            if (y < 0 || y >= h) return false;
            for (int x = eye.x + Math.round(.51f * g); x <= eye.x + 1.38f * g; x++) {
                if ((img[y * w + x] & 255) < 130) {path++; break;}
            }
        }
        return path >= 1.31f * g;
    }

    private static boolean dot(byte[] img, int w, Eye eye, float g) {
        int rows = 0;
        for (int j = -Math.round(.67f * g); j <= .67f * g; j++) {
            int ink = 0;
            for (int i = Math.round(1.5f * g); i < 2.62f * g; i++)
                if ((img[(eye.y + j) * w + eye.x + i] & 255) < 130) ink++;
            if (ink > .36f * g && ink < .94f * g) rows++;
        }
        return rows >= .31f * g;
    }
    // Three evenly spaced columns with both exposed shafts and the same printed
    // vertical interval are independent quarter attacks, even if a rule looks like a beam.
    private static boolean repeated(List<ScoreNoteEvent> notes, int start, int end, MeasureRegion bar,
            float g, int w, int h, byte[] gray, byte[] raw, List<ScoreNoteEvent> edits, List<Integer> owners) {
        if (end - start < 5 || end - start > 6) return false;
        int high = Integer.MIN_VALUE, low = Integer.MAX_VALUE;
        for (int i = start; i < end; i++) {
            var n = notes.get(i);
            if (n.tiedFromPrevious() || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.unbeamedDurationBeats() > 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
            high = Math.max(high, n.staffStep());
            low = Math.min(low, n.staffStep());
        }
        if (high - low < 2 || high - low > 7) return false;
        int[] lower = {-1, -1, -1}, upper = {-1, -1, -1};
        int up = 0, down = 0;
        for (int i = start; i < end; i++) {
            var n = notes.get(i);
            if (n.staffStep() == high && up < 3 && n.stemDirection() >= 0) upper[up++] = i;
            else if (n.staffStep() == low && down < 3 && n.stemDirection() <= 0) lower[down++] = i;
            else return false;
        }
        if (down != 3 || up < 2) return false;
        float span = (bar.right() - bar.left()) * w;
        float dx = 0;
        for (int j = 0; j < up; j++) {
            float offset = (notes.get(lower[j + 3 - up]).positionInMeasure() - notes.get(upper[j]).positionInMeasure()) * span;
            if (offset < 0 || offset > g) return false;
            dx += offset / up;
        }
        float first = notes.get(lower[0]).positionInMeasure();
        float mid = notes.get(lower[1]).positionInMeasure();
        float last = notes.get(lower[2]).positionInMeasure();
        if (Math.abs(mid - .5f*(first + last)) * span > .67f * g || (last - first) * span < 6 * g) return false;
        Eye[] peaks = new Eye[3];
        for (int j = 0; j < 3; j++) {
            var base = notes.get(lower[j]);
            int x = Math.round((bar.left() + base.positionInMeasure() * (bar.right() - bar.left())) * w);
            int y = Math.round(base.pageY() * h);
            int index = j < 3 - up ? -1 : upper[j - 3 + up];
            var top = index < 0 ? null : notes.get(index);
            int u = top == null ? Math.round(x - dx)
                    : Math.round((bar.left() + top.positionInMeasure() * (bar.right() - bar.left())) * w);
            int v = top == null ? Math.round(y - (high - low) * g * .5f) : Math.round(top.pageY() * h);
            if (!column(gray, w, h, x, y, u, v, g) || !column(raw, w, h, x, y, u, v, g)) return false;
            peaks[j] = new Eye(u, v);
        }
        for (int j = 0; j < 3; j++) {
            var base = notes.get(lower[j]);
            int index = j < 3 - up ? -1 : upper[j - 3 + up];
            var top = index >= 0 ? notes.get(index) : new ScoreNoteEvent(base.measureIndex(),
                    base.positionInMeasure(), high, 0, 1, (float) peaks[j].y / h, false);
            edits.add(top.withBeamAndStem(0, 1, 1).withPositionInMeasure(base.positionInMeasure()));
            owners.add(index);
            edits.add(base.withBeamAndStem(0, -1, 1));
            owners.add(lower[j]);
        }
        return true;
    }

    static boolean column(byte[] img, int w, int h, int x, int y, int u, int v, float g) {
        return column(img, w, h, x, y, u, v, g, 133);
    }

    private static boolean column(byte[] img, int w, int h, int x, int y, int u, int v, float g, int threshold) {
        if (u < 2 * g || x + 2 * g >= w || u > x || v < 2.5f * g || y + 2.5f * g >= h || y <= v) return false;
        for (int direction : new int[]{-1, 1}) {
            int cx = direction < 0 ? u : x, cy = direction < 0 ? v : y;
            int body = 0, stem = 0;
            for (int j = -Math.round(.45f * g); j <= 2.23f * g; j++) {
                int count = 0;
                for (int i = -Math.round(.91f * g); i <= .87f * g; i++)
                    if ((img[(cy + direction * j) * w + cx + i] & 255) < threshold) count++;
                if (j < .5f * g && count > .51f * g && count < 1.39f * g) body++;
                if (j > .55f * g && count > 0 && count < .47f * g) stem++;
            }
            if (body < .39f * g || stem < 1.11f * g) return false;
        }
        return true;
    }
    // Two broad zigzags following the paired attack are separated short rests.
    // The first bend occasionally supplies a false whole head.
    record Bend(int x, int y) {}

    private static ScorePageInterpretation restPair(ScorePageInterpretation score,
            PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int w, int h) {
        float g = staff.gap();
        var notes = score.notes();
        if (!score.rests().isEmpty()) return score;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var lower = notes.get(i);
            var alias = notes.get(i + 1);
            int m = lower.measureIndex();
            if (alias.measureIndex() != m || i > 0 && notes.get(i - 1).measureIndex() == m
                    || i + 2 < notes.size() && notes.get(i + 2).measureIndex() == m
                    || lower.stemDirection() != -1 || lower.unbeamedDurationBeats() != 1 || lower.beamCount() != 0
                    || alias.stemDirection() != 0 || alias.unbeamedDurationBeats() != 4 || alias.beamCount() != 0
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || alias.tiedFromPrevious()
                    || lower.augmentationDots() != 0 || alias.augmentationDots() != 0 || lower.tiedFromPrevious()
                    || lower.followingRestBeats() != 0 || lower.leadingRestBeats() != 0 || alias.boundaryTies() != 0)
                continue;
            var bar = score.measures().get(m);
            float span = (bar.right() - bar.left()) * w, left = bar.left() * w;
            int x = Math.round(left + span * lower.positionInMeasure());
            int y = Math.round(lower.pageY() * h);
            int u = Math.round(left + span * alias.positionInMeasure());
            int v = Math.round(alias.pageY() * h);
            if (x < 3 * g || left + span > w || u - x < 3 * g || u + 6 * g > left + span || y > h - 2 * g
                    || v < 2 * g || v + 2 * g >= h) continue;
            var bends = bends(gray, w, u, v, g, Math.round(left + span));
            if (bends.size() != 2 || Math.abs(bends.get(0).x - u) > .73f * g
                    || bends.get(1).x - bends.get(0).x < 4 * g) continue;
            var original = bends(raw, w, u, v, g, Math.round(left + span));
            if (original.size() != 2 || Math.abs(original.get(0).x - bends.get(0).x) > .48f * g
                    || Math.abs(original.get(1).x - bends.get(1).x) > .48f * g) continue;
            var top = upperBody(gray, w, x, y, staff);
            if (top == null || !column(gray, w, h, x, y, top.x, top.y, g)
                    || !column(raw, w, h, x, y, top.x, top.y, g, 154)) continue;
            var rests = new ArrayList<ScoreRestEvent>();
            for (var b : bends)
                rests.add(new ScoreRestEvent(m, (b.x - left) / span, (float) b.y / h, g / h, 0, 1, 1));
            var edited = new ArrayList<>(notes);
            var order = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) order.add(j);
            edited.set(i, new ScoreNoteEvent(m, lower.positionInMeasure(), step(gray, w, staff, top), 0, 1,
                    (float) top.y / h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(1).withClef(lower.clefBottomDiatonic()).withFollowingRest(2));
            edited.set(i + 1, lower.withFollowingRest(2));
            order.set(i, -1);
            order.set(i + 1, i);
            return score.withNotes(edited, order).withRests(rests).withClockContextSource(
                    score.clockContextSource().afterNoteInsertions(order).withRestCount(rests.size()));
        }
        return score;
    }

    private static Eye upperBody(byte[] ink, int w, int x, int y, PlayingTechniqueDetector.Staff staff) {
        float g = staff.gap();
        int count = 0, sx = 0, sy = 0, first = 0;
        for (int j = Math.round(staff.top() - .45f * g); j <= y - .9f * g; j++) {
            int dark = 0, total = 0;
            for (int i = x - Math.round(1.65f * g); i <= x + .84f * g; i++)
                if ((ink[j * w + i] & 255) < 140) { dark++; total += i; }
            if (dark < .49f * g || dark > 1.25f * g) continue;
            if (count == 0) first = j;
            if (j - first > 1.1f * g) return null;
            count++;
            sx += total / dark;
            sy += j;
        }
        return count < .49f * g ? null : new Eye(sx / count, sy / count);
    }

    static List<Bend> bends(byte[] ink, int w, int x, int y, float g, int right) {
        var samples = new ArrayList<Bend>();
        for (int j = y - Math.round(.53f * g); j <= y + .53f * g; j++) {
            int last = -1, bridge = 0;
            for (int i = x - Math.round(2 * g); i < right; i++) {
                if ((ink[j * w + i] & 255) >= 165) continue;
                int a = i;
                while (i < right && (ink[j * w + i] & 255) < 165) i++;
                if (i - a <= .29f * g) { bridge = (a + i) / 2; continue; }
                if (i - a < .47f * g || i - a > 1.27f * g) { last = -1; continue; }
                int center = (a + i) / 2;
                if (last > 0 && bridge > last + .55f * g && bridge < center - .44f * g
                        && center - last > 1.45f * g && center - last < 3 * g) {
                    int mid = (last + center) / 2;
                    if (samples.size() >= 96) return List.of();
                    samples.add(new Bend(mid, j));
                }
                last = center;
            }
        }
        var hits = new ArrayList<Bend>();
        for (var sample : samples) {
            if (hits.stream().anyMatch(b -> Math.abs(b.x - sample.x) < 1.1f * g)) continue;
            for (var prior : samples) {
                if (Math.abs(sample.x - prior.x) < .41f * g && sample.y - prior.y >= .09f * g) {
                    hits.add(new Bend((sample.x + prior.x) / 2, (sample.y + prior.y) / 2));
                    break;
                }
            }
        }
        hits.sort(java.util.Comparator.comparingInt(Bend::x));
        return hits;
    }


}
