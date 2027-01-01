// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Conservative fallback for stacked music-font numerals that ordinary text OCR omits. */
public final class MeterGlyphMatcher {
    public record Reading(String text, float topScore, float bottomScore) {}

    private record Match(int value, float score) {}

    private record Ranking(Match winner, float runnerScore) {}

    public record Glyph(int width, int height, boolean[] ink) {}

    @FunctionalInterface
    public interface Rasterizer {
        Glyph render(String glyphs, int size);
    }

    private static final int[] NUMERATORS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final int[] DENOMINATORS = {2, 4, 8, 16, 32};
    private static final int[] WHOLE_DENOMINATORS = {1, 2, 4, 8, 16, 32};
    private static final int[] CORE_THRESHOLDS = {60, 75, 90};
    private static final float[] COMPACT_RATIOS = {.8f, .9f};

    private static final String[] GLYPH_TEXT = new String[33];
    static {
        for (int value = 1; value < GLYPH_TEXT.length; value++) {
            char last = (char) (0xe080 + value % 10);
            GLYPH_TEXT[value] = value < 10
                    ? String.valueOf(last)
                    : new String(new char[] {(char) (0xe080 + value / 10), last});
        }
    }

    /** Reuses small raw masks for one fixed, deterministic font rasterizer. */
    static Rasterizer cachedFontRasterizer(Rasterizer render) {
        var masks = Collections.synchronizedMap(
                new LinkedHashMap<FontKey, Glyph>(256, .75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<FontKey, Glyph> eldest) {
                        return size() > 512;
                    }
                });
        return (glyphs, size) -> {
            var key = new FontKey(glyphs, size);
            Glyph mask = masks.get(key);
            if (mask != null) return mask;
            mask = render.render(glyphs, size);
            if (mask.width() > 0 && mask.height() > 0 && mask.ink().length <= 4096)
                masks.put(key, mask);
            return mask;
        };
    }

    private record FontKey(String glyphs, int size) {}

    private final Rasterizer rasterizer;

    public MeterGlyphMatcher(Rasterizer rasterizer) {
        this.rasterizer = java.util.Objects.requireNonNull(rasterizer);
    }

    public Reading read(int[] pixels, int width, int height, int middle, int firstLine, float gap) {
        return read(pixels, width, height, middle, firstLine, gap, "", "");
    }

    public Reading read(
            int[] pixels,
            int width,
            int height,
            int middle,
            int firstLine,
            float gap,
            String upperEvidence,
            String lowerEvidence) {
        return read(
                pixels, width, height, middle, firstLine, gap, upperEvidence, lowerEvidence, null);
    }

    public Reading read(
            int[] pixels,
            int width,
            int height,
            int middle,
            int firstLine,
            float gap,
            String upperEvidence,
            String lowerEvidence,
            boolean[] ignored) {
        Reading original =
                readStandard(
                        pixels,
                        width,
                        height,
                        middle,
                        firstLine,
                        gap,
                        upperEvidence,
                        lowerEvidence,
                        ignored);
        if (!original.text().isBlank()
                || original.topScore() < .65f
                || original.bottomScore() < .65f) return original;
        Reading accepted = null;
        int[] core = new int[pixels.length];
        for (int threshold : CORE_THRESHOLDS) {
            for (int i = 0; i < core.length; i++)
                core[i] = (pixels[i] & 255) < threshold ? 0xff000000 : 0xffffffff;
            Reading retry =
                    readStandard(core, width, height, middle, firstLine, gap, "", "", ignored);
            if (retry.text().isBlank()
                    || (accepted != null && !accepted.text().equals(retry.text()))) {
                var counted = readCounterCorroboratedSixEight(
                        pixels, width, height, middle, firstLine, gap, upperEvidence, lowerEvidence, ignored,
                        original);
                if (!counted.text().isBlank() || accepted != null || ignored != null
                        || !upperEvidence.isBlank() || !lowerEvidence.isBlank()
                        || Math.min(original.topScore(), original.bottomScore()) < .80f
                        || Math.max(original.topScore(), original.bottomScore()) < .84f
                        || gap < 8 || !Float.isFinite(gap)) return counted;
                return lightPair(pixels, core, width, height, middle, firstLine, gap, original);
            }
            if (accepted == null
                    || Math.min(retry.topScore(), retry.bottomScore())
                            < Math.min(accepted.topScore(), accepted.bottomScore()))
                accepted = retry;
        }
        String[] digits = accepted.text().split("/");
        if ((!upperEvidence.isBlank() && !upperEvidence.equals(digits[0]))
                || (!lowerEvidence.isBlank() && !lowerEvidence.equals(digits[1]))) return original;
        return accepted;
    }

    // If one member of a stacked identical pair barely loses its ink,
    // require the same two winners at every nearby foreground cutoff.
    private Reading lightPair(int[] pixels, int[] mask, int width, int height, int middle,
            int firstLine, float gap, Reading original) {
        var top = matches(pixels, width, height, 0, middle, firstLine, gap, NUMERATORS, null, false);
        var bottom = matches(pixels, width, height, middle, height, firstLine, gap, DENOMINATORS, null, false);
        int digit = top.winner().value();
        if (digit != bottom.winner().value() || digit <= 0
                || top.winner().score() - top.runnerScore() < .08f
                || bottom.winner().score() - bottom.runnerScore() < .08f) return original;
        String expected = digit + "/" + digit;
        Reading accepted = null;
        for (int threshold = 154; threshold <= 158; threshold += 2) {
            boolean changed = false;
            for (int i = 0; i < mask.length; i++) {
                int value = pixels[i] & 255;
                if (value >= (threshold == 154 ? 150 : threshold - 2) && value < threshold) changed = true;
                mask[i] = value < threshold ? 0xff000000 : 0xffffffff;
            }
            if (!changed) return original;
            var retry = readAt(mask, width, height, middle, firstLine, gap, "", "", null);
            if (!expected.equals(retry.text())) return original;
            if (accepted == null || Math.min(retry.topScore(), retry.bottomScore())
                    < Math.min(accepted.topScore(), accepted.bottomScore())) accepted = retry;
        }
        return accepted;
    }


    /** Used only after the same complete numeral pair is proved on a second staff. */
    // Internal vote only. Never publish a meter from a partial match alone.
    static final String PARTIAL_SIX_EIGHT = "6/8?";

    Reading readPairedDuple(int[] pixels, int width, int height, int middle, int firstLine, float gap) {
        var upper = matches(pixels, width, height, 0, middle, firstLine, gap,
                NUMERATORS, null, false);
        var lower = matches(pixels, width, height, middle, height, firstLine, gap,
                DENOMINATORS, null, false);
        var top = upper.winner();
        var bottom = lower.winner();
        boolean proved = top.value() == 2 && bottom.value() == 4
                && Math.min(top.score(), bottom.score()) >= .82f
                && top.score() - upper.runnerScore() >= .065f
                && bottom.score() - lower.runnerScore() >= .12f;
        if (proved) return new Reading("2/4", top.score(), bottom.score());
        // A compound duple vote is only consumed with matching copies in a printed header.
        boolean compound = top.value() == 6 && bottom.value() == 8
                && top.score() >= .80f && bottom.score() >= .71f
                && top.score() - upper.runnerScore() >= .03f
                && bottom.score() - lower.runnerScore() >= .045f;
        boolean partial = top.value() == 6 && bottom.value() == 8
                && top.score() >= .79f && bottom.score() >= .71f
                && top.score() - upper.runnerScore() >= .02f
                && bottom.score() - lower.runnerScore() >= .045f;
        return new Reading(compound ? "6/8" : partial ? PARTIAL_SIX_EIGHT : "", top.score(), bottom.score());
    }

    /** Keep font confidence and require independent printed counters for the narrow six/eight tie. */
    private Reading readCounterCorroboratedSixEight(int[] pixels, int width, int height, int middle,
            int firstLine, float gap, String upperEvidence, String lowerEvidence, boolean[] ignored,
            Reading original) {
        if (ignored != null || (!upperEvidence.isBlank() && !upperEvidence.equals("6"))
                || (!lowerEvidence.isBlank() && !lowerEvidence.equals("8"))
                || !RoundedMeterCounters.sixEightTopology(pixels, width, height, firstLine, gap))
            return original;
        int[] core = new int[pixels.length];
        Reading accepted = null;
        for (int threshold : CORE_THRESHOLDS) {
            for (int i = 0; i < core.length; i++)
                core[i] = (pixels[i] & 255) < threshold ? 0xff000000 : 0xffffffff;
            var reading = readAt(core, width, height, middle, firstLine, gap, "6", "8", null);
            if (!"6/8".equals(reading.text())) return original;
            if (accepted == null || Math.min(reading.topScore(), reading.bottomScore())
                    < Math.min(accepted.topScore(), accepted.bottomScore())) accepted = reading;
        }
        return accepted;
    }

    private Reading readStandard(
            int[] pixels,
            int width,
            int height,
            int middle,
            int firstLine,
            float gap,
            String upperEvidence,
            String lowerEvidence,
            boolean[] ignored) {
        Reading original =
                readAt(
                        pixels,
                        width,
                        height,
                        middle,
                        firstLine,
                        gap,
                        upperEvidence,
                        lowerEvidence,
                        ignored);
        if (!original.text().isBlank()
                || !upperEvidence.isBlank()
                || !lowerEvidence.isBlank()
                || !Float.isFinite(gap)
                || gap < 6) return original;
        // Engraved numerals may sit below or above the staff midpoint. Keep the
        // physical rail positions fixed while testing nearby digit boundaries.
        Reading accepted = null;
        int agreeing = 0;
        int step = Math.max(1, Math.round(gap * .14f));
        int radius = Math.round(gap * .8f);
        for (int offset = -radius; offset <= radius; offset += step) {
            if (Math.abs(offset) < step) continue;
            Reading retry =
                    readOffset(pixels, width, height, middle + offset, firstLine, gap, ignored);
            if (retry.text().isBlank()) continue;
            if (accepted != null && !accepted.text().equals(retry.text())) return original;
            if (accepted == null
                    || Math.min(retry.topScore(), retry.bottomScore())
                            > Math.min(accepted.topScore(), accepted.bottomScore()))
                accepted = retry;
            agreeing++;
        }
        return agreeing >= 2 ? accepted : original;
    }

    // Offset voting uses only complete readings. Try the smaller denominator
    // alphabet first and avoid the numerator search when the vote cannot count.
    private Reading readOffset(int[] pixels, int width, int height, int middle,
            int firstLine, float gap, boolean[] ignored) {
        if (width < gap * 1.35f || height < 12 || middle < 6 || middle > height - 6)
            return new Reading("", 0, 0);
        Match bottom = match(pixels, width, height, middle, height, firstLine, gap,
                DENOMINATORS, "", ignored);
        if (bottom.value() == 0) return new Reading("", 0, 0);
        Match top = match(pixels, width, height, 0, middle, firstLine, gap,
                NUMERATORS, "", ignored);
        if (top.value() == 0) return new Reading("", 0, 0);
        return new Reading(top.value() + "/" + bottom.value(), top.score(), bottom.score());
    }

    private Reading readAt(
            int[] pixels,
            int width,
            int height,
            int middle,
            int firstLine,
            float gap,
            String upperEvidence,
            String lowerEvidence,
            boolean[] ignored) {
        return readAt(pixels, width, height, middle, firstLine, gap, upperEvidence,
                lowerEvidence, ignored, DENOMINATORS);
    }

    Reading readWholeDenominator(
            int[] pixels, int width, int height, int middle, int firstLine, float gap,
            boolean[] ignored, String expectedNumerator) {
        var reading = readAt(
                pixels, width, height, middle, firstLine, gap,
                expectedNumerator, "1", ignored, WHOLE_DENOMINATORS);
        return reading.text().endsWith("/1") && Math.min(reading.topScore(), reading.bottomScore()) >= .84f
                ? reading : new Reading("", reading.topScore(), reading.bottomScore());
    }

    private Reading readAt(
            int[] pixels, int width, int height, int middle, int firstLine, float gap,
            String upperEvidence, String lowerEvidence, boolean[] ignored, int[] denominators) {
        if (ignored != null && ignored.length != pixels.length)
            throw new IllegalArgumentException("Meter exclusion size");
        if (width < gap * 1.35f || height < 12 || middle < 6 || middle > height - 6)
            return new Reading("", 0, 0);
        Match top =
                match(
                        pixels,
                        width,
                        height,
                        0,
                        middle,
                        firstLine,
                        gap,
                        NUMERATORS,
                        upperEvidence,
                        ignored);
        Match bottom =
                match(
                        pixels,
                        width,
                        height,
                        middle,
                        height,
                        firstLine,
                        gap,
                        denominators,
                        lowerEvidence,
                        ignored);
        if (top.value() == 0 || bottom.value() == 0)
            return new Reading("", top.score(), bottom.score());
        return new Reading(top.value() + "/" + bottom.value(), top.score(), bottom.score());
    }

    private Match match(
            int[] pixels,
            int width,
            int height,
            int first,
            int last,
            int firstLine,
            float gap,
            int[] values,
            String corroborated,
            boolean[] ignored) {
        var normal =
                matches(
                        pixels,
                        width,
                        height,
                        first,
                        last,
                        firstLine,
                        gap,
                        values,
                        ignored,
                        false);
        Match winner = normal.winner();
        if (winner.value() == 0) return winner;
        if (accepts(winner.value(), winner.score(), normal.runnerScore(), corroborated))
            return winner;
        if (winner.score() >= .80f) {
            var weighted =
                    matches(
                            pixels,
                            width,
                            height,
                            first,
                            last,
                            firstLine,
                            gap,
                            values,
                            ignored,
                            true);
            Match retry = weighted.winner();
            if (retry.value() == winner.value()
                    && retry.score() >= winner.score() + .05f
                    && accepts(retry.value(), retry.score(), weighted.runnerScore(), corroborated))
                return retry;
        }
        // A narrow engraving can preserve the winning digit while missing a uniform-size template.
        // Keep the original identity and confidence/separation requirements for this bounded retry.
        if (winner.score() >= .80f) {
            Match compactBest = null;
            for (float ratio : COMPACT_RATIOS) {
                var compact =
                        matches(
                                pixels,
                                width,
                                height,
                                first,
                                last,
                                firstLine,
                                gap,
                                values,
                                ignored,
                                false,
                                ratio);
                Match retry = compact.winner();
                if (retry.value() != winner.value()
                        || retry.score() < winner.score() + .03f
                        || !accepts(
                                retry.value(), retry.score(), compact.runnerScore(), corroborated))
                    continue;
                if (compactBest == null || retry.score() > compactBest.score()) compactBest = retry;
            }
            if (compactBest != null) return compactBest;
        }
        return new Match(0, winner.score());
    }

    private Ranking matches(
            int[] pixels,
            int width,
            int height,
            int first,
            int last,
            int firstLine,
            float gap,
            int[] values,
            boolean[] ignored,
            boolean bold) {
        return matches(
                pixels,
                width,
                height,
                first,
                last,
                firstLine,
                gap,
                values,
                ignored,
                bold,
                1f);
    }

    private Ranking matches(
            int[] pixels,
            int width,
            int height,
            int first,
            int last,
            int firstLine,
            float gap,
            int[] values,
            boolean[] ignored,
            boolean bold,
            float widthRatio) {
        int h = last - first;
        int railRadius = Math.max(1, Math.round(gap * .12f));
        int[] rails = new int[5];
        for (int n = 0; n < rails.length; n++) rails[n] = Math.round(firstLine + n * gap);

        int words = (width + Long.SIZE - 1) / Long.SIZE;
        long[] sourceBits = new long[words * h], validBits = new long[words * h];
        int sourceCount = packRows(pixels, ignored, width, first, h, rails, railRadius,
                words, sourceBits, validBits);
        if (sourceCount < gap * 3) return new Ranking(new Match(0, 0), 0);
        long[] glyphRows = new long[(words + 3) * (h + 8)];
        long[] shiftedRows = new long[words * (h + 8)];
        int[] columns = words == 1 ? columnCounts(sourceBits) : null;
        int[] glyphColumns = words == 1 ? new int[Long.SIZE] : null;
        int winner = 0;
        float winningScore = -1, runnerScore = 0;
        int minSize = Math.round(gap * 2.1f), maxSize = Math.round(gap * 5.15f);
        int sizeStep = Math.max(2, Math.round(gap * .18f));
        for (int value : values) {
            // Only the top two scores survive. A tie with the leader still
            // raises the runner-up and must count against the confidence gap.
            float best = runnerScore;
            String glyphs = GLYPH_TEXT[value];
            for (int size = minSize; size <= maxSize; size += sizeStep) {
                Glyph glyph = rasterizer.render(glyphs, size);
                if (widthRatio != 1f) glyph = widthScaled(glyph, widthRatio);
                if (bold) glyph = weighted(glyph);
                int gw = glyph.width(), gh = glyph.height();
                if (gw < 1 || gh < 1 || gw > width + 8 || gh > h + 8) continue;
                if (words == 1 && gw <= Long.SIZE) {
                    best = bestPackedInk(glyph, width, sourceCount, sourceBits, validBits,
                            columns, glyphColumns, glyphRows, shiftedRows, best);
                    continue;
                }
                best = bestPackedWideInk(glyph, width, sourceCount, sourceBits, validBits,
                        glyphRows, shiftedRows, best);
            }
            if (best > winningScore) {
                runnerScore = Math.max(0, winningScore);
                winner = value;
                winningScore = best;
            } else if (best > runnerScore) {
                runnerScore = best;
            }
        }
        return new Ranking(new Match(winner, winningScore), runnerScore);
    }

    private static int packRows(
            int[] pixels, boolean[] ignored, int width, int first, int h, int[] rails,
            int railRadius, int words, long[] sourceBits, long[] validBits) {
        int sourceCount = 0;
        for (int y = 0, page = first * width; y < h; y++, page += width) {
            if (onRail(first + y, rails, railRadius)) continue;
            for (int word = 0; word < words; word++) {
                long ink = 0, visible = 0;
                int start = word * Long.SIZE;
                int end = Math.min(width, start + Long.SIZE);
                for (int x = start; x < end; x++) {
                    if (ignored != null && ignored[page + x]) continue;
                    long bit = 1L << x;
                    visible |= bit;
                    if ((pixels[page + x] & 255) < 150) ink |= bit;
                }
                int index = y * words + word;
                sourceBits[index] = ink;
                validBits[index] = visible;
                sourceCount += Long.bitCount(ink);
            }
        }
        return sourceCount;
    }

    private static boolean onRail(int row, int[] rails, int radius) {
        for (int rail : rails) if (Math.abs(row - rail) <= radius) return true;
        return false;
    }

    private static long[] maskedInk(long[] source, long[] valid) {
        long[] ink = new long[source.length];
        for (int i = 0; i < ink.length; i++) ink[i] = source[i] & valid[i];
        return ink;
    }

    static float bestPacked(Glyph glyph, int width, int sourceCount, long[] source, long[] valid) {
        long[] ink = maskedInk(source, valid);
        return bestPackedInk(glyph, width, sourceCount, ink, valid, columnCounts(ink), new int[Long.SIZE],
                new long[glyph.height()], new long[glyph.height()], 0);
    }

    static float bestPackedWide(Glyph glyph, int width, int sourceCount, long[] source, long[] valid) {
        int words = (width + Long.SIZE - 1) / Long.SIZE;
        return bestPackedWideInk(glyph, width, sourceCount, maskedInk(source, valid), valid,
                new long[(words + 3) * glyph.height()], new long[words * glyph.height()], 0);
    }

    // Every size and digit in a crop shares the same horizontal source-ink bounds.
    private static int[] columnCounts(long[] source) {
        int[] columns = new int[Long.SIZE];
        for (long row : source) {
            for (; row != 0; row &= row - 1)
                columns[Long.numberOfTrailingZeros(row)]++;
        }
        return columns;
    }

    private static float bestPackedInk(
            Glyph glyph, int width, int sourceCount, long[] source, long[] valid,
            int[] columns, int[] glyphColumns, long[] rows, long[] shifted, float best) {
        int gw = glyph.width(), gh = glyph.height(), height = source.length;
        java.util.Arrays.fill(glyphColumns, 0, gw, 0);
        int glyphInk = 0;
        for (int y = 0, i = 0; y < gh; y++) {
            long bits = 0;
            for (int x = 0; x < gw; x++, i++) {
                if (glyph.ink()[i]) {
                    bits |= 1L << x;
                    glyphColumns[x]++;
                }
            }
            rows[y] = bits;
            glyphInk += Long.bitCount(bits);
        }
        if (sourceCount <= 1 << 23 && glyphInk < sourceCount && cannotBeat(glyphInk, sourceCount + glyphInk, best)) return best;
        int[] targets = interiorTargets(width, gw, gh, height, rows, valid);
        int[] rectangleInk = targets == null ? null : new int[height + 1];

        for (int dx = -4; dx <= Math.min(width - 1, width - gw + 4); dx++) {
            // Vertical shifts cannot move ink between columns. Each column can
            // match at most its smaller ink count, even before clipping and masking.
            // The optimistic Dice score assumes no other target ink survives.
            int possible = 0;
            for (int x = Math.max(0, -dx), end = Math.min(gw, width - dx); x < end; x++)
                possible += Math.min(columns[x + dx], glyphColumns[x]);
            if (sourceCount <= 1 << 23 && cannotBeat(possible, sourceCount + possible, best)) continue;
            boolean interior = targets != null && dx >= 0 && dx + gw <= width;
            if (interior) {
                long span = (-1L >>> (Long.SIZE - gw)) << dx;
                for (int y = 0; y < height; y++)
                    rectangleInk[y + 1] = rectangleInk[y] + Long.bitCount(source[y] & span);
            }
            for (int y = 0; y < gh; y++) {
                shifted[y] = dx < 0 ? rows[y] >>> -dx : rows[y] << dx;
            }
            if (interior) {
                for (int dy = -4; dy <= height - gh + 4; dy++) {
                    int first = Math.max(0, -dy), end = Math.min(gh, height - dy);
                    if (first >= end) continue;
                    int target = targets[dy + 4];
                    int denom = Math.max(1, sourceCount + target);
                    int upper = Math.min(Math.min(target, possible),
                            rectangleInk[end + dy] - rectangleInk[first + dy]);
                    if (cannotBeat(upper, denom, best)) continue;
                    int tp = 0;
                    for (int y = first; y < end; y++)
                        tp += Long.bitCount(shifted[y] & source[y + dy]);
                    best = Math.max(best, 2f * tp / denom);
                }
                continue;
            }
            for (int dy = -4; dy <= height - gh + 4; dy++) {
                int tp = 0, targetCount = 0;
                int end = Math.min(gh, height - dy);
                for (int y = Math.max(0, -dy); y < end; y++) {
                    tp += Long.bitCount(shifted[y] & source[y + dy]);
                    targetCount += Long.bitCount(shifted[y] & valid[y + dy]);
                }
                best = Math.max(best, 2f * tp / Math.max(1, sourceCount + targetCount));
            }
        }
        return best;
    }


    private static boolean cannotBeat(int upper, int denominator, float best) {
        // All operands of the original quotient are exactly represented at normal crop sizes.
        // The binary64 product of this binary32 incumbent and an exact small integer is exact.
        return upper <= 1 << 23 && denominator <= 1 << 24
                ? 2.0 * upper <= (double) best * denominator
                : 2f * upper / denominator <= best;
    }

    /** Unclipped horizontal shifts preserve target counts on full-width visible rows. */
    private static int[] interiorTargets(
            int width, int glyphWidth, int glyphHeight, int height, long[] rows, long[] valid) {
        if (width - glyphWidth < 3 || height - glyphHeight + 9 <= 0) return null;
        long full = -1L >>> (Long.SIZE - width);
        for (long mask : valid)
            if (mask != 0 && mask != full) return null;

        int[] rowCounts = new int[glyphHeight];
        for (int y = 0; y < glyphHeight; y++) rowCounts[y] = Long.bitCount(rows[y]);
        int[] targets = new int[height - glyphHeight + 9];
        for (int dy = -4; dy <= height - glyphHeight + 4; dy++) {
            int count = 0;
            int end = Math.min(glyphHeight, height - dy);
            for (int y = Math.max(0, -dy); y < end; y++)
                if (valid[y + dy] != 0) count += rowCounts[y];
            targets[dy + 4] = count;
        }
        return targets;
    }

    private static float bestPackedWideInk(
            Glyph glyph, int width, int sourceCount, long[] source, long[] valid,
            long[] rows, long[] shifted, float best) {
        int gw = glyph.width(), gh = glyph.height();
        int words = (width + Long.SIZE - 1) / Long.SIZE, height = source.length / words;
        // Zero sentinels permit clipping either edge, including glyphs up to eight
        // pixels wider than the crop. Never carry bits between adjacent rows.
        int stride = (gw + Long.SIZE - 1) / Long.SIZE + 2;
        java.util.Arrays.fill(rows, 0, stride * gh, 0L);
        int ink = 0;
        for (int y = 0, i = 0; y < gh; y++) {
            int row = y * stride + 1;
            for (int x = 0; x < gw; x++, i++) {
                if (!glyph.ink()[i]) continue;
                rows[row + x / Long.SIZE] |= 1L << x;
                ink++;
            }
        }
        // A hit needs one visible target pixel and one source pixel.
        int upper = Math.min(ink, sourceCount);
        if (cannotBeat(upper, Math.max(1, sourceCount + upper), best)) return best;
        for (int dx = -4; dx <= Math.min(width - 1, width - gw + 4); dx++) {
            int first = Math.max(0, dx / Long.SIZE);
            int end = Math.min(words, (dx + gw + Long.SIZE - 1) / Long.SIZE);
            if (first >= end) continue;
            int shift = dx & 63;
            int start = first - (dx >> 6) + 1;
            for (int y = 0; y < gh; y++) {
                int index = y * stride + start;
                for (int w = first; w < end; w++, index++) {
                    shifted[y * words + w] = (rows[index] << shift)
                            | (shift == 0 ? 0 : rows[index - 1] >>> -shift);
                }
            }
            for (int dy = -4; dy <= height - gh + 4; dy++) {
                int tp = 0, target = 0, offset = dy * words;
                int begin = Math.max(0, -dy) * words;
                int limit = Math.min(gh, height - dy) * words;
                if (end - first == 1) {
                    for (int i = begin + first; i < limit; i += words) {
                        tp += Long.bitCount(shifted[i] & source[i + offset]);
                        target += Long.bitCount(shifted[i] & valid[i + offset]);
                    }
                } else if (end - first == words) {
                    for (int i = begin; i < limit; i++) {
                        tp += Long.bitCount(shifted[i] & source[i + offset]);
                        target += Long.bitCount(shifted[i] & valid[i + offset]);
                    }
                } else {
                    for (int row = begin; row < limit; row += words) {
                        for (int i = row + first; i < row + end; i++) {
                            tp += Long.bitCount(shifted[i] & source[i + offset]);
                            target += Long.bitCount(shifted[i] & valid[i + offset]);
                        }
                    }
                }
                best = Math.max(best, 2f * tp / Math.max(1, sourceCount + target));
            }
        }
        return best;
    }

    private static Glyph widthScaled(Glyph glyph, float ratio) {
        int w = Math.max(1, Math.round(glyph.width() * ratio)), h = glyph.height();
        if (glyph.width() < 1 || h < 1) return glyph;
        boolean[] ink = new boolean[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                ink[y * w + x] =
                        glyph.ink()[
                                y * glyph.width()
                                        + Math.min(
                                                glyph.width() - 1,
                                                (int) Math.floor((x + .5) * glyph.width() / w))];
        return new Glyph(w, h, ink);
    }

    /** One-pixel orthogonal stroke expansion models heavier printed ink. */
    private static Glyph weighted(Glyph glyph) {
        int w = glyph.width() + 2, h = glyph.height() + 2;
        boolean[] ink = new boolean[w * h];
        for (int y = 0; y < glyph.height(); y++)
            for (int x = 0; x < glyph.width(); x++)
                if (glyph.ink()[y * glyph.width() + x])
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++)
                            if (Math.abs(dx) + Math.abs(dy) <= 1)
                                ink[(y + 1 + dy) * w + x + 1 + dx] = true;
        return new Glyph(w, h, ink);
    }

    static boolean accepts(int winner, float score, float runnerUp, String corroborated) {
        return score >= .84f
                && (score - runnerUp >= .05f || Integer.toString(winner).equals(corroborated));
    }
}
