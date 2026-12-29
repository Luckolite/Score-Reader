// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Reconstruct a staff frame when a photograph ends inside an outer staff space. */
final class ClippedStaffFrame {
    private ClippedStaffFrame() {}

    record Frame(float top, float bottom, float gap, float slope) {
        float localBottom(byte[] gray, int w, int h, float x) {
            float predicted = bottom + slope * (x - w * .5f);
            // A five-line local fit can slip by a full space when only three
            // rules remain visible. Refine the phase against the upper rules.
            int radius = Math.round(.35f * gap);
            int left = Math.max(0, Math.round(x - 2.8f * gap));
            int right = Math.min(w - 1, Math.round(x + 2.8f * gap));
            float offset = 0;
            int matches = 0;
            // At an upper crop the lowest three rules survive instead.
            int first = top <= gap * .15f ? 2 : 4;
            for (int k = first; k >= first - 2; k--) {
                float expected = predicted - k * gap;
                int center = Math.round(expected);
                if (center - radius < 0 || center + radius >= h) continue;
                int sum = 0, mass = 0;
                for (int y = center - radius; y <= center + radius; y++) {
                    int dark = 0;
                    for (int i = left; i <= right; i++) if ((gray[y * w + i] & 255) < 165) dark++;
                    if (dark <= .44f * (right - left)) continue;
                    sum += dark * (y - center);
                    mass += dark;
                }
                if (mass > 0) {
                    offset += center - expected + (float) sum / mass;
                    matches++;
                }
            }
            return matches >= 2 ? predicted + offset / matches : predicted;
        }
    }

    /** A disconnected cropped staff must prove its own printed rails, head, and bar grid. */
    record IndependentSpan(int left, int right, java.util.List<Integer> boundaries) {}

    static IndependentSpan independent(byte[] labels, byte[] gray, int w, int h, Frame frame, boolean upper) {
        if (labels == null || gray == null || labels.length != (long) w * h || gray.length != labels.length)
            return null;
        float gap = frame.gap();
        int firstLine = upper ? 1 : 0, lastLine = upper ? 4 : 3;
        int radius = Math.max(1, Math.round(gap * .16f));
        boolean[] rail = new boolean[w], headColumn = new boolean[w];
        int[] headMass = new int[w], headTop = new int[w], headBottom = new int[w];
        java.util.Arrays.fill(headTop, h);
        java.util.Arrays.fill(headBottom, -1);
        int left = w, right = -1, coverage = 0;
        for (int x = 0; x < w; x++) {
            float top = frame.top() + frame.slope() * (x - w * .5f);
            int support = 0;
            for (int line = firstLine; line <= lastLine; line++) {
                int y = Math.round(top + gap * line);
                boolean ink = false, semantic = false;
                for (int yy = Math.max(0, y - radius); yy <= Math.min(h - 1, y + radius); yy++) {
                    int p = yy * w + x;
                    ink |= (gray[p] & 255) < 185;
                    semantic |= labels[p] == OmrMeasurePostProcessor.STAFF;
                }
                if (ink && semantic) support++;
            }
            if (support >= 3) {
                rail[x] = true;
                left = Math.min(left, x);
                right = Math.max(right, x);
                coverage++;
            }
            int a = Math.max(0, Math.round(top + firstLine * gap - gap * .45f));
            int b = Math.min(h - 1, Math.round(top + lastLine * gap + gap * .45f));
            for (int y = a; y <= b; y++) {
                int p = y * w + x;
                if (labels[p] != OmrMeasurePostProcessor.NOTEHEAD || (gray[p] & 255) >= 205) continue;
                headColumn[x] = true;
                headMass[x]++;
                headTop[x] = Math.min(headTop[x], y);
                headBottom[x] = Math.max(headBottom[x], y);
            }
        }
        if (right - left + 1 < w * .45f || coverage < (right - left + 1) * .72f) return null;
        boolean head = false;
        for (int x = left; x <= right;) {
            if (!headColumn[x]) { x++; continue; }
            int start = x, mass = 0, minY = h, maxY = -1;
            while (x <= right && headColumn[x]) {
                mass += headMass[x];
                minY = Math.min(minY, headTop[x]);
                maxY = Math.max(maxY, headBottom[x++]);
            }
            if (x - start >= gap * .40f && x - start <= gap * 1.8f
                    && maxY - minY + 1 >= gap * .32f && maxY - minY + 1 <= gap * 1.6f
                    && mass >= gap * gap * .16f) head = true;
        }
        int inset = Math.round(gap * 2);
        int headRadius = Math.round(gap * .9f);
        var bars = new java.util.ArrayList<Integer>();
        bars.add(left);
        int start = -1;
        for (int x = left + inset; x <= right - inset + 1; x++) {
            boolean bar = x <= right - inset && rail[x - inset] && rail[x + inset];
            if (bar) {
                for (int near = Math.max(left, x - headRadius); near <= Math.min(right, x + headRadius); near++)
                    if (headColumn[near]) { bar = false; break; }
            }
            if (bar) {
                float top = frame.top() + frame.slope() * (x - w * .5f);
                int a = Math.max(0, Math.round(top + firstLine * gap));
                int b = Math.min(h - 1, Math.round(top + lastLine * gap));
                int dark = 0, semantic = 0, consecutive = 0, longest = 0;
                for (int y = a; y <= b; y++) {
                    if ((gray[y * w + x] & 255) < 180) {
                        dark++;
                        longest = Math.max(longest, ++consecutive);
                    } else consecutive = 0;
                    if (labels[y * w + x] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
                }
                int span = b - a + 1;
                int attachment = Math.max(2, Math.round(gap * .65f));
                // A missed bar-role label is harmless when the raw line is almost
                // unbroken and meets verified staff rails immediately on both sides.
                boolean direct = rail[x - attachment] && rail[x + attachment]
                        && dark >= span * .96f && longest >= span * .90f;
                bar = span >= gap * 2.8f && (dark >= span * .82f && semantic >= span * .55f || direct);
            }
            if (bar) {
                if (start < 0) start = x;
            } else if (start >= 0) {
                int center = (start + x - 1) / 2;
                if (x - start <= gap * 1.8f && center - bars.get(bars.size() - 1) >= gap * 4)
                    bars.add(center);
                start = -1;
            }
        }
        if (bars.size() < 3 || right - bars.get(bars.size() - 1) < gap * 3) return null;
        bars.add(right);
        if (!head && !centeredHangingRests(labels, gray, w, h, frame, bars)) return null;
        return new IndependentSpan(left, right, java.util.List.copyOf(bars));
    }

    /** A rest-only system needs repeated centered, finite hanging plates on the visible second rule. */
    private static boolean centeredHangingRests(byte[] labels, byte[] gray, int w, int h,
            Frame frame, java.util.List<Integer> bars) {
        float gap = frame.gap();
        int rests = 0, barsCount = bars.size() - 1;
        for (int i = 0; i < barsCount; i++) {
            int left = bars.get(i), right = bars.get(i + 1);
            if (right - left < gap * 4) continue;
            int from = Math.max(left + 1, Math.round(left + (right - left) * .28f));
            int to = Math.min(right - 1, Math.round(left + (right - left) * .72f));
            int start = -1;
            for (int x = from; x <= to + 1; x++) {
                float rule = frame.top() + gap + frame.slope() * (x - w * .5f);
                int y = Math.round(rule + gap * .34f);
                boolean body = x <= to && y >= 0 && y < h
                        && labels[y * w + x] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[y * w + x] & 255) < 165;
                if (body) {
                    if (start < 0) start = x;
                } else if (start >= 0) {
                    int end = x - 1, span = x - start;
                    if (span >= gap * .80f && span <= gap * 1.9f
                            && start > from && end < to
                            && hangingPlate(labels, gray, w, h, frame, start, end)) {
                        rests++;
                        break;
                    }
                    start = -1;
                }
            }
        }
        return rests >= 2 && rests * 2 >= barsCount;
    }

    private static boolean hangingPlate(byte[] labels, byte[] gray, int w, int h, Frame frame,
            int left, int right) {
        float gap = frame.gap();
        int span = right - left + 1, supported = 0;
        for (int x = left; x <= right; x++) {
            float rule = frame.top() + gap + frame.slope() * (x - w * .5f);
            int from = Math.round(rule + gap * .16f), to = Math.round(rule + gap * .49f);
            int above = Math.round(rule - gap * .35f), below = Math.round(rule + gap * .83f);
            int rail = Math.round(rule);
            if (above < 0 || below >= h || from < 0 || to >= h || rail < 0 || rail >= h)
                return false;
            boolean rawSupport = false;
            for (int y = Math.max(0, rail - 1); y <= Math.min(h - 1, rail + 1); y++)
                rawSupport |= (gray[y * w + x] & 255) < 165;
            for (int y = rail + 2; y < from; y++)
                rawSupport &= (gray[y * w + x] & 255) < 165;
            int ink = 0;
            for (int y = from; y <= to; y++) {
                int p = y * w + x;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[p] & 255) < 165) ink++;
            }
            if (rawSupport && ink >= (to - from + 1) * .8f
                    && (gray[above * w + x] & 255) >= 185 && (gray[below * w + x] & 255) >= 185)
                supported++;
        }
        return supported >= span * .85f;
    }

    static Frame detect(byte[] gray, int w, int h, float gap) {
        return detect(gray, w, h, gap, false);
    }

    static Frame detectUpper(byte[] gray, int w, int h, float gap) {
        return detect(gray, w, h, gap, true);
    }

    /** The neighboring row supplies a plausible scale, not a compulsory pitch gap.
     * Infer a different edge scale only from repeated four-rule candidates, then
     * run the original full detector at that measured scale.
     */
    static Frame detectAdjacent(byte[] gray, int w, int h, float adjacentGap, boolean upper) {
        Frame same = detect(gray, w, h, adjacentGap, upper);
        if (same != null) return same;
        if (gray == null || gray.length != (long) w * h || !Float.isFinite(adjacentGap)) return null;
        float minGap = Math.max(8, adjacentGap * .50f - .5f), maxGap = Math.min(36, adjacentGap * 2f + .5f);
        if (minGap > maxGap || h < 10 * minGap || w < 32 * minGap) return null;
        int half = Math.round(minGap * 2.4f), firstY = Math.max(0, h - Math.round(5.4f * maxGap));
        float[] votes = new float[11], positions = new float[11], lines = new float[40];
        int count = 0;
        for (int sector = 1; sector <= votes.length; sector++) {
            int center = sector * w / 12, start = -1, n = 0;
            for (int y = firstY; y <= h; y++) {
                int dark = 0;
                if (y < h) {
                    int row = (upper ? h - 1 - y : y) * w;
                    for (int x = center - half; x <= center + half; x++)
                        if ((gray[row + x] & 255) < 165) dark++;
                }
                if (dark > 1.08f * half) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y - start <= .4f * maxGap && n < lines.length)
                        lines[n++] = (start + y - 1) * .5f;
                    start = -1;
                }
            }
            // Prefer the four-rule sequence physically nearest the crop, not
            // a neighboring full staff or arbitrary stripes farther inside.
            for (int j = n - 4; j >= 0; j--) {
                float pitch = (lines[j + 3] - lines[j]) / 3;
                if (pitch < minGap || pitch > maxGap || !onlyFourVisibleRules(lines, n, j, pitch)
                        || h - lines[j + 3] > pitch * 1.1f
                        || Math.abs(lines[j + 1] - lines[j] - pitch) > .13f * pitch
                        || Math.abs(lines[j + 2] - lines[j] - 2 * pitch) > .13f * pitch) continue;
                float missing = lines[j] + 4 * pitch;
                if (missing < h - .15f * pitch || missing > h + 1.35f * pitch) continue;
                votes[count] = pitch;
                positions[count++] = center;
                break;
            }
        }
        float best = 0;
        int support = 0;
        for (int i = 0; i < count; i++) {
            int n = 0;
            float sum = 0, first = w, last = 0;
            for (int j = 0; j < count; j++) {
                if (Math.abs(votes[i] - votes[j]) > Math.max(.5f, votes[i] * .08f)) continue;
                sum += votes[j];
                first = Math.min(first, positions[j]);
                last = Math.max(last, positions[j]);
                n++;
            }
            if (n < 5 || last - first < w * .4f) continue;
            if (n > support) {
                support = n;
                best = sum / n;
            } else if (n == support && Math.abs(best - sum / n) > best * .13f) return null;
        }
        if (support < 5) return null;
        return detect(gray, w, h, best, upper);
    }

    // Some sectors of a genuinely skewed crop still show all five physical rules.
    // Never let their last four rules seed an extra, nonexistent clipped phase.
    private static boolean onlyFourVisibleRules(float[] lines, int count, int first, float pitch) {
        float tolerance = pitch * .18f;
        return (first == 0 || Math.abs(lines[first] - lines[first - 1] - pitch) > tolerance)
                && (first + 4 == count || Math.abs(lines[first + 4] - lines[first + 3] - pitch) > tolerance);
    }

    /** Three visible rails are never sufficient on their own. Only callers with
     * a connected, compatible-scale staff and direct edge-facing bar proof may use this phase. */
    static Frame detectThreeVisible(byte[] labels, byte[] gray, int w, int h, float gap, boolean upper) {
        if (labels == null || gray == null || labels.length != (long) w * h || gray.length != labels.length
                || !Float.isFinite(gap)) return null;
        float minGap = Math.max(8, gap * .5f - .5f), maxGap = Math.min(36, gap * 2 + .5f);
        if (minGap > maxGap || h < 10 * minGap || w < 32 * minGap) return null;
        int half = Math.round(minGap * 2.4f), firstY = Math.max(0, h - Math.round(4 * maxGap));
        float[] positions = new float[11], bottoms = new float[11], pitches = new float[11], lines = new float[24];
        int[] thickness = new int[lines.length];
        int count = 0;
        for (int sector = 1; sector <= positions.length; sector++) {
            int center = sector * w / 12, start = -1, n = 0;
            for (int y = firstY; y <= h; y++) {
                int dark = 0;
                if (y < h) {
                    int row = (upper ? h - 1 - y : y) * w;
                    for (int x = center - half; x <= center + half; x++)
                        if ((gray[row + x] & 255) < 165) dark++;
                }
                if (dark > 1.08f * half) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y - start <= .4f * maxGap && n < lines.length) {
                        thickness[n] = y - start;
                        lines[n++] = (start + y - 1) * .5f;
                    }
                    start = -1;
                }
            }
            for (int j = 0; j <= n - 3; j++) {
                float pitch = (lines[j + 2] - lines[j]) / 2;
                if (pitch < minGap || pitch > maxGap || thickness[j] > .4f * pitch
                        || thickness[j + 1] > .4f * pitch || thickness[j + 2] > .4f * pitch
                        || Math.abs(lines[j + 1] - lines[j] - pitch) > .13f * pitch
                        || h - lines[j + 2] < pitch * .20f || h - lines[j + 2] > pitch * .90f
                        || j > 0 && Math.abs(lines[j] - lines[j - 1] - pitch) <= pitch * .18f
                        || j + 3 < n && Math.abs(lines[j + 3] - lines[j + 2] - pitch) <= pitch * .18f)
                    continue;
                boolean semantic = true;
                for (int k = 0; k < 3; k++) {
                    int expected = Math.round(upper ? h - 1 - lines[j + k] : lines[j + k]);
                    int support = 0;
                    for (int x = center - half; x <= center + half; x++) {
                        for (int y = Math.max(0, expected - radius(pitch));
                                y <= Math.min(h - 1, expected + radius(pitch)); y++) {
                            if (labels[y * w + x] == OmrMeasurePostProcessor.STAFF) {
                                support++;
                                break;
                            }
                        }
                    }
                    if (support < half * 1.15f) { semantic = false; break; }
                }
                if (!semantic) continue;
                float base = lines[j] + 4 * pitch;
                if (count > 0 && Math.abs(base - bottoms[count - 1])
                        > .035f * (center - w * .5f - positions[count - 1]) + .12f * pitch) continue;
                positions[count] = center - w * .5f;
                bottoms[count] = base;
                pitches[count++] = pitch;
                break;
            }
        }
        if (count < 7 || positions[count - 1] - positions[0] < .5f * w)
            return projectedEdge(labels, gray, w, h, gap, upper);
        double sx = 0, sy = 0, sxx = 0, sxy = 0, sum = 0;
        for (int i = 0; i < count; i++) {
            float x = positions[i], y = bottoms[i];
            sx += x; sy += y; sxx += x * x; sxy += x * y; sum += pitches[i];
        }
        float slope = (float) ((count * sxy - sx * sy) / (count * sxx - sx * sx));
        float base = (float) ((sy - slope * sx) / count), step = (float) (sum / count);
        float top = base - 4 * step;
        if (Math.abs(slope) > .035f || base < h + step * 1.02f || base > h + step * 1.85f) return null;
        for (int i = 0; i < count; i++)
            if (Math.abs(bottoms[i] - base - positions[i] * slope) > .20f * step
                    || Math.abs(pitches[i] - step) > .10f * step) return null;
        Frame frame = upper ? new Frame(h - 1 - base, h - 1 - top, step, -slope)
                : new Frame(top, base, step, slope);
        return visibleThreeRuleHead(labels, gray, w, h, frame, upper) ? frame : null;
    }

    // Dense chords can interrupt a different line in each local window. Require four
    // separated full-page peaks with matching staff labels, plus the caller's edge bars.
    private static Frame projectedEdge(byte[] labels, byte[] gray, int w, int h, float gap, boolean upper) {
        if (gap < 8 || gap > 36 || h < 10 * gap) return null;
        float[] lines = new float[4];
        int n = 0, start = -1;
        for (int y = h - Math.round(5.4f * gap); y <= h; y++) {
            int dark = 0, staff = 0;
            if (y < h) {
                int row = (upper ? h - 1 - y : y) * w;
                for (int x = 0; x < w; x++) {
                    if ((gray[row + x] & 255) >= 165) continue;
                    dark++;
                    if (labels[row + x] == OmrMeasurePostProcessor.STAFF) staff++;
                }
            }
            if (dark >= w * .48f && staff >= w * .12f) {
                if (start < 0) start = y;
            } else if (start >= 0) {
                if (n == lines.length || y - start > gap * .5f) return null;
                lines[n++] = (start + y - 1) * .5f;
                start = -1;
            }
        }
        if (n != 4) return null;
        float step = (lines[3] - lines[0]) / 3;
        if (Math.abs(step - gap) > .12f * gap || h - lines[3] < step * .2f
                || h - lines[3] > step * .95f
                || Math.abs(lines[1] - lines[0] - step) > .13f * step
                || Math.abs(lines[2] - lines[0] - 2 * step) > .13f * step) return null;
        float top = lines[0], bottom = top + 4 * step;
        var frame = upper ? new Frame(h - 1 - bottom, h - 1 - top, step, 0)
                : new Frame(top, bottom, step, 0);
        return visibleThreeRuleHead(labels, gray, w, h, frame, upper) ? frame : null;
    }

    private static int radius(float gap) { return Math.max(1, Math.round(gap * .18f)); }

    private static boolean visibleThreeRuleHead(byte[] labels, byte[] gray, int w, int h, Frame frame, boolean upper) {
        int firstLine = upper ? 2 : 0, lastLine = upper ? 4 : 2;
        float gap = frame.gap();
        int start = -1, mass = 0, minY = h, maxY = -1;
        for (int x = 0; x <= w; x++) {
            int localMass = 0, localMin = h, localMax = -1;
            if (x < w) {
                float top = frame.top() + frame.slope() * (x - w * .5f);
                int a = Math.max(0, Math.round(top + firstLine * gap - gap * .4f));
                int b = Math.min(h - 1, Math.round(top + lastLine * gap + gap * .4f));
                for (int y = a; y <= b; y++) {
                    int p = y * w + x;
                    if (labels[p] != OmrMeasurePostProcessor.NOTEHEAD || (gray[p] & 255) >= 205) continue;
                    localMass++;
                    localMin = Math.min(localMin, y);
                    localMax = Math.max(localMax, y);
                }
            }
            if (localMass != 0) {
                if (start < 0) start = x;
                mass += localMass;
                minY = Math.min(minY, localMin);
                maxY = Math.max(maxY, localMax);
            } else if (start >= 0) {
                if (x - start >= gap * .4f && x - start <= gap * 1.8f
                        && maxY - minY + 1 >= gap * .32f && maxY - minY + 1 <= gap * 1.6f
                        && mass >= gap * gap * .16f) return true;
                start = -1; mass = 0; minY = h; maxY = -1;
            }
        }
        return false;
    }

    /** An actual clipped five-line row's bar reaches the raster edge before its visible outer line;
     * bars on a real three-line row normally stop at that printed outer line. */
    static boolean barContinuesToEdge(byte[] gray, int w, int h, Frame frame, boolean upper,
            int x, int neighborFacing) {
        float localTop = frame.top() + frame.slope() * (x - w * .5f);
        int outer = Math.round(localTop + 2 * frame.gap());
        int a = upper ? 0 : outer, b = upper ? outer : h - 1;
        if (a < 0 || b >= h || b - a < frame.gap() * .18f) return false;
        int boundary = upper ? 0 : h - 1;
        if ((gray[boundary * w + x] & 255) >= 170) return false;
        int cropInk = 0;
        for (int y = a; y <= b; y++) if ((gray[y * w + x] & 255) < 170) cropInk++;
        if (cropInk < .90f * (b - a + 1)) return false;
        a = upper ? 0 : Math.max(0, neighborFacing);
        b = upper ? Math.min(h - 1, neighborFacing) : h - 1;
        if (b - a < 4 * frame.gap()) return false;
        int dark = 0;
        for (int y = a; y <= b; y++) if ((gray[y * w + x] & 255) < 170) dark++;
        return dark >= (b - a + 1) * .90f;
    }

    private static Frame detect(byte[] gray, int w, int h, float gap, boolean upper) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 8 && gap <= 36)
                || h < 10 * gap || w < 32 * gap) return null;
        int half = Math.round(gap * 2.4f);
        int firstY = h - Math.round(5.4f * gap);
        float[] positions = new float[11], tops = new float[11], bottom = new float[11];
        int count = 0;
        float[] lines = new float[10];
        for (int sector = 1; sector <= positions.length; sector++) {
            int center = sector * w / 12, start = -1, n = 0;
            for (int y = firstY; y <= h; y++) {
                int dark = 0;
                if (y < h) for (int x = center - half; x <= center + half; x++)
                    if ((gray[(upper ? h - 1 - y : y) * w + x] & 255) < 165) dark++;
                if (dark > 1.08f * half) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y - start <= .4f * gap && n < lines.length) lines[n++] = (start + y - 1) * .5f;
                    start = -1;
                }
            }
            for (int j = 0; j <= n - 4; j++) {
                float pitch = (lines[j + 3] - lines[j]) / 3;
                if (Math.abs(pitch - gap) > .13f * gap || !onlyFourVisibleRules(lines, n, j, pitch)
                        || h - lines[j + 3] > pitch * 1.1f
                        || Math.abs(lines[j + 1] - lines[j] - pitch) > .13f * pitch
                        || Math.abs(lines[j + 2] - lines[j] - 2 * pitch) > .13f * pitch) continue;
                if (count > 0 && Math.abs(lines[j] - tops[count - 1]) >
                        .035f * (center - w * .5f - positions[count - 1]) + .12f * gap) continue;
                if (count >= 4) {
                    float slope = (tops[count - 1] - tops[0]) / (positions[count - 1] - positions[0]);
                    float expected = tops[count - 1] + (center - w * .5f - positions[count - 1]) * slope;
                    if (Math.abs(lines[j] - expected) > .33f * gap) continue;
                }
                positions[count] = center - w * .5f;
                tops[count] = lines[j];
                bottom[count++] = lines[j] + 4 * pitch;
                break;
            }
        }
        if (count < 5 || positions[count - 1] - positions[0] < .4f * w) return null;
        double sx = 0, sy = 0, sxx = 0, sxy = 0, sum = 0;
        for (int i = 0; i < count; i++) {
            float x = positions[i], y = tops[i];
            sx += x;
            sy += y;
            sxy += x * y;
            sxx += x * x;
            sum += bottom[i] - y;
        }
        float slope = (float) ((count * sxy - sx * sy) / (count * sxx - sx * sx));
        float top = (float) ((sy - slope * sx) / count);
        float step = (float) (sum / (4 * count));
        float base = top + 4 * step;
        if (Math.abs(slope) > .04f || base < h - .15f * gap || base > h + 1.35f * gap) return null;
        for (int i = 0; i < count; i++)
            if (Math.abs(tops[i] - top - positions[i] * slope) > .22f * step
                    || Math.abs(bottom[i] - base - positions[i] * slope) > .26f * step) return null;
        return upper ? new Frame(h - 1 - base, h - 1 - top, step, -slope)
                : new Frame(top, base, step, slope);
    }
}
