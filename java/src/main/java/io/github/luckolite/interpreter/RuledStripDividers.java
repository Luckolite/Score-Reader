// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Confirm oblique or faint dividers on a single cropped row with other independently ruled bars. */
final class RuledStripDividers {
    private RuledStripDividers() {}

    record Rule(int x, float tilt, boolean extended, boolean pair) {}

    static List<Rule> scan(byte[] labels, byte[] ink, int w, int h, int top, float g, float slope) {
        var hits = new ArrayList<Rule>();
        if (ink == null || labels == null || w < 6L * h || h < 96 || w > 4608 || h > 480
                || ink.length != (long) w * h || ink.length != labels.length
                || g < 10 || g > 32 || top < Math.abs(slope) * w / 2
                || top + 4 * g + Math.abs(slope) * w / 2 + 1 >= h) return hits;
        for (int threshold : new int[]{190,120}) {
            int end = w - Math.round(2 * g);
            for (int x = Math.round(2 * g); x < end; x++) {
                int y = Math.round(top + .5f * g + slope * (x - .5f * w));
                int pos = y * w + x;
                if ((ink[pos] & 255) >= threshold || (ink[pos - 1] & 255) < threshold) continue;
                int right = x;
                while (right < end && (ink[y * w + right] & 255) < threshold) right++;
                float a = .5f * (x + right - 1);
                x = right;
                if (right - pos % w > .46f * g) continue;
                int low = Math.round(top + 3.5f * g + slope * (a - .5f * w)) * w;
                for (int u = Math.round(a - 1.1f * g); u <= a + 1.1f * g; u++) {
                    if ((ink[low + u] & 255) >= threshold || (ink[low + u - 1] & 255) < threshold) continue;
                    int v = u;
                    while (v < w && (ink[low + v] & 255) < threshold) v++;
                    if (v - u > .46f * g) continue;
                    float b = .5f * (u + v - 1), mid = .5f * (a + b);
                    float tilt = (b - a) / (3 * g);
                    if (Math.abs(tilt) > .31f || mid < 2 * g || mid + 2 * g >= w) continue;
                    boolean near = false;
                    for (var rule : hits) if (Math.abs(rule.x - mid) < .52f * g) near = true;
                    if (near) continue;
                    var rule = verify(labels, ink, w, h, top + slope * (mid - .5f * w),
                            g, mid, tilt, threshold);
                    if (rule != null) hits.add(rule);
                }
            }
        }
        hits.sort(java.util.Comparator.comparingInt(Rule::x));
        return hits;
    }

    private static Rule verify(byte[] labels, byte[] ink, int w, int h, float top,
            float g, float x, float tilt, int threshold) {
        int filled = 0, total = 0, thick = 0, tagged = 0, below = 0, twin = 0;
        int near = Math.round(.1f * g), wide = Math.round(.65f * g);
        for (int y = Math.round(top); y < Math.min(h, top + 5.3f * g); y++) {
            float f = (y - top) / g;
            if (f < 4 ? Math.abs(f - Math.round(f)) <= .18f : f < 4.2f) continue;
            int p = y * w + Math.round(x + (f - 2) * tilt * g);
            int dark = 0;
            boolean core = false, symbol = false, second = false;
            for (int i = -wide; i <= wide; i++) {
                if (Math.abs(i) <= .27f * g && (labels[p + i] == 2 || labels[p + i] == 3)) symbol = true;
                if ((ink[p + i] & 255) >= threshold) continue;
                dark++;
                if (Math.abs(i) <= near) core = true;
                if (i < -.37f * g) second = true;
            }
            if (f > 4) {
                if (core) below++;
                continue;
            }
            total++;
            if (core) filled++;
            if (dark > .5f * g) thick++;
            if (symbol) tagged++;
            if (second) twin++;
        }
        boolean extended = below >= .86f * g;
        boolean pair = extended && twin >= .89f * total && thick >= .9f * total;
        if (filled < (extended ? .79f : .95f) * total || tagged > .20f * total && !pair
                || thick > .17f * total && !pair) return null;
        return new Rule(Math.round(x), tilt, extended, pair);
    }
    static List<Integer> repair(byte[] labels, byte[] ink, int w, int h, int top, float g, float slope,
            List<Integer> bars) {
        if (bars.size() < 2 || bars.size() > 16) return bars;
        if (bars.size() == 2 && (bars.get(0) < 0 || bars.get(1) >= w
                || bars.get(1) - bars.get(0) < 45 * g)) return bars;
        var repaired = restore(labels, ink, w, h, top, g, slope, bars);
        if (repaired.size() < 3 || ink == null || ink.length != (long) w * h
                || g < 10 || g > 32 || w < 6L * h || w > 4608 || h > 480) return repaired;
        List<Integer> filtered = null;
        for (int i = 1; i + 1 < repaired.size(); i++) {
            int x = repaired.get(i);
            int y = Math.round(top + slope * (x - .5f * w));
            if (!ledgerBeam(ink, w, h, x, y, g)) continue;
            if (filtered == null) filtered = new ArrayList<>(repaired);
            filtered.remove(Integer.valueOf(x));
        }
        var result = filtered == null ? repaired : filtered;
        if (result.size() >= 5 && labels != null && labels.length == ink.length
                && captionBeforeClef(labels, ink, w, h, top, g, slope, result))
            return new ArrayList<>(result.subList(1, result.size()));
        return result;
    }

    /** An instrument caption can sit on ruled paper before the opening brace and clef. */
    static boolean captionBeforeClef(byte[] labels, byte[] ink, int w, int h, int top, float g,
            float slope, List<Integer> bars) {
        int left = bars.get(0), x = bars.get(1);
        if (x < .14f * w || x > .25f * w || x - left < 9 * g || x + 6 * g >= w
                || bars.get(2) - x < 10 * g || left < 0) return false;
        float y = top + slope * (x - w * .5f);
        if (y < 0 || y + 6 * g >= h) return false;
        int spine = 0;
        for (int row = Math.round(y); row < y + 6 * g; row++)
            for (int i = Math.round(x - .27f * g); i <= x + .27f * g; i++)
                if ((ink[row * w + i] & 255) < 170) {
                    spine++;
                    break;
                }
        if (spine < 5.7f * g) return false;
        int clef = 0, key = 0, symbols = 0, stems = 0, heads = 0, middle = 0;
        for (int i = Math.round(left + g); i <= x + 6 * g; i++) {
            if (i >= x - g && i < x) continue;
            float line = top + slope * (i - w * .5f);
            for (int j = Math.max(0, Math.round(line - 1.4f * g)); j <= Math.min(h - 1, line + 5.4f * g); j++) {
                byte tag = labels[j * w + i];
                if (i < x) {
                    if (tag == 1) {
                        stems++;
                        if (j >= line + g && j <= line + 3 * g) middle++;
                    }
                    if (tag == 2) heads++;
                    if (tag == 5) symbols++;
                } else if (tag == 3) {
                    if (i < x + 3 * g) clef++;
                    else key++;
                }
            }
        }
        float area = g * g;
        // Centered rest ink or a stemmed pickup keeps the preceding measure.
        if (middle >= .25f * area && middle >= .75f * stems) return false;
        return clef >= .8f * area && key >= .8f * area && symbols >= 5 * area
                && stems < 1.5f * area && heads < .6f * area && (heads < .1f * area || stems < .8f * area);
    }

    /** A high ledger note can send a long stem through every rule to a low beam. */
    static boolean ledgerBeam(byte[] ink, int w, int h, int x, int y, float g) {
        int reach = Math.round(1.25f * g);
        if (x < reach || x + reach >= w || y < reach || y + 4 * g >= h) return false;
        int wide = Math.round(.7f * g), radius = Math.round(.26f * g);
        int missing = 0, near = -1, thick = 0;
        boolean split = false;
        for (int d = 1; d <= Math.min(y, Math.round(3.5f * g)); d++) {
            int center = (y - d) * w + x, broad = 0;
            boolean core = false;
            for (int t = -wide; t <= wide; t++) {
                if ((ink[center + t] & 255) >= 170) continue;
                broad++;
                if (Math.abs(t) <= radius) core = true;
            }
            if (!core && ++missing >= .35f * g) return false;
            if (d < .24f * g) continue;
            thick = broad >= .68f * (2 * wide + 1) ? thick + 1 : 0;
            if (near >= 0 && thick == 0) split = true;
            if (thick < .16f * g) continue;
            if (near < 0) near = d;
            if (!split || d - near < .63f * g || d <= 1.25f * g) continue;
            for (int row = y; row < y + 2.2f * g; row++) {
                int c = row * w + x;
                boolean stem = false;
                for (int t = -radius; t <= radius; t++)
                    if ((ink[c + t] & 255) < 170) stem = true;
                if (!stem && ++missing > .5f * g) return false;
            }
            for (int side = -1; side <= 1; side += 2) {
                int run = 0;
                for (int j = Math.round(y + 2.2f * g); j <= Math.min(h - 1, y + 4.5f * g); j++) {
                    int count = 0;
                    for (int i = 1; i <= reach; i++)
                        if ((ink[j * w + x + i * side] & 255) < 170) count++;
                    run = count >= .85f * reach ? run + 1 : 0;
                    if (run >= .32f * g) return true;
                }
            }
            return false;
        }
        return false;
    }

    private static List<Integer> restore(byte[] labels, byte[] ink, int w, int h, int top, float g,
            float slope, List<Integer> bars) {
        var rules = scan(labels, ink, w, h, top, g, slope);
        if (bars.size() == 2 && rules.size() >= 3)
            return rakedRow(labels, ink, w, h, top, g, slope, bars, rules);
        if (rules.size() < 3) return pencil(labels, ink, w, h, top, g, slope, bars);
        if (rules.size() >= 6 && bars.size() >= 4 && rules.size() > bars.size()
                && rules.size() <= bars.size() + 2) {
            var enclosed = enclosedGrid(labels, ink, w, h, top, g, slope, bars, rules);
            if (enclosed != bars) return enclosed;
        }
        int shared = 0, extensions = 0, left = 0, right = 0;
        for (var rule : rules) {
            if (bars.stream().anyMatch(x -> Math.abs(rule.x - x) < .6f * g)) shared++;
            if (rule.extended) extensions++;
            else if (rule.tilt <= -.09f) left++;
            else if (rule.tilt >= .09f) right++;
        }
        boolean oblique = left >= 4 || right >= 4;
        if (shared < 3 && !oblique && !(extensions >= 3 && shared >= 1)) return bars;
        var result = new ArrayList<>(bars);
        for (var rule : rules) {
            int x = rule.x, i = 0;
            while (i < result.size() && result.get(i) < x) i++;
            if (i > 1 && i + 1 < result.size() && shared >= 3 && !rule.pair
                    && x - result.get(i - 1) >= 4.4f * g && result.get(i) - x >= 4.4f * g
                    && repeatedTilt(rules, bars, rule, g) && isolated(labels, w, h, x, top, slope, g)) {
                result.add(i, x);
                continue;
            }
            if (i == 0 || i == result.size() || x - result.get(i - 1) < 5 * g || result.get(i) - x < 5 * g)
                continue;
            if (rule.extended && extensions >= 3 && (shared >= 2 || rules.size() == extensions)
                    || oblique && (left >= 4 ? rule.tilt <= -.09f : rule.tilt >= .09f)
                    || shared >= 3 && Math.abs(rule.tilt) < .08f && isolated(labels, w, h, x, top, slope, g)) {
                result.add(i, x);
            }
        }
        // Text before a late opening clef can split the header into measure-like fragments.
        int index = oblique ? 1 : 2;
        if (bars.size() > index && result.size() - index >= 4 && result.get(index).equals(bars.get(index))
                && (oblique || bars.get(2) - bars.get(1) < 7 * g)) {
            int x = bars.get(index);
            if (x > .14f * w && x < .25f * w && result.get(index + 1) - x > 10 * g
                    && header(labels, w, h, x, top, slope, g, oblique ? -1 : bars.get(1))) result.subList(0, index).clear();
        }
        return result.equals(bars) ? bars : result;
    }

    // A detached divider can be steeper than the other rules in the same
    // hand. Require repeated agreement with original boundaries, not additions.
    static boolean repeatedTilt(List<Rule> rules, List<Integer> bars, Rule candidate, float gap) {
        if (Math.abs(candidate.tilt) < .03f || Math.abs(candidate.tilt) > .16f) return false;
        // The two scan lines are three spaces apart. Rounding the two stroke
        // centers can shift their measured horizontal displacement by a pixel.
        float tolerance = .105f + 1f / (3 * gap);
        int votes = 0, aligned = 0;
        for (var match : rules) {
            if (match == candidate || match.pair || candidate.tilt * match.tilt <= 0
                    || Math.abs(candidate.tilt - match.tilt) > tolerance) continue;
            votes++;
            for (int i = 1; i + 1 < bars.size(); i++) {
                if (Math.abs(match.x - bars.get(i)) >= .6f * gap) continue;
                aligned++;
                break;
            }
        }
        return votes >= 6 && aligned >= 3;
    }

    /** A repeated rake can distinguish genuine rules from the shafts of adjacent notes. */
    private static List<Integer> enclosedGrid(byte[] labels, byte[] ink, int w, int h, int top, float g,
            float slope, List<Integer> bars, List<Rule> rules) {
        if (Math.abs(rules.get(0).x - bars.get(0)) > 2 * g) return bars;
        int end = bars.get(bars.size() - 1);
        var closing = rules.get(rules.size() - 1);
        if (Math.abs(closing.tilt) < .03f || closing.x < end - 2 * g) return bars;
        var result = new ArrayList<Integer>();
        result.add(bars.get(0));
        int next = 1;
        for (int i = 1; i < rules.size(); i++) {
            var rule = rules.get(i);
            if (rule.tilt * closing.tilt <= 0 || Math.abs(rule.tilt - closing.tilt) > .04f
                    || rule.pair || rule.x - result.get(i - 1) < 8 * g) return bars;
            if (i == rules.size() - 1) break;
            if (next + 1 < bars.size() && Math.abs(rule.x - bars.get(next)) < .6f * g)
                result.add(bars.get(next++));
            else if (isolated(labels, w, h, rule.x, top, slope, g)) result.add(rule.x);
            else return bars;
        }
        if (next + 1 != bars.size()) return bars;
        if (closing.x > end + 2 * g) {
            // A premature edge must be on a head and the staff must still run to the final rule.
            int penultimate = result.get(result.size() - 1);
            if (end <= penultimate || end - penultimate > 5 * g || closing.x < .9f * w
                    || end <= g || end + g >= w
                    || isolated(labels, w, h, end, top, slope, g)
                    || !isolated(labels, w, h, closing.x, top, slope, g)) return bars;
            int[] rows = new int[5];
            for (int i = 0; i < 5; i++) rows[i] = Math.round(top + i * g);
            int[] inked = StaffEndpointInk.rawStaffColumns(ink, w, h, rows, g, slope);
            int support = 0, heads = 0;
            for (int x = end; x < closing.x; x++) {
                if (inked[x] >= 3) support++;
                if (x < end + 2 * g || x > closing.x - g || heads >= g * g) continue;
                float y = top + slope * (x - w * .5f);
                for (int j = Math.max(0, Math.round(y - g)); j <= Math.min(h - 1, y + 5 * g); j++)
                    if (labels[j * w + x] == 2) heads++;
            }
            if (support < (closing.x - end) * .75f || heads < g * g) return bars;
            end = closing.x;
        }
        result.add(end);
        return result;
    }

    /** A late opening clef and closing rule must independently anchor an otherwise uncut row. */
    private static List<Integer> rakedRow(byte[] labels, byte[] ink, int w, int h, int top, float g,
            float slope, List<Integer> bars, List<Rule> rules) {
        if (rules.size() < 5 || rules.size() > 16) return bars;
        var columns = new ArrayList<Integer>();
        for (var rule : rules) {
            if (Math.abs(rule.tilt) < .09f || !isolated(labels, w, h, rule.x, top, slope, g)) continue;
            if (rule.tilt * rules.get(rules.size() - 1).tilt <= 0) return bars;
            columns.add(rule.x);
        }
        if (columns.size() < 5 || Math.abs(columns.get(columns.size() - 1) - bars.get(1)) > g)
            return bars;
        int start = -1;
        float best = 3.2f * g;
        for (int x = Math.max(bars.get(0), Math.round(.14f * w));
                x < Math.min(.25f * w, columns.get(0) - 10 * g); x++) {
            int y = Math.round(top + slope * (x - .5f * w));
            int dark = 0, clef = 0;
            for (int i = y * w + x; i <= (y + Math.round(4 * g)) * w + x; i += w) {
                if ((ink[i] & 255) < 160) dark++;
                if (labels[i] == 3) clef++;
            }
            if (dark > best && clef >= .35f * g) {
                best = dark;
                start = x;
            }
        }
        if (start < 0 || !header(labels, w, h, start, top, slope, g, -1)) return bars;
        // One real pickup can be smaller than the header's aggregate ink budget.
        for (int x = bars.get(0); x < start - g; x++) {
            float y = top + slope * (x - w * .5f);
            int stem = 0;
            for (int j = Math.max(0, Math.round(y - g)); j <= Math.min(h - 1, y + 5 * g); j++)
                if (labels[j * w + x] == 1 && ++stem >= g) return bars;
        }
        return verifiedRow(columns, bars, start, labels, w, h, top, slope, g);
    }

    private static List<Integer> verifiedRow(List<Integer> columns, List<Integer> bars, int start,
            byte[] labels, int w, int h, int top, float slope, float g) {
        if (columns.size() < 5 || Math.abs(columns.get(columns.size() - 1) - bars.get(1)) > 1.75f * g)
            return bars;
        int last = columns.size() - 1;
        float spacing = (columns.get(last) - columns.get(0)) / (float) last;
        if (spacing < 9 * g || columns.get(0) - start > 1.55f * spacing) return bars;
        var result = new ArrayList<Integer>();
        result.add(start);
        int occupied = 0;
        for (int i = 0; i <= last; i++) {
            int left = result.get(i), right = i == last ? bars.get(1) : columns.get(i);
            if (right - left < 7 * g || i > 0 && Math.abs(right - left - spacing) > .3f * spacing)
                return bars;
            int heads = 0;
            for (int x = left + Math.round(g); x < right - g && heads < .15f * g * g; x++) {
                float y = top + slope * (x - w * .5f);
                for (int j = Math.max(0, Math.round(y - 3 * g)); j <= Math.min(h - 1, y + 7 * g); j++)
                    if (labels[j * w + x] == 2) heads++;
            }
            if (heads >= .15f * g * g) occupied++;
            result.add(right);
        }
        return occupied >= 3 ? result : bars;
    }

    /** Faint pencil rules can extend below the five lines without ever
     * crossing the fixed ink threshold. Require both local contrast and a
     * continuation into the margin at each independently accepted column. */
    static List<Integer> pencil(byte[] labels, byte[] ink, int w, int h, int top, float g, float slope,
            List<Integer> bars) {
        if ((bars.size() < 2 || bars.size() == 4 || bars.size() > 12) || ink == null || labels == null || ink.length != (long) w * h
                || labels.length != ink.length || g < 10 || g > 32 || w < 6L * h || w > 4608 || h < 96
                || bars.get(bars.size() - 1) - bars.get(0) < 75 * g || Math.abs(slope) > .04f
                || top - Math.abs(slope) * w / 2 < 0 || top + 7 * g + Math.abs(slope) * w / 2 + 1 >= h)
            return bars;
        var columns = new ArrayList<Integer>();
        int best = 0;
        for (int x = Math.max(Math.round(g), bars.get(0) + Math.round(8 * g));
                x <= Math.min(w - Math.round(g) - 1, bars.get(bars.size() - 1) + Math.round(g)); x++) {
            int y = Math.round(top + slope * (x - w * .5f));
            int span = Math.round(4 * g), extra = Math.round(3 * g);
            int margin = contrasts(ink, w, x, y + span, extra, g);
            if (margin < .75f * extra) continue;
            int body = contrasts(ink, w, x, y, span, g);
            if (body < .78f * span || !isolated(labels, w, h, x, top, slope, g)) continue;
            int n = columns.size();
            if (n == 0 || x - columns.get(n - 1) > g) {
                if (n >= 12) return bars;
                columns.add(x);
                best = body + margin;
            } else if (body + margin > best) {
                columns.set(n - 1, x);
                best = body + margin;
            }
        }
        if (bars.size() == 2) return verifiedRow(columns, bars, bars.get(0), labels, w, h, top, slope, g);
        return regularColumns(columns, bars, g);
    }

    private static int contrasts(byte[] ink, int width, int x, int top, int span, float g) {
        int near = Math.round(.4f * g), far = Math.round(.55f * g);
        int count = 0;
        for (int y = top; y < top + span; y++) {
            for (int i = y * width + x - 1; i <= y * width + x + 1; i++) {
                int core = ink[i] & 255;
                if (core >= 243) continue;
                int edge = (ink[i - near] & 255) + (ink[i - far] & 255)
                        + (ink[i + near] & 255) + (ink[i + far] & 255);
                if (edge - 4 * core >= 52) {
                    count++;
                    break;
                }
            }
            if (y - top + 1 - count > span * .25f) break;
        }
        return count;
    }

    static List<Integer> regularColumns(List<Integer> columns, List<Integer> bars, float g) {
        // An already divided strip may gain one missing rule only if the full
        // pencil run retains every independent interior cut, in order.
        if (bars.size() < 3 || bars.size() != 3 && (bars.size() < 5 || bars.size() != columns.size()))
            return bars;
        int end = bars.size() - 1;
        if (columns.size() < 4 || Math.abs(columns.get(columns.size() - 1) - bars.get(end)) > 2.5f * g) return bars;
        int anchor = 0;
        var result = new ArrayList<Integer>();
        result.add(bars.get(0));
        float mean = (columns.get(columns.size() - 1) - columns.get(0)) / (float) (columns.size() - 1);
        if (mean < 9 * g || columns.get(0) - bars.get(0) > 1.55f * mean) return bars;
        for (int i = 0; i < columns.size(); i++) {
            int x = columns.get(i);
            if (i > 0 && Math.abs(x - columns.get(i - 1) - mean) > .22f * mean) return bars;
            if (i + 1 == columns.size()) break;
            if (anchor + 1 < end && Math.abs(bars.get(anchor + 1) - x) < .65f * g) {
                x = bars.get(++anchor);
            }
            result.add(x);
        }
        result.add(bars.get(end));
        return anchor == end - 1 ? result : bars;
    }


    private static boolean isolated(byte[] labels, int w, int h, int x, int top, float slope, float g) {
        float y = top + slope * (x - w * .5f);
        int heads = 0;
        for (int j = Math.max(0, Math.round(y - g)); j <= Math.min(h - 1, y + 5 * g); j++)
            for (int i = Math.round(x - .68f * g); i <= x + .68f * g; i++)
                if (labels[j * w + i] == 2) heads++;
        return heads < .05f * g * g;
    }

    private static boolean header(byte[] labels, int w, int h, int x, int top, float slope, float g, int divider) {
        int clef = 0, heads = 0, stems = 0;
        for (int i = 0; i <= Math.min(w - 1, x + 3 * g); i++) {
            float y = top + slope * (i - w * .5f);
            for (int j = Math.max(0, Math.round(y - 1.4f * g)); j <= Math.min(h - 1, y + 5.4f * g); j++) {
                byte tag = labels[j * w + i];
                if (tag == 3 && i >= x - 3 * g) clef++;
                if (i >= x - 1.4f * g) continue;
                if (tag == 2) heads++;
                if (tag == 1 && (divider < 0 || Math.abs(i - divider) > .7f * g)) stems++;
            }
        }
        return clef > .7f * g * g && stems < (divider < 0 ? 1 : 5) * g * g && heads < 2 * g * g;
    }

}
