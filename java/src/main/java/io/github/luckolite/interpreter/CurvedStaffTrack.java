// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Continues an observed five-rule frame through a bowed or flattened staff tail. */
final class CurvedStaffTrack {
    private CurvedStaffTrack() {}

    static List<float[]> extend(byte[] source, int width, int height, int right,
            float[] seed) {
        return extend(source, width, height, right, seed, false);
    }

    static List<float[]> extendLeft(byte[] source, int width, int height, int left, float[] seed) {
        return extend(source, width, height, width - 1 - left,
                new float[]{width - 1 - seed[0], seed[1], seed[2]}, true);
    }

    /** Continue in verified sections so a deep bend can move beyond the starting search band. */
    static StaffPitchTrack continueRight(byte[] source, int width, int height,
            int left, int right, float gap, StaffPitchTrack initial) {
        if (gap < 6 || gap > 24 || right - left < gap * 22 || right - left > gap * 95) return null;
        int anchor = Math.min(left + Math.round(gap * 15), left + (right - left) / 3);
        if (!printedSpan(source, width, height, left, anchor, gap, initial)) return null;
        var points = new ArrayList<float[]>();
        for (int i = 0; i <= 4; i++) {
            int x = left + (anchor - left) * i / 4;
            var lane = initial.at(x);
            points.add(new float[]{x, lane[0], lane[1]});
        }
        for (int section = 0; section < 6; section++) {
            var seed = points.get(points.size() - 1);
            int end = Math.min(right, Math.round(seed[0] + gap * 15));
            var tail = extend(source, width, height, end, seed);
            if (tail.isEmpty()) return null;
            var last = tail.get(tail.size() - 1);
            var local = new ArrayList<float[]>();
            local.add(seed);
            local.addAll(tail);
            if (!printedSpan(source, width, height, Math.round(seed[0]),
                    Math.round(last[0]), gap, new StaffPitchTrack(local))) return null;
            points.addAll(tail);
            if (right - last[0] <= gap) {
                var dense = new StaffPitchTrack(points);
                var sampled = new ArrayList<float[]>();
                for (int i = 0; i <= 12; i++) {
                    float x = left + (last[0] - left) * i / 12;
                    var frame = dense.at(x);
                    sampled.add(new float[]{x, frame[0], frame[1]});
                }
                var result = StaffPitchTrack.fromVerifiedSamples(sampled);
                return printedSpan(source, width, height, left, Math.round(last[0]), gap, result) ? result : null;
            }
        }
        return null;
    }

    // The outside slope of a curled ensemble can be carried too far into
    // the closing measure. Keep the established half and prove every span
    // of the continuation on both the prepared and the camera planes.
    static StaffPitchTrack ensembleTail(byte[] gray, byte[] raw, int width, int height,
            int right, float gap, StaffPitchTrack prior) {
        int center = width / 2;
        if (prior == null || prior.verified() || gap < 9 || gap > 24 || gray == raw
                || right <= center + width * .18f || right > width - 3 || right - center > gap * 85) return prior;
        var seed = prior.at(center);
        if (Math.abs(prior.at(right)[0] - seed[0]) < gap * 1.5f) return prior;
        var trail = extend(gray, width, height, right, new float[]{center, seed[0], seed[1]});
        if (trail.isEmpty()) return prior;
        var dense = new StaffPitchTrack(trail);
        int end = Math.round(trail.get(trail.size() - 1)[0]);
        if (Math.abs(prior.at(end)[0] - dense.at(end)[0]) < gap * 1.5f) return prior;
        var samples = new ArrayList<float[]>();
        samples.add(new float[]{center, seed[0], seed[1]});
        for (int i = 1; i <= 6; i++) {
            int x = center + (end - center) * i / 6;
            var p = dense.at(x);
            samples.add(new float[]{x, p[0], p[1]});
        }
        var fitted = StaffPitchTrack.fromVerifiedSamples(samples);
        for (int i = 0; i < 3; i++) {
            int from = center + (end - center) * i / 3, to = center + (end - center) * (i + 1) / 3;
            if (!printedSpan(gray, width, height, from, to, gap, fitted)
                    || !printedSpan(raw, width, height, from, to, gap, fitted)) return prior;
        }
        return prior.continuePrintedTail(fitted, center, end, null);
    }

    // A center fit can project the final bars a rule away on a bowed
    // single staff. Preserve that fit unless both images contradict it
    // and support the continuous five-line path up to the closing bar.
    static StaffPitchTrack projectedTail(byte[] gray, byte[] raw, int width, int height,
            int right, float bottom, float gap, float slope, StaffPitchTrack existing) {
        int center = width / 2;
        if (gap < 9 || gap > 24 || right > width - 3 || right - center < 22 * gap
                || right - center > 85 * gap || Math.abs(slope) * width < gap
                || gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length) return null;
        if (existing != null && (existing.verified() || Math.abs(slope) * (right-center) < .72f * gap)) return null;
        var prior = existing != null ? existing : StaffPitchTrack.linear(width, bottom, gap, slope);
        int from = right - Math.round(18 * gap);
        if (agrees(gray, width, height, from, right, gap, prior, .48f)
                || agrees(raw, width, height, from, right, gap, prior, .48f)) return null;
        var trail = extend(gray, width, height, right, new float[]{center, bottom, gap});
        if (trail.isEmpty()) return null;
        int end = Math.round(trail.get(trail.size()-1)[0]);
        var dense = new StaffPitchTrack(trail);
        float error = Math.abs(prior.at(end)[0] - dense.at(end)[0]);
        if (existing != null && slope < -.035f && error > 2*gap && error < 4.5f*gap)
            return curvedProjection(gray, raw, width, height, right, gap, prior);
        if (error < .72f * gap || error > 1.5f * gap) return null;
        var samples = new ArrayList<float[]>();
        samples.add(new float[]{center, bottom, gap});
        for (int i = 1; i <= 8; i++) {
            int x = center + (end - center) * i / 8;
            var at = dense.at(x);
            if (existing != null) centerRules(at, x, gray, raw, width, height);
            if (Math.abs(at[1] - gap) > gap * .10f) return null;
            samples.add(new float[]{x, at[0], at[1]});
        }
        var fitted = StaffPitchTrack.fromVerifiedSamples(samples);
        for (int i = 0; i < 3; i++) {
            int left = center + (end - center) * i / 3, limit = center + (end - center) * (i+1) / 3;
            if (!agrees(gray, width, height, left, limit, gap, fitted, .62f)
                    || !agrees(raw, width, height, left, limit, gap, fitted, .62f)) return null;
        }
        var joined = prior.continuePrintedTail(fitted, center, end, null);
        return joined == prior ? null : joined;
    }

    // A projected slope can cross an entire rule before it reaches
    // the center. Walk back to an independently measured five-line
    // anchor, then require continuous support through the turn.
    private static StaffPitchTrack curvedProjection(byte[] gray, byte[] raw, int w, int h, int right,
            float gap, StaffPitchTrack prior) {
        for (int half = 12; half <= 30; half++) {
            int start = w/2 - Math.round(.5f*gap*half);
            if (start < 5*gap) break;
            float[] at = prior.at(start);
            float[] seed = PrintedDirectionStaff.printedRules(gray,w,h,start,at[0],gap);
            if (seed == null || Math.abs(seed[0]-at[0]) > .26f*gap || Math.abs(seed[1]-gap) > .08f*gap) continue;
            float[] check = PrintedDirectionStaff.printedRules(raw,w,h,start,at[0],gap);
            if (check == null || Math.abs(check[0]-seed[0]) > .12f*gap
                    || Math.abs(check[1]-seed[1]) > .06f*gap) continue;
            var trail = extend(gray,w,h,right,new float[]{start,seed[0],seed[1]});
            if (trail.isEmpty()) return null;
            int end = Math.round(trail.get(trail.size()-1)[0]);
            var dense = new StaffPitchTrack(trail);
            var samples = new ArrayList<float[]>();
            samples.add(new float[]{start,at[0],at[1]});
            for (int i=1; i<=12; i++) {
                int x = start + (end-start)*i/12;
                float[] fit = dense.at(x);
                centerRules(fit,x,gray,raw,w,h);
                if (Math.abs(fit[1]-gap) > .13f*gap) return null;
                samples.add(new float[]{x,fit[0],fit[1]});
            }
            for (int i = 1; i+1 < samples.size(); i++) {
                float[] fit = samples.get(i);
                float local = .5f*(samples.get(i-1)[2]+samples.get(i+1)[2]);
                if (Math.abs(fit[2]-local) > .04f*gap) fit[2] = local;
            }
            var measured = StaffPitchTrack.fromVerifiedSamples(samples);
            var result = prior.continuePrintedTail(measured,start,end,null);
            if (result == prior) return null;
            for (int i=0; i<3; i++) {
                int a = start + (end-start)*i/3, b = start + (end-start)*(i+1)/3;
                if (!agrees(gray,w,h,a,b,gap,result,.50f) || !agrees(raw,w,h,a,b,gap,result,.50f)) return null;
            }
            return result;
        }
        return null;
    }


    // The path search tolerates a one-pixel displacement. Center each rule
    // before using the spacing to distinguish ledger lines from spaces.
    private static void centerRules(float[] at, int x, byte[] gray, byte[] raw, int width, int height) {
        float gap = at[1];
        int reach = Math.round(gap * 2), band = Math.round(gap * .28f), flank = Math.round(gap * .35f);
        float[] centers = new float[5];
        int count = 0, lines = 0, squares = 0;
        float sum = 0, weighted = 0;
        for (int line = 0; line < 5; line++) {
            int row = Math.round(at[0] - line * gap), hits = 0, total = 0;
            if (row < band + flank || row + band + flank >= height) return;
            for (int u = Math.max(0, x-reach); u <= Math.min(width-1, x+reach); u++) {
                for (int y = row-band; y <= row+band; y++) {
                    int i = y*width+u;
                    if (thin(gray,i,flank*width) && thin(raw,i,flank*width)) {
                        hits++;
                        total += y;
                    }
                }
            }
            if (hits < reach) continue;
            float observed = total / (float)hits;
            count++;
            lines += line;
            squares += line * line;
            sum += observed;
            centers[line] = observed;
            weighted += line*observed;
        }
        if (count < 4) return;
        float spacing = (sum*lines - weighted*count) / (count*squares - lines*lines);
        float bottom = (sum + lines*spacing) / count;
        if (count == 5) {
            int omit = isolatedRule(centers, gap);
            if (omit >= 0) {
                lines -= omit;
                squares -= omit * omit;
                sum -= centers[omit];
                weighted -= omit * centers[omit];
                spacing = (sum * lines - weighted * 4) / (4 * squares - lines * lines);
                bottom = (sum + lines * spacing) / 4;
            }
        }
        if (Math.abs(spacing-gap) <= gap*.09f && Math.abs(bottom-at[0]) <= gap*.26f) {
            at[0] = bottom;
            at[1] = spacing;
        }
    }

    // A heavy beam over one rule can displace its apparent center.
    static int isolatedRule(float[] y, float gap) {
        int candidate = -1;
        for (int i = 0; i < 5; i++) {
            int a = i == 0 ? 1 : 0, b = i == 4 ? 3 : 4;
            float spacing = (y[a] - y[b]) / (b - a);
            if (Math.abs(spacing - gap) > .09f * gap) continue;
            float error = Math.abs(y[i] - y[a] + (i - a) * spacing);
            if (error < gap * .11f) continue;
            boolean aligned = true;
            for (int k = a + 1; k < b; k++) {
                if (k != i && Math.abs(y[k] - y[a] + (k - a) * spacing) > .045f * gap)
                    aligned = false;
            }
            if (aligned) {
                if (candidate != -1) return -1;
                candidate = i;
            }
        }
        return candidate;
    }

    private static boolean thin(byte[] plane, int pixel, int step) {
        int cut = (plane[pixel]&255)+14;
        return (plane[pixel-step]&255) >= cut && (plane[pixel+step]&255) >= cut;
    }

    private static boolean agrees(byte[] source, int width, int height, int left, int right,
            float gap, StaffPitchTrack track, float fraction) {
        var evidence = PrintedStaffAdmission.railEvidence(source, width, height, left, right, gap, (line, x) -> {
            var local = track.at(x);
            return local[0] - (4 - line) * local[1];
        });
        return evidence.alignedColumns() >= fraction * evidence.columns()
                && evidence.longestRun() >= 1.6f * gap;
    }

    private static boolean printedSpan(byte[] source, int width, int height, int left, int right,
            float gap, StaffPitchTrack track) {
        var evidence = PrintedStaffAdmission.railEvidence(source, width, height, left, right, gap, (line, x) -> {
            var local = track.at(x);
            return local[0] - (4 - line) * local[1];
        });
        return evidence.alignedColumns() >= evidence.columns() * .60f
                && evidence.longestRun() >= evidence.minimumRun();
    }

    private static List<float[]> extend(byte[] source, int width, int height, int right,
            float[] seed, boolean reversed) {
        float gap = seed[2];
        int from = Math.round(seed[0]), stride = Math.max(5, Math.round(gap * .57f));
        int steps = (right - from - 3) / stride;
        if (steps < 5 || steps > 200 || gap < 6 || gap > 24) return List.of();
        int pad = Math.round(gap * 2), spacingSteps = 21, gapCenter = spacingSteps / 2;
        int firstY = Math.max(0, Math.round(seed[1]) - pad);
        int lastY = Math.min(height - 1, Math.round(seed[1]) + pad + steps * stride / 5);
        int states = (lastY - firstY + 1) * spacingSteps;
        if ((long) steps * states > 600_000 || states <= spacingSteps) return List.of();
        float spacingStep = gap / 56;
        float[] prev = new float[states], next = new float[states];
        Arrays.fill(prev, Float.NEGATIVE_INFINITY);
        prev[(Math.round(seed[1]) - firstY) * spacingSteps + gapCenter] = 0;
        byte[][] predecessors = new byte[steps][states];
        int[] support = new int[height];
        int flank = Math.max(2, Math.round(gap * .29f));
        for (int i = 0; i < steps; i++) {
            int column = from + (i + 1) * stride;
            int x = reversed ? width - 1 - column : column;
            for (int y = Math.max(flank + 1, firstY - pad * 3); y <= Math.min(height-flank-2, lastY+1); y++) {
                int max = 0;
                for (int offset = -1; offset <= 1; offset++) {
                    int count = 0;
                    for (int col = x - 2; col <= x + 2; col++) {
                        int k = (y + offset) * width + col, ink = source[k] & 255;
                        if (ink < 238 && (source[k-flank*width] & 255) >= ink+12
                                && (source[k+flank*width] & 255) >= ink+12) count++;
                    }
                    max = Math.max(max, count);
                }
                support[y] = max;
            }
            for (int y = firstY; y <= lastY; y++) for (int g = 0; g < spacingSteps; g++) {
                int state = (y-firstY) * spacingSteps + g;
                float best = Float.NEGATIVE_INFINITY;
                int move = 0;
                for (int dy = -2; dy <= 3; dy++) for (int dg = -1; dg <= 1; dg++) {
                    if (y-dy < firstY || y-dy > lastY || g-dg < 0 || g-dg >= spacingSteps) continue;
                    float value = prev[state-dy*spacingSteps-dg] - .17f*Math.abs(dy-1) - .65f*Math.abs(dg);
                    if (value > best) {
                        best = value;
                        move = (dy+2)*3+dg+1;
                    }
                }
                float localGap = gap + (g-gapCenter) * spacingStep;
                int min = 5, sum = 0;
                for (int k = 0; k < 5; k++) {
                    int rail = y-Math.round(k*localGap);
                    int proof = rail < 0 ? 0 : support[rail];
                    sum += proof;
                    min = Math.min(min, proof);
                }
                next[state] = best + min * 1.1f + sum * .35f;
                predecessors[i][state] = (byte)move;
            }
            var swap = prev; prev = next; next = swap;
        }
        int state = 0;
        for (int i = 1; i < states; i++) if (prev[i] > prev[state]) state = i;
        var tail = new ArrayList<float[]>();
        for (int i = steps - 1; i >= 0; i--) {
            int move = predecessors[i][state];
            int column = from + (i + 1) * stride;
            tail.add(new float[] {reversed ? width - 1 - column : column, firstY+state/spacingSteps,
                    gap + (state%spacingSteps-gapCenter)*spacingStep});
            state -= (move/3-2)*spacingSteps+move%3-1;
        }
        Collections.reverse(tail);
        return tail;
    }
}
