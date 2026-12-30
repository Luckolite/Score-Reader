// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Recovers row-local staff seeds without changing the source coordinate frame. */
final class RegionalStaffSeeds {
    private static final ThreadLocal<PageMemo> ACTIVE_PAGE = new ThreadLocal<>();

    static PageMemo memoizePage() {
        var memo = new PageMemo(ACTIVE_PAGE.get());
        ACTIVE_PAGE.set(memo);
        return memo;
    }

    static void bindPreparedRasters(byte[] labels, byte[] gray, int width, int height) {
        var memo = ACTIVE_PAGE.get();
        if (memo != null) memo.bind(labels, gray, width, height);
    }

    static PageMemo boundLabels(byte[] labels, int width, int height) {
        var memo = ACTIVE_PAGE.get();
        return memo != null && labels != null && memo.labels == labels
                && memo.width == width && memo.height == height ? memo : null;
    }

    static PageMemo boundGray(byte[] gray, int width, int height) {
        var memo = ACTIVE_PAGE.get();
        return memo != null && gray != null && memo.gray == gray
                && memo.width == width && memo.height == height ? memo : null;
    }

    private static PageMemo boundRasters(byte[] labels, byte[] gray, int width, int height) {
        var memo = boundGray(gray, width, height);
        return memo != null && labels != null && memo.labels == labels ? memo : null;
    }

    static void bindCompactPair(byte[] labels, byte[] gray, byte[] source, int width, int height,
            CompactStaffRailRecovery.Pair proof) {
        var memo = boundRasters(labels, gray, width, height);
        if (memo == null) return;
        memo.compactSource = source;
        memo.compactPair = proof == null ? null : Optional.of(proof);
    }

    static CompactStaffRailRecovery.Pair compactPair(byte[] labels, byte[] gray, int width, int height) {
        var memo = boundRasters(labels, gray, width, height);
        if (memo == null || memo.compactSource == null) return null;
        if (memo.compactPair == null)
            memo.compactPair = Optional.ofNullable(CompactStaffRailRecovery.prove(
                    labels, memo.compactSource, width, height));
        return memo.compactPair.orElse(null);
    }

    /** Holds results only for the read-only prepared page planes on the decoder thread. */
    static final class PageMemo implements AutoCloseable {
        private static final int MAX_REGIONAL_TRACKS = 128;
        static final int MAX_PITCH_TRACKS = 1024;

        private final PageMemo previous;
        final Map<StaffPitchTrack.Query, Optional<StaffPitchTrack>> pitchTracks = new HashMap<>();
        List<RawStaffLineDetector.StaffLines> rawStaffLines;
        float staffSlope = Float.NaN;
        int[] staffRows;
        int staffPixelCount;
        final Set<RepeatedTupletNumeral.Miss> repeatedNumeralMisses = new HashSet<>();
        private final Map<Seed, Optional<StaffPitchTrack>> regionalTracks = new HashMap<>();
        private List<Evidence> evidence;
        private byte[] compactSource;
        private Optional<CompactStaffRailRecovery.Pair> compactPair;
        private byte[] gray;
        private byte[] labels;
        private int width;
        private int height;

        private PageMemo(PageMemo previous) {
            this.previous = previous;
        }

        private void bind(byte[] labels, byte[] gray, int width, int height) {
            boolean newGray = this.gray != gray || this.width != width || this.height != height;
            if (newGray) {
                pitchTracks.clear();
                repeatedNumeralMisses.clear();
                rawStaffLines = null;
            }
            if (newGray || this.labels != labels) {
                staffSlope = Float.NaN;
                staffRows = null;
                regionalTracks.clear();
                evidence = null;
                compactSource = null;
                compactPair = null;
            }
            this.gray = gray;
            this.labels = labels;
            this.width = width;
            this.height = height;
        }

        @Override
        public void close() {
            if (previous == null) ACTIVE_PAGE.remove();
            else ACTIVE_PAGE.set(previous);
        }
    }

    record Seed(float top, float bottom, float gap, float slope) {}

    /** Exact quantized producer rows; no reconstruction from the fitted seed. */
    record Evidence(Seed seed, int[] rows, int offset) {
        Evidence {
            rows = rows.clone();
        }

        @Override
        public int[] rows() {
            return rows.clone();
        }
    }

    /** Follows a proved staff's changing printed spacing in the original source coordinates. */
    static StaffPitchTrack track(byte[] labels, byte[] gray, int width, int height, Seed seed) {
        var memo = boundRasters(labels, gray, width, height);
        if (memo == null || seed == null) return trackUncached(labels, gray, width, height, seed);
        var cached = memo.regionalTracks.get(seed);
        if (cached != null) return cached.orElse(null);
        var result = trackUncached(labels, gray, width, height, seed);
        if (memo.regionalTracks.size() < PageMemo.MAX_REGIONAL_TRACKS)
            memo.regionalTracks.put(seed, Optional.ofNullable(result));
        return result;
    }

    private static StaffPitchTrack trackUncached(
            byte[] labels, byte[] gray, int width, int height, Seed seed) {
        if (labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || (long) width * height != labels.length
                || labels.length != gray.length
                || seed == null
                || !Float.isFinite(seed.top)
                || !Float.isFinite(seed.bottom)
                || !Float.isFinite(seed.gap)
                || !Float.isFinite(seed.slope)
                || seed.gap < 3) return null;
        int stripWidth = Math.min(width, Math.max(64, Math.round(seed.gap * 16)));
        int first = Math.round(seed.top - seed.gap * 2);
        int localHeight = Math.max(24, Math.round(seed.gap * 8));
        int[] stripStarts = new int[13];
        int stripCount = 0;
        for (int strip = 0; strip < stripStarts.length; strip++) {
            float requested = width * (.08f + strip * (.86f / 12));
            int left = Math.max(0,
                    Math.min(width - stripWidth, Math.round(requested - stripWidth * .5f)));
            if (stripCount == 0 || left != stripStarts[stripCount - 1])
                stripStarts[stripCount++] = left;
        }
        float halfStrip = stripWidth * .5f, halfPage = width * .5f;
        float lastCenter = stripStarts[stripCount - 1] + halfStrip;
        if (stripCount < 6 || lastCenter - (stripStarts[0] + halfStrip) < halfPage)
            return null;
        List<float[]> samples = new ArrayList<>();
        byte[] localGray = new byte[stripWidth * localHeight];
        byte[] localLabels = new byte[localGray.length];
        float[] deskew = new float[stripWidth];
        int[] semantic = new int[localHeight], contrasted = new int[localHeight];
        int flank = Math.max(2, Math.round(seed.gap * .32f));
        int minimumStrength = Math.max(6, Math.round(stripWidth * .14f));
        int previousLeft = -1;
        float minimumGap = seed.gap * .75f, maximumGap = seed.gap * 1.25f;
        float bottomTolerance = minimumGap, topTolerance = seed.gap * 1.2f;
        for (int strip = 0; strip < stripCount; strip++) {
            if (samples.size() + stripCount - strip < 6) return null;
            int left = stripStarts[strip];
            int shift = previousLeft < 0 ? stripWidth : left - previousLeft;
            previousLeft = left;
            float centerX = left + halfStrip;
            if (samples.isEmpty() && lastCenter - centerX < halfPage) return null;
            // The contrast probes only read within the same column.
            boolean reuseStrength = shift < stripWidth - shift;
            if (reuseStrength)
                projectStripColumns(localGray, localLabels, stripWidth, flank,
                        0, shift, semantic, contrasted, -1, false);
            if (seed.slope == 0f) {
                for (int y = 0, at = 0; y < localHeight; y++, at += stripWidth) {
                    int worldY = Math.round(first + y + 0f);
                    if (worldY >= 0 && worldY < height) {
                        int source = worldY * width + left;
                        System.arraycopy(gray, source, localGray, at, stripWidth);
                        System.arraycopy(labels, source, localLabels, at, stripWidth);
                    } else {
                        Arrays.fill(localGray, at, at + stripWidth, (byte) 255);
                        Arrays.fill(localLabels, at, at + stripWidth, (byte) 0);
                    }
                }
            } else {
                // Deskew uses absolute columns, so overlap keeps the same source rows.
                int overlap = Math.max(0, stripWidth - shift);
                for (int x = overlap; x < stripWidth; x++)
                    deskew[x] = seed.slope * (left + x - width * .5f);
                for (int y = 0, row = 0; y < localHeight; y++, row += stripWidth) {
                    if (overlap > 0) {
                        System.arraycopy(localGray, row + shift, localGray, row, overlap);
                        System.arraycopy(localLabels, row + shift, localLabels, row, overlap);
                    }
                    for (int x = overlap, at = row + overlap; x < stripWidth; x++, at++) {
                        int worldY = Math.round(first + y + deskew[x]);
                        if (worldY >= 0 && worldY < height) {
                            int source = worldY * width + left + x;
                            localGray[at] = gray[source];
                            localLabels[at] = labels[source];
                        } else {
                            localGray[at] = (byte) 255;
                            localLabels[at] = 0;
                        }
                    }
                }
            }
            int firstNewColumn = reuseStrength ? stripWidth - shift : 0;
            projectStripColumns(localGray, localLabels, stripWidth, flank,
                    firstNewColumn, stripWidth, semantic, contrasted, 1, !reuseStrength);
            var semanticProposals =
                    RawStaffLineDetector.detectFromStrength(semantic, minimumStrength, localHeight);
            List<RawStaffLineDetector.StaffLines> contrastProposals = List.of();
            float[] best = null;
            float bestDistance = Float.POSITIVE_INFINITY;
            int semanticSize = semanticProposals.size();
            proposal:
            for (int i = 0; ; i++) {
                if (i == semanticSize) {
                    if (Arrays.equals(semantic, contrasted)) break;
                    contrastProposals = RawStaffLineDetector.detectFromStrength(
                            contrasted, minimumStrength, localHeight);
                }
                if (i >= semanticSize + contrastProposals.size()) break;
                var lines = i < semanticSize
                        ? semanticProposals.get(i)
                        : contrastProposals.get(i - semanticSize);
                if (i >= semanticSize) {
                    for (var previous : semanticProposals) {
                        if (lines.gap() == previous.gap() && Arrays.equals(lines.rows(), previous.rows()))
                            continue proposal;
                    }
                }
                if (lines.gap() < minimumGap
                        || lines.gap() > maximumGap
                        || Math.abs(lines.bottom() + first - seed.bottom) > bottomTolerance
                        || Math.abs(lines.top() + first - seed.top) > topTolerance
                        || !fivePrintedRules(
                                localGray,
                                stripWidth,
                                localHeight,
                                lines.rows(),
                                0,
                                lines.gap(),
                                0)) continue;
                float[] refined =
                        fittedRules(localGray, stripWidth, localHeight, lines.rows(), lines.gap());
                if (refined == null) continue;
                float distance = Math.abs(refined[0] + first - seed.bottom);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = refined;
                    if (distance == 0f) break;
                }
            }
            if (best != null && (samples.isEmpty() || centerX > samples.get(samples.size() - 1)[0])) {
                samples.add(new float[] {
                    centerX,
                    best[0] + first + seed.slope * (centerX - width * .5f),
                    best[1]
                });
            }
        }
        if (samples.size() < 6) return null;
        int pairs = samples.size() * (samples.size() - 1) / 2;
        float[] bottomSlopes = new float[pairs], gapSlopes = new float[pairs];
        sampleSlopes(samples, bottomSlopes, gapSlopes);
        float bottomSlope = median(bottomSlopes), gapSlope = median(gapSlopes);
        float[] bases = new float[samples.size()];
        float bottomBase = sampleBase(samples, 1, bottomSlope, bases),
                gapBase = sampleBase(samples, 2, gapSlope, bases);
        samples.removeIf(
                p ->
                        Math.abs(p[1] - bottomBase - bottomSlope * p[0]) > seed.gap * .35f
                                || Math.abs(p[2] - gapBase - gapSlope * p[0])
                                        > Math.max(.3f, seed.gap * .06f));
        if (samples.size() < 6
                || samples.get(samples.size() - 1)[0] - samples.get(0)[0] < width * .5f)
            return null;
        return StaffPitchTrack.fromVerifiedSamples(samples);
    }

    private static void projectStripColumns(
            byte[] gray, byte[] labels, int width, int flank, int firstColumn, int lastColumn,
            int[] semantic, int[] contrasted, int sign, boolean replace) {
        int flankOffset = flank * width;
        for (int y = flank; y < semantic.length - flank; y++) {
            int semanticCount = 0, contrastCount = 0;
            int row = y * width;
            for (int at = row + firstColumn, end = row + lastColumn; at < end; at++) {
                int ink = gray[at] & 255;
                if (labels[at] == OmrMeasurePostProcessor.STAFF) semanticCount++;
                if (ink <= 238
                        && (gray[at - flankOffset] & 255) >= ink + 12
                        && (gray[at + flankOffset] & 255) >= ink + 12)
                    contrastCount++;
            }
            semantic[y] = (replace ? 0 : semantic[y]) + sign * semanticCount;
            contrasted[y] = (replace ? 0 : contrasted[y]) + sign * contrastCount;
        }
    }

    private static float[] fittedRules(byte[] gray, int width, int height, int[] rows, float gap) {
        int probe = Math.max(2, Math.round(gap * .32f));
        int radius = Math.max(1, Math.round(gap * .10f));
        int probeOffset = probe * width;
        float[] centers = new float[5];
        for (int line = 0; line < 5; line++) {
            int firstRow = Math.max(probe, rows[line] - radius);
            int lastRow = Math.min(height - 1 - probe, rows[line] + radius);
            if (firstRow > lastRow) return null;
            int firstOffset = firstRow * width;
            double weighted = 0, weights = 0;
            for (int x = 0; x < width; x++)
                for (int y = firstRow, at = firstOffset + x; y <= lastRow; y++, at += width) {
                    int ink = gray[at] & 255;
                    if (ink > 238) continue;
                    int above = gray[at - probeOffset] & 255;
                    if (above < ink + 12) continue;
                    int below = gray[at + probeOffset] & 255;
                    if (below >= ink + 12) {
                        double weight = (above + below) * .5 - ink;
                        weighted += y * weight;
                        weights += weight;
                    }
                }
            if (weights == 0) return null;
            centers[line] = (float) (weighted / weights);
        }
        float mean = 0, spacing = 0;
        for (float center : centers) mean += center * .2f;
        for (int i = 0; i < 5; i++) spacing += (i - 2) * centers[i] * .1f;
        for (int i = 0; i < 5; i++)
            if (Math.abs(centers[i] - (mean + (i - 2) * spacing)) > gap * .12f) return null;
        return spacing >= 3 ? new float[] {mean + spacing * 2, spacing} : null;
    }

    private static void sampleSlopes(List<float[]> samples, float[] bottom, float[] gap) {
        int next = 0;
        for (int i = 0; i < samples.size(); i++) {
            float[] a = samples.get(i);
            for (int j = i + 1; j < samples.size(); j++) {
                float[] b = samples.get(j);
                float distance = b[0] - a[0];
                bottom[next] = (b[1] - a[1]) / distance;
                gap[next] = (b[2] - a[2]) / distance;
                next++;
            }
        }
    }

    private static float sampleBase(
            List<float[]> samples, int field, float slope, float[] bases) {
        for (int i = 0; i < bases.length; i++) {
            float[] sample = samples.get(i);
            bases[i] = sample[field] - slope * sample[0];
        }
        return median(bases);
    }

    private static float median(float[] values) {
        Arrays.sort(values);
        return values[values.length / 2];
    }

    static List<Seed> detect(byte[] labels, byte[] gray, int width, int height) {
        List<Seed> seeds = new ArrayList<>();
        for (Evidence evidence : detectEvidence(labels, gray, width, height))
            seeds.add(evidence.seed());
        return List.copyOf(seeds);
    }

    static List<Evidence> detectEvidence(byte[] labels, byte[] gray, int width, int height) {
        var memo = boundRasters(labels, gray, width, height);
        if (memo == null) return detectEvidenceUncached(labels, gray, width, height);
        if (memo.evidence == null)
            memo.evidence = detectEvidenceUncached(labels, gray, width, height);
        return memo.evidence;
    }

    private static List<Evidence> detectEvidenceUncached(
            byte[] labels, byte[] gray, int width, int height) {
        if (labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || (long) width * height != labels.length
                || labels.length != gray.length) return List.of();
        int left = Math.round(width * .08f), right = Math.round(width * .94f);
        int minimum = Math.max(10, width / 80), hole = Math.max(3, width / 170);
        int margin = Math.max(8, width / 50);
        int maximumEnvelope = Math.max(width / 3, height / 4);
        List<Evidence> result = new ArrayList<>();
        int first = -1, lastInk = -1, total = 0;
        for (int y = 0, row = 0; y <= height; y++, row += width) {
            int count = y < height
                    ? StaffLabelProjection.countStaffLabels(labels, row + left, row + right) : 0;
            boolean ink = count >= minimum;
            if (ink) {
                if (first < 0) first = y;
                lastInk = y;
                total += count;
            }
            if (first >= 0 && ((!ink && y - lastInk > hole) || y == height)) {
                if (lastInk - first >= hole
                        && lastInk - first < maximumEnvelope
                        && total >= width * 2)
                    recover(
                            labels,
                            gray,
                            width,
                            height,
                            Math.max(0, first - margin),
                            Math.min(height, lastInk + margin + 1),
                            result);
                first = -1;
                lastInk = -1;
                total = 0;
            }
        }
        result.sort(Comparator.comparingDouble(value -> value.seed().top()));
        return List.copyOf(result);
    }

    private static void recover(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int first,
            int last,
            List<Evidence> result) {
        int localHeight = last - first;
        if (localHeight <= 0) return;
        int offset = first * width;
        float[] alternate = new float[1];
        float slope = StaffLabelProjection.regionalSlope(labels, offset, width, localHeight, alternate);
        int[] projection = new int[localHeight];
        StaffLabelProjection.projectStaffLabels(labels, offset, width, localHeight, slope, projection);
        int minimum = Math.max(10, width / 80);
        var frames = RawStaffLineDetector.detectFromStrength(projection, minimum, localHeight);
        if (alternate[0] != 0 && frames.size() == 1) {
            int[] other = new int[localHeight];
            StaffLabelProjection.projectStaffLabels(labels, offset, width, localHeight, alternate[0], other);
            var proposed = RawStaffLineDetector.detectFromStrength(other, minimum, localHeight);
            // Keep the original angle if the endpoints already agree or
            // the alternative changes scale rather than translating the frame.
            if (proposed.size() == 1 && translated(frames.get(0), proposed.get(0))
                    && preferInkSlope(gray, offset, width, localHeight, slope, alternate[0])) {
                projection = other;
                frames = proposed;
                slope = alternate[0];
            }
        }
        for (var lines : frames) {
            lines = alignLowerRule(lines, projection, gray, width, first, slope);
            Seed candidate =
                    new Seed(lines.top() + first, lines.bottom() + first, lines.gap(), slope);
            boolean represented = false;
            float center = (candidate.top + candidate.bottom) * .5f;
            for (Evidence oldEvidence : result) {
                Seed old = oldEvidence.seed();
                float gap = Math.min(old.gap, candidate.gap);
                if (Math.abs((old.top + old.bottom) * .5f - center) <= gap * 2
                        && Math.abs(old.gap - candidate.gap) <= gap * .18f) {
                    represented = true;
                    break;
                }
            }
            if (!represented
                    && fivePrintedRules(gray, width, height, lines.rows(), first, lines.gap(), slope))
                result.add(new Evidence(candidate, lines.rows(), first));
        }
    }

    static boolean translated(RawStaffLineDetector.StaffLines a, RawStaffLineDetector.StaffLines b) {
        int shift = b.top() - a.top();
        return Math.abs(shift) == 1 && b.bottom() - a.bottom() == shift;
    }

    // A symbol crossing a rule can move a nearly tied projection by one
    // angular step. Compare the two deskewed ink profiles only for that tie.
    static boolean preferInkSlope(byte[] gray, int offset, int width, int height,
            float chosen, float other) {
        int[] a = new int[height], b = new int[height];
        for (int x = 0; x < width; x++) {
            int u = Math.round(chosen * (x - width * .5f));
            int v = Math.round(other * (x - width * .5f));
            for (int y = 0, p = offset + x; y < height; y++, p += width) {
                if ((gray[p] & 255) >= 150) continue;
                if (y >= u && y - u < height) a[y - u]++;
                if (y >= v && y - v < height) b[y - v]++;
            }
        }
        long first = 0, second = 0;
        for (int y = 0; y < height; y++) {
            first += (long) a[y] * a[y];
            second += (long) b[y] * b[y];
        }
        return second > first * 1.01;
    }

    // Contact with a symbol can move the semantic peak of the last rule.
    // Resolve a tie only when the other printed rules establish the offset.
    static RawStaffLineDetector.StaffLines alignLowerRule(
            RawStaffLineDetector.StaffLines lines, int[] strength, byte[] gray,
            int width, int offset, float slope) {
        int bottom = lines.bottom();
        if (lines.gap() < 10 || lines.gap() > 26 || bottom + 2 >= strength.length
                || strength[bottom] < width / 6) return lines;
        // Adjacent candidates must tie to within one column. Two separated
        // candidates instead require distinct peaks with a clear valley.
        boolean adjacent = Math.abs(strength[bottom] - strength[bottom + 1]) <= 1;
        boolean split = strength[bottom + 1] < .85f * strength[bottom]
                && Math.abs(strength[bottom] - strength[bottom + 2]) <= .05f * strength[bottom];
        if (!adjacent && !split) return lines;
        int shift = adjacent ? 1 : 2;
        int topInk = lines.top() + offset - shift;
        if (peakOffset(gray, width, topInk + shift, slope) != -shift
                || peakOffset(gray, width, bottom + offset, slope) != 0) return lines;
        int[] rows = lines.rows();
        int agreeing = 1;
        float gap = (bottom + offset - topInk) * .25f;
        // An exact horizontal tie can be resolved by the whole printed
        // frame. Deskew rounds rows, so require actual offset agreement there.
        boolean straight = slope == 0 && adjacent && strength[bottom] == strength[bottom + 1];
        for (int i = 1; i < 4; i++) {
            int y = rows[i] + offset;
            int delta = peakOffset(gray, width, y, slope);
            if (delta == -shift) agreeing++;
            if (Math.abs(y + delta - (topInk + i * gap)) > .5f) straight = false;
        }
        if (agreeing < 3 && !straight) return lines;
        int[] corrected = rows.clone();
        corrected[4] += shift;
        return new RawStaffLineDetector.StaffLines(corrected, gap);
    }

    private static int peakOffset(byte[] gray, int width, int center, float slope) {
        int best = width / 3, offset = -5;
        int height = gray.length / width;
        int[] ink = new int[9];
        for (int x = 0; x < width; x++) {
            int start = center - 4 + Math.round(slope * (x - width * .5f));
            for (int j = Math.max(0, -start); j < 9 && start + j < height; j++)
                if ((gray[(start + j) * width + x] & 255) < 150) ink[j]++;
        }
        for (int j = 0; j < ink.length; j++) {
            if (ink[j] > best) {
                best = ink[j];
                offset = j - 4;
            }
        }
        return offset;
    }

    /** Each of the five proposed rules needs its own long, thin raw-ink proof. */
    static boolean fivePrintedRules(
            byte[] gray, int width, int height, int[] rows, int offset, float gap, float slope) {
        if (gray == null
                || width <= 0
                || height <= 0
                || (long) width * height != gray.length
                || rows == null
                || rows.length != 5
                || gap < 3
                || !Float.isFinite(slope)) return false;
        int probe = Math.max(2, Math.round(gap * .32f));
        int radius = Math.max(0, Math.round(gap * .10f));
        int minimum = Math.max(24, Math.round(width * .08f));
        int minimumRun = Math.max(8, Math.round(gap * 3));
        if (width < minimum || width < minimumRun) return false;
        int probeOffset = probe * width;
        float middle = width * .5f;
        boolean level = slope == 0f;
        for (int line : rows) {
            int count = 0, run = 0;
            boolean longRun = false;
            int base = line + offset;
            int levelCenter = Math.round((float) base);
            int levelFirstRow = (int) Math.max(probe, (long) levelCenter - radius);
            int levelLastRow = (int) Math.min(height - 1 - probe, (long) levelCenter + radius);
            if (level && levelFirstRow > levelLastRow) return false;
            for (int x = 0; x < width; x++) {
                int center = level ? levelCenter : Math.round(base + slope * (x - middle));
                boolean supported = false;
                int firstRow = level ? levelFirstRow : (int) Math.max(probe, (long) center - radius);
                int lastRow = level ? levelLastRow
                        : (int) Math.min(height - 1 - probe, (long) center + radius);
                for (int y = firstRow, at = firstRow * width + x;
                        y <= lastRow; y++, at += width) {
                    int ink = gray[at] & 255;
                    if (ink <= 238
                            && (gray[at - probeOffset] & 255) >= ink + 12
                            && (gray[at + probeOffset] & 255) >= ink + 12) {
                        supported = true;
                        break;
                    }
                }
                if (supported) {
                    count++;
                    if (!longRun && ++run >= minimumRun) longRun = true;
                } else run = 0;
                if (count >= minimum && longRun) break;
                int remaining = width - 1 - x;
                if (count + remaining < minimum || (!longRun && run + remaining < minimumRun))
                    return false;
            }
            if (count < minimum || !longRun) return false;
        }
        return true;
    }
}
