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
        int first = Math.max(0, Math.round(start - 8.3f * gap));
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
            if (header != null && (p >= start - 7 * gap || header.flats >= 2 && header.end >= start - gap)) return header;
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
        if (staffs.size() > 1) return pairedChanges(gray, raw, w, h, staffs, bars, notes, unchanged);
        if (staffs.size() != 1 || bars.isEmpty() || notes.isEmpty() || !keys.isEmpty()
                || h < 96 || w < 6L * h || w > 4608 || gray == raw) return unchanged;
        var staff = staffs.get(0);
        var compact = openTreble(gray, raw, w, h, bars, notes);
        if (compact != null) return compact;
        var bass = bassOpening(gray, raw, w, h, staff, bars.get(0), notes);
        if (bass != null) return bass;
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
    static java.util.List<ScoreRestEvent> withoutSignatureRests(java.util.List<ScoreRestEvent> rests,
            java.util.List<SixteenthRestDetector.Staff> staffs, java.util.List<MeasureRegion> bars,
            byte[] gray, byte[] raw, int w, int h) {
        if (staffs.size() != 1 || bars.isEmpty() || rests.isEmpty() || h < 96 || w < 6L * h
                || w > 4608 || gray == raw) return rests;
        var staff = staffs.get(0);
        java.util.ArrayList<ScoreRestEvent> filtered = null;
        for (var rest : rests) {
            int i = rest.measureIndex();
            if (rest.durationBeats() != .5f || i < 0 || i >= bars.size()) continue;
            var bar = bars.get(i);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            float x = left + rest.positionInMeasure() * span;
            if (span < 7 * staff.gap() || x - left > 8 * staff.gap()) continue;
            var ink = read(gray, w, h, left, staff.top(), staff.gap());
            if (ink == null || ink.flats < 2 || i > 0 && ink.meter == 0
                    || x <= ink.rule || x > ink.end || Math.abs(rest.pageY() * h - ink.top - 2 * ink.gap) > 2 * ink.gap)
                continue;
            var source = read(raw, w, h, left, staff.top(), staff.gap());
            if (source == null || source.flats != ink.flats || source.meter != ink.meter
                    || x <= source.rule || x > source.end) continue;
            if (filtered == null) filtered = new java.util.ArrayList<>(rests);
            filtered.remove(rest);
        }
        return filtered == null ? rests : filtered;
    }

    /** An unbarred, sloping manuscript opening can have a clef with no tall upper loop. */
    private static Result openTreble(byte[] gray, byte[] raw, int w, int h,
            java.util.List<MeasureRegion> bars, java.util.List<ScoreNoteEvent> notes) {
        if (raw == null || raw.length != (long) w * h || bars.size() < 5 || bars.get(0).left() > .1f) return null;
        var original = IsolatedStaffFrame.find(new byte[raw.length], raw, w, h);
        if (original == null || original.enclosed(w) || Math.abs(original.slope()) < .008f
                || !IsolatedStaffFrame.confirmsRow(bars, raw, w, h)) return null;
        float gap = original.gap(), left = bars.get(0).left() * w;
        int start = Math.round(left);
        float top = original.top() + original.slope() * (left - .5f * w);
        int first = compactTrebleEnd(gray, w, h, start, top, gap);
        int second = compactTrebleEnd(raw, w, h, start, top, gap);
        if (first < 0 || second < 0 || Math.abs(first - second) > .5f * gap) return null;
        int end = Math.min(first, second);
        var bar = bars.get(0);
        float span = (bar.right() - bar.left()) * w;
        var refined = new java.util.ArrayList<>(notes);
        refined.removeIf(n -> n.measureIndex() == 0 && n.stemDirection() == 0
                && left + n.positionInMeasure() * span < end);
        if (refined.stream().anyMatch(n -> n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE)) return null;
        refined.replaceAll(n -> n.withClef(ScoreNoteEvent.CLEF_TREBLE));
        return new Result(java.util.List.of(new ScoreKeyChange(0, -3)),
                java.util.List.of(new ScoreMeterChange(0, 2, 4)), refined);
    }

    static int compactTrebleEnd(byte[] ink, int w, int h, int left, float top, float g) {
        if (ink == null || ink.length != (long) w*h || g < 12 || g > 28
                || left < g || left + 10*g >= w || top < 1.3f*g || top + 6.4f*g >= h) return -1;
        var r = new Raster(ink, w, top, g);
        // The compact treble curl crosses all four spaces and curls below the bottom rule.
        if (r.rows(left, -.35f, 1.25f, .05f, 3.9f, .10f) < 3*g
                || r.rows(left, -.12f, 1.18f, 2.4f, 3.9f, .28f) < 1.0f*g
                || r.rows(left, .05f, 1.3f, 4.15f, 5.5f, .12f) < .85f*g) return -1;
        int b = compactFlat(r, r.x(left, 1.6f), r.x(left, 2.6f), 2, true);
        if (b < 0) return -1;
        int e = compactFlat(r, r.x(b, .9f), r.x(b, 1.65f), .5f, false);
        if (e < 0) return -1;
        int a = compactFlat(r, r.x(e, .65f), r.x(e, 1.25f), 2, false);
        if (a < 0) return -1;
        // The two is an open descending loop followed by a low double stroke;
        // the extended four has a separate shaft and a sweeping crossing foot.
        for (int x = r.x(a, 1.45f); x <= r.x(a, 2.2f); x++) {
            if (r.rows(x, -.6f, .4f, .1f, .6f, .26f) < .18f*g
                    || r.rows(x, .18f, .65f, .45f, 1.2f, .05f) < .56f*g
                    || r.rows(x, -.55f, .45f, 1.6f, 2.6f, .27f) < .48f*g) continue;
            for (int y = r.x(x, 1.35f); y <= r.x(x, 2.1f); y++)
                if (r.rows(y, -.1f, .3f, 2.4f, 5.5f, .12f) > 2.0f*g
                        && r.rows(y, -1.1f, .4f, 4.55f, 4.95f, .65f) > .24f*g
                        && r.rows(y, .18f, .85f, 3.15f, 4.7f, .16f) > .8f*g)
                    return r.x(y, 1.25f);
        }
        return -1;
    }

    private static int compactFlat(Raster r, int first, int last, float center, boolean longPost) {
        float g = r.g;
        for (int p = first; p <= last; p++) {
            if (r.rows(p, -.08f, .09f, center - .97f, center + .4f, 0) < 1.08f*g
                    || r.rows(p, .24f, .7f, center - .29f, center + .39f, .14f) < .38f*g
                    || longPost && r.rows(p, -.08f, .09f, -.55f, center - .85f, 0) < 1.2f*g)
                continue;
            return p;
        }
        return -1;
    }

    // A compact F curl can be offset far to the right of the first printed rule
    // when an instrument name is written through the staff.
    private record Bass(int center, int end, int count, boolean duple) {}

    private static Bass bass(byte[] ink, int w, int h, float start, float stop, float top, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 12 && g <= 34 && start >= 0
                && top > 2.4f * g && top + 7 * g < h && stop - start > 9 * g)) return null;
        int from = Math.max(Math.round(2.9f * g), Math.round(start + g));
        int last = Math.min(Math.round(Math.min(stop - 5 * g, start + 20 * g)), w - Math.round(9 * g));
        for (int dot = from; dot <= last; dot++) {
            for (int line = Math.round(top + .53f * g); line <= top + 1.3f * g; line++) {
                var r = new Raster(ink, w, line - g, g);
                if (r.rows(dot, -.29f, .29f, .28f, .83f, .33f) < .21f * g
                        || r.rows(dot, -.29f, .29f, 1.15f, 1.69f, .33f) < .23f * g
                        || r.rows(dot, -.61f, -.45f, .45f, 1.51f, .07f) > .29f * g
                        || r.rows(dot, .43f, .67f, .45f, 1.51f, .07f) > .29f * g) continue;
                // The curved body turns right and returns into a dark lower bulb.
                if (r.rows(dot, -2.55f, -.71f, .19f, .78f, 1.08f) < .2f * g
                        || r.rows(dot, -1.65f, -.66f, 1.13f, 1.74f, .54f) < .25f * g
                        || r.rows(dot, -2.4f, -1.87f, 1.18f, 1.71f, .16f) > .15f * g
                        || r.rows(dot, -1.12f, -.64f, .53f, 1.45f, .07f) < .75f * g) continue;
                int first = tallSharp(r, dot, 1);
                if (first < 0) continue;
                int next = tallSharp(r, first, 2.43f);
                if (next < 0 || next - first > g * 1.53f) continue;
                boolean two = largeDuple(r, next);
                return new Bass(dot, r.x(next, two ? 4.5f : .55f), 2, two);
            }
        }
        return null;
    }

    private static int tallSharp(Raster r, int start, float y) {
        for (int p = r.x(start, .78f); p <= r.x(start, 1.9f); p++) {
            if (r.rows(p, -.36f, .42f, y - 1.57f, y + 1.51f, .13f) < 2.58f * r.g
                    || r.rows(p, -.32f, .4f, y - .72f, y - .07f, .5f) < .16f * r.g
                    || r.rows(p, -.4f, .39f, y + .08f, y + .71f, .48f) < .17f * r.g
                    || r.rows(p, -.34f, .35f, y - 1.72f, y - .8f, .48f) > .36f * r.g
                    || r.rows(p, -.34f, .35f, y + .84f, y + 1.61f, .48f) > .36f * r.g) continue;
            return p;
        }
        return -1;
    }

    private static boolean largeDuple(Raster r, int last) {
        return r.rows(last, 2.71f, 4.55f, -1.32f, .13f, .28f) >= .8f * r.g
                && r.rows(last, 1.43f, 3.88f, 1.27f, 2.14f, .85f) >= .17f * r.g
                && r.rows(last, 1.32f, 4.69f, 2.4f, 4.75f, .54f) >= 1.51f * r.g
                && r.rows(last, 1.29f, 3.49f, 4.21f, 5.69f, .21f) >= .89f * r.g;
    }
    private static Result bassOpening(byte[] gray, byte[] raw, int w, int h,
            PlayingTechniqueDetector.Staff staff, MeasureRegion bar, java.util.List<ScoreNoteEvent> notes) {
        float left = bar.left() * w, width = (bar.right() - bar.left()) * w;
        var a = bass(gray, w, h, left, bar.right() * w, staff.top(), staff.gap());
        if (a == null || !a.duple) return null;
        var b = bass(raw, w, h, left, bar.right() * w, staff.top(), staff.gap());
        if (b == null || !b.duple || Math.abs(a.center - b.center) > .3f * staff.gap()
                || Math.abs(a.end - b.end) > .35f * staff.gap()) return null;
        float end = Math.max(a.end, b.end);
        var pitched = new java.util.ArrayList<ScoreNoteEvent>();
        boolean post = false;
        for (var n : notes) {
            if (n.measureIndex() == 0) {
                float x = left + n.positionInMeasure() * width;
                if (x < a.center - 2.6f * staff.gap() && (n.stemDirection() != 0 || n.beamCount() > 0
                        || n.augmentationDots() != 0 || n.articulations() != 0)) return null;
                if (x <= end) continue;
                post = true;
            }
            if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                    && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS) return null;
            pitched.add(n.withClef(ScoreNoteEvent.CLEF_BASS));
        }
        return !post ? null : new Result(java.util.List.of(new ScoreKeyChange(0, a.count)),
                java.util.List.of(new ScoreMeterChange(0, 2, 4)), pitched);
    }

    private record Figure(int center, int beats, int sharps) {}

    private static int raisedBar(Raster r, int x, float y) {
        // Heavy sloping crossbars within two upright strokes.
        int wide = 0, upright = 0;
        for (int j = r.y(y - 1.16f); j <= r.y(y + 1.16f); j++) {
            int n = 0;
            for (int i = r.x(x, -.46f); i <= r.x(x, .46f); i++) if (r.dark(i, j)) n++;
            if (n >= .48f * r.g) wide++;
            if (n >= .18f * r.g) upright++;
        }
        return wide >= .97f * r.g && upright >= 1.58f * r.g ? wide + upright : 0;
    }

    private static Figure scriptFigure(Raster r, int x, int staff) {
        float g = r.g;
        // A looped four extends well below the staff, with an ascending diagonal.
        if (r.rows(x, .14f, 1.42f, 3.16f, 4.37f, .57f) < .48f * g
                || r.rows(x, -1.33f, 1.64f, 2.53f, 4.46f, .76f) < .76f * g
                || r.rows(x, -2.6f, -.21f, 4.19f, 5.91f, .15f) < .89f * g
                || r.rows(x, -1.9f, -.11f, 4.54f, 5.69f, .09f) < .61f * g
                || r.rows(x, -.82f, .96f, -1.1f, .01f, .27f) < .42f * g
                || r.rows(x, -.8f, 1.05f, .1f, .8f, .24f) < .34f * g) return null;
        int sweep = 0, high = 0;
        for (int j = r.y(1.1f); j <= r.y(2.18f); j++) {
            int run = 0, longest = 0;
            for (int i = r.x(x, -1.82f); i <= r.x(x, 1.82f); i++) {
                run = r.dark(i, j) ? run + 1 : 0;
                longest = Math.max(run, longest);
            }
            if (longest > 3.18f * g) continue;
            if (longest >= g * 1.78f) sweep++;
            if (longest >= g * .37f) high++;
        }
        int beats = sweep >= .14f * g ? 2 : high >= .28f * g ? 3 : 0;
        if (beats == 0) return null;
        int sharps = 0;
        for (int q = r.x(x, -2.06f); q >= r.x(x, -4.4f); q--) {
            if (raisedBar(r, q, staff) == 0 || r.rows(q, -.26f, .26f, staff - 1.12f, staff - .52f, .16f) < .34f * g) continue;
            sharps = 1;
            for (int z = r.x(q, .63f); z <= r.x(q, 1.53f) && z < x - 1.62f * g; z++) {
                if (raisedBar(r, z, staff + 1.5f) > 0) { sharps = 2; break; }
            }
            break;
        }
        return sharps == 0 ? null : new Figure(x, beats, sharps);
    }
    private static Figure pairFigure(byte[] gray, byte[] raw, int w, int h, float left, float right,
            float top, float upperGap, float bottomTop, float lowerGap) {
        float g = Math.max(upperGap, lowerGap);
        if (gray == raw || gray == null || raw == null || gray.length != (long) w * h || raw.length != gray.length
                || !(g >= 10 && g <= 28 && Math.min(upperGap, lowerGap) >= g * .84f && left > 7 * g
                && top > 2 * g && bottomTop > top + 6 * g && bottomTop < top + 13 * g && bottomTop + 6.2f * g < h
                && right <= w)) return null;
        var a = new Raster(gray, w, top, upperGap);
        var b = new Raster(gray, w, bottomTop, lowerGap);
        var u = new Raster(raw, w, top, upperGap);
        var l = new Raster(raw, w, bottomTop, lowerGap);
        int length = 0, count = 0;
        Figure previous = null, result = null;
        for (int x = Math.round(left + g); x <= Math.min(left + 9 * g, right - 2 * g); x++) {
            Figure f = scriptFigure(a, x, 0);
            if (f == null || !f.equals(scriptFigure(b, x, 1))
                    || !f.equals(scriptFigure(u, x, 0)) || !f.equals(scriptFigure(l, x, 1))) {
                length = 0;
                continue;
            }
            length = previous != null && previous.beats == f.beats && previous.sharps == f.sharps
                    ? length + 1 : 1;
            previous = f;
            if (length > count) {
                result = new Figure(x - length / 2, f.beats, f.sharps);
                count = length;
            }
        }
        return count > .42f * g ? result : null;
    }
    private static Result pairedChanges(byte[] gray, byte[] raw, int w, int h,
            java.util.List<PlayingTechniqueDetector.Staff> staffs, java.util.List<MeasureRegion> bars,
            java.util.List<ScoreNoteEvent> notes, Result unchanged) {
        if (staffs.size() < 2 || staffs.size() % 2 != 0 || bars.isEmpty()
                || notes.isEmpty() || !unchanged.keys.isEmpty()) return unchanged;
        var keys = new java.util.ArrayList<ScoreKeyChange>();
        var meters = new java.util.ArrayList<ScoreMeterChange>();
        var refined = new java.util.ArrayList<>(notes);
        int bar = 0;
        for (int i = 0; i < staffs.size(); i += 2) {
            var upper = staffs.get(i);
            var lower = staffs.get(i + 1);
            if (upper.count() != 2 || upper.index() != 0 || lower.count() != 2 || lower.index() != 1)
                return unchanged;
            while (bar < bars.size() && bars.get(bar).bottom() * h < lower.top()) bar++;
            if (bar == bars.size()) break;
            var region = bars.get(bar);
            if (region.top() * h > upper.top() || region.bottom() * h < lower.bottom()) continue;
            float left = region.left() * w, right = region.right() * w;
            var f = pairFigure(gray, raw, w, h, left, right, upper.top(), upper.gap(), lower.top(), lower.gap());
            if (f == null) continue;
            if (keys.isEmpty() || keys.get(keys.size() - 1).fifths() != f.sharps)
                keys.add(new ScoreKeyChange(bar, f.sharps));
            if (meters.isEmpty() || meters.get(meters.size() - 1).numerator() != f.beats)
                meters.add(new ScoreMeterChange(bar, f.beats, 4));
            int index = bar;
            float begin = f.center - 5.9f * Math.max(upper.gap(), lower.gap());
            float end = f.center + 1.77f * Math.min(upper.gap(), lower.gap());
            refined.removeIf(n -> n.measureIndex() == index && n.staffCount() == 2
                    && left + n.positionInMeasure() * (right - left) >= begin
                    && left + n.positionInMeasure() * (right - left) < end && !n.tiedFromPrevious());
        }
        return keys.isEmpty() || refined.isEmpty() ? unchanged : new Result(keys, meters, refined);
    }

}
