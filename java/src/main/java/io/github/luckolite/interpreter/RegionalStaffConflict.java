// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A regional window must not reuse established rules without joint five-rule support. */
final class RegionalStaffConflict {
    private static final long MAX_WORK = 2_000_000;

    interface Rules {
        float y(int line, int x);
    }

    /** Reject a shared path with insufficient joint support or a clearly weaker outer rule. */
    static boolean unsupportedAlias(
            byte[] gray,
            int width,
            int height,
            RegionalStaffSeeds.Evidence candidate,
            float priorGap,
            Rules prior) {
        if (gray == null
                || width < 1
                || height < 1
                || (long) width * height != gray.length
                || candidate == null
                || prior == null
                || !Float.isFinite(priorGap)
                || priorGap < 3) return false;
        var seed = candidate.seed();
        float gap = seed.gap();
        if (!Float.isFinite(gap) || gap < 3 || !Float.isFinite(seed.slope())) return false;
        int[] rows = candidate.rows();
        if (rows.length != 5) return false;
        int radius = Math.max(0, Math.round(gap * .10f));
        int priorRadius = Math.max(0, Math.round(priorGap * .10f));
        // New proof is best-effort: inability to finish cannot change old admission.
        if (radius > 15 || priorRadius > 15) return false;
        int band = radius * 2 + 1;
        int priorBand = priorRadius * 2 + 1;
        long charge = (long) width * (25L * band * band + 10L * band + 5L * priorBand + 100L);
        if (charge > MAX_WORK) return false;
        int probe = Math.max(2, Math.round(gap * .32f));
        int priorProbe = Math.max(2, Math.round(priorGap * .32f));
        int minimum = Math.max(24, Math.round(width * .08f));
        int minimumRun = Math.max(8, Math.round(gap * 3));
        if (width < minimum) return false;
        if (weakerOuterRule(gray, width, height, candidate, rows, priorGap, prior,
                radius, priorRadius, probe, priorProbe)) return true;
        int jointCount = 0;
        int[] lineCount = new int[5], lineRun = new int[5], lineLongest = new int[5];
        int[][] previous = new int[25][band], current = new int[25][band];
        int[] previousCenter = new int[5], center = new int[5];
        int[] counts = new int[25], longest = new int[25];
        int[] candidateInk = new int[5];
        int[] nextColumn = new int[25];
        float[] priorCenter = new float[5];
        int[] roundedPrior = new int[5];
        int[] priorInk = new int[5];
        for (int x = 0; x < width; x++) {
            boolean joint = true;
            for (int line = 0; line < 5; line++) {
                float phase = rows[line] + candidate.offset() + seed.slope() * (x - width * .5f);
                if (!Float.isFinite(phase) || phase < -radius || phase > height - 1L + radius)
                    return false;
                center[line] = Math.round(phase);
                priorCenter[line] = prior.y(line, x);
                if (!Float.isFinite(priorCenter[line])) return false;
                int inkRows = 0;
                for (int k = 0; k < band; k++) {
                    boolean ink =
                            contrasted(gray, width, height, x, center[line] + k - radius, probe);
                    if (ink) inkRows |= 1 << k;
                }
                candidateInk[line] = inkRows;
                joint &= inkRows != 0;
                if (inkRows != 0) {
                    lineCount[line]++;
                    lineLongest[line] = Math.max(lineLongest[line], ++lineRun[line]);
                } else lineRun[line] = 0;
            }
            if (joint && ++jointCount >= minimum) {
                // Every jointly supported column also contributes to each individual count.
                boolean complete = true;
                for (int run : lineLongest) complete &= run >= minimumRun;
                if (complete) return false;
            }
            for (int line = 0; line < 5; line++) roundedPrior[line] = Math.round(priorCenter[line]);
            // Inclusive search bands must be disjoint: each candidate pixel can
            // otherwise cause up to five separately charged predecessor scans.
            for (int one = 0; one < 5; one++)
                for (int two = one + 1; two < 5; two++)
                    if (Math.abs((long) roundedPrior[one] - roundedPrior[two]) <= 2L * priorRadius)
                        return false;
            boolean priorJoint = true;
            for (int line = 0; line < 5; line++) {
                int inkRows = 0;
                for (int p = 0; p < priorBand; p++) {
                    long y = (long) roundedPrior[line] + p - priorRadius;
                    boolean ink =
                            y >= 0
                                    && y < height
                                    && contrasted(gray, width, height, x, (int) y, priorProbe);
                    if (ink) inkRows |= 1 << p;
                }
                priorInk[line] = inkRows;
                priorJoint &= inkRows != 0;
            }
            if (!priorJoint) continue;
            for (int line = 0; line < 5; line++) {
                if (candidateInk[line] == 0) continue;
                for (int oldLine = 0; oldLine < 5; oldLine++) {
                    long shift = (long) roundedPrior[oldLine] - priorRadius - center[line] + radius;
                    if (shift >= band || shift <= -priorBand) continue;
                    int aligned = shift >= 0 ? priorInk[oldLine] << (int) shift
                            : priorInk[oldLine] >>> (int) -shift;
                    int shared = candidateInk[line] & aligned;
                    if (shared == 0) continue;
                    int pair = line * 5 + oldLine;
                    boolean adjacent = nextColumn[pair] == x && x != 0;
                    nextColumn[pair] = x + 1;
                    counts[pair]++;
                    int[] lengths = current[pair];
                    java.util.Arrays.fill(lengths, 0);
                    while (shared != 0) {
                        int k = Integer.numberOfTrailingZeros(shared);
                        shared &= shared - 1;
                        int length = 1;
                        if (adjacent) {
                            long offset = (long) center[line] - previousCenter[line] + k;
                            int first = (int) Math.min(band, Math.max(0L, offset - 1));
                            int last = (int) Math.max(-1L, Math.min(band - 1L, offset + 1));
                            for (int j = first; j <= last; j++)
                                length = Math.max(length, previous[pair][j] + 1);
                        }
                        lengths[k] = length;
                        longest[pair] = Math.max(longest[pair], length);
                    }
                }
            }
            int[][] swap = previous;
            previous = current;
            current = swap;
            System.arraycopy(center, 0, previousCenter, 0, 5);
        }
        // The producer already requires each individual rule's count/run.
        // Only simultaneous five-rule run continuity is deliberately unnecessary.
        boolean supported = jointCount >= minimum;
        for (int line = 0; line < 5; line++)
            supported &= lineCount[line] >= minimum && lineLongest[line] >= minimumRun;
        if (supported) return false;
        for (int pair = 0; pair < 25; pair++)
            if (counts[pair] >= minimum && longest[pair] >= minimumRun) return true;
        return false;
    }

    // Two five-line grids can share four rails when a hairpin or ledger
    // crosses the fifth slot. Compare the competing outer rules over the
    // whole system before accepting a short region of joint support.
    private static boolean weakerOuterRule(byte[] gray, int width, int height,
            RegionalStaffSeeds.Evidence candidate, int[] rows, float priorGap, Rules prior,
            int radius, int priorRadius, int probe, int priorProbe) {
        if (width < 96) return false;
        var seed = candidate.seed();
        float gap = seed.gap();
        int mid = width / 2;
        float displacement = (rows[2] + candidate.offset() - prior.y(2, mid)) / priorGap;
        if (!(Math.abs(Math.abs(displacement) - 1) < .24f && Math.abs(gap - priorGap) < priorGap * .09f))
            return false;
        int oldOuter = displacement > 0 ? 0 : 4;
        int newOuter = 4 - oldOuter;
        int strong = 0, weak = 0, shared = 0;
        for (int i = 0; i < 96; i++) {
            int x = (int) ((i + .5) * width / 96);
            float shift = candidate.offset() + seed.slope() * (x - width * .5f);
            int aligned = 0;
            for (int k = 0; k < 4; k++) {
                int oldLine = k + (oldOuter == 0 ? 1 : 0);
                int newLine = k + (newOuter == 0 ? 1 : 0);
                if (Math.abs(prior.y(oldLine, x) - rows[newLine] - shift) < priorGap * .20f) aligned++;
            }
            if (aligned != 4) continue;
            shared++;
            float outer = prior.y(oldOuter, x);
            if (!(outer >= 0 && outer < height)) return false;
            int y = Math.round(outer);
            for (int j = y - priorRadius; j <= y + priorRadius; j++)
                if (contrasted(gray, width, height, x, j, priorProbe)) { strong++; break; }
            outer = rows[newOuter] + shift;
            if (!(outer >= 0 && outer < height)) return false;
            y = Math.round(outer);
            for (int j = y - radius; j <= y + radius; j++)
                if (contrasted(gray, width, height, x, j, probe)) { weak++; break; }
        }
        return shared >= 80 && strong >= 64 && weak * 2 < strong;
    }

    private static boolean contrasted(byte[] gray, int width, int height, int x, int y, int probe) {
        if ((long) y - probe < 0 || (long) y + probe >= height) return false;
        int ink = gray[y * width + x] & 255;
        return ink <= 238
                && (gray[(y - probe) * width + x] & 255) >= ink + 12
                && (gray[(y + probe) * width + x] & 255) >= ink + 12;
    }
}
