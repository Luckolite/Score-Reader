// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Adjudicates only isolated observed rule-edge rows; never declares complete written values. */
final class ObservedStaffRuleFringe {
    record Evidence(byte[] labels, int[] rows, int protectedRails) {}

    static final class Observation {
        int stemX, stemEnd, top, bottom, left, right, minimum;
        boolean upward, attached, valid;
        final java.util.List<java.util.List<Integer>> bands = new java.util.ArrayList<>();

        void frame(
                int x,
                int end,
                boolean up,
                int a,
                int b,
                int l,
                int r,
                int min,
                boolean hasAttached) {
            stemX = x;
            stemEnd = end;
            upward = up;
            top = a;
            bottom = b;
            left = l;
            right = r;
            minimum = min;
            attached = hasAttached;
            valid = true;
        }

        void row(int y, boolean starting) {
            if (starting) bands.add(new java.util.ArrayList<>());
            bands.get(bands.size() - 1).add(y);
        }
    }

    private record Rule(StaffPitchTrack track, float phase, int width, int mass) {}

    private record Run(int first, int last) {}

    private ObservedStaffRuleFringe() {}

    /** A single prepared row beside a staff rule needs its own source stroke to count as a beam. */
    static int withoutPreparationFringes(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, float gap, Observation observation, int count) {
        int supported = ruledTerminal(labels, prepared, original, width, height, gap, observation, count);
        if (supported >= 0) return supported;
        if (count == 0 || original == null || original == prepared || original.length != labels.length
                || observation == null || !observation.valid || observation.attached
                || count != observation.bands.size()) return count;
        int crossings = 0;
        boolean hasRail = false;
        for (var band : observation.bands) {
            if (band.size() == 1 && paleCrossing(labels, prepared, original, width, height,
                    gap, observation, band.get(0))) crossings++;
            else if (band.size() >= gap * .25f) hasRail = true;
        }
        if (crossings > 0 && (crossings == count || hasRail)) return count - crossings;
        if (observation.upward) return count;
        int retained = count;
        int tolerance = Math.max(2, Math.round(gap * .28f));
        for (var band : observation.bands) {
            if (band.size() != 1) continue;
            int y = band.get(0);
            if (y < 1 || y >= height - 1) continue;
            if (StemStrokeEvidence.darkRunAtStem(original, width, y, observation.left, observation.right,
                            observation.stemX, tolerance, 1) >= observation.minimum
                    || StemStrokeEvidence.rowLabelCount(labels, width, y, observation.left, observation.right,
                            OmrMeasurePostProcessor.SYMBOL) >= observation.minimum) continue;
            if (sourceRuleOnAdjacentRow(labels, original, width, height, gap, observation, y - 1)
                    || sourceRuleOnAdjacentRow(labels, original, width, height, gap, observation, y + 1)) retained--;
        }
        if (count == 2 && prepared != null && prepared.length == original.length
                && oneConnectedRail(labels, prepared, original, width, height, gap, observation)) return 1;
        return retained == 0 && bareDownshaft(labels, prepared, original, width, height, gap, observation)
                ? 0 : count;
    }

    /**
     * A continuous primary can cross a downstem just below a staff rule. Require
     * a real shaft through the suspect row, empty wings above it and a dark
     * two-sided beam core in both planes. Never drop a distinct second stroke.
     */
    private static boolean oneConnectedRail(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, float gap, Observation observation) {
        var primary = observation.bands.get(1);
        if (!Float.isFinite(gap) || gap < 8 || gap > 48 || observation.bands.get(0).size() != 1
                || primary.size() < gap * .45f || primary.size() > gap * 1.2f) return false;
        int x = observation.stemX, tip = observation.stemEnd;
        int row = observation.bands.get(0).get(0);
        int first = primary.get(0), last = primary.get(primary.size() - 1);
        int wing = Math.round(gap), radius = Math.round(gap * .2f);
        int start = row - Math.round(gap * .55f);
        if (start < 0 || last >= height || x < wing || x + wing >= width
                || first <= row + 1 || first - row > gap * .5f
                || last - first + 1 != primary.size() || tip < first || tip > last) return false;

        if (!sourceRuleOnAdjacentRow(labels, original, width, height, gap, observation, row + 1))
            return false;
        // A separate beam crossing this row elsewhere cannot own the current stem.
        // The line itself may darken, but a second branch above or on it vetoes the change.
        for (int y = start; y <= first; y++) {
            int at = y * width + x;
            if ((original[at] & 255) > 165 || (prepared[at] & 255) > 165) return false;
            if (y == first) break;
            if (y > row) {
                // A short secondary hook may merge with the adjacent staff label.
                for (int dx = radius + 1; dx <= Math.round(gap * .45f); dx++)
                    if ((original[at + dx] & 255) < 120 || (original[at - dx] & 255) < 120
                            || labels[at + dx] == OmrMeasurePostProcessor.SYMBOL
                            || labels[at - dx] == OmrMeasurePostProcessor.SYMBOL) return false;
                continue;
            }
            if (y == row && StemStrokeEvidence.rowLabelCount(
                    labels, width, y, x - wing, x + wing, OmrMeasurePostProcessor.SYMBOL) != 0) return false;
            int limit = y == row ? 165 : 185;
            for (int dx = radius + 1; dx <= wing; dx++) {
                if ((original[at + dx] & 255) <= limit || (original[at - dx] & 255) <= limit
                        || labels[at + dx] == OmrMeasurePostProcessor.SYMBOL
                        || labels[at - dx] == OmrMeasurePostProcessor.SYMBOL) return false;
            }
        }
        int depth = 0;
        for (int y = first; y <= last; y++) {
            int at = y * width + x, dx = -wing;
            if ((original[at] & 255) > 165 || (prepared[at] & 255) > 165) return false;
            for (; dx <= wing; dx++) {
                if ((original[at + dx] & 255) > 120 || (prepared[at + dx] & 255) > 120
                        || (Math.abs(dx) > radius && labels[at + dx] != OmrMeasurePostProcessor.SYMBOL))
                    break;
            }
            depth = dx > wing ? depth + 1 : 0;
            if (depth >= gap * .3f && Math.abs(tip - y) <= gap * .28f) return true;
        }
        return false;
    }

    // A pale line crossing a narrow stem can grow one dark row in the corrected
    // plane. Require staff labels and smooth, pale wings on both sides of the
    // shaft in the source. A dark branch or an adjacent stroke vetoes removal.
    private static boolean paleCrossing(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, float gap, Observation frame, int y) {
        int x = frame.stemX;
        if (prepared == null || prepared.length != source.length || !Float.isFinite(gap)
                || gap < 9 || gap > 48 || y < 2 || y + 3 >= height
                || (frame.upward ? y - frame.stemEnd : frame.stemEnd - y) < gap * .55f)
            return false;
        int radius = Math.round(gap * .35f), wing = Math.round(gap * .85f);
        if (x < wing || x + wing >= width) return false;
        if (StemStrokeEvidence.darkRunAtStem(source, width, y, x - wing, x + wing, x,
                radius, 1) >= frame.minimum) return false;
        int support = 0;
        for (int side = -1; side <= 1; side += 2) {
            int rules = 0, fringe = 0;
            for (int dx = radius; dx <= wing; dx++) {
                int edge = y * width + x + side * dx, line = edge + width;
                if (labels[line] == OmrMeasurePostProcessor.STAFF) rules++;
                if ((source[edge] & 255) < 210) fringe++;
                if (labels[line] == OmrMeasurePostProcessor.SYMBOL
                        || labels[edge] == OmrMeasurePostProcessor.SYMBOL
                        || (source[edge] & 255) < 160
                        || (source[line] & 255) < 150 || (source[line] & 255) > 210
                        || (source[edge - width] & 255) < 195
                        || (source[edge - 2 * width] & 255) < 195
                        || (source[line + width] & 255) < 165
                        || (source[line + 2 * width] & 255) < 190)
                    return false;
            }
            if (rules == 0 || fringe * 2 < wing - radius + 1) return false;
            support += rules;
        }
        if (support < wing - radius + 1) return false;
        for (int row = y - 2; row <= y + 3; row++) {
            boolean shaft = false;
            for (int dx = 1 - radius; dx < radius; dx++) {
                int p = row * width + x + dx;
                if ((source[p] & 255) < 190 && (prepared[p] & 255) <= 165) shaft = true;
            }
            if (!shaft) return false;
        }
        return true;
    }

    private static boolean bareDownshaft(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, float gap, Observation observation) {
        int stem = observation.stemX, tip = observation.stemEnd;
        int reach = Math.round(gap * 1.75f), flank = Math.round(gap * .4f);
        int radius = Math.max(1, Math.round(gap * .24f));
        if (tip - reach < 0 || stem - flank < 0 || stem + flank >= width || tip >= height
                || !PlainQuarterShaftInk.clear(labels, original, width, height, stem, tip, 1, gap)
                || !PlainQuarterShaftInk.clear(labels, prepared, width, height, stem, tip, 1, gap)) return false;
        int stemRows = 0, lastStemRow = tip - reach - 1;
        for (int y = tip - reach; y <= tip; y++) {
            int row = y * width;
            int left = original[row + stem - flank] & 255, right = original[row + stem + flank] & 255;
            if (Math.min(left, right) < 193) continue;
            int limit = Math.min(185, Math.min(left, right) - 24);
            for (int x = stem - radius; x <= stem + radius; x++) {
                if ((original[row + x] & 255) <= limit && (prepared[row + x] & 255) <= limit) {
                    stemRows++;
                    lastStemRow = y;
                    break;
                }
            }
        }
        return stemRows >= Math.round(gap * .82f) && tip - lastStemRow <= Math.round(gap * .27f);
    }

    private static boolean sourceRuleOnAdjacentRow(byte[] labels, byte[] original, int width,
            int height, float gap, Observation observation, int y) {
        return staff(labels, width, y, observation.left, observation.right) >= observation.minimum
                && FlagRootStaffRule.matches(original, width, height, y, observation.stemX, gap, 190);
    }

    static Evidence adjudicate(
            byte[] labels,
            byte[] gray,
            int w,
            int h,
            ShortStemSingleBeamSupport.Head own,
            int[] shaft,
            ShortStemSingleBeamSupport.Head peer,
            int[] fullPeer,
            float gap,
            StaffPitchTrack track,
            Observation observation) {
        if (labels == null
                || gray == null
                || labels.length != gray.length
                || gray.length != (long) w * h
                || w < 3
                || h < 3
                || !Float.isFinite(gap)
                || gap < 6
                || gap > 64
                || own == null
                || shaft == null
                || shaft.length != 3
                || Math.abs(shaft[2]) != 1
                || peer == null
                || fullPeer == null
                || fullPeer.length != 3
                || shaft[2] != fullPeer[2]
                || track == null
                || !track.verified()
                || !track.verifiedAt(shaft[0])) return null;
        if (observation == null || !observation.valid || observation.attached) return null;
        int left = observation.left, right = observation.right, minimum = observation.minimum;
        int searchLeft = observation.stemX, searchRight = searchLeft;
        int commonLeft = left, commonRight = right;
        Rule rule = references(labels, gray, w, h, left, right, gap, track);
        if (rule == null) return null;
        int protectedRails =
                visibleRails(labels, gray, w, h, own, shaft, peer, fullPeer, gap, rule);
        if (protectedRails < 0) return null;
        java.util.List<Integer> rows = new java.util.ArrayList<>();
        byte[] corrected = null;
        for (java.util.List<Integer> nativeBand : observation.bands) {
            if (nativeBand.size() != 1) continue;
            int y = nativeBand.get(0);
            if (y < 1 || y >= h - 1) continue;
            if (staff(labels, w, y, left, right) >= minimum) continue;
            boolean above = staff(labels, w, y - 1, commonLeft, commonRight) >= minimum;
            boolean below = staff(labels, w, y + 1, commonLeft, commonRight) >= minimum;
            if (!above && !below) continue;
            if (!above && longRun(gray, w, y - 1, left, right, searchLeft, searchRight) >= minimum)
                continue;
            if (!below && longRun(gray, w, y + 1, left, right, searchLeft, searchRight) >= minimum)
                continue;
            if (longRun(gray, w, y, left, right, searchLeft, searchRight) < minimum) continue;
            boolean beam = false;
            for (int x = Math.max(left, shaft[0] - Math.round(gap));
                    x <= Math.min(right, shaft[0] + Math.round(gap));
                    x++)
                if (Math.abs(x - shaft[0]) > 2
                        && Math.abs(x - observation.stemX) > 2
                        && Math.abs(x - fullPeer[0]) > 2
                        && !ownedHead(labels, w, own, peer, x, y)) {
                    if (labels[y * w + x] == 5) {
                        int horizontal = 0;
                        for (int xx = x; xx <= Math.min(right, x + minimum); xx++) {
                            if (labels[y * w + xx] != 5) break;
                            horizontal++;
                        }
                        if (horizontal >= minimum) beam = true;
                        for (int adjacent : new int[] {y - 1, y + 1}) {
                            boolean area = true;
                            for (int dx = 0; dx < 3; dx++)
                                if (x + dx > right
                                        || labels[y * w + x + dx] != 5
                                        || labels[adjacent * w + x + dx] != 5) area = false;
                            if (area) beam = true;
                        }
                    }
                    if (labels[y * w + x] == 1) {
                        int horizontal = 0;
                        for (int xx = Math.max(left, x - 2); xx <= Math.min(right, x + 2); xx++)
                            if (Math.abs(xx - shaft[0]) > 2
                                    && Math.abs(xx - observation.stemX) > 2
                                    && Math.abs(xx - fullPeer[0]) > 2
                                    && !ownedHead(labels, w, own, peer, xx, y)
                                    && labels[y * w + xx] == 1) horizontal++;
                        if (horizontal >= 3) beam = true;
                    }
                }
            if (beam) continue;
            int clean = 0;
            boolean excess = false;
            for (int x = Math.max(left, shaft[0] - Math.round(gap));
                    x <= Math.min(right, shaft[0] + Math.round(gap));
                    x++) {
                if (Math.abs(x - shaft[0]) <= 2
                        || Math.abs(x - observation.stemX) <= 2
                        || Math.abs(x - fullPeer[0]) <= 2) continue;
                if ((gray[y * w + x] & 255) > 165) continue;
                int a = y, b = y;
                while (a > 0
                        && (gray[(a - 1) * w + x] & 255) < 205
                        && !ownedHead(labels, w, own, peer, x, a - 1)) a--;
                while (b < h - 1
                        && (gray[(b + 1) * w + x] & 255) < 205
                        && !ownedHead(labels, w, own, peer, x, b + 1)) b++;
                if (!ordinary(gray, w, h, x, a, b, gap, rule)) {
                    boolean explained = false;
                    for (java.util.List<Integer> oldBand : observation.bands)
                        if (oldBand.size() > 1) {
                            int supported = 0;
                            for (int yy = a; yy <= b; yy++)
                                if (labels[yy * w + x] == 5 && (gray[yy * w + x] & 255) < 205)
                                    supported++;
                            if (a <= oldBand.get(oldBand.size() - 1) + 1
                                    && b >= oldBand.get(0) - 1
                                    && supported >= 2) explained = true;
                        }
                    int firstSymbol = -1, lastSymbol = -1;
                    for (int yy = a; yy <= b; yy++)
                        if (labels[yy * w + x] == 5) {
                            if (firstSymbol < 0) firstSymbol = yy;
                            lastSymbol = yy;
                        }
                    if (!explained
                            || firstSymbol < 0
                            || b - a + 1 > rule.width + lastSymbol - firstSymbol + 1) {
                        excess = true;
                        break;
                    }
                }
                clean++;
            }
            if (excess || clean < minimum) continue;
            java.util.List<Integer> marked = new java.util.ArrayList<>();
            for (int x = left; x <= right; x++)
                if (labels[y * w + x] == 0
                        && (gray[y * w + x] & 255) <= 165
                        && (labels[(y - 1) * w + x] == 4 || labels[(y + 1) * w + x] == 4))
                    marked.add(y * w + x);
            if (marked.size() >= minimum) {
                if (corrected == null) corrected = labels.clone();
                for (int index : marked) corrected[index] = 4;
                rows.add(y);
            }
        }
        if (rows.isEmpty()) return null;
        return new Evidence(
                corrected,
                rows.stream().mapToInt(Integer::intValue).toArray(),
                Math.max(1, protectedRails));
    }

    private static int staff(byte[] l, int w, int y, int a, int b) {
        int n = 0;
        for (int x = a; x <= b; x++) if (l[y * w + x] == 4) n++;
        return n;
    }

    private static boolean horizontalOne(byte[] l, int w, int x, int y, int a, int b) {
        int n = 0;
        for (int xx = Math.max(a, x - 2); xx <= Math.min(b, x + 2); xx++)
            if (l[y * w + xx] == 1) n++;
        return n >= 3;
    }

    private static int longRun(
            byte[] g, int w, int y, int left, int right, int stemLeft, int stemRight) {
        int best = 0, first = -1, last = -1, previous = -1;
        for (int x = left; x <= right; x++)
            if ((g[y * w + x] & 255) <= 165) {
                if (first < 0 || x - previous > 2) {
                    if (first >= 0 && first <= stemRight + 4 && last >= stemLeft - 4)
                        best = Math.max(best, last - first + 1);
                    first = x;
                }
                last = x;
                previous = x;
            }
        if (first >= 0 && first <= stemRight + 4 && last >= stemLeft - 4)
            best = Math.max(best, last - first + 1);
        return best;
    }

    private static boolean ownedHead(
            byte[] l,
            int w,
            ShortStemSingleBeamSupport.Head a,
            ShortStemSingleBeamSupport.Head b,
            int x,
            int y) {
        return nearHead(l, w, a, x, y) || nearHead(l, w, b, x, y);
    }

    private static boolean nearHead(
            byte[] l, int w, ShortStemSingleBeamSupport.Head a, int x, int y) {
        if (x < a.left() - 2 || x > a.right() + 2 || y < a.top() - 2 || y > a.bottom() + 2)
            return false;
        for (int yy = Math.max(a.top(), y - 2); yy <= Math.min(a.bottom(), y + 2); yy++)
            for (int xx = Math.max(a.left(), x - 2); xx <= Math.min(a.right(), x + 2); xx++)
                if (l[yy * w + xx] == 2) return true;
        return false;
    }

    private static Rule references(
            byte[] l,
            byte[] g,
            int w,
            int h,
            int left,
            int right,
            float gap,
            StaffPitchTrack track) {
        java.util.List<Float> phases = new java.util.ArrayList<>();
        java.util.List<Integer> widths = new java.util.ArrayList<>();
        int lineMask = 0, mass = 0;
        for (float fraction : new float[] {.2f, .5f, .8f}) {
            int x = Math.round(left + (right - left) * fraction);
            float[] f = track.at(x);
            for (int line = 0; line < 5; line++) {
                float seed = f[0] - (4 - line) * f[1];
                Run run = sample(g, w, h, x, seed, gap);
                if (run == null) continue;
                boolean clean = true;
                for (int y = run.first; y <= run.last; y++)
                    if (l[y * w + x] == 1 || l[y * w + x] == 2 || l[y * w + x] == 5) clean = false;
                if (!clean) continue;
                phases.add((run.first + run.last) * .5f - seed);
                widths.add(run.last - run.first + 1);
                lineMask |= 1 << line;
                int m = 0;
                for (int y = run.first; y <= run.last; y++) m += 255 - (g[y * w + x] & 255);
                mass = Math.max(mass, m);
            }
        }
        if (phases.size() < 6 || Integer.bitCount(lineMask) < 3) return null;
        java.util.Collections.sort(phases);
        java.util.Collections.sort(widths);
        return new Rule(track, phases.get(phases.size() / 2), widths.get(widths.size() / 2), mass);
    }

    private static Run sample(byte[] g, int w, int h, int x, float seed, float gap) {
        int lo = Math.max(1, Math.round(seed - gap * .4f)),
                hi = Math.min(h - 2, Math.round(seed + gap * .4f));
        Run best = null;
        float distance = gap;
        int first = -1;
        for (int y = lo; y <= hi + 1; y++) {
            boolean dark = y <= hi && (g[y * w + x] & 255) < 205;
            if (dark && first < 0) first = y;
            if (!dark && first >= 0) {
                float d = Math.abs((first + y - 1) * .5f - seed);
                if (first > lo
                        && y <= hi
                        && y - first <= Math.ceil(gap * .4f)
                        && d < distance
                        && d <= gap * .2f) {
                    best = new Run(first, y - 1);
                    distance = d;
                }
                first = -1;
            }
        }
        return best;
    }

    private static boolean ordinary(
            byte[] g, int w, int h, int x, int a, int b, float gap, Rule rule) {
        if (b - a + 1 > rule.width || a < 1 || b >= h - 1) return false;
        float[] f = rule.track.at(x);
        float top = f[0] - 4 * f[1] + rule.phase;
        int line = Math.round(((a + b) * .5f - top) / f[1]);
        if (line < 0 || line > 4) return false;
        float center = top + line * f[1];
        int first = Math.round(center - (rule.width - 1) * .5f);
        if (a < first - 1 || b > first + rule.width) return false;
        int mass = 0;
        for (int y = a; y <= b; y++) mass += 255 - (g[y * w + x] & 255);
        return mass <= rule.mass;
    }

    private static int visibleRails(
            byte[] l,
            byte[] g,
            int w,
            int h,
            ShortStemSingleBeamSupport.Head own,
            int[] shaft,
            ShortStemSingleBeamSupport.Head peer,
            int[] fullPeer,
            float gap,
            Rule rule) {
        int maximum = 0;
        int lo = Math.max(1, Math.round(shaft[1] - (shaft[2] > 0 ? gap * 1.85f : gap * .5f)));
        int hi = Math.min(h - 2, Math.round(shaft[1] + (shaft[2] < 0 ? gap * 1.85f : gap * .5f)));
        if (shaft[2] < 0) hi = Math.min(hi, own.top() - 2);
        else lo = Math.max(lo, own.bottom() + 2);
        for (float distance : new float[] {.35f, .5f, .75f, 1f, 1.25f, 1.5f})
            for (int side : new int[] {-1, 1}) {
                int x = shaft[0] + side * Math.round(gap * distance);
                if (x < 1 || x >= w - 1) continue;
                if (Math.abs(x - fullPeer[0]) <= 1) continue;
                int count = 0, first = -1;
                for (int y = lo; y <= hi + 1; y++) {
                    boolean dark =
                            y <= hi
                                    && (g[y * w + x] & 255) < 205
                                    && !ownedHead(l, w, own, peer, x, y);
                    if (dark && first < 0) first = y;
                    if (!dark && first >= 0) {
                        int last = y - 1;
                        if (!ordinary(g, w, h, x, first, last, gap, rule)) {
                            boolean support = false;
                            for (int yy = first; yy <= last; yy++)
                                if (l[yy * w + x] == 5
                                        || horizontalOne(
                                                l,
                                                w,
                                                x,
                                                yy,
                                                Math.max(0, x - 3),
                                                Math.min(w - 1, x + 3))) support = true;
                            if (!support) return -1;
                            if (last - first + 1 >= 2) count++;
                        }
                        first = -1;
                    }
                }
                maximum = Math.max(maximum, count);
            }
        return Math.min(3, maximum);
    }

    /** Cross-check a suspected extra beam against the staff on both sides.
     * A shaft must actually pass through the darkened rule. */
    private static int ruledTerminal(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float gap, Observation frame, int count) {
        if (frame == null || !frame.valid || labels == null || raw == null || gray == null
                || raw == gray || raw.length != gray.length || raw.length != labels.length
                || raw.length != (long) w * h || !(gap >= 10 && gap <= 36)) return -1;
        boolean primary = frame.attached && frame.upward && count == 2 && frame.bands.size() == 1;
        if (!primary && (frame.attached || frame.upward || count < 1 || count > 2
                || count != frame.bands.size())) return -1;
        int x = frame.stemX, tip = frame.stemEnd;
        if (x < gap * 2 || x + gap * 2 >= w || tip < gap * 3 || tip + gap * 3 >= h) return -1;
        int inner;
        if (primary) {
            var band = frame.bands.get(0);
            if (band.size() < gap * .33f) {
                if (band.size() < 2 || Math.abs(band.get(0) - tip) > gap * .18f
                        || band.get(band.size() - 1) + 1 - band.get(0) != band.size()) return -1;
                inner = crossedTerminalRule(labels, gray, raw, w, gap, x, tip);
                if (inner < 0) return -1;
            } else {
                if (band.size() > gap * .8f
                        || band.get(0) < tip || band.get(band.size() - 1) - tip > gap * .7f
                        || band.get(band.size() - 1) + 1 - band.get(0) != band.size()) return -1;
                int middle = (band.get(0) + band.get(band.size() - 1)) / 2;
                inner = ruleCenter(labels, raw, w, gap, x, middle + Math.round(1.25f * gap));
                if (inner < 0 || !soleTerminalRail(labels, gray, raw, w, gap, x, tip, inner)) return -1;
            }
        } else {
            for (var band : frame.bands) if (band.size() != 1) return -1;
            int suspect = frame.bands.get(0).get(0);
            if (Math.abs(tip - suspect - gap) > .25f * gap) return -1;
            inner = ruleCenter(labels, raw, w, gap, x, tip - Math.round(gap));
            int last = ruleCenter(labels, raw, w, gap, x, tip);
            if (inner < 0 || last < 0 || Math.abs(last - inner - gap) > gap * .15f
                    || Math.abs(last - tip) > gap * .12f || !onPaleEdge(suspect, inner, gap)
                    || count == 2 && !onPaleEdge(frame.bands.get(1).get(0), last, gap)) return -1;
        }
        int top = primary ? tip : inner - Math.round(.45f * gap);
        int bottom = primary ? inner + Math.round(.38f * gap) : tip;
        int radius = Math.round(.25f * gap), marked = 0;
        int connected = -1;
        for (int y = top; y <= bottom; y++) {
            int at = y * w + x;
            int ink = 0, stem = 0;
            for (int dx = 1 - radius; dx < radius; dx++) {
                if ((raw[at + dx] & 255) > 185 || (gray[at + dx] & 255) > 165) continue;
                int bit = 1 << (radius + dx);
                ink |= bit;
                if (labels[at + dx] == OmrMeasurePostProcessor.STEM_OR_REST) stem |= bit;
            }
            connected = ink & (connected | (connected << 1) | (connected >>> 1));
            if (connected == 0) return -1;
            if ((connected & stem) != 0) marked++;
        }
        if (marked < gap) return -1;
        return primary ? 1 : 0;
    }

    // A terminal beam can hide one rule and leave the next visible all
    // the way through the stem. Check each column independently so a slight
    // slope does not broaden a narrow rule into a second beam.
    private static int crossedTerminalRule(byte[] labels, byte[] gray, byte[] raw, int w, float gap, int x, int tip) {
        int radius = Math.round(gap * .46f), reach = Math.round(gap * 1.25f);
        int first = tip - Math.round(gap * .15f), split = tip + Math.round(gap * .90f);
        int end = tip + Math.round(gap * 1.80f);
        int minY = end, maxY = split, rails = 0;
        for (int side : new int[]{-1, 1}) {
            int beams = 0, rules = 0;
            for (int dx = radius; dx <= reach; dx++) {
                int column = x + side * dx;
                int symbols = 0, staff = 0, body = 0, space = 0, last = -1;
                for (int y = first; y < split; y++) {
                    int at = y * w + column;
                    if ((raw[at] & 255) > 135 && (gray[at] & 255) > 165) space++;
                    if ((raw[at] & 255) >= 120 || (gray[at] & 255) >= 125) continue;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) {
                        if (last >= 0 && y != last + 1) return -1;
                        last = y;
                        symbols++;
                    }
                    if (labels[at] == OmrMeasurePostProcessor.STAFF) staff++;
                }
                if (space < gap * .2f) return -1;
                if (symbols >= gap * .45f && symbols <= gap * .85f) beams++;
                else if (symbols == 0 && staff >= gap * .12f && staff <= gap * .30f) rules++;
                else return -1;
                for (int y = split; y <= end; y++) {
                    int at = y * w + column;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL || labels[at] == OmrMeasurePostProcessor.NOTEHEAD)
                        return -1;
                    if ((raw[at] & 255) >= 100 || (gray[at] & 255) >= 125) continue;
                    if (labels[at] != OmrMeasurePostProcessor.STAFF) return -1;
                    body++;
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
                if (body < gap * .12f || body > gap * .3f) return -1;
            }
            if (beams > 0 && rules > 0) return -1;
            if (beams > 0) rails++;
        }
        return rails == 1 && maxY - minY <= gap * .42f ? (minY + maxY) / 2 : -1;
    }

    private static boolean onPaleEdge(int row, int center, float gap) {
        return row < center && center - row <= gap * .17f;
    }

    private static int ruleCenter(byte[] labels, byte[] raw, int w, float gap, int x, int seed) {
        int reach = Math.round(.2f * gap), radius = Math.round(.25f * gap), wing = Math.round(1.5f * gap);
        int best = -1, light = Integer.MAX_VALUE;
        for (int y = seed - reach; y <= seed + reach; y++) {
            int sum = 0;
            boolean valid = true;
            for (int side = -1; side <= 1; side += 2) {
                int support = 0;
                for (int dx = radius; dx <= wing; dx++) {
                    int at = y * w + x + side * dx;
                    int level = raw[at] & 255;
                    if (level > 190) valid = false;
                    if (labels[at] == OmrMeasurePostProcessor.STAFF) support++;
                    sum += level;
                }
                if (support < .6f * (wing - radius + 1)) valid = false;
            }
            if (valid && sum < light) {
                best = y;
                light = sum;
            }
        }
        if (best < 0) return -1;
        // An independent stroke, hook or additional branch must survive.
        int limit = Math.round(.5f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int separation = 0, longest = 0;
            for (int dx = radius; dx <= wing; dx++) {
                int depth = 0;
                boolean symbol = false;
                for (int dy = -limit; dy <= limit; dy++) {
                    int at = (best + dy) * w + x + side * dx;
                    int level = raw[at] & 255;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL && level < 170) symbol = true;
                    if (level < 115 || Math.abs(dy) > gap * .18f && level < 170
                            || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) return -1;
                    if (level < 155) depth++;
                }
                if (depth > gap * .24f) return -1;
                if (dx <= gap * .7f) {
                    separation = symbol ? 0 : separation + 1;
                    longest = Math.max(longest, separation);
                }
            }
            if (longest < .2f * gap) return -1;
        }
        return best;
    }

    private static boolean soleTerminalRail(byte[] labels, byte[] gray, byte[] raw, int w,
            float gap, int x, int tip, int line) {
        int radius = Math.round(.25f * gap), wing = Math.round(1.4f * gap), sides = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            int present = 0;
            for (int dx = radius; dx <= wing; dx++) {
                int first = -1, last = -1, mask = 0;
                for (int y = tip - Math.round(.2f * gap); y < line - Math.round(.45f * gap); y++) {
                    int at = y * w + x + sign * dx;
                    if ((raw[at] & 255) >= 140) continue;
                    if ((gray[at] & 255) > 155 || last >= 0 && y != last + 1) return false;
                    if (first < 0) first = y;
                    last = y;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) mask++;
                }
                if (first < 0) continue;
                int size = last - first + 1;
                if (size < gap * .27f || size > gap * .85f || mask < size * .6f) return false;
                present++;
            }
            if (present == 0) continue;
            if (present != wing - radius + 1) return false;
            sides++;
        }
        return sides == 1;
    }

    // An inclined rule can occupy several adjacent rows in a vertical
    // probe. Only the primary rail ends here if the lower stripe remains
    // rule-thin on both sides and the primary continues as a thin rule.
    static boolean singleUpstemEnd(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float x, float y, int stemX, float gap) {
        if (gray == raw || gray == null || raw == null || labels == null
                || gray.length != (long) w * h || labels.length != gray.length || raw.length != gray.length
                || !(gap >= 10 && gap <= 24 && stemX - x >= .35f * gap && stemX - x <= .92f * gap)
                || !(stemX > 2 * gap && stemX + 2 * gap < w && y > 6 * gap && y < h)) return false;
        int left = stemX - Math.round(.7f * gap), right = stemX + Math.round(.9f * gap);
        int start = Math.round(y - 4.6f * gap), end = Math.round(y - 2.68f * gap);
        int top = start;
        while (top < end) {
            if (!jointInk(gray, raw, top * w + left)) { top++; continue; }
            int bottom = top;
            while (bottom < end && jointInk(gray, raw, bottom * w + left)) bottom++;
            int thickness = bottom - top;
            if (thickness >= .45f * gap && thickness <= .86f * gap && bottom < end
                    && labels[((top + bottom) / 2) * w + left] == OmrMeasurePostProcessor.SYMBOL) {
                int mid = (top + bottom) / 2;
                if (crossedRules(gray, raw, w, left, right, mid, gap)) return true;
            }
            top = bottom + 1;
        }
        return false;
    }

    private static boolean jointInk(byte[] gray, byte[] raw, int i) {
        return (gray[i] & 255) < 145 && (raw[i] & 255) < 112;
    }

    private static boolean crossedRules(byte[] gray, byte[] raw, int w, int left, int right, int mid, float gap) {
        int reach = Math.round(.23f * gap);
        float slope = 0;
        int samples = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            int a = left + dx, b = right + dx;
            int upper = ruleRun(gray, raw, w, b, mid, gap, true);
            int above = ruleRun(gray, raw, w, a, Math.round(mid - gap), gap, true);
            if (above < 0 || Math.abs(mid - above - gap) > .32f * gap) return false;
            int prior = ruleRun(gray, raw, w, a, Math.round(mid + gap), gap, false);
            if (upper < 0 || prior < 0) return false;
            int paper = ((mid + prior + 1) / 2) * w + a;
            if ((gray[paper] & 255) < 175 || (raw[paper] & 255) < 128) return false;
            int after = ruleRun(gray, raw, w, b, Math.round(upper + gap), gap, false);
            if (after < 0) continue;
            if (Math.abs(upper - mid - (after - prior)) > .19f * gap
                    || Math.abs(prior - mid - gap) > .21f * gap
                    || Math.abs(after - upper - gap) > .25f * gap) return false;
            samples++;
            slope += (after - prior) / (float) (right - left);
        }
        if (samples < 2 * reach) return false;
        slope /= samples;
        return Math.abs(slope) >= .055f && Math.abs(slope) <= .21f;
    }

    // A shaft search can stop at the penultimate rule. The last rule then
    // looks like a separate slash, even after verifying the single beam.
    static boolean bottomRuleOnShaft(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float x, float y, float bottom, float gap, int[] stroke) {
        if (stroke.length != 6 || stroke[0] != 1 || stroke[1] != 1 || stroke[5] != -1
                || !(Math.abs(stroke[2] - bottom) <= .24f * gap)
                || Math.abs(stroke[2] - stroke[4] - gap) > .24f * gap
                || !singleUpstemEnd(labels, gray, raw, w, h, x, y, stroke[3], gap)) return false;
        int row = stroke[2], x0 = stroke[3];
        if (row < gap || row + gap >= h) return false;
        for (int dx = Math.round(.35f * gap); dx <= 1.08f * gap; dx++) {
            int a = ruleRun(gray, raw, w, x0 - dx, row, gap, true);
            int b = ruleRun(gray, raw, w, x0 + dx, row, gap, true);
            if (a < 0 || b < 0 || Math.abs((a + b) * .5f - row) > .16f * gap
                    || Math.abs(a - b) > .36f * gap) return false;
        }
        return true;
    }

    private static int ruleRun(byte[] gray, byte[] raw, int w, int column, int center, float gap, boolean wide) {
        int r = Math.round((wide ? .57f : .45f) * gap);
        int first = center - r, end = center + r;
        while (first < end && !jointInk(gray, raw, first * w + column)) first++;
        int last = first;
        while (last < end && jointInk(gray, raw, last * w + column)) last++;
        return last - first >= .09f * gap && last - first <= .36f * gap
                && first > center - r && last < end ? (first + last) / 2 : -1;
    }
}
