// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;

/** A locally wider printed rule retains the contrast and phase of its continuous source rail. */
final class PrintedRuleInkOwnership {
    private PrintedRuleInkOwnership() {}

    private static final float[] NEAR_OFFSETS = {-.9f, -.65f, -.4f, .4f, .65f, .9f};

    /** Shared ledger and staff rules extend well beyond a tremolo and repeat at the staff gap. */
    static boolean matchesLedgerStack(
            byte[] gray, int width, int height, int x, float center,
            float staffTop, float gap, float slope, int threshold) {
        if (gray == null || gray.length != (long) width * height || !Float.isFinite(center)
                || !Float.isFinite(staffTop) || !Float.isFinite(gap) || !Float.isFinite(slope)
                || gap < 8 || gap > Math.min(width, height) * .25f) return false;
        float phase = (center - staffTop) / gap;
        int rule = Math.round(phase);
        float phaseError = Math.abs(phase - rule);
        float edge = Math.abs(phase - 2) - 2;
        if (edge >= .22f && edge <= .6f && crossingArc(gray, width, height, x, center,
                gap, slope, threshold, phase < 0 ? -1 : 1)) return true;
        if (rule >= 0 && rule <= 4) return rule > 0 && rule < 4 && phaseError <= .15f
                && continuousBand(gray, width, height, x, center, gap, slope, threshold);
        if (Math.abs(phase - 2) >= 3 && crossingArc(gray, width, height, x, center, gap, slope, threshold, 0)) return true;
        if (phaseError > .26f) return false;
        int reach = Math.round(gap * 1.6f);
        int tolerance = Math.round(gap * .12f);
        if (x - reach < 0 || x + reach >= width || !wideRule(
                gray, width, height, x, center, slope, threshold, reach, tolerance)) return false;
        int supported = 0;
        for (int direction : new int[] {-1, 1}) {
            float adjacent = center + direction * gap;
            float space = (center + adjacent) * .5f;
            if (!wideRule(gray, width, height, x, adjacent, slope, threshold, reach, tolerance)
                    || wideRule(gray, width, height, x, space, slope, threshold, reach, tolerance)) continue;
            if (phaseError <= .18f) return true;
            supported++;
        }
        // An extrapolated phase can drift at the staff edge. Both adjacent rules and the
        // actual staff boundary must independently support the wider tolerance.
        float boundary = rule < 0 ? staffTop : staffTop + 4 * gap;
        return supported == 2
                && wideRule(gray, width, height, x, boundary, slope, threshold, reach, tolerance)
                && levelLedgerEdges(gray, width, height, x, center, gap, slope);
    }

    // A narrow stroke aligned with a staff rule can fool the short-wing
    // detector on a heavy scan. Require matching stroke widths outside
    // both possible tips as well as a neighboring rule.
    private static boolean continuousBand(byte[] gray, int w, int h, int x, float center,
            float gap, float slope, int threshold) {
        int reach = Math.round(2.5f * gap), tolerance = Math.round(.13f * gap);
        if (x - reach < 0 || x + reach >= w) return false;
        int rails = 0;
        for (int level = -1; level <= 1; level++) {
            if (wideRule(gray, w, h, x, center + level * gap, slope, threshold, reach,
                    level == 0 ? tolerance : Math.round(.2f * gap))) rails++;
            else if (level == 0) return false;
            if (level != 0 && wideRule(gray, w, h, x, center + level * .5f * gap, slope, threshold,
                    reach, tolerance)) return false;
        }
        if (rails < 2 || !levelLedgerEdges(gray, w, h, x, center, gap, slope)) return false;
        for (int dir : new int[]{-1, 1}) {
            int near = widthAt(gray, w, h, x, center, slope, gap, dir * Math.round(.40f * gap), threshold);
            if (near < .16f * gap || near > .40f * gap) return false;
            int matches = 0;
            for (int i = Math.round(1.25f * gap); i <= reach; i++) {
                int far = widthAt(gray, w, h, x, center, slope, gap, i * dir, threshold);
                if (far >= near - 1 && far <= near + 1) matches++;
            }
            if (matches < .18f * gap) return false;
        }
        return true;
    }

    // A slur may cross a shaft or merge with a staff rule at its tip.
    // Require a long isolated curve on both sides, or a longer outward
    // continuation where no shaft extends beyond the outer rule.
    private static boolean crossingArc(byte[] gray, int w, int h, int x, float center,
            float gap, float slope, int threshold, int outward) {
        int reach = Math.round((outward == 0 ? 2.2f : 2.7f) * gap);
        if (gap < 12 || x < reach || x >= w - reach) return false;
        if (outward != 0) {
            int tip = Math.round(center + outward * .4f * gap);
            if (tip < 0 || tip >= h) return false;
            for (int dx = -2; dx <= 2; dx++)
                if ((gray[tip * w + x + dx] & 255) < threshold) return false;
        }
        int radius = Math.round(.34f * gap);
        float bend = Float.NaN;
        sides: for (int dir = -1; dir <= 1; dir += 2) {
            float middle = center;
            for (int dx = radius; dx <= reach; dx++) {
                int y = Math.round(middle);
                if (y < radius || y >= h - radius) continue sides;
                int at = y * w + x + dir * dx;
                if ((gray[at] & 255) >= threshold) continue sides;
                int a = 1, b = 1;
                while (a <= radius && (gray[at - w * a] & 255) < threshold) a++;
                while (b <= radius && (gray[at + w * b] & 255) < threshold) b++;
                if (a > radius || b > radius || a + b - 1 < .11f * gap || a + b - 1 > .42f * gap)
                    continue sides;
                middle = y + .5f * (b - a);
            }
            float offset = middle - center - dir * reach * slope;
            if (outward != 0) {
                if (outward * offset > .3f * gap) return true;
            } else {
                if (Math.abs(offset) > .78f * gap) return false;
                if (dir > 0) return Float.isFinite(bend) && Math.abs(bend + offset) >= .12f * gap;
                bend = offset;
            }
        }
        return false;
    }

    private static int widthAt(byte[] gray, int w, int h, int x, float center, float slope, float gap,
            int offset, int threshold) {
        int middle = Math.round(center + offset * slope);
        int radius = Math.round(.35f * gap);
        if (middle < radius || middle + radius >= h) return 0;
        int dark = 0;
        for (int y = middle - radius; y <= middle + radius; y++)
            if ((gray[y * w + x + offset] & 255) < threshold) dark++;
        return dark;
    }

    private static boolean levelLedgerEdges(
            byte[] gray, int w, int h, int x, float center, float gap, float slope) {
        var sampler = new RuleSampler();
        float lower = Float.POSITIVE_INFINITY, upper = Float.NEGATIVE_INFINITY;
        for (float offset : NEAR_OFFSETS) {
            int dx = Math.round(offset * gap);
            if (!sampler.sample(gray, w, h, x + dx, center + slope * dx, gap, .43f)) return false;
            float height = sampler.center - slope * dx;
            lower = Math.min(lower, height);
            upper = Math.max(upper, height);
        }
        return upper - lower <= .16f * gap;
    }

    private static boolean wideRule(
            byte[] gray, int width, int height, int x, float center, float slope,
            int threshold, int reach, int tolerance) {
        int left = 0, right = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            int y = Math.round(center + slope * dx);
            if (y - tolerance < 0 || y + tolerance >= height) return false;
            for (int row = y - tolerance; row <= y + tolerance; row++) {
                if ((gray[row * width + x + dx] & 255) >= threshold) continue;
                if (dx < 0) left++;
                if (dx > 0) right++;
                break;
            }
        }
        return left >= reach * .85f && right >= reach * .85f;
    }

    static boolean matches(
            byte[] gray,
            int w,
            int h,
            int x,
            int first,
            int last,
            float top,
            float gap,
            float slope,
            StaffPitchTrack track) {
        return matches(gray, w, h, x, first, last, top, gap, slope, track, false);
    }

    static boolean matchesWithNarrowReference(
            byte[] gray,
            int w,
            int h,
            int x,
            int first,
            int last,
            float top,
            float gap,
            float slope,
            StaffPitchTrack track) {
        return matches(gray, w, h, x, first, last, top, gap, slope, track, true);
    }

    private static boolean matches(
            byte[] gray,
            int w,
            int h,
            int x,
            int first,
            int last,
            float top,
            float gap,
            float slope,
            StaffPitchTrack track,
            boolean narrowReference) {
        if (track == null
                || !track.verified()
                || gray == null
                || w <= 0
                || h <= 0
                || gray.length != (long) w * h
                || !Float.isFinite(gap)
                || gap < 8
                || gap > Math.min(w, h) * .25f
                || !Float.isFinite(top)
                || first < 0
                || last < first
                || last >= h
                || x < 1
                || x >= w - 1) return false;
        float[] local = track.at(x);
        float localGap = local[1], localTop = local[0] - 4 * localGap;
        float center = (first + last) * .5f;
        int line = Math.round((center - localTop) / localGap);
        float phase = center - localTop - line * localGap;
        if (line < 0 || line > 4 || Math.abs(phase) > localGap * .25f) return false;
        int from = Math.round(gap * 2), to = Math.round(gap * 5);
        int sideLength = to - from + 1, total = sideLength * 2;
        int sideRequired = (int) Math.ceil(sideLength * .7f);
        int leftEnd = Math.min(to, x), rightEnd = Math.min(to, w - 1 - x);
        int leftColumns = leftEnd - from + 1, rightColumns = rightEnd - from + 1;
        if (leftColumns < sideRequired || rightColumns < sideRequired)
            return false;
        var sampler = new RuleSampler();
        int leftNear = 0, rightNear = 0;
        float nearContrast = 0, nearMass = 0;
        float nearTolerance = Math.max(1, gap * .1f);
        for (float off : NEAR_OFFSETS) {
            int xx = x + Math.round(off * gap);
            if (xx < 0 || xx >= w) continue;
            float[] f = track.at(xx);
            float staffTop = f[0] - 4 * f[1];
            if (!sampler.sample(gray, w, h, xx, staffTop + line * f[1] + phase, f[1], .55f))
                continue;
            if (Math.abs(sampler.center - staffTop - line * f[1] - phase) > nearTolerance)
                return false;
            if (off < 0) leftNear++;
            else rightNear++;
            nearContrast = Math.max(nearContrast, sampler.contrast);
            nearMass = Math.max(nearMass, sampler.mass);
        }
        if (leftNear < 2 || rightNear < 2) return false;
        int available = leftColumns + rightColumns;
        var frames = new float[available][];
        float[] contrasts = new float[available], masses = new float[available];
        float tolerance = Math.max(1, gap * .12f);
        int continued = 0;
        for (int side = -1; side <= 1; side += 2) {
            int before = continued;
            int end = side < 0 ? leftEnd : rightEnd;
            int column = side < 0 ? 0 : leftColumns;
            for (int dx = from, xx = x + side * from; dx <= end; dx++, xx += side, column++) {
                if (continued - before + end - dx + 1 < sideRequired) return false;
                float[] f = frames[column] = track.at(xx);
                f[0] -= 4 * f[1];
                if (!sampleReference(sampler, gray, w, h, xx, f, line, phase, tolerance, true))
                    continue;
                contrasts[continued] = sampler.contrast;
                masses[continued++] = sampler.mass;
            }
            if (continued - before < sideRequired) return false;
        }
        if (continued == 0) return false;
        Arrays.sort(contrasts, 0, continued);
        int rank = (int) ((continued - 1L) * 3 / 4);
        if (nearContrast > contrasts[rank] * 1.35f) return false;
        Arrays.sort(masses, 0, continued);
        float contrast = contrasts[rank], mass = masses[rank];
        if (nearMass > mass * 2f) return false;
        // Neighboring source rails corroborate the already verified five-rule frame.
        int witnesses = 0;
        int referenceRequired = (int) Math.ceil(total * .6f);
        float referenceMass = Float.POSITIVE_INFINITY;
        boolean contrastSupported = false, massSupported = false;
        int remainingRails = 4;
        reference:
        for (int other = 0; other < 5; other++) {
            if (other == line) continue;
            if (witnesses + remainingRails < 2) return false;
            remainingRails--;
            int hits = 0, lighter = 0, contrastHits = 0, massHits = 0;
            boolean countContrast = narrowReference || !contrastSupported;
            boolean countMass = !narrowReference && !massSupported;
            for (int side = -1; side <= 1; side += 2) {
                int end = side < 0 ? leftEnd : rightEnd;
                int column = side < 0 ? 0 : leftColumns;
                for (int dx = from, xx = x + side * from; dx <= end; dx++, xx += side, column++) {
                    int possibleHits = hits + available - column;
                    if (possibleHits < referenceRequired) continue reference;
                    // Prove the upper medians even if every remaining sample is present.
                    int worstCaseNeeded = possibleHits - possibleHits / 2;
                    if (!narrowReference && witnesses >= 1 && hits >= referenceRequired
                            && (contrastSupported || contrastHits >= worstCaseNeeded)
                            && (massSupported || massHits >= worstCaseNeeded)) return true;
                    if (!sampleReference(sampler, gray, w, h, xx, frames[column], other,
                            phase, tolerance, false)) continue;
                    if (narrowReference) {
                        masses[hits] = sampler.mass;
                        if ((float) sampler.mass < referenceMass) lighter++;
                    } else if (countMass && mass <= sampler.mass * 2f) {
                        massHits++;
                    }
                    if (countContrast && contrast <= sampler.contrast * 1.35f) contrastHits++;
                    hits++;
                }
            }
            if (hits >= referenceRequired) {
                witnesses++;
                // The upper median passes when this many samples reach the cutoff.
                int needed = hits - hits / 2;
                if (narrowReference) {
                    // One neighboring beam cannot raise a narrow-rule reference.
                    if (lighter <= hits / 2) continue;
                    Arrays.sort(masses, 0, hits);
                    float middleMass = masses[hits / 2];
                    referenceMass = middleMass;
                    contrastSupported = contrastHits >= needed;
                    massSupported = mass <= middleMass * 2f;
                } else {
                    contrastSupported |= contrastHits >= needed;
                    massSupported |= massHits >= needed;
                    if (witnesses >= 2 && contrastSupported && massSupported) return true;
                }
            }
        }
        return witnesses >= 2 && contrastSupported && massSupported;
    }

    private static boolean sampleReference(
            RuleSampler sampler, byte[] gray, int w, int h, int x, float[] frame,
            int line, float phase, float tolerance, boolean continuation) {
        float staffTop = frame[0];
        if (!sampler.sample(gray, w, h, x, staffTop + line * frame[1] + phase, frame[1], .4f))
            return false;
        float delta = Math.abs(sampler.center - staffTop - line * frame[1] - phase);
        return continuation ? !(delta > tolerance) : delta <= tolerance;
    }

    /** Center, maximum contrast, and ink deficit, using only local raw paper. */
    private static final class RuleSampler {
        private int[] values = new int[0], sorted = new int[0];

        float center;
        int contrast, mass;

        boolean sample(
                byte[] gray, int w, int h, int x, float seed, float gap, float maximum) {
            if (x < 0 || x >= w) return false;
            int lo = Math.max(1, Math.round(seed - gap * .55f)),
                    hi = Math.min(h - 2, Math.round(seed + gap * .55f));
            if (hi <= lo) return false;
            int size = hi - lo + 1;
            if (values.length < size) values = new int[size];
            int darkest = 255, lightest = 0, lightestCount = 0, yDark = -1;
            float centerTolerance = gap * .25f;
            for (int y = lo, pixel = lo * w + x; y <= hi; y++, pixel += w) {
                int v = gray[pixel] & 255;
                values[y - lo] = v;
                if (v > lightest) {
                    lightest = v;
                    lightestCount = 1;
                } else if (v == lightest) lightestCount++;
                if (Math.abs(y - seed) <= centerTolerance && v < darkest) {
                    darkest = v;
                    yDark = y;
                }
            }
            if (lightest - darkest < 24) return false;
            int rank = (size - 1) * 85 / 100;
            int paper = rank >= size - lightestCount ? lightest : paperTone(size, size - rank);
            if (paper - darkest < 24) return false;
            int threshold = paper - Math.max(20, Math.round((paper - darkest) * .28f));
            double maximumLength = Math.ceil(gap * maximum);
            int first = yDark, last = yDark;
            while (first > lo && values[first - lo - 1] < threshold) {
                first--;
                if (first == lo || last - first + 1 > maximumLength) return false;
            }
            while (last < hi && values[last - lo + 1] < threshold) {
                last++;
                if (last == hi || last - first + 1 > maximumLength) return false;
            }
            float cy = (first + last) * .5f;
            if (first == lo
                    || last == hi
                    || last - first + 1 > maximumLength
                    || Math.abs(cy - seed) > centerTolerance) return false;
            int mass = 0;
            for (int y = first; y <= last; y++) mass += Math.max(0, paper - values[y - lo]);
            center = cy;
            contrast = paper - darkest;
            this.mass = mass;
            return true;
        }

        private int paperTone(int size, int count) {
            if (count > 8) {
                if (sorted.length < size) sorted = new int[size];
                System.arraycopy(values, 0, sorted, 0, size);
                Arrays.sort(sorted, 0, size);
                return sorted[size - count];
            }
            if (sorted.length < count) sorted = new int[count];
            Arrays.fill(sorted, 0, count, -1);
            for (int i = 0; i < size; i++) {
                int tone = values[i];
                if (tone <= sorted[count - 1]) continue;
                int at = count - 1;
                while (at > 0 && tone > sorted[at - 1]) {
                    sorted[at] = sorted[at - 1];
                    at--;
                }
                sorted[at] = tone;
            }
            return sorted[count - 1];
        }
    }

    // Dense scans can leave a rule as thick as a short slash. Trace the same
    // band beyond each possible endpoint and confirm two parallel staff rules.
    static boolean heavyInterior(byte[] g, int w, int h, int x, float center,
            float staffTop, float gap, float slope, int threshold) {
        float phase = (center-staffTop)/gap;
        int rule = Math.round(phase);
        if ((rule == -1 || rule == 5) && Math.abs(phase-rule) <= .18f && Math.abs(slope) <= .02f
                && gap >= 12 && gap <= 30)
            return pairedLedgers(g,w,h,x,center,rule == -1 ? staffTop : staffTop+4*gap,
                    gap,rule == -1 ? 1 : -1,threshold);
        boolean outer = rule == 0 || rule == 4;
        int reach = Math.round(1.65f * gap), margin = Math.round(.12f * gap);
        if (!(gap >= 12 && gap <= 30 && Math.abs(slope) <= .06f && rule >= 0 && rule <= 4
                && Math.abs(phase-rule) <= (outer ? .20f : .24f))
                || x < reach || x + reach >= w || center < 1.5f*gap || center + 1.5f*gap >= h) return false;
        // On an outer staff line both neighbors are on the same side. Require
        // the line itself to continue beyond both possible ends of the slash.
        if (outer && !FlagRootStaffRule.matches(g,w,h,Math.round(center),x,gap,threshold)) return false;
        if (outer && Math.abs(phase-rule) > .08f) {
            float[] local = PrintedDirectionStaff.printedRules(g,w,h,x,staffTop+4*gap,gap);
            if (local == null || Math.abs(local[1]-gap) > .04f*gap
                    || Math.abs(center - (local[0] - (4-rule)*local[1])) > .08f*gap) return false;
        }
        if (!outer && Math.abs(phase-rule) <= .06f && Math.abs(slope) <= .02f
                && continuousCore(g,w,h,x,center,gap,rule,threshold)) return true;
        float firstRule = rule == 0 ? center + 2*gap : center - gap;
        float secondRule = rule == 4 ? center - 2*gap : center + gap;
        if (!wideRule(g,w,h,x,firstRule,slope,threshold,reach,margin)
                || !wideRule(g,w,h,x,secondRule,slope,threshold,reach,margin)) return false;
        for (int d = -1; d <= 1; d += 2) {
            int near = 0, far = 0, a = 0, b = 0;
            for (int k = Math.round(.4f * gap); k <= reach; k++) {
                int col = x + k*d;
                float mid = center + k*d*slope;
                int y = Math.round(mid), first = y, last = y;
                if ((g[y*w+col]&255) >= threshold) return false;
                while (first > mid-.55f*gap && (g[(first-1)*w+col]&255) < threshold) first--;
                while (last < mid+.55f*gap && (g[(last+1)*w+col]&255) < threshold) last++;
                int thickness = last-first+1;
                int darkest = 255;
                for (int row = first; row <= last; row++) darkest = Math.min(darkest, g[row*w+col]&255);
                boolean level = darkest < 32 && Math.abs(first+last-2*mid) <= .22f*gap
                        && thickness >= .22f*gap && thickness <= .50f*gap;
                if (k <= gap) {
                    if (!level) return false;
                    near += thickness;
                    a++;
                } else if (k >= 1.06f*gap && level) {
                    far += thickness;
                    b++;
                }
            }
            if (b < .20f*gap || Math.abs(near/(float)a - far/(float)b) > .12f*gap) return false;
        }
        return true;
    }

    // Two short parallel ledger lines can cross the same stem. Their matching,
    // asymmetric tips distinguish them from a slash written through the stem.
    // A beam can end above a staff rule or a pair of short ledger lines.
    // Require the same physical crossing in both planes and preserve the beam.
    static boolean ensembleCrossing(byte[] ink, byte[] raw, int width, int height, int x, int y,
            float bottom, float gap, int step) {
        if (ink == null || raw == null || raw == ink || ink.length != (long) width * height
                || raw.length != ink.length || !(gap >= 12 && gap <= 26 && x > 3 * gap && x + 3 * gap < width
                && y > 4 * gap && y + 4 * gap < height)) return false;
        if (step == -6 && Math.abs(y - bottom - gap) < .26f * gap) {
            // The measured shaft and rule centers can each round to a
            // neighboring pixel. Both ledgers must be explained together.
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                if (pairedLedgers(ink, width, height, x + dx, y + dy, bottom, gap, -1, 150)
                        && pairedLedgers(raw, width, height, x + dx, y + dy, bottom, gap, -1, 150)) return true;
            return false;
        }
        return step == -1 && Math.abs(y - bottom + 2 * gap) <= .12f * gap
                && thinMiddleLine(ink, width, height, x, y, gap)
                && thinMiddleLine(raw, width, height, x, y, gap);
    }

    private static boolean thinMiddleLine(byte[] ink, int w, int h, int x, int y, float gap) {
        int reach = Math.round(2.1f * gap);
        for (int level = -1; level <= 1; level++)
            if (!wideRule(ink, w, h, x, y + gap * level, 0, 150, reach, Math.round(.13f * gap))) return false;
        // A tie can touch one side. A real inclined slash also projects
        // beyond the staff line on the opposite side of the shaft.
        int clear = 0;
        for (int sign : new int[]{-1, 1}) {
            boolean narrow = true;
            for (int dx = Math.round(.35f * gap); dx <= .78f * gap; dx++) {
                int pos = y * w + x + dx * sign;
                int pad = Math.round(.22f * gap) * w;
                if ((ink[pos] & 255) >= 150) return false;
                if ((ink[pos - pad] & 255) < 150 || (ink[pos + pad] & 255) < 150) narrow = false;
            }
            if (narrow) clear++;
        }
        return clear > 0;
    }


    private static boolean pairedLedgers(byte[] g, int w, int h, int x, float center, float boundary,
            float gap, int inward, int threshold) {
        int r = Math.round(gap), y = Math.round(center), outer = Math.round(center-inward*gap);
        int count = clearLedgers(g,w,h,x,y,outer,boundary,gap,inward,threshold);
        if (count != 1) return count == 2;
        // A filled head can cover the second rule. Require ink through its
        // entire middle, an offset oval and an independently complete pair on
        // an adjacent stem at this same ledger height.
        if (coveredOuter(g,w,x,outer,gap,inward,threshold)) {
            for (int sign : new int[]{-1,1}) {
                for (int dx = Math.round(2.2f*gap); dx <= 3.2f*gap; dx++) {
                    int u = x+sign*dx;
                    if (u < 3*r || u+3*r >= w || (g[y*w+u]&255) >= threshold) continue;
                    int middle = x+sign*dx/2 + inward*Math.round(.35f*gap);
                    if ((g[y*w+middle]&255) < threshold && (g[y*w+middle+1]&255) < threshold) continue;
                    if (clearLedgers(g,w,h,u,y,outer,boundary,gap,inward,threshold) == 2) return true;
                }
            }
        }
        return false;
    }

    private static int clearLedgers(byte[] g, int w, int h, int x, int y, int outer, float boundary,
            float gap, int inward, int threshold) {
        int r = Math.round(gap);
        if (x < 3*r || x + 3*r >= w || y < 3*r || y + 3*r >= h
                || !wideRule(g,w,h,x,boundary,0,threshold,2*r,Math.round(.16f*gap))) return 0;
        int reach = Math.round(1.1f*gap);
        for (int i = -r; i <= reach; i++) {
            int p = (y + i*inward)*w + x;
            if ((g[p-1]&255) >= threshold && (g[p]&255) >= threshold && (g[p+1]&255) >= threshold)
                return 0;
        }
        int left = 0, right = 0;
        for (int row : new int[]{y,outer}) {
            int p = row*w + x, a = 0, b = 0;
            if ((g[p]&255) >= threshold) return 0;
            while (a < r && (g[p-inward*(a+1)]&255) < threshold) a++;
            while (b < 2*r && (g[p+inward*(b+1)]&255) < threshold) b++;
            if (a < .55f*gap || a > .85f*gap || b < 1.25f*gap || b > 1.75f*gap
                    || a+b < 1.95f*gap || left != 0 && (Math.abs(left-a) > .15f*gap
                    || Math.abs(right-b) > .15f*gap)) {
                return row == y ? 0 : 1;
            }
            left = a;
            right = b;
            int margin = Math.round(.32f*gap);
            for (int k = -a+1; k < b; k++) {
                if (Math.abs(k) < .35f*gap) continue;
                int at = p + inward*k;
                if ((g[at-margin*w]&255) < threshold || (g[at+margin*w]&255) < threshold
                        || (g[at-w]&255) >= threshold && (g[at+w]&255) >= threshold) {
                    return row == y ? 0 : 1;
                }
            }
        }
        return 2;
    }

    private static boolean coveredOuter(byte[] g, int w, int x, int y, float gap, int inward, int threshold) {
        for (int i = -Math.round(.35f*gap); i <= 1.2f*gap; i++) {
            int p = y*w+x+inward*i;
            if ((g[p]&255) >= threshold || (g[p-inward*w]&255) >= threshold && (g[p+inward*w]&255) >= threshold)
                return false;
        }
        for (int dx=Math.round(.24f*gap); dx <= .7f*gap; dx++) {
            int at = y*w+x+inward*dx;
            for (int dy=Math.round(.36f*gap); dy <= .78f*gap; dy++)
                if ((g[at-inward*w*dy]&255) >= threshold) return false;
            if ((g[at+inward*w*Math.round(.4f*gap)]&255) < threshold) return false;
        }
        return true;
    }

    // A blurred staff line can merge into a neighboring head farther out.
    // Require an unbroken horizontal core wider than a slash, blank shoulders
    // and comparable contrast inside and outside both possible slash tips.
    private static boolean continuousCore(byte[] g, int w, int h, int x, float center, float gap,
            int rule, int threshold) {
        int span = Math.round(2*gap), y = Math.round(center), rim = Math.round(.32f*gap);
        if (x < span || x+span >= w || y < rim || y+rim >= h) return false;
        int first = -1;
        for (int dy=-2; dy<=2; dy++) {
            int p = (y+dy)*w+x;
            int k = -span;
            while (k<=span && (g[p+k]&255) < threshold) k++;
            if (k > span) {
                if (first < 0) first = dy+2;
                if (dy+2-first == 2) break;
            } else first = -1;
        }
        if (first < 0 || first > 2) return false;
        int rails = 0;
        for (int line=0; line<=4; line++) if (line != rule
                && wideRule(g,w,h,x,center+(line-rule)*gap,0,threshold,span,Math.round(.14f*gap))) rails++;
        if (rails < 3) return false;
        for (int side : new int[]{-1,1}) {
            int inner = 0, outer = 0, samples = 0;
            for (int d = Math.round(.4f*gap); d <= .94f*gap; d++) {
                int at = y*w+x+side*d;
                if ((g[at-rim*w]&255) < threshold || (g[at+rim*w]&255) < threshold) return false;
                int a = 255, b = 255;
                for (int yy=first-2; yy<=first; yy++) {
                    a = Math.min(a,g[at+yy*w]&255);
                    b = Math.min(b,g[at+yy*w+side*Math.round(gap)]&255);
                }
                inner += a;
                outer += b;
                samples++;
            }
            if (outer-inner > 24*samples || inner > 80*samples) return false;
        }
        return true;
    }

    // A rule can be useful evidence of a crossing in the original mask.
    // Recheck the final written shaft after voice and beam assignment:
    // a long uninterrupted rule is not an extra performed subdivision.
    static ScorePageInterpretation singleStrokes(ScorePageInterpretation score,
            java.util.List<PlayingTechniqueDetector.Staff> staffs, byte[] labels,
            byte[] gray, byte[] source, int w, int h) {
        if (gray==null || labels==null || source==null || gray.length!=(long)w*h
                || source.length!=gray.length || labels.length!=gray.length
                || !score.tremoloSource().pairs().isEmpty()) return score;
        java.util.ArrayList<ScoreNoteEvent> updated=null;
        for (int i=0;i<score.notes().size();i++) {
            var n=score.notes().get(i);
            int total=NoteOrnament.tremoloBeams(n.articulations());
            if (total==0 || n.staffCount()!=2 || n.stemDirection()==0 || n.measureIndex()<0
                    || n.measureIndex()>=score.measures().size() || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.unbeamedDurationBeats()>1 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) continue;
            var region=score.measures().get(n.measureIndex());
            int x=Math.round((region.left()+n.positionInMeasure()*(region.right()-region.left()))*w);
            int y=Math.round(n.pageY()*h);
            PlayingTechniqueDetector.Staff owner=null;
            float best=Float.POSITIVE_INFINITY;
            for (var staff : staffs) if (staff.index()==n.staffIndex() && staff.count()==2) {
                float error=Math.abs(y-staff.bottom()+n.staffStep()*.5f*staff.gap());
                if (error<best) { owner=staff; best=error; }
            }
            if (owner==null || owner.gap()<8 || best>owner.gap()*1.4f) continue;
            // A recovered rhythm beam can already account for the entire subdivision.
            if (total>n.beamCount()) {
                var shaft=PairedTremoloInk.stem(gray,w,h,x,y,owner.gap(),n.stemDirection());
                if (shaft==null) shaft=PairedTremoloInk.stem(gray,w,h,x,y,owner.gap(),-n.stemDirection());
                if (shaft==null || !ruledShaft(labels,gray,w,h,shaft,owner,n.beamCount())
                        || source!=gray && !ruledShaft(labels,source,w,h,shaft,owner,n.beamCount())) continue;
            }
            if (updated==null) updated=new java.util.ArrayList<>(score.notes());
            updated.set(i,n.withArticulations(NoteOrnament.withTremolo(n.articulations(),0)));
        }
        if (updated==null) return score;
        return score.withNotes(updated,java.util.stream.IntStream.range(0,updated.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean ruledShaft(byte[] labels, byte[] ink, int w, int h,
            PairedTremoloInk.Stem shaft, PlayingTechniqueDetector.Staff staff, int beams) {
        float gap=staff.gap();
        int x=shaft.x(),dir=Integer.signum(shaft.endY()-shaft.headY());
        int length=Math.abs(shaft.endY()-shaft.headY());
        int radius=Math.round(.40f*gap), far=Math.round(1.44f*gap);
        if (x<far || x+far>=w || Math.min(shaft.headY(),shaft.endY())<gap
                || Math.max(shaft.headY(),shaft.endY())+gap>=h) return false;
        int run=0, rules=0, terminal=0;
        for (int d=Math.round(.84f*gap);d<=length+1;d++) {
            int offset=(shaft.headY()+dir*d)*w+x;
            if (d<=length && (ink[offset-radius]&255)<175 && (ink[offset+radius]&255)<175) {
                run++;
                continue;
            }
            if (run==1 && length-d>gap*.5f && independentCut(ink,w,x,shaft.headY()+dir*(d-1),gap)) return false;
            if (run>=2) {
                int cy=shaft.headY()+dir*(d-(run+1)/2);
                float phase=(cy-staff.top())/gap;
                int left=0,right=0;
                for (int dx=1;dx<=far;dx++) {
                    if (StemStrokeEvidence.rawColumnInk(ink,w,x-dx,cy)) left++;
                    if (StemStrokeEvidence.rawColumnInk(ink,w,x+dx,cy)) right++;
                }
                int rail=0;
                for (int dx=-far;dx<=far;dx++)
                    if (labels[cy*w+x+dx]==OmrMeasurePostProcessor.STAFF) rail++;
                boolean continuous=left>=.90f*far && right>=.90f*far
                        || rail>=far && Math.abs(phase-Math.round(phase))<.2f;
                boolean onRule=labels[cy*w+x-radius]==OmrMeasurePostProcessor.STAFF
                        || labels[cy*w+x+radius]==OmrMeasurePostProcessor.STAFF;
                boolean ledger=(phase<-.22f || phase>4.37f) && Math.max(left,right)>=.94f*gap
                        && Math.min(left,right)<=1.3f*gap
                        && (Math.max(left,right)>=Math.round(1.22f*gap)
                                || Math.abs(left-right)>=.20f*gap || adjacentLevels(ink,w,h,x,cy,gap))
                        && Math.abs(phase-Math.round(phase))<.46f
                        && Math.abs(cy-shaft.headY())>=.84f*gap;
                boolean cap=Math.abs(shaft.endY()-cy)<=.47f*gap
                        && (beams>0 || spanningBand(ink,w,x,cy,gap));
                if (!cap && independentCut(ink,w,x,cy,gap)) return false;
                if (continuous || onRule && Math.max(left,right)>=.92f*gap || ledger) rules++;
                else if (cap) terminal++;
                else return false;
            }
            run=0;
        }
        return rules>0 || terminal==1 && extendedCap(ink,w,shaft,gap);
    }

    // Thickened ledger lines can be centered on the shaft. Require two
    // other horizontal bands a staff space apart for this ambiguous case.
    private static boolean adjacentLevels(byte[] ink,int w,int h,int x,int y,float gap) {
        if (y<1.3f*gap || y+1.3f*gap>=h) return false;
        int span=Math.round(.66f*gap);
        for (int side=-1;side<=1;side+=2) {
            boolean band=false;
            for (int dy=Math.round(.78f*gap);dy<=1.26f*gap;dy++) {
                int at=(y+side*dy)*w+x;
                int black=0;
                for (int dx=-span;dx<=span;dx++) if ((ink[at+dx]&255)<195) black++;
                if (black>=1.02f*gap) { band=true; break; }
            }
            if (!band) return false;
        }
        return true;
    }

    // An inclined slash can coincide with a staff rule in the middle.
    // Preserve it when the two short wings emerge on opposite sides.
    private static boolean independentCut(byte[] ink,int w,int x,int y,float gap) {
        for (int slope=-1;slope<=1;slope+=2) {
            int wings=0;
            for (int side=-1;side<=1;side+=2) {
                int support=0;
                for (int dx=Math.round(.40f*gap);dx<=.76f*gap;dx++) {
                    int at=y*w+x+side*dx;
                    for (int dy=Math.round(.12f*gap);dy<=.43f*gap;dy++) {
                        int offset=slope*side*dy*w;
                        if ((ink[at+offset]&255)>174) break;
                        if ((ink[at+offset]&255)<130 && (ink[at-offset]&255)>190
                                && (ink[(y+slope*side*dy)*w+x+side*Math.round(1.3f*gap)]&255)>155) {
                            support++;
                            break;
                        }
                    }
                }
                if (support>=.23f*gap) wings++;
            }
            if (wings==2) return true;
        }
        return false;
    }

    // A slur or broken rule can touch the end of an unbeamed stem.
    // Follow the same band beyond both tips of a plausible short slash.
    static boolean spanningBand(byte[] ink, int w, int x, int y, float gap) {
        int reach = Math.round(1.7f * gap);
        int tolerance = Math.round(.15f * gap);
        if (x < reach || x + reach >= w || y < gap || y + gap >= ink.length / w) return false;
        for (int slope = -4; slope <= 4; slope++) {
            int sides = 0;
            for (int sign = -1; sign <= 1; sign += 2) {
                int hits = 0, tail = 0;
                for (int i = 1; i <= reach; i++) {
                    int col = x + sign * i;
                    int row = y + Math.round(sign * i * slope * .1f);
                    for (int j = row - tolerance; j <= row + tolerance; j++) {
                        if ((ink[j*w+col] & 255) >= 198) continue;
                        hits++;
                        if (i > 1.3f * gap) tail++;
                        break;
                    }
                }
                if (hits >= .72f * reach && tail >= .26f * gap) sides++;
            }
            if (sides == 2) return true;
        }
        return false;
    }

    private static boolean extendedCap(byte[] ink,int w,PairedTremoloInk.Stem stem,float gap) {
        int reach=Math.round(1.3f*gap);
        for (int side=-1;side<=1;side+=2) {
            int hits=0;
            for (int d=1;d<=reach;d++) {
                int x=stem.x()+side*d;
                int r=Math.round(gap*.53f);
                for (int cy=stem.endY()-r;cy<=stem.endY()+r;cy++) {
                    if ((ink[cy*w+x]&255)<200) { hits++; break; }
                }
            }
            if (hits<.68f*reach) return false;
        }
        return true;
    }
}
