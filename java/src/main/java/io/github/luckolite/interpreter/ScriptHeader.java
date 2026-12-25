// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Handwritten signatures read against an independently fitted five-rule frame. */
final class ScriptHeader {
    record Reading(int rule, float top, float gap, int flats, int meter, int end) {}
    private record Raster(byte[] ink, int w, float top, float g) {
        boolean dark(int x, int y) { return (ink[y * w + x] & 255) < 173; }
        int y(float row) { return Math.round(top + row * g); }
        int x(int start, float offset) { return Math.round(start + g * offset); }
        int rows(int x, float l, float r, float first, float last, float span) {
            int found = 0;
            for (int i = y(first); i <= y(last); i++) {
                int n = 0;
                for (int j = x(x, l); j <= x(x, r); j++) if (dark(j, i)) n++;
                if (n >= Math.max(1, span * g)) found++;
            }
            return found;
        }

        boolean clef(int left) {
            return rows(left, .6f, 3.15f, -1.25f, -.18f, .08f) > .47f * g
                    && rows(left, .68f, 3.1f, 1.48f, 3.83f, .24f) > 1.35f * g
                    && rows(left, .72f, 3.1f, 4.16f, 5.35f, .13f) > .4f * g;
        }

        int flat(int from, int to, float center) {
            for (int p = from; p <= to; p++) {
                int stem = rows(p, -.08f, .09f, center - .97f, center + .4f, 0);
                if (stem < 1.08f * g) continue;
                int bowl = rows(p, .24f, .7f, center - .29f, center + .39f, .14f);
                if (bowl < .32f * g) continue;
                if (rows(p, .2f, .44f, center - 1.38f, center - .91f, .12f) > .25f * g
                        && rows(p, .2f, .44f, center - .98f, center - .54f, .12f) > .25f * g
                        || rows(p, -.4f, -.19f, center - .75f, center + .38f, .1f) > .51f * g) continue;
                return p;
            }
            return -1;
        }

        boolean common(int last) {
            // Open C with inward curl below the top arc.
            for (int p = x(last, 1.12f); p <= x(last, 2.65f); p++) {
                if (rows(p, -.14f, .32f, 1.31f, 2.82f, .05f) < 1.23f * g
                        || rows(p, .41f, 2.54f, .4f, .95f, 1.1f) < .23f * g
                        || rows(p, .18f, 2.71f, 3.32f, 3.94f, 1.09f) < .25f * g
                        || rows(p, .84f, 2.02f, 1.86f, 2.52f, .68f) < .26f * g
                        || rows(p, 1.74f, 2.56f, 2.27f, 2.73f, .23f) > .13f * g
                        || rows(p, .69f, 1.7f, 1.18f, 1.76f, .15f) > .14f * g) continue;
                return true;
            }
            return false;
        }

        boolean triple(int left) {
            // Numerator with an open upper loop. A long separate downstroke
            // of the four and its crossing foot project past the lower rule.
            if (rows(left, .65f, 2.19f, -1.8f, -.28f, .14f) < .81f * g
                    || rows(left, .65f, 2.68f, 2.3f, 4.35f, .19f) < 1.21f * g) return false;
            for (int p = x(left, 3.54f); p <= x(left, 4.99f); p++) {
                if (rows(p, -.65f, .6f, -1.33f, -.75f, .54f) < .21f * g
                        || rows(p, .23f, .68f, -.9f, .47f, .07f) < 1.08f * g
                        || rows(p, -.36f, .06f, -.72f, -.14f, .1f) > .19f * g
                        || rows(p, -.5f, .47f, 1.57f, 2.22f, .52f) < .33f * g
                        || rows(p, 1.05f, 1.93f, 1.43f, 5.61f, .29f) < 3.54f * g
                        || rows(p, 1.51f, 2.56f, 5.19f, 5.9f, .56f) < .18f * g
                        || rows(p, -.12f, .56f, 2.43f, 4.5f, .08f) < 1.41f * g) continue;
                return true;
            }
            return false;
        }

        boolean duple(int last) {
            for (int p = x(last, 2.35f); p < x(last, 3.64f); p++) {
                if (rows(p, -.7f, .48f, .19f, .6f, .64f) < .15f * g
                        || rows(p, -.13f, .72f, .55f, 1.53f, .29f) < .71f * g
                        || rows(p, -.94f, .3f, 1.58f, 2.34f, .44f) < .27f * g
                        || rows(p, -.77f, .06f, 2.9f, 5.09f, .28f) < 1.94f * g
                        || rows(p, -.64f, .18f, -.93f, -.25f, .1f) > .2f * g
                        || rows(p, -1.27f, -.2f, 3.31f, 3.85f, .68f) < .24f * g) continue;
                return true;
            }
            return false;
        }

        Reading read(int left) {
            if (triple(left)) return new Reading(left, top, g, 0, 3, x(left, 7.1f));
            if (!clef(left)) return null;
            int b = flat(x(left, 3.1f), x(left, 5.05f), 2);
            if (b < 0) return null;
            int e = flat(x(b, .54f), x(b, 1.57f), .5f);
            if (e < 0) return null;
            int a = flat(x(e, .54f), x(e, 1.57f), 2.5f);
            if (a >= 0 && flat(x(a, .54f), x(a, 1.57f), 1) >= 0) return null;
            if (a < 0) return new Reading(left, top, g, 2, 0, x(e, .8f));
            int meter = common(a) ? 4 : duple(a) ? 2 : 0;
            return new Reading(left, top, g, 3, meter, x(a, meter == 2 ? 4.1f : meter == 4 ? 5.1f : .8f));
        }
    }

    static Reading read(byte[] ink, int w, int h, float start, float top, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 11 && gap <= 32
                && top >= 2.65f * gap && top + 6.8f * gap < h && start + 17 * gap < w && start >= gap)) return null;
        int first = Math.max(0, Math.round(start - 7 * gap));
        for (int p = first; p <= start + .65f * gap; p++) {
            int v = 0;
            for (int y = Math.round(top + .2f * gap); y < top + 3.85f * gap; y++)
                if ((ink[y * w + p] & 255) < 165) v++;
            if (v < 2.8f * gap) continue;
            int fit = Math.round(top), best = 0;
            for (int y = Math.round(top - .72f * gap); y <= top + .72f * gap; y++) {
                int value = 0;
                for (int j = 0; j <= 4; j++) {
                    int line = Math.round(y + j * gap) * w + p;
                    for (int dx = 0; dx < 6 * gap; dx++)
                        if ((ink[line + dx] & 255) < 175) value++;
                }
                if (value > best) {
                    best = value;
                    fit = y;
                }
            }
            if (best < 16 * gap) continue;
            var raster = new Raster(ink, w, fit, gap);
            var header = raster.read(p);
            if (header != null) return header;
        }
        return null;
    }

    static boolean silentInterval(byte[] ink, int w, int h, int left, Reading header, float budget) {
        float g = header.gap;
        int right = header.rule;
        if (left < 2 * g || right - left < 6 * g || right - left > 20 * g
                || header.top + 4.25f * g >= h) return false;
        // An entire empty staff bracket can be crossed by a heading on its top line.
        // A sustained note would still deposit ink in one or more spaces.
        var raster = new Raster(ink, w, header.top, g);
        if (raster.rows(left, -1.05f, -.15f, .02f, 4.02f, .36f) < 3.65f * g
                || raster.rows(right, -.1f, .79f, .02f, 4.02f, .36f) < 3.65f * g) return false;
        int dark = 0;
        for (int space = 0; space < 4; space++) {
            for (int y = raster.y(space + .35f); y <= raster.y(space + .65f); y++)
                for (int x = raster.x(left, .2f); x <= raster.x(right, -.35f); x++)
                    if (raster.dark(x, y) && ++dark > budget * g * g) return false;
        }
        return true;
    }

    record Result(java.util.List<ScoreKeyChange> keys, java.util.List<ScoreMeterChange> meters,
                  java.util.List<ScoreNoteEvent> notes) {
        java.util.ArrayList<ScoreMeterChange> supplement(java.util.List<ScoreMeterChange> source) {
            var out = new java.util.ArrayList<>(source);
            for (var m : meters)
                if (out.stream().noneMatch(existing -> existing.measureIndex() == m.measureIndex())) out.add(m);
            out.sort(java.util.Comparator.comparingInt(ScoreMeterChange::measureIndex));
            return out;
        }
    }

    static Result recover(byte[] gray, byte[] raw, int w, int h,
            java.util.List<PlayingTechniqueDetector.Staff> staffs, java.util.List<MeasureRegion> bars,
            java.util.List<ScoreKeyChange> keys, java.util.List<ScoreNoteEvent> notes) {
        var unchanged = new Result(keys, java.util.List.of(), notes);
        if (staffs.size() != 1 || bars.isEmpty() || notes.isEmpty() || !keys.isEmpty()
                || h < 96 || w < 6L * h || w > 4608 || gray == raw) return unchanged;
        var staff = staffs.get(0);
        var recovered = new java.util.ArrayList<ScoreKeyChange>();
        var meters = new java.util.ArrayList<ScoreMeterChange>();
        var refined = new java.util.ArrayList<>(notes);
        for (int bar = 0; bar < bars.size(); bar++) {
            if (bar != 0 && recovered.isEmpty()) break;
            var region = bars.get(bar);
            float left = region.left() * w, span = (region.right() - region.left()) * w;
            if (span < 7 * staff.gap()) continue;
            var ink = read(gray, w, h, left, staff.top(), staff.gap());
            if (ink == null || bar != 0 && ink.meter == 0) continue;
            var source = read(raw, w, h, left, staff.top(), staff.gap());
            if (source == null || source.flats != ink.flats || source.meter != ink.meter
                    || Math.abs(source.rule - ink.rule) > .4f * ink.gap) continue;
            int index = bar;
            if (notes.stream().noneMatch(n -> n.measureIndex() == index
                    && left + n.positionInMeasure() * span > ink.end + ink.gap)) continue;
            if (ink.flats > 0) recovered.add(new ScoreKeyChange(bar, -ink.flats));
            if (ink.meter > 0) meters.add(new ScoreMeterChange(bar, ink.meter, 4));
            if (index > 0 && ink.flats > 0 && ink.meter > 0) {
                int start = Math.round(bars.get(index - 1).left() * w);
                if (silentInterval(gray, w, h, start, ink, .085f) && silentInterval(raw, w, h, start, source, .28f))
                    refined.removeIf(n -> n.measureIndex() == index - 1 && !n.tiedFromPrevious()
                            && (n.positionInMeasure() == 0 || n.staffStep() >= 9 && n.stemDirection() == 0));
            }
            refined.removeIf(n -> n.measureIndex() == index && !n.tiedFromPrevious() && (n.boundaryTies() == 0 || ink.meter == 4 && n.staffStep() >= 2 && n.staffStep() <= 5 && n.stemDirection() == 0)
                    && (n.stemDirection() == 0 || index > 0 && n.positionInMeasure() == 0
                            && n.staffStep() >= 9 && left - ink.rule <= 1.35f * ink.gap)
                    && left + n.positionInMeasure() * span >= ink.rule
                    && left + n.positionInMeasure() * span <= ink.end
                    && n.pageY() * h >= ink.top - ink.gap && n.pageY() * h <= ink.top + 5.45f * ink.gap);
        }
        return recovered.isEmpty() && meters.isEmpty() ? unchanged : new Result(recovered, meters, refined);
    }
}
