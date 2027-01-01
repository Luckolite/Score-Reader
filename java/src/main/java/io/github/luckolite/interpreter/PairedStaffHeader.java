// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Compare both copies of an engraved header, without assuming isolated components. */
final class PairedStaffHeader {
    private PairedStaffHeader() {}

    // Bravura (SIL OFL 1.1, Steinberg Media Technologies GmbH). Ink at ten pixels per staff space, bit zero at the left.
    // U+E050, E062, E260, E262 and E081-E08A at 40 px, coverage > 100/255.
    // The stored baseline offsets are relative to the musical anchor of each glyph.
    private record Shape(int top, int width, int[] rows) {}
    private static final Shape COMMON = new Shape(-10, 17, new int[] {
            0xfc0, 0x30f0, 0x6078, 0xf83c, 0xfc3c, 0xfc3e, 0xfc1e,
            0xfc1f, 0x781f, 0x1f, 0x1f, 0x1f, 0x1001f, 0x1003e,
            0x1803e, 0x803c, 0xc07c, 0x6078, 0x39f0, 0xfc0,
    });
    private static final Shape G = new Shape(-44, 27, new int[] {
            0x60000, 0xf0000, 0x1f8000, 0x1fc000, 0x3fc000, 0x3fe000, 0x37e000, 0x61e000,
            0x60f000, 0x607000, 0x607000, 0x603000, 0x703000, 0x703000, 0x783000, 0x383000,
            0x3c3000, 0x3e3000, 0x1f3000, 0x1fb000, 0xff000, 0xff000, 0x7f800, 0x3fc00,
            0x1fe00, 0xff00, 0x7f80, 0x7fc0, 0x7fe0, 0x4ff0, 0xc7f8, 0xc1f8,
            0xc0fc, 0xc07c, 0x1fc07e, 0x7ff03e, 0xfff81f, 0x1fffc1f, 0x1fffe0f, 0x3fffe0f,
            0x3f19f0f, 0x7c30f07, 0x7c30707, 0x7830707, 0x7830706, 0x783060e, 0x382060e, 0x3860c0c,
            0x386381c, 0x1c62038, 0xe60070, 0x7e01e0, 0x1fff80, 0xffc00, 0xc0000, 0xc0000,
            0xc0000, 0xc0000, 0x80000, 0x180700, 0x180fc0, 0x181fc0, 0x181fe0, 0x181fe0,
            0x181fe0, 0xc1fe0, 0xc0fc0, 0x603c0, 0x38380, 0x1ff00, 0x1000,
    });
    private static final Shape F = new Shape(-11, 29, new int[] {
            0xc00, 0xffc0, 0x3f0f0, 0x7c038, 0xe0fc018, 0xf1f800c, 0xf1f800e, 0xf3f00fe,
            0x3f01fe, 0x3f03fe, 0x3f03fe, 0x3f03fe, 0x3f03fc, 0x3f03fc, 0xf3f01f8, 0xf3f0000,
            0xf3f0000, 0xe1f0000, 0x1f8000, 0x1f8000, 0xf8000, 0xf8000, 0x7c000, 0x7c000,
            0x3e000, 0x1e000, 0xf000, 0x7800, 0x3c00, 0x1e00, 0xf00, 0x380,
            0x1e0, 0x70, 0x1c, 0xe, 0x0,
    });
    private static final Shape FLAT = new Shape(-18, 10, new int[] {
            0x0, 0x3, 0x3, 0x3, 0x3, 0x3, 0x3, 0x3,
            0x3, 0x3, 0x3, 0x3, 0x7b, 0xff, 0x1e7, 0x1c3,
            0x1c3, 0x1c3, 0xc3, 0xe3, 0x73, 0x3b, 0xf, 0x7,
            0x3,
    });
    private static final Shape SHARP = new Shape(-14, 10, new int[] {
            0x80, 0x80, 0x84, 0x84, 0x84, 0x284, 0x3c4, 0x3fc,
            0x3fe, 0x1ff, 0xff, 0x8f, 0x87, 0x84, 0x84, 0x384,
            0x3c4, 0x3fc, 0x3fe, 0xff, 0xdf, 0x87, 0x84, 0x84,
            0x84, 0x84, 0x4, 0x4,
    });
    private static final Shape N1 = new Shape(-10, 13, new int[] {
            0x0, 0x7e0, 0x7f0, 0x7f0, 0x7f8, 0x7f8, 0x7fc, 0x7fc,
            0x7ee, 0x7e6, 0x7e2, 0x7e0, 0x7e0, 0x7e0, 0x7e0, 0x7e0,
            0x7e0, 0x7e0, 0x7f0, 0x1ff8, 0x0,
    });
    private static final Shape N2 = new Shape(-10, 18, new int[] {
            0x1fe0, 0x7e38, 0xf81c, 0xf83e, 0x1f87e, 0x1f87e, 0x1f87e, 0x1f87e,
            0xfc3c, 0xfe00, 0x3f00, 0xf80, 0x1c0, 0x10060, 0x18ff8, 0x1fff8,
            0xfffc, 0xfffe, 0x7f8e, 0x3f06, 0x0,
    });
    private static final Shape N3 = new Shape(-10, 17, new int[] {
            0x7e0, 0x1ff8, 0x3c1c, 0x7c7e, 0x7c7e, 0x7c7e, 0x7c7c, 0x3e10,
            0x1f80, 0xfe0, 0x3f00, 0x7e00, 0xfc3c, 0xfc7e, 0xfc7e, 0xfc7e,
            0xfc3e, 0x7e3e, 0x3ffc, 0x7f0,
    });
    private static final Shape N4 = new Shape(-10, 19, new int[] {
            0x1fc0, 0x1fc0, 0xfc0, 0xfc0, 0x67c0, 0x73e0, 0x79e0, 0x7df0,
            0x7ef0, 0x7e78, 0x7e38, 0x7e1c, 0x7e0e, 0x3fffe, 0x3fffe, 0x7e00,
            0x7e00, 0x7e00, 0xff80, 0x1ff80,
    });
    private static final Shape N5 = new Shape(-10, 16, new int[] {
            0x1c3c, 0x3ffc, 0x1ffc, 0x1ffc, 0x7fc, 0x4, 0x6, 0x7e6,
            0x1ffe, 0x3f0e, 0x3e06, 0x7e00, 0x7c3c, 0x7c7e, 0x7c7e, 0x7c7e,
            0x7e7e, 0x3e3e, 0x3f1c, 0xff8, 0x3e0,
    });
    private static final Shape N6 = new Shape(-10, 17, new int[] {
            0x1f80, 0x38e0, 0x7c70, 0x7c78, 0x7c7c, 0x7c7c, 0x183e, 0x3e,
            0x1f3e, 0x3ffe, 0x7cfe, 0xf87e, 0xf87e, 0x1f87e, 0x1f87c, 0xf87c,
            0xf878, 0x7c78, 0x3cf0, 0x1fc0,
    });
    private static final Shape N7 = new Shape(-10, 18, new int[] {
            0x101e0, 0x187f2, 0x1cffe, 0x1fffe, 0xfffe, 0xffc6, 0xff02, 0x6402,
            0x7000, 0x3800, 0x3c00, 0x3e00, 0x1f00, 0x1f80, 0x1fc0, 0xfc0,
            0xfe0, 0xfe0, 0xfe0, 0xfe0,
    });
    private static final Shape N8 = new Shape(-11, 17, new int[] {
            0x0, 0xfe0, 0x3878, 0x701c, 0xe01e, 0xe01e, 0xe03e, 0xe07e,
            0x73fe, 0x3ffc, 0x3ffc, 0x7ff0, 0xfff8, 0x1ff9c, 0x1fc0e, 0x1f806,
            0x1f006, 0xf006, 0xf00e, 0x781c, 0x3ef8, 0xfe0,
    });
    private static final Shape N9 = new Shape(-10, 17, new int[] {
            0xfe0, 0x1ef8, 0x3c7c, 0x7c7c, 0x783e, 0xf83e, 0xf83e, 0xf83e,
            0xfc7e, 0x1fc7e, 0x1fefc, 0x1fff8, 0xf9e0, 0xf800, 0xf878, 0x78fc,
            0x78fc, 0x3cfc, 0x3c7c, 0xe78, 0x7f0,
    });
    private static final Shape[] DIGITS = {null, N1, N2, N3, N4, N5, N6, N7, N8, N9};
    // Positions in half-spaces from the top line. Bass starts one space lower.
    private static final int[] FLATS = {4, 1, 5, 2, 6, 3, 7};
    private static final int[] SHARPS = {0, 3, -1, 2, 5, 1, 4};
    private static final int COLS = 160, ROWS = 96, TOP = 24;
    private record Hit(float score, int left, int right) {}

    private record Digit(int value, float score, float margin) {
        int agreed(Digit other) {
            if (other.value != value || Math.min(score, other.score) < .60f) return 0;
            boolean distinct = margin + other.margin >= .05f && Math.min(margin, other.margin) >= .01f;
            boolean strong = Math.min(score, other.score) >= .72f && Math.min(margin, other.margin) >= .005f;
            return distinct || strong ? value : 0;
        }
    }

    private static final class Strip {
        final int[][] symbols = new int[COLS][ROWS];
        final int[][] ink = new int[COLS][ROWS];
        final int[] density = new int[COLS];
        final int clef;
        final int end;

        Strip(byte[] labels, byte[] gray, int w, int h, int x, float top, float gap) {
            this(labels, gray, w, h, x, top, gap, ScoreNoteEvent.CLEF_UNKNOWN);
        }

        Strip(byte[] labels, byte[] gray, int w, int h, int x, float top, float gap, int expected) {
            this(labels, gray, w, h, x, top, gap, expected, null);
        }

        Strip(byte[] labels, byte[] gray, int w, int h, int x, float top, float gap,
                int expected, StaffPitchTrack track) {
            float[][] columnPhase = null;
            if (track != null) {
                columnPhase = new float[COLS][];
                for (int i = 0; i < COLS; i++) columnPhase[i] = track.at(x + i * gap / 10);
            }
            for (int y = 0; y < ROWS; y++) {
                int flatY = Math.round(top + (y - TOP) * gap / 10);
                if (columnPhase == null && (flatY < 0 || flatY >= h)) continue;
                boolean rail = (y - TOP + 31) % 10 < 3;
                int glyph = 0, dark = 0;
                for (int i = COLS - 1; i >= 0; i--) {
                    int px = Math.round(x + i * gap / 10);
                    if (px < 0 || px >= w) continue;
                    float[] phase = columnPhase == null ? null : columnPhase[i];
                    int py = phase == null ? flatY : Math.round(phase[0] + (y - TOP - 40) * phase[1] / 10);
                    if (py < 0 || py >= h) continue;
                    int p = py * w + px;
                    boolean on = !rail && (gray[p] & 255) < 145;
                    symbols[i][y] = glyph = glyph << 1 | (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY ? 1 : 0);
                    ink[i][y] = dark = dark << 1 | (on ? 1 : 0);
                    // Ignore staff-line bleed and key ink when finding digit bounds.
                    // Notehead predictions can belong to the bowls of a numeral.
                    if (on && y >= TOP && y <= TOP + 40
                            && (labels[p] == OmrMeasurePostProcessor.SYMBOL
                                    || labels[p] == OmrMeasurePostProcessor.NOTEHEAD)) density[i]++;
                }
            }
            Hit bass = match(symbols, F, 7, TOP + 10, 5, 3, 23, 32, 3);
            Hit treble = match(symbols, G, 7, TOP + 30, 5, 3, 21, 30, 3);
            Hit best = bass.score > treble.score ? bass : treble;
            if (expected == ScoreNoteEvent.CLEF_TREBLE) {
                best = match(symbols, G, 12, TOP + 30, 10, 4, 21, 33, 3);
            } else if (expected == ScoreNoteEvent.CLEF_BASS) {
                best = match(symbols, F, 12, TOP + 10, 10, 4, 23, 35, 3);
            }
            if (expected != ScoreNoteEvent.CLEF_UNKNOWN) {
                clef = best.score >= .55f ? expected : ScoreNoteEvent.CLEF_UNKNOWN;
            } else {
                clef = best.score < .60f || Math.abs(bass.score - treble.score) < .2f
                        ? ScoreNoteEvent.CLEF_UNKNOWN
                        : best == bass ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE;
            }
            end = best.right;
        }

        Digit digit(int x, int y, boolean lower) {
            int value = 0;
            float best = 0, second = 0;
            for (int d = 1; d <= 9; d++) {
                if (lower && d != 2 && d != 4 && d != 8) continue;
                float score = match(ink, DIGITS[d], x, y, 3, 2, 14, 20, 2).score;
                if (score > best) {
                    second = best;
                    best = score;
                    value = d;
                } else second = Math.max(second, score);
            }
            return new Digit(value, best, best - second);
        }

        Hit rawAccidental(boolean flat, int index, int previous) {
            int line = (flat ? FLATS : SHARPS)[index] + (clef == ScoreNoteEvent.CLEF_BASS ? 2 : 0);
            return match(ink, flat ? FLAT : SHARP, previous + (index == 0 ? 5 : 0),
                    TOP + line * 5, index == 0 ? 12 : 7, 4, 7, 13, 2);
        }

        Hit accidental(boolean flat, int index, int previous) {
            int line = (flat ? FLATS : SHARPS)[index] + (clef == ScoreNoteEvent.CLEF_BASS ? 2 : 0);
            return match(symbols, flat ? FLAT : SHARP, previous + (index == 0 ? 5 : 0),
                    TOP + line * 5, index == 0 ? 8 : flat ? 5 : 3, 3, 8, 12, 2);
        }
    }

    // Dice overlap, retaining the same vertical scale as the measured staff.
    private static Hit match(int[][] image, Shape shape, int x, int y, int dx, int dy,
            int lo, int hi, int step) {
        Hit best = new Hit(0, 0, 0);
        int[] rows = new int[shape.rows.length];
        for (int width = lo; width <= hi; width += step) {
            int mask = width == 32 ? -1 : (1 << width) - 1;
            int area = 0;
            for (int j = 0; j < rows.length; j++) {
                int bits = 0;
                for (int i = 0; i < width; i++) {
                    int from = (2 * i + 1) * shape.width / (2 * width);
                    bits |= ((shape.rows[j] >>> from) & 1) << i;
                }
                rows[j] = bits;
                area += Integer.bitCount(bits);
            }
            for (int i = Math.max(0, x - dx); i <= Math.min(COLS - width, x + dx); i++) {
                int[] source = image[i];
                for (int top = y + shape.top - dy; top <= y + shape.top + dy; top++) {
                    if (top < 0 || top + rows.length > ROWS) continue;
                    int intersection = 0, total = area;
                    for (int j = 0; j < rows.length; j++) {
                        int observed = source[top + j] & mask;
                        intersection += Integer.bitCount(observed & rows[j]);
                        total += Integer.bitCount(observed);
                    }
                    float score = 2f * intersection / total;
                    if (score > best.score) best = new Hit(score, i, i + width);
                }
            }
        }
        return best;
    }

    /** Confirm a complete G-clef silhouette between two attacks on a single staff. */
    static boolean isolatedTreble(byte[] labels, byte[] gray, int width, int height,
            int left, int right, float top, float gap) {
        if (labels == null || gray == null || (long) width * height != gray.length
                || labels.length != gray.length || gap < 8 || gap > 40 || left < 0 || right >= width
                || right <= left || top < 2 * gap || top + 6.3f * gap >= height) return false;
        int span = Math.round((right - left) * 10 / gap);
        if (span < 16 || span > 55) return false;
        long[] ink = new long[84];
        int clefInk = 0, dark = 0;
        for (int y = 0; y < ink.length; y++) {
            if (y >= 19 && y <= 61 && (y + 1) % 10 < 3) continue;
            int py = Math.round(top + (y - 20) * gap / 10);
            if (py < 0 || py >= height) return false;
            for (int x = 0; x < span; x++) {
                int px = Math.round(left + x * gap / 10);
                int at = py * width + px;
                if ((gray[at] & 255) >= 145) continue;
                ink[y] |= 1L << x;
                dark++;
                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) clefInk++;
            }
        }
        if (dark < 65 || clefInk < 12 || clefInk < .08f * dark) return false;
        for (int scale : new int[] {78, 84, 90, 96, 102}) {
            int glyphHeight = Math.round(G.rows.length * scale / 100f);
            int center = 50 - Math.round(44 * scale / 100f);
            for (int glyphWidth = 16; glyphWidth <= Math.min(30, span); glyphWidth += 2) {
                int[] expected = new int[glyphHeight];
                int area = 0, mask = (1 << glyphWidth) - 1;
                for (int y = 0; y < glyphHeight; y++) {
                    int row = G.rows[Math.min(G.rows.length - 1, (int) (y / (float) glyphHeight * G.rows.length))];
                    for (int x = 0; x < glyphWidth; x++) {
                        int from = (2 * x + 1) * G.width / (2 * glyphWidth);
                        expected[y] |= (row >>> from & 1) << x;
                    }
                    area += Integer.bitCount(expected[y]);
                }
                for (int y = Math.max(0, center - 3); y <= Math.min(ink.length - glyphHeight, center + 3); y++) {
                    for (int x = 0; x <= span - glyphWidth; x++) {
                        int intersection = 0, total = area;
                        for (int j = 0; j < glyphHeight; j++) {
                            int observed = (int) (ink[y+j] >>> x) & mask;
                            intersection += Integer.bitCount(observed & expected[j]);
                            total += Integer.bitCount(observed);
                        }
                        if (total > 0 && 2f * intersection / total >= .51f) return true;
                    }
                }
            }
        }
        return false;
    }

    record OpeningClefSignature(int fifths, float sharpLeft, float sharpRight, float bassLeft, float bassRight) {}

    private static Hit scaledMatch(int[][] image, Shape shape, int x, int y, int dx, int dy,
            int lo, int hi) {
        Hit best = new Hit(0, 0, 0);
        for (int factor : new int[] {84, 90, 96, 100}) {
            int[] rows = new int[Math.round(shape.rows.length * factor / 100f)];
            for (int j = 0; j < rows.length; j++)
                rows[j] = shape.rows[Math.min(shape.rows.length - 1, j * shape.rows.length / rows.length)];
            Hit hit = match(image, new Shape(Math.round(shape.top * factor / 100f), shape.width, rows),
                    x, y, dx, dy, lo, hi, 2);
            if (hit.score > best.score) best = hit;
        }
        return best;
    }

    record SingleOpening(OmrScoreInterpreter.Analysis score, MeterChangeDetector.OpeningMeterOwnership ownership) {}

    // Key signatures follow a known order, but the printed positions depend
    // on the clef. Confirm the opening run with a meter or the next printed row.
    static SingleOpening singleKey(OmrScoreInterpreter.Analysis score,
            MeterChangeDetector.OpeningMeterOwnership prior,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            byte[] labels, byte[] gray, byte[] source, int w, int h) {
        if (measures.isEmpty() || score.notes().isEmpty() || score.notes().get(0).staffCount() != 1
                || labels == null || gray == null || source == null || labels.length != (long) w * h
                || gray.length != labels.length || source.length != labels.length
                || score.keyChanges().stream().anyMatch(k -> k.measureIndex() == 0)) return new SingleOpening(score, prior);
        var first = score.notes().get(0);
        int clef = first.clefBottomDiatonic();
        if (first.measureIndex() != 0 || first.kind() != ScoreNoteEvent.Kind.PITCHED
                || clef != ScoreNoteEvent.CLEF_BASS && clef != ScoreNoteEvent.CLEF_TREBLE
                && clef != ScoreNoteEvent.CLEF_ALTO && clef != ScoreNoteEvent.CLEF_TENOR
                && clef != ScoreNoteEvent.CLEF_UNKNOWN) return new SingleOpening(score, prior);
        var bar = measures.get(0);
        float firstX = (bar.left() + first.positionInMeasure() * (bar.right() - bar.left())) * w;
        for (var staff : staffs) {
            float center = .5f * (staff.top() + staff.bottom());
            if (staff.count() != 1 || center < bar.top() * h || center > bar.bottom() * h || staff.gap() < 9)
                continue;
            var rules = PrintedDirectionStaff.printedRules(gray, w, h, firstX, staff.bottom(), staff.gap());
            if (rules == null) continue;
            float gap = rules[1], top = rules[0] - 4 * gap;
            int origin = soloStart(gray, w, h, top, gap, firstX);
            if (origin < 0) continue;
            var a = new Strip(labels, gray, w, h, origin, top, gap);
            var b = source == gray ? a : new Strip(labels, source, w, h, origin, top, gap);
            int headerClef = clef;
            if (headerClef == ScoreNoteEvent.CLEF_UNKNOWN) {
                headerClef = rawOpeningClef(a);
                if (headerClef == ScoreNoteEvent.CLEF_UNKNOWN || b != a && rawOpeningClef(b) != headerClef) continue;
            }
            var one = printedKey(a, headerClef);
            var two = b == a ? one : printedKey(b, headerClef);
            if (one == null || two == null || one.fifths != two.fifths
                    || Math.abs(one.meter - two.meter) > 2) continue;
            boolean numericMeter = one.num.agreed(two.num) >= 2 && one.den.agreed(two.den) > 0;
            float end = origin + Math.max(one.meter, two.meter) * gap / 10;
            if (clef == ScoreNoteEvent.CLEF_UNKNOWN || !numericMeter) {
                // When the opening clef or meter is weak, confirmation must come from a
                // matching run on a physical row boundary and clear space before the attacks.
                if (Math.abs(one.fifths) < 3 || firstX - end < gap * .8f
                        || !recursOnFollowingRow(score.keyChanges(), measures, one.fifths)) continue;
            }
            // Preserve genuine attacks in the signature region. A stemless
            // quarter prediction can instead be the bowl of a sign.
            for (var n : score.notes()) {
                if (n.measureIndex() != 0) continue;
                if (n.staffCount() != 1) return new SingleOpening(score, prior);
                if (n.stemDirection() == 0 && n.beamCount() == 0 && !n.compactOpening()
                        && n.unbeamedDurationBeats() == 1 && !n.tiedFromPrevious()
                        && n.kind() == ScoreNoteEvent.Kind.PITCHED) continue;
                float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
                if (x < end) return new SingleOpening(score, prior);
            }
            var keys = new ArrayList<>(score.keyChanges());
            keys.add(0, new ScoreKeyChange(0, one.fifths));
            var result = new OmrScoreInterpreter.Analysis(score.notes(), keys, score.rests(), score.tremoloSource(),
                    score.clockProducerSource(), score.clockContextSource());
            if (numericMeter && prior.meter() == null && (one.num.value == 2 || one.num.value == 3)
                    && one.den.value == 4 && openingQuarterMeter(a, one.meter) == one.num.value
                    && (a == b || openingQuarterMeter(b, two.meter) == one.num.value)) {
                prior = numeralOwnership(prior, bar, w, gap, origin + 3.4f * gap, end,
                        end + 1.9f * gap, one.num.value);
            }
            return new SingleOpening(result, prior);
        }
        return new SingleOpening(score, prior);
    }

    private static int rawOpeningClef(Strip strip) {
        Hit treble = match(strip.ink, G, 11, TOP + 30, 10, 5, 20, 34, 2);
        Hit bass = match(strip.ink, F, 11, TOP + 10, 10, 5, 20, 34, 2);
        Hit best = treble.score > bass.score ? treble : bass;
        if (best.score < .50f || Math.abs(treble.score - bass.score) < .08f)
            return ScoreNoteEvent.CLEF_UNKNOWN;
        return best == treble ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS;
    }

    private static boolean recursOnFollowingRow(List<ScoreKeyChange> keys, List<MeasureRegion> measures, int fifths) {
        if (keys.isEmpty()) return false;
        var next = keys.get(0);
        int m = 1;
        while (m < measures.size() && measures.get(m).top() < measures.get(0).bottom()) m++;
        return m < measures.size() && next.measureIndex() == m && next.fifths() == fifths;
    }

    private static int soloStart(byte[] image, int w, int h, float top, float gap, float first) {
        return soloStart(image, w, h, top, gap, first, 5);
    }

    private static int soloStart(byte[] image, int w, int h, float top, float gap, float first, int required) {
        if (top < gap * .2f || top + gap * 4.2f >= h || !(gap >= 9 && gap <= 55)) return -1;
        if (!Float.isFinite(top) || !Float.isFinite(first)) return -1;
        int count = 0, pad = Math.round(gap * .11f);
        int start = Math.max(0, Math.round(first - 18 * gap));
        for (int x = start; x < Math.min(w, first - 3 * gap); x++) {
            int dark = 0;
            for (int i = 0; i < 5; i++) {
                int y = Math.round(top + i * gap);
                for (int row = y - pad; row <= y + pad; row++)
                    if ((image[row * w + x] & 255) < 160) { dark++; break; }
                if (dark + 4 - i < required) break;
            }
            count = dark >= required ? count + 1 : 0;
            if (count >= gap) return start > 0 && x - count + 1 == start ? -1 : x - count + 1;
        }
        return -1;
    }

    private record KeyRun(int fifths, int meter, Digit num, Digit den) {}

    private static KeyRun printedKey(Strip s, int clef) {
        // Require a clef-sized vertical span before the first accidental.
        int clefRows = 0;
        for (int y = TOP; y <= TOP + 35; y++)
            if ((s.ink[5][y] & 0x7ffffff) != 0) clefRows++;
        if (clefRows < 18) return null;
        var flat = keyRun(s, clef, true);
        var sharp = keyRun(s, clef, false);
        return flat == null ? sharp : sharp == null ? flat : null;
    }

    private static KeyRun keyRun(Strip s, int clef, boolean flat) {
        int shift = clef == ScoreNoteEvent.CLEF_BASS ? 2 : clef == ScoreNoteEvent.CLEF_ALTO ? 1
                : clef == ScoreNoteEvent.CLEF_TENOR ? -1 : 0;
        Shape glyph = flat ? FLAT : SHARP;
        int edge = 32;
        float total = 0;
        for (int i = 0; i < 7; i++) {
            int line = (flat ? FLATS : SHARPS)[i] + shift;
            // Tenor F# and G# sit one octave below the shifted treble positions.
            if (clef == ScoreNoteEvent.CLEF_TENOR && line < 0) line += 7;
            int y = TOP + line * 5;
            var symbol = match(s.ink, glyph, edge + (i == 0 ? 9 : 1), y, i == 0 ? 6 : 4, 3, 7, 13, 1);
            if (symbol.score < .45f || symbol.left < edge - 3) return null;
            if (symbol.score < .58f && match(s.symbols, glyph, symbol.left, y, 2, 3, 7, 13, 1).score < .70f)
                return null;
            total += symbol.score;
            edge = symbol.right;
            int blank = 0;
            for (int x = edge; x <= Math.min(edge + 15, COLS - 1); x++) {
                int dark = 0;
                for (int row = TOP - 12; row <= TOP + 45; row++) dark += s.ink[x][row] & 1;
                if (dark < 3) { blank++; continue; }
                if (blank < 5) { blank = 0; continue; }
                if (total < .60f * (i + 1)) return null;
                return new KeyRun(flat ? -i - 1 : i + 1, x,
                        s.digit(x, TOP + 10, false), s.digit(x, TOP + 30, true));
            }
        }
        return null;
    }

    // A printed numeral can split into several apparent attacks on a
    // single staff. Require full digits in every available plane and later stemmed music.
    static MeterChangeDetector.OpeningMeterOwnership ownSingle(
            MeterChangeDetector.OpeningMeterOwnership prior, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] source, int w, int h) {
        var notes = prior.notes();
        if (prior.meter() != null || measures.isEmpty() || gray == null || source == null || labels == null
                || labels.length != (long) w * h || gray.length != labels.length
                || source.length != labels.length) return prior;
        ScoreNoteEvent first = null;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() == 2) return pairedCut(prior, staffs, measures.get(0), labels, gray, source, w, h);
            if (n.staffCount() != 1) return prior;
            if (first == null || n.positionInMeasure() < first.positionInMeasure()) first = n;
        }
        if (first != null) {
            var barred = BarredTimeContour.capture(prior, measures.get(0), first, labels, gray, source, w, h);
            if (barred != prior) return barred;
        }
        if (first == null || first.stemDirection() != 0 || first.positionInMeasure() > .5f) return prior;
        var bar = measures.get(0);
        float start = bar.left() * w, span = (bar.right() - bar.left()) * w;
        float x = start + first.positionInMeasure() * span;
        for (var staff : staffs) {
            float gap = staff.gap();
            float center = (staff.top() + staff.bottom()) * .5f;
            if (staff.count() != 1 || center < bar.top() * h || center > bar.bottom() * h
                    || gap < 10 || x - start > 6 * gap) continue;
            int origin = Math.round(x - 2.5f * gap);
            if (origin < 0) continue;
            var a = new Strip(labels, gray, w, h, origin, staff.top(), gap);
            // Bound the first segmented run without swallowing a neighboring sign.
            int left = 25, right = 25;
            while (left > 0 && a.density[left - 1] >= 3) left--;
            while (right < 50 && a.density[right + 1] >= 3) right++;
            if (right - left < 10 || right - left > 21 || left < 2 || right >= 49) continue;
            int num = openingQuarterMeter(a, left);
            if (num == 0) continue;
            if (source != gray && openingQuarterMeter(
                    new Strip(labels, source, w, h, origin, staff.top(), gap), left) != num) continue;
            float end = origin + (right + 1) * gap / 10;
            var owned = numeralOwnership(prior, bar, w, gap, x, x, end, num);
            if (owned != prior) return owned;
        }
        return prior;
    }

    private static MeterChangeDetector.OpeningMeterOwnership numeralOwnership(
            MeterChangeDetector.OpeningMeterOwnership prior, MeasureRegion bar, int w, float gap,
            float left, float digit, float end, int num) {
        var notes = prior.notes();
        float start = bar.left() * w, span = (bar.right() - bar.left()) * w;
        boolean music = false, numeral = false;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            float px = start + n.positionInMeasure() * span;
            if (px > end) {
                if (px < end + gap) return prior;
                if (n.stemDirection() != 0) music = true;
                continue;
            }
            if (px < left) return prior;
            if (px >= digit) numeral = true;
            if (n.staffStep() < 0 || n.staffStep() > 8 || n.stemDirection() != 0
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1
                    || n.compactOpening() || n.augmentationDots() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.tiedFromPrevious() || (n.boundaryTies() & 12) != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return prior;
        }
        if (music && numeral) return new MeterChangeDetector.OpeningMeterOwnership(
                notes.stream().filter(n -> n.measureIndex() != 0
                        || start + n.positionInMeasure() * span > end).toList(),
                new ScoreMeterChange(0, num, 4));
        return prior;
    }


    private static int openingQuarterMeter(Strip strip, int left) {
        var upper = strip.digit(left, TOP + 10, false);
        if ((upper.value != 2 && upper.value != 3) || upper.score < .65f || upper.margin < .045f) return 0;
        var lower = strip.digit(left, TOP + 30, true);
        return lower.value == 4 && lower.score >= .65f && lower.margin >= .045f ? upper.value : 0;
    }

    // An enlarged F clef can fragment into disconnected semantic islands.
    // Verify the whole printed silhouette and both dots at the staff scale.
    static boolean fragmentedOpeningBass(byte[] labels, byte[] gray, byte[] source,
            int w, int h, float top, float gap, float firstNote) {
        return openingBassBounds(labels, gray, source, w, h, top, gap, firstNote) != null;
    }

    record OpeningBass(float left, float right) {
        boolean matchesClefEnd(float x, float gap) {
            return x >= (left + right) * .5f && x <= right + gap * .25f;
        }

        boolean owns(ScoreNoteEvent n, float x) {
            return x >= left && x <= right && n.staffStep() >= 3 && n.staffStep() <= 7
                    && n.stemDirection() == 0 && !n.compactOpening()
                    && (n.augmentationDots() == 0 || n.augmentationDots() == 1 && n.staffStep() == 6
                            && x < left + .4f * (right - left))
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && n.unbeamedDurationBeats() <= 1 && n.tupletDivisor() == 1 && n.beamCount() <= 1
                    && !n.tiedFromPrevious() && (n.boundaryTies() & 12) == 0;
        }
    }

    static OpeningBass openingBassBounds(byte[] labels, byte[] gray, byte[] source,
            int w, int h, float top, float gap, float firstNote) {
        if (labels == null || gray == null || source == null || labels.length != (long) w*h
                || labels.length != gray.length || labels.length != source.length
                || gap < 10 || firstNote < 3 * gap || firstNote > w) return null;
        int origin = Math.max(0, Math.round(firstNote - gap * 14));
        int edge = Math.round((firstNote - origin) * 10 / gap);
        var first = openingBassProof(new Strip(labels, gray, w, h, origin, top, gap), edge);
        if (first == null) return null;
        if (source != gray) {
            var second = openingBassProof(new Strip(labels, source, w, h, origin, top, gap), edge);
            if (second == null || Math.abs(first.left - second.left) > 3
                    || Math.abs(first.right - second.right) > 3) return null;
        }
        return new OpeningBass(origin + first.left * gap / 10, origin + first.right * gap / 10);
    }

    // A cut through stacked numerals can leave a bass clef alone in
    // a false opening bar. Only its bulb may own any head pixels.
    static boolean bassMeterAtCut(byte[] labels, byte[] gray, int w, int h, int left, int cut,
            int top, float gap, int headTop, int headBottom) {
        if (gray == null || gap < 10 || gap > 36 || left < 0 || cut + gap >= w
                || cut - left < 3.5f * gap || cut - left > 8 * gap) return false;
        int first = Math.max(0, headTop), last = Math.min(h - 1, headBottom);
        int x0 = cut, x1 = left, y0 = last, y1 = first;
        for (int y = first; y <= last; y++)
            for (int x = left; x <= cut; x++) {
                byte label = labels[y * w + x];
                if (label == OmrMeasurePostProcessor.STEM_OR_REST) return false;
                if (label != OmrMeasurePostProcessor.NOTEHEAD) continue;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
            }
        if (x1 < x0 || x1 - x0 > gap * 1.2f || x1 > cut - gap * 2.5f
                || y0 < top + gap * .25f || y1 > top + gap * 1.8f) return false;
        int edge = Math.round((cut - left) * 10 / gap);
        Strip strip = new Strip(labels, gray, w, h, left, top, gap);
        Hit bass = openingBassProof(strip, edge);
        if (bass == null || x0 < left + (bass.left - 2) * gap / 10
                || x1 > left + (bass.left + 13) * gap / 10) return false;
        Digit upper = strip.digit(edge - 9, TOP + 10, false);
        Digit lower = strip.digit(edge - 9, TOP + 30, true);
        return upper.score >= .65f && lower.score >= .65f
                && upper.margin >= .025f && lower.margin >= .025f;
    }

    private static Hit openingBassProof(Strip strip, int edge) {
        int center = (edge - 27) / 2;
        var f = match(strip.ink, F, center, TOP + 10, center, 3, 24, 32, 1);
        if (f.score < .62f || f.right + 6 >= edge || !pairedBassDots(strip, f)) return null;
        // Require semantic clef fragments on the matched body. Exclude
        // octave marks and a treble clef preceding the first attack.
        int fragment = 0, outside = 0;
        int mask = -1 >>> (32 - f.right + f.left);
        for (int j = TOP; j < TOP + 36; j++)
            fragment += Integer.bitCount(strip.symbols[f.left][j] & mask);
        for (int j = 3; j < 18; j++) {
            outside += Integer.bitCount(strip.ink[f.left][TOP-j] & mask);
            outside += Integer.bitCount(strip.ink[f.left][TOP+40+j] & mask);
        }
        if (fragment < 20 || outside > 10) return null;
        var g = match(strip.ink, G, center, TOP + 30, center, 3, 21, 31, 2);
        return g.score < .47f ? f : null;
    }

    private static boolean pairedBassDots(Strip strip, Hit bass) {
        for (int row = TOP + 5; row <= TOP + 15; row += 10) {
            int dots = strip.ink[bass.right - 7][row] & 255;
            if ((dots & 129) != 0 || Integer.bitCount(dots) < 3) return false;
        }
        return true;
    }

    // The opening may print a full G-clef signature before an immediate F-clef.
    // Require two complete clef silhouettes and an uninterrupted ordered sharp run.
    static OpeningClefSignature openingClefSignature(byte[] labels, byte[] gray, int w, int h,
            float boundary, float top, float gap) {
        if (labels == null || gray == null || labels.length != gray.length || gray.length != (long) w*h
                || gap < 10 || gap > 36 || boundary < 5 * gap || boundary + 3 * gap >= w) return null;
        int origin = Math.max(0, Math.round(boundary - gap * 8));
        int pos = Math.round((boundary - origin) * 10 / gap);
        if (pos < 45 || pos > 88) return null;
        Strip strip = new Strip(labels, gray, w, h, origin, top, gap);
        Hit treble = scaledMatch(strip.ink, G, pos - 52, TOP + 30, 16, 3, 17, 31);
        if (treble.score < .50f || treble.right > pos - 18) return null;
        int end = treble.right, first = -1, count = 0;
        float sum = 0;
        for (int i = 0; i < SHARPS.length; i++) {
            int search = end + (i == 0 ? 8 : 1);
            Hit sharp = match(strip.ink, SHARP, search, TOP + SHARPS[i] * 5,
                    i == 0 ? 7 : 4, 4, 8, 12, 2);
            if (sharp.score < (i == 0 ? .65f : .52f) || sharp.left < end - 2 || sharp.right > pos + 4) break;
            sum += sharp.score;
            if (first < 0) first = sharp.left;
            end = sharp.right;
            count++;
        }
        if (count < 2 || sum / count < .60f) return null;
        Hit bass = scaledMatch(strip.ink, F, end + 1, TOP + 10, 5, 3, 19, 31);
        if (bass.score < .57f || bass.left < end - 3 || bass.left > end + 5
                || Math.abs(bass.left - pos) > 14) return null;
        return new OpeningClefSignature(count, origin + first * gap / 10, origin + end * gap / 10,
                origin + bass.left * gap / 10, origin + bass.right * gap / 10);
    }

    static OpeningClefSignature openingClefSignature(byte[] labels, byte[] gray, byte[] source,
            int w, int h, float boundary, float top, float gap) {
        var first = openingClefSignature(labels, gray, w, h, boundary, top, gap);
        if (first == null || source == null) return null;
        if (source == gray) return first;
        var second = openingClefSignature(labels, source, w, h, boundary, top, gap);
        if (second == null || second.fifths != first.fifths
                || Math.abs(first.bassLeft - second.bassLeft) > .45f * gap
                || Math.abs(first.sharpLeft - second.sharpLeft) > .45f * gap) return null;
        return first;
    }

    // Common and cut time occupy a single centered slot, unlike stacked
    // digits. Require aligned copies and a removable prediction on each staff.
    private static Evidence common(Strip a, Strip b, int origin, float gap, int w, float top,
            MeasureRegion bar, List<ScoreNoteEvent> notes) {
        int hands = 0;
        for (var n : notes) {
            if (n.measureIndex() == 0 && n.stemDirection() == 0 && n.beamCount() == 0
                    && Math.abs(n.staffStep() - 4) <= 2 && n.positionInMeasure() < .25f) hands |= 1 << n.staffIndex();
        }
        if (hands != 3) return null;
        int pos = Math.round((bar.left() * w - origin) * 10 / gap);
        var upper = match(a.ink, COMMON, pos + 8, TOP + 20, 15, 2, 14, 21, 1);
        var lower = match(b.ink, COMMON, pos + 8, TOP + 20, 15, 2, 14, 21, 1);
        if (Math.min(upper.score, lower.score) < .65f || Math.abs(upper.left - lower.left) > 2
                || Math.abs(upper.right - lower.right) > 2 || upper.left < Math.max(a.end, b.end)) return null;
        int from = Math.min(upper.left, lower.left), end = Math.max(upper.right, lower.right);
        boolean cut = barred(a, from, end);
        if (cut != barred(b, from, end)) return null;
        int upperEnd = clefEnd(a, end, notes, 0);
        int lowerEnd = clefEnd(b, end, notes, 1);
        int limit = Math.max(upperEnd, lowerEnd);
        hands = 0;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            float x = ((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w - origin) * 10 / gap;
            if (x < from - 2 || x > limit + 1) continue;
            if (n.stemDirection() != 0 || n.beamCount() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) return null;
            if (x <= end + 1) hands |= 1 << n.staffIndex();
            else if (x > (n.staffIndex() == 0 ? upperEnd : lowerEnd) + 1) return null;
        }
        int value = cut ? 2 : 4;
        return hands == 3 ? new Evidence(-1, -1, 0, new ScoreMeterChange(0, value, value),
                origin + (from - 2) * gap / 10, origin + (limit + 1) * gap / 10, -1, -1,
                new TimeSign(cut, origin + from * gap / 10, origin + (end + 1) * gap / 10, top, gap)) : null;
    }

    // A clef change next to the meter can also produce a spurious head.
    // Extend the slot only on the staff whose subsequent pitches confirm it.
    private static int clefEnd(Strip strip, int end, List<ScoreNoteEvent> notes, int staff) {
        if (strip.clef != ScoreNoteEvent.CLEF_TREBLE || !changesToBass(notes, staff)) return end;
        var bass = match(strip.ink, F, end + 4, TOP + 10, 5, 3, 22, 32, 2);
        return bass.score >= .53f ? bass.right : end;
    }

    private static boolean changesToBass(List<ScoreNoteEvent> notes, int staff) {
        for (var n : notes) {
            if (n.measureIndex() == 0 && n.staffIndex() == staff && n.stemDirection() != 0)
                return n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS;
        }
        return false;
    }

    private static boolean barred(Strip strip, int from, int end) {
        int center = (from + end) / 2;
        for (int x = center - 2; x <= center + 2; x++) {
            int hits = 0;
            for (int y = 12; y <= 15; y++) {
                hits += strip.ink[x][TOP + 20 - y] & 1;
                hits += strip.ink[x][TOP + 20 + y] & 1;
            }
            if (hits >= 6) return true;
        }
        return false;
    }

    /** A clef and a matching complete signature on both staves may precede the
     * row's opening repeat. The space up to the repeat must have no musical ink. */
    static boolean keyOnlyRepeatPrefix(byte[] labels, byte[] gray, int width, int height,
            int origin, int cut, float upper, float lower, float gap) {
        if (gap < 10 || gap > 28 || origin < 0 || cut >= width
                || cut - origin < gap * 5 || cut - origin > gap * 16) return false;
        int upperStart = soloStart(gray, width, height, upper, gap, cut);
        int lowerStart = soloStart(gray, width, height, lower, gap, cut);
        if (Math.min(upperStart, lowerStart) < 0 || Math.abs(upperStart - lowerStart) >= gap * .6f
                || Math.abs(origin - upperStart) > gap) return false;
        origin = Math.min(upperStart, lowerStart);
        var a = new Strip(labels, gray, width, height, origin, upper, gap);
        var b = new Strip(labels, gray, width, height, origin, lower, gap);
        if (a.clef == ScoreNoteEvent.CLEF_UNKNOWN || b.clef == ScoreNoteEvent.CLEF_UNKNOWN) return false;
        int limit = Math.min(COLS - 1, Math.round((cut - origin) * 10 / gap) - 8);
        return keyOnlyRepeatPrefix(a, b, limit, true) || keyOnlyRepeatPrefix(a, b, limit, false);
    }

    // A sloping system displaces the lower header horizontally. Rebase the
    // two strips on the measured leading edge of their common divider.
    static boolean offsetTreblePrefix(byte[] labels, byte[] gray, int width, int height,
            int origin, float gap, StaffPitchTrack hi, StaffPitchTrack lo, int upperFace, int lowerFace) {
        int delta = lowerFace - upperFace;
        if (Math.abs(delta) < .25f * gap || Math.abs(delta) > .85f * gap
                || origin + delta < 0 || upperFace - origin < 8 * gap || upperFace - origin > 16 * gap)
            return false;
        for (int shift = 0; shift <= gap; shift += Math.max(2, Math.round(gap * .27f))) {
            int left = origin + shift;
            var a = new Strip(labels, gray, width, height, left, 0, gap, ScoreNoteEvent.CLEF_TREBLE, hi);
            var b = new Strip(labels, gray, width, height, left + delta, 0, gap, ScoreNoteEvent.CLEF_TREBLE, lo);
            if (a.clef == ScoreNoteEvent.CLEF_UNKNOWN || b.clef == ScoreNoteEvent.CLEF_UNKNOWN
                    || Math.abs(a.end - b.end) > 4) continue;
            int limit = Math.min(COLS - 1, (int) Math.floor((upperFace - left - 3) * 10 / gap));
            int u = a.end, l = b.end, count = 0;
            for (int i = 0; i < 7; i++) {
                Hit one = a.rawAccidental(true, i, u), two = b.rawAccidental(true, i, l);
                if (one.score < .61f || two.score < .61f || one.score + two.score < 1.32f
                        || Math.abs(one.left - two.left) > 5 || one.left < u - 2 || two.left < l - 2
                        || one.right > limit - 8 || two.right > limit - 8) break;
                if (!keyInkOnly(a, u + 3, one.left - 2) || !keyInkOnly(b, l + 3, two.left - 2)) break;
                u = one.right;
                l = two.right;
                count++;
            }
            if (count >= 3 && keyInkOnly(a, u + 3, limit) && keyInkOnly(b, l + 3, limit)) return true;
        }
        return false;
    }

    private static boolean keyInkOnly(Strip s, int start, int end) {
        int marks = 0;
        for (int x = start; x <= end; x++)
            for (int y = TOP - 15; y <= TOP + 55; y++) {
                boolean rail = y >= TOP - 2 && y <= TOP + 42 && Math.floorMod(y - TOP + 2, 10) < 5;
                if (rail || (s.ink[x][y] & 1) == 0) continue;
                boolean key = false;
                for (int j = y-1; j <= y+1; j++) key |= (s.symbols[x-1][j] & 7) != 0;
                // Skip isolated one-pixel fringes along a dark rule.
                if (!key && (s.ink[x][y-1] & 1) != 0 && (s.ink[x][y+1] & 1) != 0
                        && ++marks > 6) return false;
            }
        return true;
    }

    static boolean registeredHeaderBeforeRule(byte[] labels, byte[] gray, int width, int height,
            int origin, float gap, StaffPitchTrack hi, StaffPitchTrack lo, int upperFace, int lowerFace) {
        for (int shift = 0; shift <= Math.round(gap * 1.1f); shift += Math.max(2, Math.round(gap * .27f))) {
            int left = origin + shift;
            var a = new Strip(labels, gray, width, height, left, 0, gap, ScoreNoteEvent.CLEF_UNKNOWN, hi);
            var b = new Strip(labels, gray, width, height, left, 0, gap, ScoreNoteEvent.CLEF_UNKNOWN, lo);
            if (a.clef == ScoreNoteEvent.CLEF_UNKNOWN || b.clef == ScoreNoteEvent.CLEF_UNKNOWN) continue;
            int u = Math.min(COLS - 1,(int) Math.floor((upperFace - left - 3) * 10 / gap));
            int l = Math.min(COLS - 1,(int) Math.floor((lowerFace - left - 3) * 10 / gap));
            if (keyOnlyRepeatPrefix(a, b, u, l, true) || keyOnlyRepeatPrefix(a, b, u, l, false)) return true;
        }
        return false;
    }

    private static boolean keyOnlyRepeatPrefix(Strip a, Strip b, int limit, boolean flat) {
        return keyOnlyRepeatPrefix(a, b, limit, limit, flat);
    }

    private static boolean keyOnlyRepeatPrefix(Strip a, Strip b, int upperLimit, int lowerLimit, boolean flat) {
        int left = a.end, right = b.end, count = 0;
        for (int i = 0; i < 7; i++) {
            Hit one = a.rawAccidental(flat, i, left), two = b.rawAccidental(flat, i, right);
            if (one.score < .61f || two.score < .61f || one.score + two.score < 1.32f
                    || Math.abs(one.left - two.left) > 5 || one.left < left - 2 || two.left < right - 2
                    || one.right > upperLimit - 8 || two.right > lowerLimit - 8) break;
            if (!quietHeaderColumns(a, left + 3, one.left - 2)
                    || !quietHeaderColumns(b, right + 3, two.left - 2)) return false;
            left = one.right;
            right = two.right;
            count++;
        }
        return count >= 2 && quietHeaderColumns(a, left + 3, upperLimit)
                && quietHeaderColumns(b, right + 3, lowerLimit);
    }

    private static boolean quietHeaderColumns(Strip strip, int start, int end) {
        int marks = 0;
        for (int x = start; x <= end; x++)
            for (int y = TOP - 15; y <= TOP + 55; y++) {
                boolean railFringe = y >= TOP - 2 && y <= TOP + 42 && Math.floorMod(y - TOP + 2, 10) < 5;
                if (!railFringe && (strip.ink[x][y] & 1) != 0 && ++marks > 6) return false;
            }
        return true;
    }

    // The bar start can cross the final sharp of a dense key. Only let
    // physical ink on both staves complete a strong ordered prefix. A meter
    // boundary is never eligible, nor is a sign wholly after the start.
    private static boolean cutSharp(Strip a, Strip b, int index, int limit, int left, int right,
            Hit x, Hit y) {
        if (Math.max(x.left, y.left) >= limit || Math.max(x.right, y.right) > limit + 10
                || Math.min(x.right, y.right) < limit - 2 || Math.abs(x.left - y.left) > 4
                || Math.min(x.score, y.score) < .47f || x.score + y.score < 1.08f
                || Math.abs(x.left - left) > 3 || Math.abs(y.left - right) > 3) return false;
        Hit u = a.rawAccidental(false, index, x.left), v = b.rawAccidental(false, index, y.left);
        return Math.abs(u.left - x.left) <= 3 && Math.abs(v.left - y.left) <= 3
                && Math.min(u.score, v.score) >= .56f && u.score + v.score >= 1.22f
                && (Math.min(u.score, v.score) >= .65f || Math.min(x.score, y.score) >= .70f);
    }

    private static int signature(Strip a, Strip b, int limit, boolean flat, boolean barEdge) {
        int left = a.end, right = b.end, previous = -1, count = 0;
        float sum = 0;
        for (int i = 0; i < 7; i++) {
            Hit x = a.accidental(flat, i, left), y = b.accidental(flat, i, right);
            if (barEdge && i >= 3 && sum >= 1.32f * i && Math.min(x.left, y.left) >= previous + 7
                    && Math.max(x.right, y.right) > limit + 2
                    && cutSharp(a, b, i, limit, left, right, x, y)) return i + 1;
            if (x.score < .44f || y.score < .44f || x.score + y.score < 1.13f
                    || Math.abs(x.left - y.left) > 4 || Math.max(x.right, y.right) > limit + 2
                    || (i > 0 && Math.min(x.left, y.left) < previous + (flat ? 5 : 7))) break;
            sum += x.score + y.score;
            previous = Math.min(x.left, y.left);
            left = x.right;
            right = y.right;
            count++;
        }
        if (count == 0 || sum < 1.32f * count || Math.abs(limit - Math.max(left, right)) > 16) return 0;
        return count;
    }

    /** Dense historical headers can be cut through the last accidental. Extend only
     * to independently stemmed opening attacks and match the raw copies in both clefs. */
    private static Evidence rawKey(byte[] labels, byte[] gray, int w, int h,
            int origin, float[] lines, float gap, MeasureRegion bar, List<ScoreNoteEvent> notes) {
        if (notes.isEmpty()) return null;
        int upperClef = initialClef(notes, 0), lowerClef = initialClef(notes, 1);
        if ((upperClef != ScoreNoteEvent.CLEF_UNKNOWN && upperClef != ScoreNoteEvent.CLEF_TREBLE)
                || (lowerClef != ScoreNoteEvent.CLEF_UNKNOWN && lowerClef != ScoreNoteEvent.CLEF_BASS))
            return null;
        float x = bar.left() * w;
        int boundary = Math.min(COLS - 1, Math.round((x - origin) * 10 / gap) + 40);
        int earliest = COLS;
        for (var note : notes) {
            if (note.measureIndex() != 0 || note.stemDirection() == 0
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            float attack = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * w;
            earliest = Math.min(earliest, Math.round((attack - origin) * 10 / gap) - 4);
        }
        if (earliest == COLS) return null;
        boundary = Math.min(boundary, earliest);
        var a = new Strip(labels, gray, w, h, origin, lines[0], gap, ScoreNoteEvent.CLEF_TREBLE);
        var b = new Strip(labels, gray, w, h, origin, lines[5], gap, ScoreNoteEvent.CLEF_BASS);
        if (a.clef != ScoreNoteEvent.CLEF_TREBLE || b.clef != ScoreNoteEvent.CLEF_BASS) return null;
        int flats = rawSignature(a, b, boundary, true);
        int sharps = rawSignature(a, b, boundary, false);
        if ((flats > 0 && sharps > 0) || Math.max(flats, sharps) < 4) return null;
        return new Evidence(ScoreNoteEvent.CLEF_TREBLE, ScoreNoteEvent.CLEF_BASS, sharps - flats, null, x, x);
    }

    private static int initialClef(List<ScoreNoteEvent> notes, int staff) {
        return notes.stream().filter(n -> n.measureIndex() == 0 && n.staffIndex() == staff
                        && n.staffCount() == 2 && n.stemDirection() != 0
                        && n.kind() == ScoreNoteEvent.Kind.PITCHED
                        && n.visualSize() == ScoreNoteEvent.VisualSize.FULL)
                .min(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                .map(ScoreNoteEvent::clefBottomDiatonic).orElse(ScoreNoteEvent.CLEF_UNKNOWN);
    }

    private static int rawSignature(Strip a, Strip b, int limit, boolean flat) {
        int left = a.end, right = b.end, previous = -1, count = 0;
        float sum = 0;
        for (int i = 0; i < 7; i++) {
            var x = a.rawAccidental(flat, i, left);
            var y = b.rawAccidental(flat, i, right);
            if (x.score < .46f || y.score < .46f || x.score + y.score < 1f
                    || Math.abs(x.left - y.left) > 7 || Math.max(x.right, y.right) > limit + 2
                    || i > 0 && Math.min(x.left, y.left) < previous + (flat ? 5 : 7)) break;
            sum += x.score + y.score;
            previous = Math.min(x.left, y.left);
            left = x.right;
            right = y.right;
            count++;
        }
        if (count < 4 || sum < 1.15f * count || limit - Math.max(left, right) > 35) return 0;
        return count;
    }

    /** A confirmed stacked meter gives a right boundary for a short repeated key.
     * The two physical copies must share both ordered glyphs. A single vertical
     * displacement for the lower copy accommodates an alternate engraved register. */
    private static int shortKeyBeforeMeter(Strip upper, Strip lower, int limit, boolean flat) {
        int best = 0;
        var shape = flat ? FLAT : SHARP;
        var positions = flat ? FLATS : SHARPS;
        for (int displacement = -10; displacement <= 10; displacement += 2) {
            int left = upper.end, right = lower.end, count = 0;
            float sum = 0;
            for (int i = 0; i < positions.length; i++) {
                var a = upper.rawAccidental(flat, i, left);
                var b = match(lower.ink, shape, a.left + 1,
                        TOP + (positions[i] + 2) * 5 + displacement, 5, 2, 7, 13, 2);
                if (a.score < .58f || b.score < .58f || a.score + b.score < 1.20f
                        || Math.abs(a.left - b.left) > 5 || Math.max(a.right, b.right) > limit + 1
                        || a.left < left - 2 || b.left < right - 2) break;
                left = a.right;
                right = b.right;
                sum += a.score + b.score;
                count++;
            }
            if (count >= 2 && sum >= 1.32f * count && limit - Math.max(left, right) <= 12)
                best = Math.max(best, count);
        }
        return best;
    }

    record Evidence(int upper, int lower, int fifths, ScoreMeterChange meter, float left, float right,
            float digitStart, float digitEnd, TimeSign sign) {
        Evidence(int upper, int lower, int fifths, ScoreMeterChange meter, float left, float right,
                float digitStart, float digitEnd) {
            this(upper, lower, fifths, meter, left, right, digitStart, digitEnd, null);
        }

        Evidence(int upper, int lower, int fifths, ScoreMeterChange meter, float left, float right) {
            this(upper, lower, fifths, meter, left, right, -1, -1);
        }
    }

    // Segmentation can lose one line under a beam. Require a unique row
    // of continuous ink completing the two equally spaced five-line grids.
    private static boolean completeStaff(float[] lines, byte[] gray, int w, int lo, int hi, int start, int stop) {
        int slot = -1, bestRow = -1;
        for (int i = 0; i < 10; i++) {
            float gap = i < 5 ? (lines[8] - lines[4]) / 4 : (lines[4] - lines[0]) / 4;
            if (gap < 6) continue;
            float expected = i % 5 == 0 ? lines[i] - gap : lines[i - 1] + gap;
            if ((i > 0 && expected - lines[i - 1] < .75f * gap)
                    || (i < 9 && lines[i] - expected < .75f * gap)) continue;
            int best = (hi - lo) * 2 / 3;
            for (int y = Math.max(start, Math.round(expected - .2f * gap));
                    y <= Math.min(stop - 1, Math.round(expected + .2f * gap)); y++) {
                int count = 0;
                for (int x = lo; x < hi; x++) if ((gray[y * w + x] & 255) < 170) count++;
                if (count <= best) continue;
                if (slot >= 0 && slot != i) return false;
                best = count;
                slot = i;
                bestRow = y;
            }
        }
        if (slot < 0) return false;
        System.arraycopy(lines, slot, lines, slot + 1, 9 - slot);
        lines[slot] = bestRow;
        return true;
    }

    static Evidence read(byte[] labels, byte[] gray, int w, int h, MeasureRegion bar) {
        return read(labels, gray, w, h, bar, List.of(), false);
    }

    // Distributed rail labels can disappear on faded or skewed openings.
    // Refit the two complete staves over the header itself. Never extrapolate
    // a missing line, and reject a third staff or inconsistent spacing.
    private static boolean pairedRails(byte[] gray, int w, int start, int stop, int edge, float unit,
            float[] lines) {
        int left = Math.max(0, edge - Math.round(5 * unit)), right = Math.min(w, edge + Math.round(unit));
        return pairedRails(gray, w, start, stop, left, right, unit, lines);
    }

    private static boolean pairedRails(byte[] gray, int w, int start, int stop,
            int left, int right, float unit, float[] lines) {
        int count = 0, best = 0, last = -1;
        for (int y = start; y < stop; y++) {
            int ink = 0;
            for (int x = left; x < right; x++) if ((gray[y*w+x] & 255) < 160) ink++;
            if (ink < .65f * (right - left)) continue;
            if (last < 0 || y - last >= .36f * unit) {
                if (count == 10) return false;
                count++;
                best = 0;
            }
            if (ink > best) {
                lines[count - 1] = y;
                best = ink;
            }
            last = y;
        }
        return count == 10;
    }

    // Compare semantic and physical copies independently. The first accidental
    // must follow each clef, every later one must agree in written order, and
    // there must be no unclaimed sign before the music.
    private static int fadedSignature(Strip a, Strip b, int limit, boolean flat) {
        int left = a.end, right = b.end;
        float support = 0;
        for (int i = 0; i <= 2; i++) {
            var x = a.accidental(flat, i, left);
            var y = b.accidental(flat, i, right);
            if (Math.max(x.score, y.score) < .30f && i > 0) {
                int end = Math.max(left, right);
                if (support < (i == 1 ? 2.4f : 4.25f) || limit - end < 1 || limit - end > 35) return 0;
                for (int j = end + 2; j < limit; j++) {
                    int ink = 0;
                    for (int row = TOP - 10; row <= TOP + 50; row++)
                        ink += (a.symbols[j][row] | b.symbols[j][row]) & 1;
                    if (ink >= 7) return 0;
                }
                return i;
            }
            if (i == 2 || Math.min(x.score, y.score) < .42f || Math.abs(x.left - y.left) > 3) return 0;
            var u = a.rawAccidental(flat, i, left);
            var v = b.rawAccidental(flat, i, right);
            if (Math.min(u.score, v.score) < .50f || Math.abs(u.left - v.left) > 3
                    || Math.abs(x.left - u.left) > 2 || Math.abs(y.left - v.left) > 2
                    || Math.min(u.left - left, v.left - right) < (i == 0 ? 0 : -3)
                    || x.score + y.score + u.score + v.score < 2f) return 0;
            support += x.score + y.score + u.score + v.score;
            left = u.right;
            right = v.right;
        }
        return 0;
    }


    // The staves are independently registered. Require all four digits to
    // win by a clear margin, including the upper copy when only bass plays.
    private static ScoreMeterChange fadedCompound(Strip a, Strip b, int edge) {
        for (int x = edge - 2; x <= edge + 6; x += 2) {
            if (!clearDigit(a.digit(x, TOP + 10, false), 6)
                    || !clearDigit(b.digit(x, TOP + 10, false), 6)
                    || !clearDigit(a.digit(x, TOP + 30, true), 8)
                    || !clearDigit(b.digit(x, TOP + 30, true), 8)) continue;
            return new ScoreMeterChange(0, 6, 8);
        }
        return null;
    }

    private static boolean clearDigit(Digit glyph, int value) {
        return glyph.value == value && glyph.score >= .50f && glyph.margin >= .035f;
    }

    private static Evidence read(byte[] labels, byte[] gray, int w, int h, MeasureRegion bar,
            List<ScoreNoteEvent> notes, boolean missingKey) {
        int x = Math.round(bar.left() * w);
        int start = Math.max(0, Math.round(bar.top() * h)), stop = Math.min(h, Math.round(bar.bottom() * h));
        float unit = (stop - start) / 18f;
        if (unit < 6 || x < 3 * unit || x > w) return null;
        // Locate ten rails over the start of the music. A barline through the pair
        // supplies a common x origin even when the clipped region begins mid-header.
        int lo = Math.max(0, x - Math.round(6 * unit)), hi = Math.min(w, x + Math.round(13 * unit));
        float[] lines = new float[10];
        int n = 0, first = -1, last = -1;
        for (int y = start; y < stop; y++) {
            int pixels = 0;
            for (int i = lo; i < hi; i++) if (labels[y*w+i] == OmrMeasurePostProcessor.STAFF) pixels++;
            if (pixels <= (hi - lo) * .15f) continue;
            if (first >= 0 && y - last > Math.round(unit * .25f)) {
                if (n == lines.length) return null;
                lines[n++] = .5f * (first + last);
                first = -1;
            }
            if (first < 0) first = y;
            last = y;
        }
        boolean localRails = n < 8;
        if (localRails) {
            if (!missingKey || !pairedRails(gray, w, start, stop, x, unit, lines)) return null;
        } else if (n > 9) {
            // A short beam can add an eleventh semantic rule. Require ten
            // long printed rails across the whole opening before proceeding.
            if (!pairedRails(gray, w, start, stop, lo, hi, unit, lines)) return null;
        } else {
            lines[n] = .5f * (first + last);
            if (n == 8 && !completeStaff(lines, gray, w, lo, hi, start, stop)) return null;
        }
        float gap = (lines[4] - lines[0] + lines[9] - lines[5]) / 8;
        if (gap < 6 || lines[5] - lines[4] < gap * 2) return null;
        for (int i = 1; i < 10; i++) if (i != 5 && Math.abs(lines[i] - lines[i - 1] - gap) > .28f * gap)
            return null;
        int origin = -1, longest = 0;
        for (int i = Math.max(0, x - Math.round(12 * gap)); i < x - gap * 3; i++) {
            int ink = 0;
            for (int y = Math.round(lines[0]); y < Math.round(lines[9]); y++)
                if (labels[y*w+i] == OmrMeasurePostProcessor.STEM_OR_REST) ink++;
            if (ink > longest) {
                longest = ink;
                origin = i;
            }
        }
        // The first measure may start inside a clef. Only a continuous
        // barline linking both staves can move the search nearer that edge.
        if (longest < .55f * (lines[9] - lines[0])) {
            int firstRow = Math.round(lines[0]), lastRow = Math.round(lines[9]);
            for (int i = Math.max(0, (int) Math.ceil(x - gap * 3)); i < x - gap * 2; i++) {
                int ink = 0;
                for (int y = firstRow; y < lastRow; y++) {
                    int p = y * w + i;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[p] & 255) < 160) ink++;
                }
                if (ink >= (lastRow - firstRow) * .85f && ink > longest) {
                    origin = i;
                    longest = ink;
                }
            }
        }
        if (origin < 0 || longest < .55f * (lines[9] - lines[0])) return null;
        Strip a = new Strip(labels, gray, w, h, origin, lines[0], gap);
        Strip b = new Strip(labels, gray, w, h, origin, lines[5], gap);
        if (localRails) {
            int high = initialClef(notes, 0), low = initialClef(notes, 1);
            if (a.clef < 0 && b.clef == ScoreNoteEvent.CLEF_BASS && high < 0) {
                var forced = new Strip(labels, gray, w, h, origin, lines[0], gap, ScoreNoteEvent.CLEF_TREBLE);
                var treble = match(forced.ink, G, 12, TOP + 30, 10, 4, 21, 33, 2);
                var bass = match(forced.ink, F, 12, TOP + 10, 10, 4, 23, 35, 2);
                if (treble.score > .42f && treble.score - bass.score > .09f) a = forced;
            }
            if (a.clef < 0 || b.clef < 0 || high >= 0 && high != a.clef || low >= 0 && low != b.clef)
                return null;
            int edge = Math.round((x - origin) * 10 / gap);
            if (edge >= COLS) return null;
            int flats = fadedSignature(a, b, edge, true), sharps = fadedSignature(a, b, edge, false);
            if ((flats > 0) == (sharps > 0)) return null;
            var meter = fadedCompound(a, b, edge);
            if (meter != null) for (var note : notes) {
                if (note.measureIndex() == 0 && note.positionInMeasure() * (bar.right() - bar.left()) * w < 2.5f * gap) {
                    meter = null;
                    break;
                }
            }
            return new Evidence(a.clef, b.clef, sharps - flats, meter, x, x);
        }
        var narrow = narrowOpeningCompound(a, b, origin, gap,
                Math.round((x - origin) * 10 / gap), notes);
        if (narrow != null) return narrow;
        if (a.clef < 0 && b.clef < 0) {
            var inset = insetDigits(a, b, origin, gap, w, bar, notes);
            if (inset != null) return inset;
        }
        boolean noClefs = a.clef < 0 && b.clef < 0;
        if (noClefs && (x - origin >= 3 * gap || notes.isEmpty()))
            return rawKey(labels, gray, w, h, origin, lines, gap, bar, notes);
        boolean complete = a.clef >= 0 && b.clef >= 0;
        int limit = Math.min(COLS - 1, Math.round((x - origin) * 10 / gap) + 24);
        int from = Math.max(a.end, b.end), right = -1;
        if (!notes.isEmpty() && complete) {
            var common = common(a, b, origin, gap, w, lines[0], bar, notes);
            if (common != null) return common;
        }
        // The start limit must not clip the right half of a numeral.
        for (int i = from; i <= Math.min(COLS - 1, limit + 23) + 4; i++) {
            if (right < 0 && i > limit) break;
            if (i < COLS && Math.min(a.density[i], b.density[i]) >= 3) {
                if (right < 0) from = i;
                right = i;
            } else if (right >= 0 && i - right > 3) {
                int size = right - from;
                right = -1;
                if (size < 9 || size > 23) continue;
                int num = a.digit(from, TOP + 10, false).agreed(b.digit(from, TOP + 10, false));
                if (num == 0) continue;
                int den = a.digit(from, TOP + 30, true).agreed(b.digit(from, TOP + 30, true));
                if (den == 0) continue;
                if (noClefs) {
                    // Without clefs the numeral may claim its own ink only.
                    // Require matching printed copies, aliases in both hands
                    // and independent music following in both hands.
                    float left = origin + from * gap / 10;
                    float end = left + (size + 1) * gap / 10;
                    if (!clippedMeterOwners(notes, bar, w, left, end, gap)) continue;
                    var top = meterCopy(left, end, lines[0], gap);
                    var bottom = meterCopy(left, end, lines[5], gap);
                    if (MeterChangeDetector.samePrintedMeterPair(gray, w, h, top, bottom))
                        return new Evidence(-1, -1, 0, new ScoreMeterChange(0, num, den),
                                bassInkStart(b, notes, bar, w, origin, gap, left, end), end);
                    continue;
                }
                int flats = complete ? signature(a, b, from, true, false) : 0;
                int sharps = complete ? signature(a, b, from, false, false) : 0;
                int key = flats != 0 && sharps != 0 ? 0 : sharps - flats;
                if (key == 0 && flats == 0 && sharps == 0 && !notes.isEmpty()
                        && initialClef(notes, 0) == ScoreNoteEvent.CLEF_TREBLE
                        && initialClef(notes, 1) == ScoreNoteEvent.CLEF_BASS) {
                    var upper = new Strip(labels, gray, w, h, origin, lines[0], gap, ScoreNoteEvent.CLEF_TREBLE);
                    var lower = new Strip(labels, gray, w, h, origin, lines[5], gap, ScoreNoteEvent.CLEF_BASS);
                    if (upper.clef == ScoreNoteEvent.CLEF_TREBLE && lower.clef == ScoreNoteEvent.CLEF_BASS) {
                        int rawFlats = shortKeyBeforeMeter(upper, lower, from, true);
                        int rawSharps = shortKeyBeforeMeter(upper, lower, from, false);
                        if (rawFlats == 0 || rawSharps == 0) key = rawSharps - rawFlats;
                    }
                }
                float left = origin + from * gap / 10, end = origin + (from + size + 1) * gap / 10;
                if (key == 0) left = bassInkStart(b, notes, bar, w, origin, gap, left, end);
                return new Evidence(a.clef, b.clef, key, new ScoreMeterChange(0, num, den), left, end);
            }
        }
        // Interior systems normally repeat the key without repeating the meter.
        if (!complete) return rawKey(labels, gray, w, h, origin, lines, gap, bar, notes);
        int boundary = Math.round((x - origin) * 10 / gap);
        int flats = signature(a, b, boundary, true, false), sharps = signature(a, b, boundary, false, true);
        if ((flats > 0 && sharps > 0) || Math.max(flats, sharps) < 2)
            return rawKey(labels, gray, w, h, origin, lines, gap, bar, notes);
        return new Evidence(a.clef, b.clef, sharps - flats, null, x, x);
    }

    // A clipped bass clef can leave a single predicted head on the
    // curve or either dot. Only claim it alongside a printed meter alias.
    private static float bassInkStart(Strip lower, List<ScoreNoteEvent> notes, MeasureRegion bar,
            int width, int origin, float gap, float left, float right) {
        if (lower.clef == ScoreNoteEvent.CLEF_TREBLE || left - origin > 5 * gap) return left;
        float candidate = -1;
        boolean numeral = false;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (x >= left) {
                if (x <= right) numeral = true;
                continue;
            }
            if (candidate >= 0 || n.staffIndex() != 1 || n.staffStep() < 5 || n.staffStep() > 7
                    || n.tiedFromPrevious() || (n.boundaryTies() & 12) != 0 || n.stemDirection() != 0
                    || n.beamCount() != 0 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return left;
            candidate = x;
        }
        if (!numeral || candidate < 0) return left;
        var bass = match(lower.ink, F, 7, TOP + 10, 5, 3, 23, 32, 1);
        float x = (candidate - origin) * 10 / gap;
        if (bass.score < .62f || x < bass.right - 11 || x >= bass.right) return left;
        return pairedBassDots(lower, bass) ? candidate : left;
    }

    private static MeterChangeDetector.Crop meterCopy(float left, float right, float top, float gap) {
        return new MeterChangeDetector.Crop(Math.round(left), Math.round(top), Math.round(right),
                Math.round(top + 4 * gap), Math.round(top), gap);
    }

    private static boolean clippedMeterOwners(List<ScoreNoteEvent> notes, MeasureRegion bar,
            int width, float left, float right, float gap) {
        int upper = 0, lower = 0, music = 0;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (x < left) continue;
            if (x > right) {
                if (x > right + gap && n.stemDirection() != 0) music |= 1 << n.staffIndex();
                continue;
            }
            // The left edge of a digit can look like an incoming tie.
            // Preserve an actual tie, an outgoing arc or a stemmed attack.
            if (n.tiedFromPrevious() || (n.boundaryTies() & 12) != 0 || n.stemDirection() != 0
                    || n.tupletDivisor() != 1 || n.staffStep() < 0 || n.staffStep() > 8
                    || n.augmentationDots() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
            if (n.staffIndex() == 0) upper |= 1 << n.staffStep();
            else lower |= 1 << n.staffStep();
        }
        // Require two distinct lobes occupying the same staff positions
        // in both copies. One shared note position is inconclusive.
        return Integer.bitCount(upper & lower) >= 2 && music == 3;
    }

    /** Narrow historical numerals can lie outside the font template's width range.
     * A paired 6/8 with a rest-only opening is usable when two later sixteenth lanes
     * independently establish twelve evenly spaced attacks. */
    private static Evidence narrowOpeningCompound(Strip a, Strip b, int origin, float gap,
            int boundary, List<ScoreNoteEvent> notes) {
        if (notes.isEmpty() || notes.stream().anyMatch(n -> n.measureIndex() == 0)
                || !sixteenthClock(notes, 1) || !sixteenthClock(notes, 2)) return null;
        int start = -1, end = -1;
        for (int x = Math.max(a.end, b.end); x <= Math.min(COLS - 1, boundary + 35); x++) {
            if (Math.min(a.density[x], b.density[x]) >= 3) {
                if (start < 0) start = x;
                end = x;
            } else if (start >= 0 && x - end > 3) {
                if (end - start >= 8 && end - start <= 20
                        && start >= boundary - 12 && start <= boundary + 20
                        && narrowSixEight(a, start, end) && narrowSixEight(b, start, end))
                    return new Evidence(-1, -1, 0, new ScoreMeterChange(0, 6, 8),
                            origin + (start - 2) * gap / 10, origin + (end + 3) * gap / 10);
                start = -1;
            }
        }
        return null;
    }

    private static boolean sixteenthClock(List<ScoreNoteEvent> notes, int measure) {
        boolean[][] attacks = new boolean[2][12];
        int[] sixteenths = new int[2];
        for (var n : notes) {
            if (n.measureIndex() != measure) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || n.tupletDivisor() != 1) return false;
            double position = 12 * n.positionInMeasure() - .5;
            int slot = (int) Math.round(position);
            if (slot < 0 || slot >= 12 || Math.abs(slot - position) > .24) return false;
            int staff = n.staffIndex();
            if (n.beamCount() == 2 && !attacks[staff][slot]) sixteenths[staff]++;
            attacks[staff][slot] = true;
        }
        int[] counts = new int[2];
        for (int slot = 0; slot < 12; slot++) {
            if (!attacks[0][slot] && !attacks[1][slot]) return false;
            for (int staff = 0; staff < 2; staff++) if (attacks[staff][slot]) counts[staff]++;
        }
        return counts[0] >= 10 && counts[1] >= 10 && sixteenths[0] >= 8 && sixteenths[1] >= 8;
    }

    private static boolean narrowSixEight(Strip strip, int left, int right) {
        int from = Math.max(0, left - 4), to = Math.min(COLS - 1, right + 4);
        int lowerBowls = 0, upperLeft = 0, upperRight = 0;
        int center = (left + right) / 2;
        for (int y = 12; y <= 18; y++) {
            int first = -1, last = -1;
            for (int x = from; x <= to; x++) if ((strip.ink[x][TOP + y] & 1) != 0) {
                if (first < 0) first = x;
                last = x;
            }
            if (first < 0 || last - first < 7 || first >= center || last <= center) continue;
            int white = 0;
            for (int x = first + 1; x < last; x++) if ((strip.ink[x][TOP + y] & 1) == 0) white++;
            if (white >= 3) lowerBowls++;
        }
        for (int y = 5; y <= 8; y++) {
            boolean onLeft = false, onRight = false;
            for (int x = from; x <= center - 2; x++) onLeft |= (strip.ink[x][TOP + y] & 1) != 0;
            for (int x = center + 2; x <= to; x++) onRight |= (strip.ink[x][TOP + y] & 1) != 0;
            if (onLeft) upperLeft++;
            if (onRight) upperRight++;
        }
        if (lowerBowls < 5 || upperLeft < 3 || upperRight > 2) return false;
        float eight = match(strip.ink, N8, left, TOP + 30, 3, 2, 8, 20, 1).score;
        float two = match(strip.ink, N2, left, TOP + 30, 3, 2, 8, 20, 1).score;
        float four = match(strip.ink, N4, left, TOP + 30, 3, 2, 8, 20, 1).score;
        return eight >= .55f && eight - Math.max(two, four) >= .08f;
    }

    // Header classification sometimes absorbs the first musical symbol.
    // Never advance a measure boundary or reintroduce the time signature.
    static int protectOpening(byte[] labels, byte[] gray, int w, int h, int left, int right,
            float top, float bottom, float gap) {
        var bar = new MeasureRegion(left / (float) w, right / (float) w, top, bottom);
        var reading = read(labels, gray, w, h, bar);
        if (reading == null || reading.meter == null) return left;
        int cut = Math.round(reading.right + gap * .5f);
        if (left - cut <= gap) return left;
        int support = 0;
        for (int y = Math.max(0, Math.round(top * h)); y < Math.min(h, Math.round(bottom * h)); y++) {
            for (int x = cut; x < left; x++) {
                int label = labels[y * w + x];
                if (label == OmrMeasurePostProcessor.STEM_OR_REST || label == OmrMeasurePostProcessor.NOTEHEAD)
                    support++;
            }
        }
        return support >= gap * gap * .15f ? cut : left;
    }

    /** A densely printed signature may continue beyond the semantic header mask.
     * Independently require the same longer ordered sequence on both physical staves
     * and both rasters, with a clef and a bounded first written attack. */
    private static Evidence extendSignature(OmrScoreInterpreter.Analysis score, MeasureRegion bar,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, int existing) {
        if (Math.abs(existing) >= 7 || gray.length != raw.length) return null;
        double attack = Double.POSITIVE_INFINITY;
        for (var n : score.notes()) {
            if (n.measureIndex() != 0 || n.stemDirection() == 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            attack = Math.min(attack, (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w);
        }
        if (!Double.isFinite(attack)) return null;
        // A missing signature followed by a stacked meter requires a clear
        // lead-in before the first played attack. Skip a second staff scan
        // when even the numeral cannot fit in that space.
        if (existing == 0 && attack - bar.left() * w < (bar.bottom() - bar.top()) * h / 12f) return null;
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(bar));
        if (staffs.size() != 2) return null;
        var upper = staffs.get(0);
        var lower = staffs.get(1);
        if (upper.index() != 0 || lower.index() != 1 || upper.count() != 2 || lower.count() != 2) return null;
        float gap = (upper.gap() + lower.gap()) * .5f;
        if (gap < 6 || Math.abs(upper.gap() - lower.gap()) > gap * .15f) return null;
        int x = Math.round(bar.left() * w), origin = -1, longest = 0;
        for (int col = Math.max(0, x - Math.round(12 * gap)); col < x - gap * 3; col++) {
            int ink = 0;
            for (int y = Math.round(upper.top()); y < Math.round(lower.bottom()); y++)
                if (labels[y * w + col] == OmrMeasurePostProcessor.STEM_OR_REST) ink++;
            if (ink > longest) { longest = ink; origin = col; }
        }
        if (origin < 0 || longest < .55f * (lower.bottom() - upper.top())) return null;
        int boundary = Math.round((x - origin) * 10 / gap);
        int limit = Math.min(COLS - 1, Math.min(boundary + 35,
                (int) Math.round((attack - origin) * 10 / gap) - 4));
        int upperClef = initialClef(score.notes(), 0), lowerClef = initialClef(score.notes(), 1);
        if (existing <= -2 && upperClef == ScoreNoteEvent.CLEF_TREBLE
                && (lowerClef == ScoreNoteEvent.CLEF_BASS || lowerClef == ScoreNoteEvent.CLEF_UNKNOWN)) {
            int count = compressedFlats(raw, w, h, x, gap, upper.top(), lower.top(), -existing);
            if (count > -existing && (raw == gray
                    || count == compressedFlats(gray, w, h, x, gap, upper.top(), lower.top(), -existing)))
                return new Evidence(upperClef, lowerClef, -count, null, x, x);
        }
        RawKeyPair prepared = keyPair(labels, gray, w, h, origin, upper.top(), lower.top(), gap,
                boundary, limit, upperClef, lowerClef, existing);
        // A single extra glyph can be the leading edge of the meter or a note accidental.
        if (prepared == null || existing != 0 && prepared.count() < Math.abs(existing) + 2) return null;
        RawKeyPair source = gray == raw ? prepared : keyPair(labels, raw, w, h, origin,
                upper.top(), lower.top(), gap, boundary, limit, upperClef, lowerClef, existing);
        if (source == null || source.count() != prepared.count() || source.upper() != prepared.upper()
                || source.lower() != prepared.lower()) return null;
        int sign = existing > 0 ? 1 : -1;
        return new Evidence(prepared.upper(), prepared.lower(), sign * prepared.count(),
                null, x, x);
    }

    private record FlatStroke(int x, int bottom, int length) {}

    /** Narrow engraved flats can overlap the next bowl. Use their distinct vertical
     * strokes and the alternating staff positions to verify the full signature. */
    static int compressedFlats(byte[] gray, int w, int h, int edge, float gap,
            float upper, float lower, int known) {
        if (gap < 10 || gap > 36 || known < 2 || known > 6) return 0;
        var a = flatStrokes(gray, w, h, edge, gap, upper, known);
        var b = flatStrokes(gray, w, h, edge, gap, lower + gap, known);
        if (a.size() <= known || a.size() != b.size()) return 0;
        for (int i = 0; i < a.size(); i++) {
            var first = a.get(i);
            var second = b.get(i);
            if (Math.abs(first.x - second.x) > .45f * gap
                    || Math.abs(first.length - second.length) > .35f * gap) return 0;
        }
        return a.size();
    }

    private static List<FlatStroke> flatStrokes(byte[] gray, int w, int h, int edge, float gap,
            float top, int known) {
        int y0 = Math.round(top - gap * 2), y1 = Math.round(top + gap * 5);
        if (y0 < 0 || y1 >= h || edge < 0 || edge >= w) return List.of();
        var strokes = new ArrayList<FlatStroke>();
        int start = Math.max(0, edge - Math.round((known + 2.5f) * gap));
        for (int x = start; x < edge - .55f * gap; x++) {
            int length = 0;
            for (int y = y0; y <= y1; y++) {
                if ((gray[y * w + x] & 255) < 155) {
                    length++;
                    continue;
                }
                if (length >= 2 * gap && length <= 2.8f * gap) {
                    var stroke = new FlatStroke(x, y - 1, length);
                    int last = strokes.size() - 1;
                    if (last >= 0 && x - strokes.get(last).x < .33f * gap) {
                        if (strokes.get(last).length < length) strokes.set(last, stroke);
                    } else strokes.add(stroke);
                }
                length = 0;
            }
        }
        for (int i = 0; i < strokes.size(); i++) {
            int count = strokes.size() - i;
            if (count <= known || count > FLATS.length) continue;
            var first = strokes.get(i);
            float delta = first.bottom - top - (FLATS[0] * .5f + .7f) * gap;
            if (Math.abs(delta) > gap) continue;
            boolean match = true;
            for (int j = 1; j < count; j++) {
                var current = strokes.get(i + j);
                float interval = current.x - strokes.get(i + j - 1).x;
                float expected = first.bottom + .5f * gap * (FLATS[j] - FLATS[0]);
                if (interval < .4f * gap || interval > .95f * gap
                        || Math.abs(current.bottom - expected) > .3f * gap) match = false;
            }
            var last = strokes.get(strokes.size() - 1);
            if (!match || edge - last.x > 2.3f * gap || last.x + gap >= w) continue;
            int lower = 0, upper = 0, total = 0;
            for (int dx = Math.round(.35f * gap); dx < .8f * gap; dx++) {
                for (int dy = Math.round(.22f * gap); dy < gap; dy++) {
                    int at = (last.bottom - dy) * w + last.x + dx;
                    if ((gray[at] & 255) < 155) lower++;
                    if ((gray[at - Math.round(gap) * w] & 255) < 155) upper++;
                    total++;
                }
            }
            if (lower >= .48f * total && upper < .36f * total) return strokes.subList(i, strokes.size());
        }
        return List.of();
    }


    private record RawKeyStaff(Strip strip, int clef, int end, float clefScore) {}
    private record RawKeyPair(int upper, int lower, int count, float quality) {}

    private static List<RawKeyStaff> rawKeyStaffs(byte[] labels, byte[] gray, int w, int h, int origin,
            float top, float gap, int known) {
        var result = new ArrayList<RawKeyStaff>();
        for (int clef : new int[]{ScoreNoteEvent.CLEF_TREBLE, ScoreNoteEvent.CLEF_BASS}) {
            if (known >= 0 && known != clef) continue;
            Strip strip = new Strip(labels, gray, w, h, origin, top, gap, clef);
            Hit glyph = clef == ScoreNoteEvent.CLEF_TREBLE
                    ? match(strip.ink, G, 12, TOP + 30, 10, 4, 21, 33, 2)
                    : match(strip.ink, F, 12, TOP + 10, 10, 4, 23, 35, 2);
            // The independently recognized clef can bound the search even when the
            // semantic clef shape is incomplete. Unknown clefs still need raster ink.
            if (strip.clef != clef && glyph.score < (known == clef ? .27f : .34f)) continue;
            int end = strip.clef == clef ? strip.end : glyph.right;
            result.add(new RawKeyStaff(strip, clef, end, glyph.score));
        }
        return result;
    }

    private static RawKeyPair keyPair(byte[] labels, byte[] gray, int w, int h, int origin, float upperTop,
            float lowerTop, float gap, int boundary, int limit, int upperClef, int lowerClef, int existing) {
        var candidates = new ArrayList<RawKeyPair>();
        boolean flat = existing < 0;
        for (var a : rawKeyStaffs(labels, gray, w, h, origin, upperTop, gap, upperClef))
            for (var b : rawKeyStaffs(labels, gray, w, h, origin, lowerTop, gap, lowerClef)) {
                if (existing == 0) {
                    if (pairedFlatBeforeMeter(a, b, boundary, limit))
                        candidates.add(new RawKeyPair(a.clef(), b.clef(), 1, 1f));
                    continue;
                }
                int left = a.end(), right = b.end(), previous = -1, count = 0;
                int compressed = 0;
                float sum = 0;
                for (int i = 0; i < 7; i++) {
                    Hit x = keyGlyph(a, flat, i, left), y = keyGlyph(b, flat, i, right);
                    int min = Math.min(x.left, y.left), max = Math.max(x.right, y.right);
                    if (x.score < .46f || y.score < .46f || x.score + y.score < 1f
                            || Math.abs(x.left - y.left) > 7 || max > limit + 2
                            || i > 0 && min < previous + 5) break;
                    // A single narrow interval can be part of an otherwise regular
                    // chain of sharps. Both staves must delimit independent glyphs.
                    if (!flat && i > 0 && min < previous + 7) {
                        if (x.left < left - 2 || y.left < right - 2 || ++compressed > 1) break;
                    }
                    sum += x.score + y.score;
                    previous = min;
                    left = x.right;
                    right = y.right;
                    count++;
                }
                int end = Math.max(left, right);
                if (count <= Math.abs(existing) || count < 3
                        || compressed > 0 && (count < 4 || sum < 1.24f * count)
                        || sum < (count == 3 ? 1.22f : 1.15f) * count
                        || Math.min(Math.abs(boundary - end), Math.abs(limit - end)) > 35) continue;
                candidates.add(new RawKeyPair(a.clef(), b.clef(), count, sum / count
                        + .15f * (a.clefScore() + b.clefScore())));
            }
        candidates.sort(java.util.Comparator.comparingInt(RawKeyPair::count).reversed()
                .thenComparing(java.util.Comparator.comparingDouble(RawKeyPair::quality).reversed()));
        if (candidates.isEmpty()) return null;
        var best = candidates.get(0);
        if (candidates.size() > 1) {
            var second = candidates.get(1);
            if (best.count() == second.count() && best.quality() - second.quality() < .08f) return null;
        }
        return best;
    }

    // Require the same sequence of clef, isolated flat and stacked meter
    // on both staves. The denominator is only a boundary witness.
    private static boolean pairedFlatBeforeMeter(RawKeyStaff a, RawKeyStaff b, int boundary, int limit) {
        if (a.clef() != ScoreNoteEvent.CLEF_TREBLE || b.clef() != ScoreNoteEvent.CLEF_BASS
                || a.clefScore() < .46f || b.clefScore() < .46f) return false;
        Hit x = keyGlyph(a, true, 0, a.end()), y = keyGlyph(b, true, 0, b.end());
        int end = Math.max(x.right, y.right);
        if (Math.min(x.score, y.score) < .55f || x.score + y.score < 1.20f
                || Math.abs(x.left - y.left) > 6 || Math.abs(end - boundary) > 12
                || keyGlyph(a, false, 0, a.end()).score + keyGlyph(b, false, 0, b.end()).score
                    > x.score + y.score - .20f) return false;
        for (int p = end + 4; p <= Math.min(end + 18, limit - 13); p += 2) {
            Digit upper = a.strip().digit(p, TOP + 30, true);
            Digit lower = b.strip().digit(p, TOP + 30, true);
            if (upper.agreed(lower) == 0) continue;
            if (a.strip().digit(p, TOP + 10, false).score > .4f
                    && b.strip().digit(p, TOP + 10, false).score > .4f) return true;
        }
        return false;
    }

    private static Hit keyGlyph(RawKeyStaff staff, boolean flat, int index, int previous) {
        int line = (flat ? FLATS : SHARPS)[index] + (staff.clef() == ScoreNoteEvent.CLEF_BASS ? 2 : 0);
        return match(staff.strip().ink, flat ? FLAT : SHARP, previous + (index == 0 ? 5 : 0),
                TOP + line * 5, index == 0 ? 12 : 7, 4, 7, 13, 2);
    }


    /** Explicit C or barred-C observation. Numeric meter readers never create this witness. */
    record TimeSign(boolean cut, float left, float right, float top, float gap, int votes) {
        TimeSign(boolean cut, float left, float right, float top, float gap) {
            this(cut, left, right, top, gap, 2);
        }
    }

    // A number alone does not distinguish 4/4 from a printed C. Resolve the sign only
    // on the opening system, and require all visible staves to agree on its column.
    static TimeSign ensembleTimeSign(ScorePageInterpretation page, byte[] labels, byte[] gray,
            byte[] raw, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || page.measures().isEmpty() || page.notes().isEmpty()
                || labels == null || gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || labels.length != gray.length || raw.length != gray.length)
            return null;
        var first = page.notes().get(0);
        int count = first.staffCount();
        if ((count != 3 && count != 4) || first.measureIndex() != 0
                || page.meterChanges().stream().noneMatch(m -> m.measureIndex() == 0
                        && m.numerator() == m.denominator() && (m.numerator() == 2 || m.numerator() == 4)))
            return null;
        var bar = page.measures().get(0);
        float edge = bar.left() * width, span = (bar.right() - bar.left()) * width;
        float attack = edge + span;
        for (var note : page.notes()) {
            if (note.measureIndex() != 0) continue;
            if (note.staffCount() != count) return null;
            attack = Math.min(attack, edge + span * note.positionInMeasure());
        }
        for (var rest : page.rests())
            if (rest.measureIndex() == 0) attack = Math.min(attack, edge + span * rest.positionInMeasure());

        TimeSign chosen = null;
        int seen = 0;
        float bottom = -1;
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) * .5f;
            if (center < bar.top() * height || center > bar.bottom() * height) continue;
            float gap = staff.gap();
            if (staff.count() != count || staff.index() != seen || staff.top() <= bottom
                    || !(gap >= 6 && gap <= 64) || staff.bottom() >= height) return null;
            int left = Math.max(0, Math.round(edge - 3.5f * gap));
            int right = Math.min(width, Math.round(Math.min(edge + 8 * gap, edge + span)));
            int top = Math.round(staff.top());
            var mark = singleTimeSign(labels, gray, width, height, top, gap, left, right);
            if (mark == null || mark.right() >= attack) return null;
            if (gray != raw) {
                var original = singleTimeSign(labels, raw, width, height, top, gap, left, right);
                if (original == null || mark.cut() != original.cut()
                        || Math.abs(mark.left() - original.left()) > .28f * gap
                        || Math.abs(mark.right() - original.right()) > .28f * gap) return null;
            }
            if (chosen == null) chosen = mark;
            else if (chosen.cut() != mark.cut() || Math.abs(gap - chosen.gap()) > .20f * chosen.gap()
                    || Math.abs(mark.left() - chosen.left()) > .55f * gap
                    || Math.abs(mark.right() - chosen.right()) > .55f * gap) return null;
            seen++;
            bottom = staff.bottom();
        }
        return seen == count && chosen != null
                ? new TimeSign(chosen.cut(), chosen.left(), chosen.right(), chosen.top(), chosen.gap(), seen)
                : null;
    }

    private static TimeSign singleTimeSign(byte[] labels, byte[] plane, int width, int height,
            int top, float gap, int left, int right) {
        var readings = CommonTimeMeter.candidates(labels, plane, width, height, top, gap, 0, left, right);
        if (readings.size() != 1) return null;
        var mark = readings.get(0);
        var crop = mark.crop();
        if (CommonTimeMeter.keyOwnsCut(labels, plane, width, height, crop)
                || CommonTimeMeter.keyFlatOwnsCommon(labels, plane, width, height, crop)
                || CommonTimeMeter.hasCenteredSharp(plane, width, height, crop)) return null;
        return new TimeSign(mark.numerator() == 2, crop.left(), crop.right() - 1, top, gap, 1);
    }

    static ScorePageInterpretation retainTimeSign(ScorePageInterpretation page, Evidence header,
            MeterChangeDetector.OpeningMeterOwnership opening, byte[] gray, int width, int height) {
        return retainTimeSign(page, header, opening, gray, width, height, null, null, null);
    }

    static ScorePageInterpretation retainTimeSign(ScorePageInterpretation page, Evidence header,
            MeterChangeDetector.OpeningMeterOwnership opening, byte[] gray, int width, int height,
            byte[] labels, byte[] raw, List<PlayingTechniqueDetector.Staff> staffs) {
        TimeSign sign = opening.sign();
        if (header != null && header.sign() != null) {
            if (sign != null && sign.cut() != header.sign().cut()) return page;
            sign = header.sign();
        }
        if (sign == null && (header == null || header.meter() == null))
            sign = ensembleTimeSign(page, labels, gray, raw, width, height, staffs);
        if (sign == null || gray == null || gray.length != (long) width * height
                || !(sign.gap() > 0 && sign.gap() <= 128)) return page;
        int value = sign.cut() ? 2 : 4;
        var meter = new ScoreMeterChange(0, value, value);
        if (!page.meterChanges().contains(meter)
                || page.meterChanges().stream().anyMatch(m -> m.measureIndex() == 0 && !m.equals(meter)))
            return page;
        var source = page.clockContextSource();
        var origin = source.origin();
        if (origin.width() != width || origin.height() != height || origin.labelsSha256().isEmpty()
                || !origin.rasterSha256().equals(ScoreClockContextCapture.digest(gray))) return page;
        int left = Math.round(sign.left()), right = Math.round(sign.right());
        int top = Math.round(sign.top()), bottom = Math.round(sign.top() + 4 * sign.gap());
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || right <= left || bottom <= top || (long) (right - left + 1) * (bottom - top + 1) > 65536)
            return page;
        var pixels = new ArrayList<Integer>();
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if ((gray[y * width + x] & 255) < 160) pixels.add(y * width + x);
        if (pixels.isEmpty()) return page;
        var rows = new ArrayList<>(source.meters());
        int ordinal = rows.stream().mapToInt(ScoreClockContextSource.MeterRead::ordinal).max().orElse(-1) + 1;
        if (ordinal >= 10000 || rows.size() >= 10000 || rows.size() + source.partWords().size()
                + source.numbers().size() + source.printedValues().size() + source.glyphLedgers().size()
                + source.restValues().size() + source.voiceGroups().size() + source.syncAnchors().size()
                + source.missing().size() >= 100000) return page;
        rows.add(new ScoreClockContextSource.MeterRead(ordinal, 0, sign.cut() ? "\uD834\uDD35" : "\uD834\uDD34",
                value, value, new ScoreClockContextSource.RasterBox(left, top, right, bottom),
                sign.top(), sign.gap(), sign.votes(), pixels.size(), ScoreClockContextCapture.members(pixels),
                ScoreClockContextSource.MeterRoute.READER_BOUNDED, true, ScoreClockContextSource.Status.OBSERVATION));
        return page.withClockContextSource(new ScoreClockContextSource(origin, source.noteCount(),
                source.measureCount(), source.restCount(), source.partWords(), source.numbers(), rows,
                source.printedValues(), source.glyphLedgers(), source.restValues(), source.voiceGroups(),
                source.syncAnchors(), source.missing()));
    }

    private record CommonKeyCopy(float start, float end, boolean cut) {}

    // A segmented common-time sign can surface as more than one pitched event.
    // Locate both printed copies independently before trusting those events as music.
    private static Evidence pairedOpeningBowls(List<ScoreNoteEvent> notes, MeasureRegion bar,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || raw == null || gray == null || labels == null
                || labels.length != (long) w * h || gray.length != labels.length || raw.length != labels.length)
            return null;
        int hands = 0;
        for (var note : notes) {
            if (note.measureIndex() != 0) break;
            if (note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1) return null;
            if (note.positionInMeasure() < .3f && Math.abs(note.staffStep() - 4) <= 1)
                hands |= 1 << note.staffIndex();
        }
        if (hands != 3) return null;
        var rows = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(bar));
        int edge = Math.round(bar.left() * w);
        float from = Float.POSITIVE_INFINITY, to = -1, firstTop = 0, firstGap = 0;
        int copies = 0;
        for (var row : rows) {
            float gap = row.gap(), center = row.bottom() - 2 * gap;
            if (gap < 8 || gap > 34 || center < bar.top() * h || center > bar.bottom() * h) continue;
            float[] rails = null;
            for (int n = 0; n <= 4; n++) {
                int step = (n + 1) / 2 * (n % 2 == 0 ? 1 : -1);
                rails = PrintedDirectionStaff.printedRules(gray, w, h, edge + gap, row.bottom() + step * gap, gap);
                if (rails != null) break;
            }
            if (rails == null) continue;
            gap = rails[1];
            float top = rails[0] - 4 * gap;
            int origin = edge - Math.round(2 * gap);
            if (origin < 0 || top < 0 || top + 4 * gap >= h) return null;
            var a = openingBowl(labels, gray, w, h, origin, top, gap);
            var b = openingBowl(labels, raw, w, h, origin, top, gap);
            if (a == null || b == null || Math.abs(a.left - b.left) > 2 || Math.abs(a.right - b.right) > 2)
                return null;
            float left = origin + Math.min(a.left, b.left) * gap / 10;
            float right = origin + Math.max(a.right, b.right) * gap / 10;
            if (copies == 0) {
                firstTop = top;
                firstGap = gap;
            } else if (Math.abs(gap - firstGap) > .12f * gap || top - firstTop < gap * 6
                    || Math.abs(from - left) > .75f * gap || Math.abs(to - right) > .75f * gap) return null;
            from = Math.min(from, left);
            to = Math.max(to, right);
            copies++;
        }
        if (copies != 2) return null;
        hands = 0;
        boolean music = false;
        for (var note : notes) {
            if (note.measureIndex() != 0) break;
            float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * w;
            if (x > to + firstGap) {
                music |= note.stemDirection() != 0;
                continue;
            }
            if (x < from || x > to || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.tiedFromPrevious() || note.crossStaffBeam()
                    || note.augmentationDots() != 0 || note.tupletDivisor() != 1 || ScoreNoteTiming.grace(note)
                    || Math.abs(note.staffStep() - 4) > 1) return null;
            hands |= 1 << note.staffIndex();
        }
        return hands == 3 && music ? new Evidence(-1, -1, 0, new ScoreMeterChange(0, 4, 4),
                from, to, -1, -1, new TimeSign(false, from, to, firstTop, firstGap)) : null;
    }

    private static Hit openingBowl(byte[] labels, byte[] image, int w, int h, int origin, float top, float gap) {
        var strip = new Strip(labels, image, w, h, origin, top, gap);
        var hit = match(strip.ink, COMMON, 30, TOP + 20, 15, 3, 14, 24, 1);
        if (hit.score < .68f || barred(strip, hit.left, hit.right)) return null;
        int clefInk = 0;
        for (int y = Math.round(top); y <= Math.round(top + 4 * gap); y++)
            for (int x = Math.max(0, origin - Math.round(6 * gap)); x < origin; x++)
                if (labels[y * w + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) clefInk++;
        if (clefInk < gap * gap) return null;
        for (int x = hit.left; x <= hit.right; x++) {
            int outside = 0;
            for (int y = 13; y <= 17; y++) {
                outside += strip.ink[x][TOP + 20 - y] & 1;
                outside += strip.ink[x][TOP + 20 + y] & 1;
            }
            if (outside >= 4) return null;
        }
        return hit;
    }

    // A clipped-frame comparison can legitimately lose a former note at a C.
    // Require the accepted written meter and independently re-read the precise
    // head site in the unmasked source. A matching horizontal coordinate alone
    // cannot retire an interior attack on another staff.
    static boolean ownsOpeningCenter(ScorePageInterpretation page, byte[] labels, byte[] source,
            int w, int h, float x, float y) {
        if (labels == null || source == null || labels.length != (long) w * h || source.length != labels.length
                || page.measures().isEmpty() || !page.meterChanges().contains(new ScoreMeterChange(0, 4, 4)))
            return false;
        var bar = page.measures().get(0);
        if (y < bar.top() * h || y > bar.bottom() * h) return false;
        for (var sign : page.clockContextSource().meters()) {
            if (sign.measure() != 0 || sign.votes() < 2 || !sign.originalProducerAccepted()
                    || !"\uD834\uDD34".equals(sign.text()) || sign.numerator() != 4 || sign.denominator() != 4
                    || x < sign.bounds().left() || x > sign.bounds().right()) continue;
            float gap = sign.gap();
            if (gap < 8 || gap > 34 || !Float.isFinite(gap)) continue;
            for (float shift : new float[]{0, -.5f, .5f}) {
                var fit = PrintedDirectionStaff.printedRules(source, w, h, x, y + (2 + shift) * gap, gap);
                if (fit == null || Math.abs(fit[1] - gap) > gap * .12f
                        || Math.abs(fit[0] - 2 * fit[1] - y) > gap * .8f) continue;
                float top = fit[0] - 4 * fit[1];
                int origin = Math.round(bar.left() * w) - Math.round(2 * fit[1]);
                if (origin < 0 || top < 0 || fit[0] >= h) continue;
                var hit = openingBowl(labels, source, w, h, origin, top, fit[1]);
                if (hit != null && x >= origin + hit.left * fit[1] / 10
                        && x <= origin + hit.right * fit[1] / 10) return true;
            }
        }
        return false;
    }

    /** A repeated key at the next row can corroborate an incomplete opening.
     * The opening still needs its own aligned signatures and printed C signs. */
    private static Evidence openingCommonKey(OmrScoreInterpreter.Analysis score, List<MeasureRegion> measures,
            byte[] labels, byte[] gray, byte[] source, int w, int h) {
        if (score.keyChanges().isEmpty() || labels == null || gray == null || source == null
                || labels.length != (long) w * h || gray.length != labels.length || source.length != labels.length)
            return null;
        int fifths = score.keyChanges().get(0).fifths();
        if (fifths == 0 || !recursOnFollowingRow(score.keyChanges(), measures, fifths)) return null;
        var bar = measures.get(0);
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, source, w, h, List.of(bar)).stream()
                .filter(staff -> (staff.top() + staff.bottom()) * .5f > bar.top() * h
                        && (staff.top() + staff.bottom()) * .5f < bar.bottom() * h).toList();
        if (staffs.size() != 2 || staffs.get(0).index() != 0 || staffs.get(1).index() != 1
                || staffs.get(0).count() != 2 || staffs.get(1).count() != 2) return null;
        float firstStem = Float.POSITIVE_INFINITY;
        for (var note : score.notes()) {
            if (note.measureIndex() != 0) break;
            if (note.staffCount() != 2) return null;
            if (note.stemDirection() != 0 && note.kind() == ScoreNoteEvent.Kind.PITCHED)
                firstStem = Math.min(firstStem, (bar.left() + note.positionInMeasure()
                        * (bar.right() - bar.left())) * w);
        }
        if (!Float.isFinite(firstStem)) return null;
        CommonKeyCopy upper = null;
        float edge = bar.left() * w;
        int commonShift = 0;
        for (var staff : staffs) {
            float[] rails = PrintedDirectionStaff.printedRules(source, w, h, edge + staff.gap(),
                    staff.bottom(), staff.gap());
            int shift = 0;
            if (rails == null) {
                // A sloping system can move both local header baselines one rule
                // away from the row estimate. Require a unique complete fit on
                // the header itself and the same displacement on both staves.
                for (int step = -1; step <= 1; step += 2) {
                    var local = PrintedDirectionStaff.printedRules(source, w, h, edge - 2 * staff.gap(),
                            staff.bottom() + step * staff.gap(), staff.gap());
                    if (local == null) continue;
                    if (rails != null) return null;
                    rails = local;
                    shift = step;
                }
                if (rails == null) return null;
            }
            if (upper != null && commonShift != shift) return null;
            commonShift = shift;
            float gap = rails[1], top = rails[0] - 4 * gap;
            // One rail can fade near the brace. This origin only proposes a
            // crop for the two independent clef, accidental and meter checks.
            int origin = soloStart(source, w, h, top, gap, edge, shift == 0 ? 5 : 4);
            if (origin < 0) return null;
            var raw = commonKeyCopy(new Strip(labels, source, w, h, origin, top, gap), origin, gap, fifths);
            var decoded = source == gray ? raw
                    : commonKeyCopy(new Strip(labels, gray, w, h, origin, top, gap), origin, gap, fifths);
            if (raw == null || decoded == null || raw.cut != decoded.cut
                    || Math.abs(raw.start - decoded.start) > gap * .35f
                    || Math.abs(raw.end - decoded.end) > gap * .35f
                    || firstStem < Math.max(raw.end, decoded.end) + gap * .65f) return null;
            int candidates = 0;
            float center = top + 2 * gap;
            for (var note : score.notes()) {
                if (note.measureIndex() != 0) break;
                if (note.staffIndex() != staff.index()) continue;
                float x = edge + note.positionInMeasure() * (bar.right() - bar.left()) * w;
                if (x < raw.start - gap * .3f || x > raw.end + gap * .3f) continue;
                if (++candidates > 1 || note.stemDirection() != 0 || note.beamCount() != 0
                        || note.tiedFromPrevious() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || Math.abs(note.pageY() * h - center) > gap * 1.15f) return null;
            }
            if (upper != null) {
                if (upper.cut != raw.cut || Math.abs(upper.start - raw.start) > gap * .45f
                        || Math.abs(upper.end - raw.end) > gap * .45f) return null;
                return new Evidence(-1, -1, fifths, new ScoreMeterChange(0, raw.cut ? 2 : 4, raw.cut ? 2 : 4),
                        Math.min(upper.start, raw.start), Math.max(upper.end, raw.end), -1, -1,
                        new TimeSign(raw.cut, raw.start, raw.end, top, gap));
            }
            upper = raw;
        }
        return null;
    }

    private static CommonKeyCopy commonKeyCopy(Strip strip, int origin, float gap, int fifths) {
        if (strip.clef == ScoreNoteEvent.CLEF_UNKNOWN) return null;
        int end = strip.end;
        for (int i = 0; i < Math.abs(fifths); i++) {
            var glyph = strip.rawAccidental(fifths < 0, i, end);
            if (glyph.score < .62f || glyph.left < end - 2) return null;
            end = glyph.right;
        }
        var meter = match(strip.ink, COMMON, end + 12, TOP + 20, 9, 3, 13, 22, 1);
        if (meter.score < .60f || meter.left < end + 3 || !quietHeaderColumns(strip, end + 2, meter.left - 2))
            return null;
        return new CommonKeyCopy(origin + meter.left * gap / 10, origin + meter.right * gap / 10,
                barred(strip, meter.left, meter.right));
    }

    static Evidence opening(OmrScoreInterpreter.Analysis score, List<MeasureRegion> measures,
            byte[] labels, byte[] gray, int w, int h) {
        return opening(score, measures, labels, gray, gray, w, h);
    }

    static Evidence opening(OmrScoreInterpreter.Analysis score, List<MeasureRegion> measures,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (measures.isEmpty() || score.notes().isEmpty()) return null;
        var first = measures.get(0);
        float y = (first.top() + first.bottom()) / 2;
        for (var m : measures) if (m.top() >= y || m.bottom() <= y) {
            var original = openingCommonKey(score, measures, labels, gray, raw, w, h);
            return original != null ? original : pairedOpeningBowls(score.notes(), first, labels, gray, raw, w, h);
        }
        for (var n : score.notes()) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return null;
        int existing = score.keyChanges().stream().filter(k -> k.measureIndex() == 0)
                .mapToInt(ScoreKeyChange::fifths).findFirst().orElse(0);
        var evidence = read(labels, gray, w, h, first, score.notes(), existing == 0);
        if (existing == 0 && evidence != null) existing = evidence.fifths();
        var extension = existing == 0 && evidence != null ? null
                : extendSignature(score, first, labels, gray, raw, w, h, existing);
        if (extension != null && (evidence == null || Math.abs(extension.fifths()) > Math.abs(evidence.fifths()))) {
            evidence = evidence != null && evidence.meter() != null
                    ? new Evidence(extension.upper(), extension.lower(), extension.fifths(), evidence.meter(),
                            evidence.left(), evidence.right(), -1, -1, evidence.sign()) : extension;
        }
        if (evidence == null) return null;
        for (var key : score.keyChanges()) {
            if (key.measureIndex() != 0) continue;
            if (evidence.fifths == 0) continue;
            if (key.fifths() * evidence.fifths <= 0 || Math.abs(key.fifths()) > Math.abs(evidence.fifths))
                return null;
            // With a complete matching header, preserve the existing rest and
            // meter owners. They can use numeral aliases to locate leading rests.
            if (key.fifths() == evidence.fifths) return isolatedNumeral(evidence, first, w, score.notes());
        }
        return evidence;
    }

    // A recognized key can still leave a single numeral classified as a pitched attack.
    // Both clefs must have independently matched the same stacked digits.
    static Evidence isolatedNumeral(Evidence header, MeasureRegion bar, int w, List<ScoreNoteEvent> notes) {
        if (header.meter == null || header.meter.denominator() != 8
                || header.upper < 0 || header.lower < 0 || header.right <= header.left) return null;
        float width = header.right - header.left;
        int music = 0, aliases = 0;
        for (var note : notes) {
            if (note.measureIndex() != 0) continue;
            float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * w;
            if (x > header.right + width) {
                if (note.stemDirection() != 0) music |= 1 << note.staffIndex();
                continue;
            }
            if (x < header.left || x > header.right || ++aliases > 1
                    || note.staffStep() != 6 || note.beamCount() != 0 || note.augmentationDots() != 0
                    || note.tiedFromPrevious() || note.boundaryTies() != 0 || note.tupletDivisor() != 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return null;
        }
        return aliases == 1 && music == 3
                ? new Evidence(-1, -1, 0, header.meter, header.left, header.right) : null;
    }

    static OmrScoreInterpreter.Analysis recover(OmrScoreInterpreter.Analysis score, Evidence evidence) {
        if (evidence == null) return score;
        var keys = new ArrayList<>(score.keyChanges());
        boolean truncated = false;
        if (evidence.fifths != 0) {
            var change = new ScoreKeyChange(0, evidence.fifths);
            truncated = keys.removeIf(key -> key.measureIndex() == 0);
            keys.add(0, change);
        }
        if (evidence.upper < 0 && evidence.lower < 0 && evidence.digitStart <= 0)
            return new OmrScoreInterpreter.Analysis(score.notes(), keys, score.rests(), score.tremoloSource(),
                    score.clockProducerSource(), score.clockContextSource());
        var notes = new ArrayList<ScoreNoteEvent>(score.notes().size());
        boolean[] seen = new boolean[2];
        int[] initial = {-1, -1};
        for (var n : score.notes()) {
            int staff = n.staffIndex();
            int clef = n.clefBottomDiatonic();
            if (clef != ScoreNoteEvent.CLEF_UNKNOWN) {
                if (truncated && evidence.meter == null && initial[staff] < 0 && n.measureIndex() == 0
                        && (clef == ScoreNoteEvent.CLEF_TREBLE || clef == ScoreNoteEvent.CLEF_BASS))
                    initial[staff] = clef;
                if (clef != initial[staff]) seen[staff] = true;
            }
            int printed = staff == 0 ? evidence.upper : evidence.lower;
            notes.add(seen[staff] || printed == clef || printed < 0 ? n : n.withClef(printed));
        }
        if (evidence.digitStart > 0) {
            var aliases = new java.util.BitSet();
            for (int i = 0; i < score.rests().size(); i++) {
                var rest = score.rests().get(i);
                if (rest.measureIndex() == 0 && rest.staffCount() == 2 && rest.kind() == ScoreRestEvent.Kind.LITERAL
                        && rest.positionInMeasure() >= evidence.digitStart && rest.positionInMeasure() <= evidence.digitEnd
                        && rest.durationBeats() <= 1) aliases.set(i);
            }
            if (aliases.cardinality() == 1 && score.clockContextSource().voiceGroups().stream()
                    .noneMatch(group -> group.restIndices().stream().anyMatch(aliases::get))) {
                var rests = new ArrayList<>(score.rests());
                rests.remove(aliases.nextSetBit(0));
                return new OmrScoreInterpreter.Analysis(notes, keys, rests, score.tremoloSource(),
                        score.clockProducerSource(), score.clockContextSource().withoutRestAliases(aliases));
            }
        }
        return new OmrScoreInterpreter.Analysis(notes, keys, score.rests(), score.tremoloSource(),
                score.clockProducerSource(), score.clockContextSource());
    }


    // An already recognized key releases the header's ownership of notes, but
    // the paired glyphs can still contradict a single cropped numeral.
    static List<ScoreMeterChange> repairContradictedShortMeter(
            List<ScoreMeterChange> meters, Evidence evidence, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, byte[] labels, byte[] gray, int w, int h) {
        if (evidence != null && evidence.meter() != null)
            return repairContradictedShortMeter(meters, evidence, notes);
        if (bars.size() < 2 || notes.isEmpty() || meters.isEmpty()) return meters;
        var first = meters.stream().filter(m -> m.measureIndex() == 0).findFirst().orElse(null);
        if (first == null || first.numerator() != 1 || first.quarterBeats() > 1) return meters;
        var bar = bars.get(0);
        float mid = (bar.top() + bar.bottom()) * .5f;
        for (var b : bars) if (b.top() >= mid || b.bottom() <= mid) return meters;
        for (var n : notes) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return meters;
        if (labels == null || gray == null || w <= 0 || h <= 0 || labels.length != (long) w*h
                || gray.length != labels.length) return meters;
        var printed = read(labels, gray, w, h, bar);
        if (printed == null || printed.right() <= printed.left()) return meters;
        if (printed.upper() < 0 || printed.lower() < 0) {
            // The matching numeral copies can own the meter even when one clef
            // is obscured. Keep this proof in the header, ahead of the music.
            boolean oneKnownClef = printed.upper() < 0 && printed.lower() == ScoreNoteEvent.CLEF_BASS
                    || printed.upper() == ScoreNoteEvent.CLEF_TREBLE && printed.lower() < 0;
            if (!oneKnownClef || !new ScoreMeterChange(0, 4, 4).equals(printed.meter())
                    || printed.right() > bar.left() * w) return meters;
        }
        return repairContradictedShortMeter(meters, printed, notes);
    }

    /** Two matching printed copies can disprove a tiny reading that cannot contain
     * independently recognized notes in consecutive bars. Preserve other conflicts. */
    static List<ScoreMeterChange> repairContradictedShortMeter(
            List<ScoreMeterChange> meters, Evidence evidence, List<ScoreNoteEvent> notes) {
        if (evidence == null || evidence.meter == null || evidence.meter.quarterBeats() < 2)
            return meters;
        var candidate = meters.stream().filter(m -> m.measureIndex() == 0).findFirst().orElse(null);
        if (candidate == null || candidate.numerator() != 1 || candidate.quarterBeats() > 1)
            return meters;
        int limit = meters.stream().mapToInt(ScoreMeterChange::measureIndex)
                .filter(m -> m > 0).min().orElse(3);
        var witnesses = new java.util.HashSet<Integer>();
        for (var note : notes) {
            if (note.measureIndex() >= Math.min(limit, 3) || note.crossStaffBeam()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(note) || note.beamCount() != 0
                    || note.unbeamedDurationBeats() <= candidate.quarterBeats()
                    || note.unbeamedDurationBeats() > evidence.meter.quarterBeats()) continue;
            witnesses.add(note.measureIndex());
        }
        if (witnesses.size() < 2) return meters;
        var result = new ArrayList<>(meters);
        result.set(result.indexOf(candidate), evidence.meter);
        return result;
    }

    static MeterChangeDetector.OpeningMeterOwnership own(
            MeterChangeDetector.OpeningMeterOwnership original, Evidence evidence, MeasureRegion bar, int w) {
        if (evidence == null || evidence.meter == null || original.meter() != null) return original;
        var notes = new ArrayList<ScoreNoteEvent>();
        for (var n : original.notes()) {
            float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
            if (n.measureIndex() != 0 || x < evidence.left || x > evidence.right) notes.add(n);
        }
        // A clean header is only a fallback. Give independent printed readings priority.
        if (notes.size() == original.notes().size()) return original;
        return new MeterChangeDetector.OpeningMeterOwnership(notes, evidence.meter);
    }

    private record CommonBounds(float start, float end, float gap, float span, boolean cut) {}

    private static CommonBounds pairedCommon(MeasureRegion bar, byte[] labels, byte[] gray, int w, int h) {
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(bar));
        if (staffs.size() != 2) return null;
        int x = Math.round(bar.left() * w);
        float gap = (staffs.get(0).gap() + staffs.get(1).gap()) * .5f;
        if (gap < 6) return null;
        int origin = Math.max(0, x - Math.round(2 * gap));
        int center = Math.round((x - origin) * 10 / gap) + 8;
        int left = -1, right = -1;
        boolean cut = true;
        for (var staff : staffs) {
            var strip = new Strip(labels, gray, w, h, origin, staff.top(), gap);
            var hit = match(strip.ink, COMMON, center, TOP + 20, 15, 3, 14, 24, 1);
            if (hit.score < .60f || left >= 0 && (Math.abs(left - hit.left) > 3
                    || Math.abs(right - hit.right) > 3)) return null;
            cut &= barred(strip, hit.left, hit.right);
            left = hit.left;
            right = hit.right;
        }
        float span = (bar.right() - bar.left()) * w;
        float end = origin + right * gap / 10 - x;
        return new CommonBounds(origin + left * gap / 10 - x, end, gap, span, cut);
    }

    // A segmented C can yield both a head and a flagged fragment. Require two
    // matched glyphs, then a clear gap before the music on both staves.
    static ScorePageInterpretation commonNoteAliases(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h) {
        if (score.measures().isEmpty() || score.openingPickup()) return score;
        // A cut-time stroke can be mistaken for a stem on a single staff.
        // Require both printed slashes and an explicit opening meter.
        boolean cut = !score.meterChanges().isEmpty();
        if (cut && !score.meterChanges().get(0).equals(new ScoreMeterChange(0, 2, 2))) return score;
        var bar = score.measures().get(0);
        var aliases = new java.util.BitSet();
        int hands = 0;
        int music = 0;
        int stemless = 0;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2) return score;
            if (n.positionInMeasure() > (cut ? .16f : .075f)) {
                if (n.stemDirection() != 0) music |= 1 << n.staffIndex();
                continue;
            }
            if (cut && (n.beamCount() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.articulations() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) return score;
            if (n.stemDirection() == 0) stemless++;
            if (!cut && n.stemDirection() != 0 || n.staffStep() < 3 || n.staffStep() > 5
                    || n.augmentationDots() != 0 || n.unbeamedDurationBeats() > 1 || n.tiedFromPrevious()) return score;
            aliases.set(i);
            hands |= 1 << n.staffIndex();
        }
        if (cut) {
            if (stemless == 0 || aliases.cardinality() != 2 || (hands & music) != 0 || (hands | music) != 3)
                return score;
        } else if (hands != 3 || music != 3 || aliases.cardinality() > 4) return score;
        if (score.clockContextSource().voiceGroups().stream().anyMatch(
                group -> group.noteIndices().stream().anyMatch(aliases::get))) return score;
        var bounds = pairedCommon(bar, labels, gray, w, h);
        if (bounds == null || cut && !bounds.cut) return score;
        float span = bounds.span, end = bounds.end, gap = bounds.gap;
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            if (note.measureIndex() == 0) {
                float offset = note.positionInMeasure() * span;
                if (aliases.get(i)) {
                    if (offset > end + .25f * gap || offset < bounds.start - .25f * gap)
                        return score;
                    continue;
                }
                if (offset < end + gap) return score;
            }
            notes.add(note);
            owners.add(i);
        }
        return score.withNotes(notes, owners).withClockContextSource(
                score.clockContextSource().withoutUnownedNotes(aliases));
    }

    /** Common time can produce apparent silence on both staves. Require paired
     * glyphs, rests inside their bounds and two aligned attacks after the ink. */
    /** Low-resolution numerals may occupy clef-sized crops. Require both staff copies
     * to agree on both digits before using their shared left margin as a header. */
    static List<ScoreMeterChange> pairedHeaders(List<ScoreMeterChange> readings,
            List<MeterChangeDetector.Crop> crops, byte[] labels, byte[] gray, int w, int h,
            List<MeasureRegion> bars, List<ScoreNoteEvent> notes) {
        if (bars.isEmpty() || bars.size() > 512 || crops.size() < 2 || crops.size() > 384
                || labels == null || gray == null || gray.length != (long) w * h
                || labels.length != gray.length || notes.size() > 12000) return readings;
        var changes = new ArrayList<>(readings);
        int budget = 24;
        boolean confirmed = false;
        for (int i = 0; i < bars.size(); i++) {
            var bar = bars.get(i);
            if (i > 0 && bar.top() < bars.get(i - 1).bottom()) continue;
            int lanes = 0;
            for (var n : notes)
                if (n.measureIndex() == i && n.staffCount() == 2) lanes |= 1 << n.staffIndex();
            if (lanes != 3) continue;
            int edge = Math.round(bar.left() * w);
            for (var a : crops) {
                float g = a.gap();
                if (!(g >= 7 && g <= 36) || a.firstLine() < bar.top() * h
                        || a.firstLine() > bar.top() * h + 3.5f * g
                        || edge - a.right() > 3 * g
                        || a.right() - a.left() < 1.3f * g || a.right() - a.left() > 3 * g) continue;
                boolean inside = a.right() > edge;
                if (inside && (i == 0 || a.left() < edge || a.left() - edge > g
                        || a.right() > bar.right() * w)) continue;
                for (var b : crops) {
                    if (Math.abs(g - b.gap()) > g * .2f || b.firstLine() - a.firstLine() < g * 6
                            || b.firstLine() + 4 * b.gap() > bar.bottom() * h
                            || bar.bottom() * h - b.firstLine() > 7.5f * g
                            || (b.right() > edge) != inside || Math.abs(a.right() - b.right()) > .65f * g
                            || Math.abs(a.left() - b.left()) > .85f * g
                            || b.right() - b.left() < 1.3f * g || b.right() - b.left() > 3 * g) continue;
                    if (--budget < 0) return readings;
                    if (inside) {
                        if (b.left() < edge || b.left() - edge > g || b.right() > bar.right() * w
                                || !MeterChangeDetector.precedesNotes(a, labels, gray, w, h, i, bars, notes)
                                || !MeterChangeDetector.precedesNotes(b, labels, gray, w, h, i, bars, notes))
                            continue;
                        int upper = insetQuarter(a, labels, gray, w, h);
                        if (upper != 0 && upper == insetQuarter(b, labels, gray, w, h)) {
                            var change = new ScoreMeterChange(i, upper, 4);
                            if (changes.stream().noneMatch(c -> c.measureIndex() == change.measureIndex()))
                                changes.add(change);
                        }
                        continue;
                    }
                    int x = Math.max(a.left(), b.left());
                    int n = quarterPair(labels, gray, w, h, a, b, x, 0);
                    int inset = quarterPair(labels, gray, w, h, a, b, x, .16f);
                    if (n == 0) n = inset;
                    if (n == 0 || inset != 0 && n != inset) continue;
                    var change = new ScoreMeterChange(i, n, 4);
                    confirmed = true;
                    if (!changes.contains(change)) changes.add(change);
                }
            }
        }
        if (!confirmed) return changes.size() == readings.size() ? readings : List.copyOf(changes);
        // A section can restart in common time after a heavy double rule. The C and
        // its counter must be present and aligned on both staves of the new section.
        var rows = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, bars);
        for (int i = 1; i < bars.size(); i++) {
            var bar = bars.get(i);
            if (bar.left() <= bars.get(i - 1).right()) continue;
            for (int j = 0; j + 1 < rows.size(); j++) {
                var a = rows.get(j);
                var b = rows.get(j + 1);
                if (a.index() != 0 || b.index() != 1 || a.count() != 2 || b.count() != 2
                        || a.top() < bar.top() * h || b.bottom() > bar.bottom() * h) continue;
                if (sectionCommon(labels, gray, w, h, bar, a, b)) {
                    var change = new ScoreMeterChange(i, 4, 4);
                    if (!changes.contains(change)) changes.add(change);
                }
            }
        }
        return List.copyOf(changes);
    }

    // When the measure cut lies just after the clef, the meter can be inside
    // the region. Register each copy to its own printed rules. Keep the same
    // digit margins on both staves and reject competing subpixel alignments.
    private static int insetQuarter(MeterChangeDetector.Crop crop, byte[] labels, byte[] gray, int w, int h) {
        float[] rules = PrintedDirectionStaff.printedRules(gray, w, h, crop.left(),
                crop.firstLine() + 4 * crop.gap(), crop.gap());
        if (rules == null) return 0;
        float gap = rules[1], top = rules[0] - 4 * gap;
        if (Math.abs(top - crop.firstLine()) > .6f * gap || Math.abs(gap - crop.gap()) > .12f * gap)
            return 0;
        int value = 0;
        for (int dx = 0; dx <= Math.round(.25f * gap); dx++) {
            var strip = new Strip(labels, gray, w, h, crop.left() - dx - Math.round(gap * 3), top, gap);
            if (!digitBody(strip)) continue;
            Digit numerator = strip.digit(30, TOP + 10, false), denominator = strip.digit(30, TOP + 30, true);
            if (Math.min(numerator.score, denominator.score) < .60f
                    || Math.min(numerator.margin, denominator.margin) < .02f) continue;
            if (denominator.value != 4 || numerator.value < 2 || numerator.value > 6
                    || value != 0 && value != numerator.value) return 0;
            value = numerator.value;
        }
        return value;
    }

    static boolean pairedFiveFour(byte[] labels, byte[] gray, int w, int h,
            MeterChangeDetector.Crop a, MeterChangeDetector.Crop b) {
        int left = Math.max(a.left(), b.left());
        return quarterPair(labels, gray, w, h, a, b, left, 0) == 5
                && quarterPair(labels, gray, w, h, a, b, left, .16f) == 5;
    }

    // Thresholding thick rules displaces the top edge of a printed digit by up
    // to half a rule. Keep only readings with two matching independent copies.
    private static int quarterPair(byte[] labels, byte[] gray, int w, int h,
            MeterChangeDetector.Crop a, MeterChangeDetector.Crop b, int x, float inset) {
        int left = x + Math.round(a.gap() * .16f);
        var upper = new Strip(labels, gray, w, h, left - Math.round(a.gap() * 3),
                a.firstLine() + inset * a.gap(), a.gap());
        var lower = new Strip(labels, gray, w, h, left - Math.round(b.gap() * 3),
                b.firstLine() + inset * b.gap(), b.gap());
        if (!digitBody(upper) || !digitBody(lower)) return 0;
        int n = upper.digit(30, TOP + 10, false).agreed(lower.digit(30, TOP + 10, false));
        if (n < 2 || n > 6) return 0;
        return upper.digit(30, TOP + 30, true).agreed(lower.digit(30, TOP + 30, true)) == 4 ? n : 0;
    }

    private static boolean digitBody(Strip strip) {
        int ink = 0;
        for (int i = 27; i < 51; i++) ink += strip.density[i];
        return ink >= 105;
    }

    static boolean sectionCommon(byte[] labels, byte[] gray, int w, int h, MeasureRegion bar,
            PlayingTechniqueDetector.Staff a, PlayingTechniqueDetector.Staff b) {
        float g = a.gap();
        int edge = Math.round(bar.left() * w), top = Math.round(a.top()), bottom = Math.round(b.bottom());
        if (!(g >= 7 && g <= 36) || Math.abs(b.gap() - g) > .2f * g || edge < g
                || edge + g * 4 > Math.min(w, bar.right() * w) || top < 0 || bottom >= h) return false;
        int rules = 0;
        for (int x = edge - Math.round(g); x <= edge; x++) {
            int dark = 0;
            for (int y = top; y <= bottom; y++) if ((gray[y * w + x] & 255) < 185) dark++;
            if (dark >= (bottom - top) * .78f) rules++;
        }
        if (rules < .40f * g) return false;
        int last = -1;
        for (var staff : List.of(a, b)) {
            float gap = staff.gap();
            var strip = new Strip(labels, gray, w, h, edge, staff.top(), gap);
            var c = match(strip.ink, COMMON, 10, TOP + 20, 5, 2, 14, 21, 1);
            if (c.score < .65f || barred(strip, c.left, c.right)
                    || last >= 0 && Math.abs(c.left - last) > 3) return false;
            int marks = 0;
            for (int x = c.left; x < c.right; x++) marks += strip.density[x];
            if (marks < 48) return false;
            last = c.left;
        }
        return true;
    }

    static ScorePageInterpretation commonRestAliases(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h) {
        score = delayedClef(score, labels, gray, w, h);
        score = restPickup(score, labels, gray, w, h);
        score = pairedPickup(score, labels, gray, w, h);
        var compound = localCompound(score, labels, gray, w, h);
        if (compound != score) return RepeatedGraceFigure.apply(compound);
        score = commonNoteAliases(score, labels, gray, w, h);
        if (score.measures().isEmpty() || score.openingPickup() || score.rests().size() < 2
                || !score.meterChanges().isEmpty()) return score;
        var bar = score.measures().get(0);
        var aliases = new java.util.BitSet();
        int hands = 0;
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            if (rest.measureIndex() != 0) continue;
            if (rest.staffCount() != 2 || rest.staffIndex() < 0 || rest.staffIndex() > 1
                    || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || rest.positionInMeasure() > .16 || rest.durationBeats() > 1) return score;
            aliases.set(i);
            hands |= 1 << rest.staffIndex();
        }
        if (hands != 3 || score.clockContextSource().voiceGroups().stream().anyMatch(
                group -> group.restIndices().stream().anyMatch(aliases::get))) return score;
        var bounds = pairedCommon(bar, labels, gray, w, h);
        if (bounds == null) return score;
        float span = bounds.span, end = bounds.end, gap = bounds.gap;
        var rests = new ArrayList<ScoreRestEvent>();
        for (var rest : score.rests()) {
            if (rest.measureIndex() != 0) rests.add(rest);
            else {
                float offset = rest.positionInMeasure() * span;
                if (offset > end + .25f * gap || offset < bounds.start - .4f * gap)
                    return score;
            }
        }
        var notes = new ArrayList<>(score.notes());
        float[] first = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        int changed = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.positionInMeasure() * span <= end) return score;
            first[n.staffIndex()] = Math.min(first[n.staffIndex()], n.positionInMeasure());
            if (n.leadingRestBeats() == 0) continue;
            if (n.positionInMeasure() * span > end + 4 * gap) return score;
            notes.set(i, n.withLeadingRest(0));
            changed |= 1 << n.staffIndex();
        }
        if (changed != 3 || Math.abs(first[0] - first[1]) > .025) return score;
        return score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(score.clockContextSource().withoutRestAliases(aliases));
    }

    // On a sloping system the average staff height can be more than half
    // a space away at the header. Align all five rails at the numeral.
    private static Strip localStrip(byte[] labels, byte[] gray, int w, int h, int x,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        int left = Math.round(x - 2 * gap), right = x + Math.round(3 * gap);
        if (gap < 6 || left < 0 || right > w) return null;
        int best = 0, offset = 0;
        int window = Math.round(.85f * gap);
        for (int shift = -window; shift <= window; shift++) {
            int dark = 0;
            for (int line = 0; line < 5; line++) {
                int y = Math.round(staff.top() + line * gap) + shift;
                if (y < 0 || y >= h) return null;
                for (int i = left; i < right; i++) if ((gray[y * w + i] & 255) < 150) dark++;
            }
            if (dark > best) {
                best = dark;
                offset = shift;
            }
        }
        return best < 3 * (right - left) ? null
                : new Strip(labels, gray, w, h, left, staff.top() + offset, gap);
    }

    // Require two complete bars in each hand before using durations to break
    // a close optical tie between two printed numerator readings.
    static int compoundCount(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        double[] span = new double[4], duration = new double[4];
        float[] left = {-1, -1, -1, -1};
        for (var n : notes) {
            if (n.measureIndex() > 1) continue;
            if (n.measureIndex() < 0 || n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.tupletDivisor() != 1 || NoteOrnament.tremoloBeams(n.articulations()) != 0) return 0;
            int i = 2 * n.measureIndex() + n.staffIndex();
            double beats = ScoreNoteTiming.writtenDurationBeats(n);
            if (n.positionInMeasure() < left[i] - .024f) return 0;
            if (n.positionInMeasure() - left[i] <= .024f) {
                if (beats != duration[i]) return 0;
                continue;
            }
            left[i] = n.positionInMeasure();
            duration[i] = beats;
            span[i] += beats;
            if (span[i] > 4.5) return 0;
        }
        for (var r : rests) {
            if (r.measureIndex() > 1) continue;
            if (r.measureIndex() < 0 || r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1
                    || r.kind() != ScoreRestEvent.Kind.LITERAL) return 0;
            span[2 * r.measureIndex() + r.staffIndex()] += r.durationBeats();
        }
        for (int i = 0; i < 4; i++) if (left[i] < 0 || span[i] != span[0]) return 0;
        return span[0] == 4.5 ? 9 : span[0] == 3 ? 6 : 0;
    }

    private static boolean supportsCount(Strip a, Strip b, int x, int beats) {
        if (a.digit(x, TOP + 30, true).agreed(b.digit(x, TOP + 30, true)) != 8) return false;
        var top = a.digit(x, TOP + 10, false);
        var bottom = b.digit(x, TOP + 10, false);
        if (top.value != beats && bottom.value != beats) return false;
        var other = top.value == beats ? b : a;
        float alternative = match(other.ink, DIGITS[beats], x, TOP + 10, 3, 2, 14, 20, 2).score;
        return Math.min(Math.min(top.score, bottom.score), alternative) >= .60f
                && (top.value == beats ? bottom.score : top.score) - alternative <= .06f;
    }

    // Require two consecutive bars of evidence. Each bar may have a different
    // divided staff. A full line or two lines closed by rests can witness it.
    static int dividedCount(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (notes.size() < 10 || notes.size() > 192) return 0;
        int common = 3;
        for (int bar = 0; bar < 2; bar++) {
            int candidates = 0;
            hands: for (int hand = 0; hand < 2; hand++) {
                double up = 0, down = 0, silence = 0;
                float column = -1;
                int stems = 0, shared = 0;
                double upper = 0, lower = 0;
                for (var n : notes) {
                    if (n.staffIndex() != hand || n.measureIndex() != bar) continue;
                    if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                            || n.crossStaffBeam() || n.augmentationDots() > 1 || n.beamCount() > 2
                            || n.stemDirection() == 0 || ScoreNoteTiming.grace(n)) continue hands;
                    if (NoteOrnament.tremoloBeams(n.articulations()) != 0) continue hands;
                    float x = n.positionInMeasure();
                    if (x < column - .012f) continue hands;
                    if (x > column + .012f) {
                        column = x;
                        stems = 0;
                    }
                    int bit = n.stemDirection() > 0 ? 1 : 2;
                    double d = ScoreNoteTiming.writtenDurationBeats(n);
                    if ((stems & bit) != 0) {
                        if (d != (bit == 1 ? upper : lower)) continue hands;
                        continue;
                    }
                    if (bit == 1) { up += d; upper = d; }
                    else { down += d; lower = d; }
                    stems |= bit;
                    if (stems == 3) shared++;
                }
                if (shared < 2) continue;
                for (var rest : rests)
                    if (rest.measureIndex() == bar && rest.staffIndex() == hand
                            && rest.kind() == ScoreRestEvent.Kind.LITERAL)
                        silence += rest.durationBeats();
                double line = Math.max(up, down);
                double total = up + down + silence;
                if (line == 3 || line < 3 && total == 6) candidates |= 1;
                if (line == 4.5 || line < 4.5 && total == 9) candidates |= 2;
            }
            common &= candidates;
        }
        return common == 1 ? 6 : common == 2 ? 9 : 0;
    }


    static ScorePageInterpretation localCompound(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h) {
        if (!score.meterChanges().isEmpty() || score.openingPickup() || score.measures().size() < 2
                || score.firstMeasureNumber() != 0 || labels == null || gray == null
                || labels.length != (long) w * h || gray.length != labels.length) return score;
        int[] dotted = new int[2];
        boolean early = false;
        for (var n : score.notes()) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return score;
            if (n.measureIndex() == 0 && n.positionInMeasure() < .10) early = true;
            if (n.augmentationDots() == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n))
                dotted[n.staffIndex()]++;
        }
        int count = early || Math.min(dotted[0], dotted[1]) < 2 ? compoundCount(score.notes(), score.rests()) : -1;
        int divided = count <= 0 ? dividedCount(score.notes(), score.rests()) : 0;
        if (count == 0 && divided == 0) return score;
        var first = score.measures().get(0);
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(first));
        if (staffs.size() != 2) return score;
        int edge = Math.round(first.left() * w);
        if (divided != 0) {
            int center = edge - Math.round(1.5f * staffs.get(0).gap());
            var a = localStrip(labels, gray, w, h, center, staffs.get(0));
            var b = localStrip(labels, gray, w, h, center, staffs.get(1));
            if (a != null && b != null)
                for (int x = 10; x <= 28; x += 2)
                    if (supportsCount(a, b, x, divided))
                        return score.withMeterChanges(List.of(new ScoreMeterChange(0, divided, 8)));
            if (count == 0) return score;
        }
        var upper = localStrip(labels, gray, w, h, edge, staffs.get(0));
        var lower = localStrip(labels, gray, w, h, edge, staffs.get(1));
        if (upper == null || lower == null) return score;
        if (count > 0) {
            for (int x = 8; x <= 24; x += 2)
                if (supportsCount(upper, lower, x, count))
                    return score.withMeterChanges(List.of(new ScoreMeterChange(0, count, 8)));
            return score;
        }
        for (int x = 16; x <= 24; x += 2) {
            int beats = upper.digit(x, TOP + 10, false).agreed(lower.digit(x, TOP + 10, false));
            if (beats != 6 && beats != 9) continue;
            if (upper.digit(x, TOP + 30, true).agreed(lower.digit(x, TOP + 30, true)) == 8)
                return score.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 8)));
        }
        return score;
    }
    // A pickup attack may be paired with a rest rather than a note in the other hand.
    static boolean restPickupCandidate(ScorePageInterpretation page) {
        if (page.measures().size() < 2 || page.openingPickup() || page.notes().size() < 3
                || page.meterChanges().stream().anyMatch(m -> m.measureIndex() == 0
                        && (m.numerator() != 2 || m.denominator() != 4))) return false;
        var bar = page.measures().get(0);
        var next = page.measures().get(1);
        float span = bar.right() - bar.left();
        if (next.left() <= bar.right() || span > .6f * (next.right() - next.left())) return false;
        var digit = page.notes().get(0);
        var attack = page.notes().get(1);
        if (digit.measureIndex() != 0 || attack.measureIndex() != 0 || page.notes().get(2).measureIndex() == 0
                || digit.staffCount() != 2 || attack.staffCount() != 2 || digit.staffIndex() != attack.staffIndex()
                || digit.staffStep() < 5 || digit.staffStep() > 7 || digit.beamCount() != 0 || digit.augmentationDots() != 0
                || digit.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || digit.tiedFromPrevious() || digit.boundaryTies() != 0 || page.clockContextSource().ownsNote(0)
                || attack.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(attack)
                || attack.beamCount() != 1 || attack.stemDirection() == 0 || attack.augmentationDots() != 0
                || attack.tupletDivisor() != 1 || attack.positionInMeasure() < digit.positionInMeasure() + .25f)
            return false;
        int count = 0;
        for (var rest : page.rests()) {
            if (rest.measureIndex() != 0) continue;
            if (rest.staffIndex() == attack.staffIndex() || rest.staffCount() != 2
                    || rest.durationBeats() != .5 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || Math.abs(rest.positionInMeasure() - attack.positionInMeasure()) > .08f) return false;
            count++;
        }
        return count == 1;
    }

    private static ScorePageInterpretation restPickup(ScorePageInterpretation page, byte[] labels,
            byte[] gray, int w, int h) {
        if (labels == null || gray == null || gray.length != (long) w * h
                || labels.length != gray.length || !restPickupCandidate(page)) return page;
        var bar = page.measures().get(0);
        var digit = page.notes().get(0);
        float span = bar.right() - bar.left();
        int center = Math.round((bar.left() + digit.positionInMeasure() * span) * w);
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(bar));
        if (staffs.size() != 2) return page;
        var a = localStrip(labels, gray, w, h, center, staffs.get(0));
        var b = localStrip(labels, gray, w, h, center, staffs.get(1));
        // The candidate lies in the bowl of the numerator. Anchor both glyphs
        // by their left edge, one staff space into the local strip.
        if (a == null || b == null
                || a.digit(10, TOP + 10, false).agreed(b.digit(10, TOP + 10, false)) != 2
                || a.digit(10, TOP + 30, true).agreed(b.digit(10, TOP + 30, true)) != 4) return page;
        var owners = java.util.stream.IntStream.range(1, page.notes().size()).boxed().toList();
        var alias = new java.util.BitSet();
        alias.set(0);
        var meters = new ArrayList<>(page.meterChanges());
        if (meters.isEmpty() || meters.get(0).measureIndex() > 0) meters.add(0, new ScoreMeterChange(0, 2, 4));
        return page.withNotes(page.notes().subList(1, page.notes().size()), owners)
                .withClockContextSource(page.clockContextSource().withoutUnownedNotes(alias))
                .withMeterChanges(meters).withOpeningPickup(true);
    }

    // A cue-sized clef inside the bar applies to the following attack only. The
    // first bass attack after a silent pickup can otherwise inherit it too early.
    static ScorePageInterpretation delayedClef(ScorePageInterpretation page, byte[] labels,
            byte[] gray, int w, int h) {
        var notes = page.notes();
        if (page.measures().size() < 2 || notes.size() < 3 || notes.size() > 512
                || gray == null || labels == null || gray.length != (long) w * h || labels.length != gray.length)
            return page;
        int first = -1, next = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.measureIndex() > 1) break;
            if (n.staffIndex() != 1) continue;
            if (n.measureIndex() != 1 || n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE) return page;
            if (first < 0) first = i;
            else { next = i; break; }
        }
        if (next < 0) return page;
        var n = notes.get(first);
        if (n.staffStep() >= 0 || n.staffStep() < -4 || n.stemDirection() != 1 || n.beamCount() != 0
                || n.unbeamedDurationBeats() != 2 || n.augmentationDots() != 1 || n.crossStaffBeam()
                || n.octaveShift() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.openStringTouch() != null
                || n.harmonicSemitones() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || page.rests().stream().noneMatch(r -> r.measureIndex() == 0 && r.staffIndex() == 1)) return page;
        var opening = page.measures().get(0);
        var bar = page.measures().get(1);
        if (bar.left() <= opening.right()) return page;
        var header = read(labels, gray, w, h, opening);
        if (header == null || header.lower != ScoreNoteEvent.CLEF_BASS) return page;
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, List.of(opening));
        if (staffs.size() != 2) return page;
        var staff = staffs.get(1);
        float s = staff.gap();
        int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w);
        int y = Math.round(n.pageY() * h);
        int end = Math.round((bar.left() + notes.get(next).positionInMeasure() * (bar.right() - bar.left())) * w);
        if (!(s >= 12 && s <= 34) || end - x < 7 * s || x < 0 || end >= w) return page;
        var change = new Strip(labels, gray, w, h, Math.round(end - 4.5f * s),
                staff.top() + .75f * s, .75f * s);
        if (match(change.symbols, G, 12, TOP + 30, 11, 5, 20, 30, 2).score < .67f) return page;
        int step = n.staffStep() - 7;
        int cy = LedgerOctaveHeads.detect(gray, w, h, x, y, s, step, true);
        if (cy < 0 || !ledgerDots(gray, w, h, x, y, cy, s, step)) return page;
        var fixed = new ArrayList<>(notes);
        var owners = new ArrayList<Integer>(notes.size() + 1);
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        fixed.set(first, n.withClef(ScoreNoteEvent.CLEF_BASS));
        fixed.add(first + 1, new ScoreNoteEvent(1, n.positionInMeasure(), step, 1, 2, (float) cy / h,
                false, 1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                .withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1));
        owners.add(first + 1, -1);
        return page.withNotes(fixed, owners)
                .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    static boolean ledgerDots(byte[] gray, int w, int h, int x, int y, int cy, float s, int step) {
        if (!(s >= 12 && s <= 34) || x < 0 || x + 3 * s >= w || y < 2 * s || cy <= y || cy + s >= h)
            return false;
        int upper = y - (step % 2 != 0 ? Math.round(.5f * s) : 0);
        int lower = cy - (step % 2 == 0 ? Math.round(.5f * s) : 0);
        for (int u = Math.round(x + 1.5f * s); u <= x + 2.25f * s; u++)
            if (dot(gray, w, u, upper, s) && dot(gray, w, u, lower, s)) return true;
        return false;
    }

    private static boolean dot(byte[] gray, int w, int x, int y, float s) {
        for (int v = y - Math.round(.2f * s); v <= y + .2f * s; v++) {
            int p = v * w + x, r = Math.round(.12f * s), b = Math.round(.38f * s);
            if ((gray[p] & 255) < 145 && (gray[p-r] & 255) < 145 && (gray[p+r] & 255) < 145
                    && (gray[p-w*r] & 255) < 145 && (gray[p+w*r] & 255) < 145
                    && (gray[p-b] & 255) > 170 && (gray[p+b] & 255) > 170
                    && (gray[p-b*w] & 255) > 170 && (gray[p+b*w] & 255) > 170) return true;
        }
        return false;
    }

    // In a short anacrusis the denominator can occupy a large fraction of
    // the bar. Distinguish two matching numerals from a genuine first chord.
    static ScorePageInterpretation pairedPickup(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h) {
        if (score.measures().size() < 3 || score.openingPickup() || labels == null || gray == null
                || labels.length != (long) w * h || gray.length != labels.length
                || score.rests().stream().anyMatch(r -> r.measureIndex() == 0)
                || score.meterChanges().stream().anyMatch(m -> m.measureIndex() == 0)) return score;
        var bar = score.measures().get(0);
        var next = score.measures().get(1);
        if (next.left() <= bar.right() || bar.right() - bar.left() > .8f * (next.right() - next.left())) return score;
        var aliases = new java.util.BitSet();
        int heads = 0, hands = 0;
        float center = 0, first = 1, last = 0;
        float[] attack = {-1, -1};
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.tiedFromPrevious() || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return score;
            int bit = 1 << n.staffIndex();
            float x = n.positionInMeasure();
            if (x < .4f) {
                if ((heads & bit) != 0 || n.stemDirection() != 0 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 4 || n.staffStep() < 1 || n.staffStep() > 3
                        || heads != 0 && Math.abs(center - x) > .025f) return score;
                center = x;
                heads |= bit;
                aliases.set(i);
            } else {
                if (n.beamCount() != 1 || n.stemDirection() == 0) return score;
                int hand = n.staffIndex();
                if (attack[hand] < 0) attack[hand] = x;
                else if (Math.abs(attack[hand] - x) > .012f) return score;
                first = Math.min(first, x);
                last = Math.max(last, x);
                hands |= bit;
            }
        }
        if (hands != 3 || heads != 3 || last - first > .12f || first - center < .25f
                || score.clockContextSource().voiceGroups().stream().anyMatch(
                        group -> group.noteIndices().stream().anyMatch(aliases::get))) return score;
        var staffs = RawStaffLineDetector.detect(gray, w, h);
        int start = Math.round((bar.left() + center * (bar.right() - bar.left())) * w);
        Digit top = null;
        int count = 0;
        for (var staff : staffs) {
            if (staff.top() < bar.top() * h || staff.bottom() > bar.bottom() * h) continue;
            if (staff.gap() < 8 || start < staff.gap() * 2) return score;
            var strip = new Strip(labels, gray, w, h, start - Math.round(staff.gap() * 2), staff.top(), staff.gap());
            var a = strip.digit(14, TOP + 10, false);
            var b = strip.digit(14, TOP + 30, true);
            if (b.value() != 8 || b.score() < .5f || b.margin() < .08f
                    || top != null && a.agreed(top) == 0) return score;
            top = a;
            count++;
        }
        if (count != 2) return score;
        var owners = new ArrayList<Integer>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < score.notes().size(); i++) if (!aliases.get(i)) {
            var n = score.notes().get(i);
            // Preserve each chord as one attack in the pickup duration calculation.
            notes.add(n.measureIndex() == 0 ? n.withPositionInMeasure(attack[n.staffIndex()]) : n);
            owners.add(i);
        }
        return score.withNotes(notes, owners).withClockContextSource(
                score.clockContextSource().withoutUnownedNotes(aliases)).withOpeningPickup(true);
    }


    // When the playable region starts on a key glyph, both copies of the
    // stacked meter can fall outside the normal header search.
    private static Evidence insetDigits(Strip a, Strip b, int origin, float gap, int width,
            MeasureRegion bar, List<ScoreNoteEvent> notes) {
        int boundary = Math.round((bar.left() * width - origin) * 10 / gap);
        if (boundary < 25 || boundary > 90 || notes.isEmpty()) return null;
        int start = -1, end = -1;
        for (int x = boundary + 10; x < Math.min(COLS, boundary + 56); x++) {
            if (Math.min(a.density[x], b.density[x]) >= 3) {
                if (start < 0) start = x;
                end = x;
            } else if (start >= 0 && x - end > 3) {
                if (start - boundary >= 15 && end - start >= 10 && end - start <= 22) {
                    int num = a.digit(start, TOP + 10, false).agreed(b.digit(start, TOP + 10, false));
                    int den = a.digit(start, TOP + 30, true).agreed(b.digit(start, TOP + 30, true));
                    if (num < 2 || den != 4 && den != 8) return null;
                    float margin = (start - boundary) * gap / 10;
                    float span = width * (bar.right() - bar.left());
                    if (insetOwners(notes, span, gap, margin, (end - start) * gap / 10))
                        return new Evidence(-1, -1, 0, new ScoreMeterChange(0, num, den),
                                bar.left() * width, origin + (end + 2) * gap / 10,
                                margin / span, (margin + (end - start) * gap / 10) / span);
                }
                start = -1;
            }
        }
        return null;
    }

    static boolean insetOwners(List<ScoreNoteEvent> notes, float span, float gap, float margin, float size) {
        int keys = 0, offset = 0;
        boolean digit = false, attack = false;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            float dx = n.positionInMeasure() * span;
            if (dx > margin + size + gap) {
                attack |= n.stemDirection() != 0;
                continue;
            }
            if (n.tiedFromPrevious() || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1) return false;
            if (dx < .65f * gap && n.staffStep() >= 4 && n.staffStep() <= 9) {
                int bit = 1 << n.staffIndex();
                if ((keys & bit) != 0) return false;
                keys |= bit;
                offset += n.staffIndex() == 0 ? n.staffStep() : -n.staffStep();
            } else if (dx >= margin - .2f * gap && dx <= margin + size + .2f * gap
                    && n.stemDirection() == 0 && n.beamCount() == 0 && n.boundaryTies() == 0) {
                digit = true;
            } else return false;
        }
        return keys == 3 && offset == 2 && digit && attack;
    }


    private static MeterChangeDetector.OpeningMeterOwnership pairedCut(
            MeterChangeDetector.OpeningMeterOwnership prior, List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion bar, byte[] labels, byte[] gray, byte[] source, int w, int h) {
        int edge = Math.round(bar.left() * w);
        int[] cuts = {-1, -1};
        float[] centers = new float[2];
        float gap = 0;
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) * .5f;
            if (center < bar.top() * h || center > bar.bottom() * h) continue;
            int lane = staff.index();
            if (staff.count() != 2 || lane < 0 || lane > 1 || cuts[lane] >= 0
                    || !(staff.gap() >= 8 && staff.gap() <= 36)) return prior;
            float localGap = staff.gap();
            var frame = PrintedDirectionStaff.printedRules(gray,w,h,edge,staff.bottom(),localGap);
            if (frame != null) {
                localGap = frame[1];
                center = frame[0] - 2 * localGap;
            }
            if (gap != 0 && Math.abs(gap-localGap) > .14f*gap) return prior;
            gap = Math.max(gap, localGap);
            centers[lane] = center;
            for (int dy = -2; dy <= 2; dy++) {
                int top = Math.round(center - 2*localGap) + dy;
                float spacing = Math.round(localGap * 2) / 2f;
                int x = CommonTimeMeter.printedCut(gray,w,h,edge,top,spacing);
                if (x < 0 || Math.abs(x-CommonTimeMeter.printedCut(source,w,h,edge,top,spacing)) > .24f*localGap) continue;
                int marks = 0;
                for (int row = Math.max(0,top); row < Math.min(h,top+4*localGap); row++)
                    for (int col = Math.max(0,x-Math.round(9*localGap)); col < x-1.3f*localGap; col++)
                        if (labels[row*w+col] == OmrMeasurePostProcessor.CLEF_OR_KEY) marks++;
                if (marks < .9f*localGap*localGap) continue;
                cuts[lane] = x;
                break;
            }
            if (cuts[lane] < 0) return prior;
        }
        if (cuts[0] < 0 || cuts[1] < 0 || Math.abs(cuts[0]-cuts[1]) > .46f*gap) return prior;
        var aliases = new ArrayList<ScoreNoteEvent>();
        boolean attack = false;
        for (var n : prior.notes()) {
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return prior;
            float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
            float dx = x - cuts[n.staffIndex()];
            if (dx > 1.25f * gap) { attack = true; continue; }
            if (Math.abs(dx) > 1.05f * gap || Math.abs(n.pageY() * h - centers[n.staffIndex()]) > 1.05f * gap
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || aliases.size() == 4) return prior;
            aliases.add(n);
        }
        if (!attack) return prior;
        var kept = aliases.isEmpty() ? prior.notes() : prior.notes().stream().filter(n -> !aliases.contains(n)).toList();
        return new MeterChangeDetector.OpeningMeterOwnership(kept, new ScoreMeterChange(0,2,2));
    }


    // One complete printed run can preserve an existing key, never establish a new one.
    // This also covers a cropped final system in which only the top staff survives.
    static boolean confirmsFifths(byte[] labels, byte[] gray, int w, int h, int edge,
            float top, float gap, int clef, int fifths) {
        int n = Math.abs(fifths);
        if (n < 3 || n > 7 || gray == null || labels == null || gray.length != (long) w*h
                || labels.length != gray.length || !(gap >= 9 && gap <= 36) || edge < 4*gap || edge >= w)
            return false;
        var rules = PrintedDirectionStaff.printedRules(gray, w, h, edge, top + 4*gap, gap);
        if (rules == null) return false;
        gap = rules[1];
        top = rules[0] - 4*gap;
        int left = soloStart(gray, w, h, top, gap, edge);
        if (left < 0) return false;
        for (var staff : rawKeyStaffs(labels, gray, w, h, left, top, gap, clef)) {
            if (staff.clefScore < .45f) continue;
            int end = staff.end(), previous = -1;
            float quality = 0;
            for (int i = 0; i < n; i++) {
                var mark = keyGlyph(staff, fifths < 0, i, end);
                if (mark.score < .41f || i > 0 && (mark.left - previous < 6 || mark.left - previous > 14))
                    return false;
                previous = mark.left;
                end = mark.right;
                quality += mark.score;
            }
            float tail = edge - (left + previous * gap / 10);
            if (tail >= -.25f*gap && tail <= 2.5f*gap && quality >= .56f*n) return true;
        }
        return false;
    }

    // Compare the printed order of accidentals in the two clefs. The two
    // header origins may differ on a sloping scan, so compare physical x.
    static int pairedFifths(byte[] labels, byte[] gray, int w, int h, int edge,
            float upperTop, float upperGap, float lowerTop, float lowerGap, boolean flat) {
        if (labels == null || gray == null || gray.length != (long) w*h || labels.length != gray.length
                || !(upperGap >= 9 && upperGap <= 36 && lowerGap >= 9 && lowerGap <= 36)
                || Math.abs(upperGap-lowerGap) > upperGap * .17f || lowerTop-upperTop < upperGap * 5
                || edge < 4 * upperGap || edge >= w) return 0;
        var a = PrintedDirectionStaff.printedRules(gray,w,h,edge,upperTop+4*upperGap,upperGap);
        var b = PrintedDirectionStaff.printedRules(gray,w,h,edge,lowerTop+4*lowerGap,lowerGap);
        if (a == null && b != null)
            a = PrintedDirectionStaff.printedRules(gray,w,h,edge,upperTop+2*upperGap+2*b[1],b[1]);
        if (a == null && b != null) a = new float[] {upperTop+4*upperGap,upperGap};
        if (b == null && a != null) b = new float[] {lowerTop+4*lowerGap,lowerGap};
        if (a == null || b == null || Math.abs(a[1]-b[1]) > .11f*a[1]) return 0;
        float gap = (a[1]+b[1])*.5f;
        float u = a[0]-4*a[1], v = b[0]-4*b[1];
        int left = soloStart(gray,w,h,u,a[1],edge), right = soloStart(gray,w,h,v,b[1],edge);
        if (left < 0 && right < 0) return 0;
        if (left < 0) left = right;
        if (right < 0) right = left;
        if (Math.abs(left-right) > 1.25f*gap) return 0;
        var high = rawKeyStaffs(labels,gray,w,h,left,u,a[1],ScoreNoteEvent.CLEF_TREBLE);
        var low = rawKeyStaffs(labels,gray,w,h,right,v,b[1],ScoreNoteEvent.CLEF_BASS);
        if (high.isEmpty() || low.isEmpty()) return 0;
        var treble = high.get(0);
        var bass = low.get(0);
        if (treble.clefScore < .4f || bass.clefScore < .32f) return 0;
        int up = treble.end(), down = bass.end(), count = 0;
        float quality = 0, previous = -1;
        for (; count < 7; count++) {
            var x = keyGlyph(treble,flat,count,up);
            var y = keyGlyph(bass,flat,count,down);
            float p = left + x.left * a[1] / 10, q = right + y.left * b[1] / 10;
            float center = (p + q) / 2;
            if (x.score < .45f || y.score < .45f || x.score+y.score < 1.0f
                    || Math.abs(p-q) > .55f*gap || center > edge + .55f*gap
                    || count > 0 && (center-previous < .6f*gap || center-previous > 1.36f*gap))
                break;
            up = x.right;
            down = y.right;
            quality += x.score+y.score;
            previous = center;
        }
        if (count < 2 || quality < 1.2f * count || edge-previous > 5*gap) return 0;
        return flat ? -count : count;
    }
    /** A page of keyboard parts can start a new part with two matching F clefs.
     * Corroborate fractured dots with both independent letter bodies and labels. */
    static boolean pairedBassEntry(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float topA, float gapA, float topB, float gapB, float attack) {
        if (labels == null || gray == null || raw == null || gray.length != (long) w*h
                || labels.length != gray.length || raw.length != gray.length || attack >= w
                || !(gapA >= 8 && gapA <= 30 && Math.abs(gapA - gapB) < .18f * gapA)
                || topB - topA < 6 * gapA || topB - topA > 18 * gapA) return false;
        int a = fracturedBass(labels, gray, raw, w, h, topA, gapA, attack);
        if (a < 0) return false;
        int b = fracturedBass(labels, gray, raw, w, h, topB, gapB, attack);
        return b >= 0 && Math.abs(a - b) <= .62f * gapA;
    }

    private static int fracturedBass(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float top, float gap, float attack) {
        int origin = Math.round(attack - 12 * gap);
        var strip = new Strip(labels, gray, w, h, origin, top, gap);
        var shape = match(strip.symbols, F, 50, TOP + 10, 45, 4, 23, 32, 1);
        if (shape.score < .48f || shape.right > 118) return -1;
        var ink = match(strip.ink, F, shape.left, TOP + 10, 4, 4, 23, 32, 1);
        if (ink.score < .54f || match(strip.ink, G, shape.left, TOP + 30, 5, 4, 21, 31, 1).score
                > ink.score - .09f) return -1;
        var source = raw == gray ? strip : new Strip(labels, raw, w, h, origin, top, gap);
        var proof = match(source.ink, F, ink.left, TOP + 10, 3, 4, 23, 32, 1);
        return proof.score >= .56f ? Math.round(origin + ink.left * gap * .1f) : -1;
    }

    static ClefCopy splitTreble(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float top, float gap, float x) {
        int left = Math.max(0, Math.round(x - gap * 5)), right = Math.min(w - 1, Math.round(x + gap * 5));
        for (var copy : cueClefs(gray, w, h, top, gap, left, right)) {
            if (copy.clef != ScoreNoteEvent.CLEF_TREBLE || x < copy.left || x > copy.right) continue;
            int crown = 0, tail = 0, body = 0;
            for (int y = Math.round(top - gap); y < top + 5 * gap; y++)
                for (int i = copy.left; i <= copy.right; i++) {
                    if (labels[y * w + i] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    if (y < top) crown++;
                    else if (y > top + 4 * gap) tail++;
                    else body++;
                }
            if (crown < gap || tail < gap || body < .52f * gap * gap) continue;
            for (var other : cueClefs(raw, w, h, top, gap, left, right))
                if (other.clef == copy.clef && Math.abs(other.left - copy.left) <= .25f * gap
                        && Math.abs(other.right - copy.right) <= .25f * gap) return copy;
        }
        return null;
    }

    record ClefCopy(int left, int right, int clef, float score) {}

    /** Read complete cue clefs even when their curls and dots became note components.
     * Only alternating pairs corroborate an otherwise unowned change. */
    static List<ClefCopy> alternatingClefs(byte[] gray, int w, int h, float top, float gap,
            int left, int right) {
        var copies = cueClefs(gray, w, h, top, gap, left, right);
        int changes=0;
        for (int i=1; i<copies.size(); i++)
            if (copies.get(i-1).clef != copies.get(i).clef) changes++;
        return changes >= 2 ? copies : List.of();
    }

    private static List<ClefCopy> cueClefs(byte[] gray, int w, int h, float top, float gap,
            int left, int right) {
        if (gray == null || gray.length != (long) w*h || !(gap >= 9 && gap <= 32)
                || !(top >= gap && top + 6*gap < h) || left < 0 || right >= w
                || right-left < 9*gap) return List.of();
        int stride = Math.max(1, Math.round(gap/9f));
        int span = right-left+1;
        int y0 = Math.round(top-gap), y1 = Math.round(top+6*gap);
        int[][] ink = new int[span][y1-y0+1];
        for (int y = y0; y <= y1; y++)
            for (int x=span-1; x>=0; x--)
                ink[x][y-y0] = ((x+stride < span ? ink[x+stride][y-y0] : 0) << 1)
                        | ((gray[y*w+left+x]&255) < 110 ? 1 : 0);
        var best = new ClefCopy[span];
        for (var shape : new Shape[]{F, G}) {
            boolean bass = shape == F;
            for (int scale : bass ? new int[]{6, 7, 10} : new int[]{6, 7, 8}) {
                int step = Math.round(gap * scale / 10f);
                int height = Math.round(shape.rows.length * step / 10f);
                int center = Math.round(top + (bass ? 1 : 3)*gap + shape.top*step/10f) - y0;
                int margin = Math.round(gap*.32f);
                for (int stretch : new int[] {9,10,11}) {
                    int width = Math.min(32, Math.round(shape.width * step * stretch / (100f*stride)));
                    int mask = width == 32 ? -1 : (1 << width) - 1;
                    int[] pattern = new int[height];
                    int area = 0;
                    for (int i=0; i<height; i++) {
                        int row = shape.rows[(2*i+1)*shape.rows.length / (2*height)];
                        for (int j=0; j<width; j++)
                            pattern[i] |= ((row >>> ((2*j+1)*shape.width / (2*width))) & 1) << j;
                        area += Integer.bitCount(pattern[i]);
                    }
                    int n = width*height;
                    // Pearson correlation of the packed binary silhouettes.
                    for (int x=0; x+width*stride <= span; x++) {
                        if (scale == 10 && x > 9*gap) break;
                        int[] rows = ink[x];
                        for (int y=Math.max(0,center-margin); y<=center+margin && y+height <= rows.length; y++) {
                            int observed=0, overlap=0;
                            for (int j=0; j<height; j++) {
                                int bits = rows[y+j] & mask;
                                observed += Integer.bitCount(bits);
                                overlap += Integer.bitCount(bits & pattern[j]);
                            }
                            int covariance = n*overlap - area*observed;
                            if (covariance <= 0) continue;
                            double variance = (double)area*(n-area)*observed*(n-observed);
                            if ((double)covariance * covariance < .19 * variance) continue;
                            float score = (float)(covariance/Math.sqrt(variance));
                            if (score < (bass ? .47f : .44f) || best[x] != null && best[x].score >= score) continue;
                            best[x] = new ClefCopy(left+x,left+x+width*stride-1,
                                    bass ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE,score);
                        }
                    }
                }
            }
        }
        var copies = new ArrayList<ClefCopy>();
        for (var candidate : best) if (candidate != null) {
            int i = copies.size()-1;
            if (i < 0 || candidate.left > copies.get(i).right) copies.add(candidate);
            else if (candidate.score > copies.get(i).score) copies.set(i,candidate);
        }
        return copies;
    }

    // A skewed brace can defeat the full header fit. Re-anchor each printed
    // copy at the playable edge and require both planes to agree on both digits.
    static ScoreMeterChange pairedEdgeMeter(byte[] labels, byte[] gray, byte[] source, int w, int h,
            List<MeasureRegion> measures, List<PlayingTechniqueDetector.Staff> staffs) {
        if (measures.isEmpty() || staffs.size() < 2 || gray == null || source == null || source == gray
                || labels == null || labels.length != (long) w * h || gray.length != labels.length
                || source.length != gray.length) return null;
        var upper = staffs.get(0);
        var lower = staffs.get(1);
        float gap = Math.max(upper.gap(), lower.gap());
        int edge = Math.round(measures.get(0).left() * w);
        if (upper.count() != 2 || lower.count() != 2 || upper.index() != 0 || lower.index() != 1
                || !(gap >= 9 && gap <= 32) || Math.abs(upper.gap() - lower.gap()) > gap * .1f
                || edge < 4 * gap || lower.top() - upper.bottom() < gap) return null;
        int origin = edge - Math.round(4 * gap);
        var a = new Strip(labels, gray, w, h, origin, upper.top(), gap);
        var b = new Strip(labels, gray, w, h, origin, lower.top(), gap);
        var c = new Strip(labels, source, w, h, origin, upper.top(), gap);
        var d = new Strip(labels, source, w, h, origin, lower.top(), gap);
        ScoreMeterChange found = null;
        for (int x = 19; x <= 27; x++) {
            int beats = a.digit(x, TOP + 10, false).agreed(b.digit(x, TOP + 10, false));
            if (beats < 2 || beats != c.digit(x, TOP + 10, false).agreed(d.digit(x, TOP + 10, false))) continue;
            int unit = a.digit(x, TOP + 30, true).agreed(b.digit(x, TOP + 30, true));
            if (unit == 0 || unit != c.digit(x, TOP + 30, true).agreed(d.digit(x, TOP + 30, true))) continue;
            var meter = new ScoreMeterChange(0, beats, unit);
            if (found != null && !found.equals(meter)) return null;
            found = meter;
        }
        return found;
    }
    // On a coarse scan the bowls touch their neighbours. Compare the whole
    // signature to the engraving, retaining greyscale and removing the local
    // staff background instead of counting connected components.
    static int compactFlats(byte[] labels, byte[] gray, int w, int h, int edge,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower) {
        if (upper.count() != 2 || upper.index() != 0 || lower.count() != 2 || lower.index() != 1
                || upper.bottom() >= lower.top()) return 0;
        float a = upper.gap(), b = lower.gap();
        if (!(Math.min(a,b) >= 7 && Math.max(a,b) <= 18 && Math.max(a,b) <= 1.45f*Math.min(a,b))) return 0;
        var first = CompactRun.rules(gray, w, h, edge, upper);
        var second = CompactRun.rules(gray, w, h, edge, lower);
        if (first == null || second == null || Math.abs(first[1]-second[1]) > first[1]*.13f) return 0;
        float gap = (first[1]+second[1])*.5f;
        int[][] u = CompactRun.ink(labels, gray, w, h, edge, gap, first[0], first[1]);
        int[][] v = CompactRun.ink(labels, gray, w, h, edge, gap, second[0]+second[1], second[1]);
        if (u == null || v == null) return 0;
        float best = 0, next = 0;
        int winner = 0;
        for (int n = 1; n <= 7; n++) {
            float value = 0;
            for (var template : CompactRun.FLAT_RUNS[n-1]) {
                for (int x = 5; x <= 47 && x+template.width <= 61; x++) {
                    float one = template.fit(u, x);
                    if (one < .5f) continue;
                    float two = template.fit(v, x);
                    if (two >= .5f) value = Math.max(value, .5f*(one+two));
                }
            }
            if (value > best) { next = best; best = value; winner = n; }
            else next = Math.max(next, value);
        }
        return winner >= 2 && best >= .61f && best-next >= .03f ? winner : 0;
    }

    private static final class CompactRun {
        private static final CompactRun[][] FLAT_RUNS = new CompactRun[7][3];
        static {
            for (int n = 0; n < 7; n++) for (int d = 0; d < 3; d++)
                FLAT_RUNS[n][d] = new CompactRun(n+1, d+6);
        }

        private final int width;
        private final float[] mask;

        CompactRun(int count, int step) {
            // Blur and sample the same Bravura glyphs at five pixels per space.
            width = 8 + ((count-1)*step+1)/2;
            mask = new float[width*33];
            float sum = 0, square = 0;
            for (int i = 0; i < count; i++) {
                int left = 3+i*step, top = 19+5*FLATS[i]+FLAT.top;
                for (int y = 0; y < FLAT.rows.length; y++) for (int x = 0; x < FLAT.width; x++) {
                    if ((FLAT.rows[y] & 1 << x) == 0) continue;
                    int cx = x+left, cy = y+top;
                    for (int r = (cy-3)/2; r <= (cy+4)/2; r++)
                        for (int c = (cx-3)/2; c <= (cx+4)/2; c++) {
                            int dx = 2*c-cx, dy = 2*r-cy;
                            mask[r*width+c] += Math.max(0, 18-dx*dx-dy*dy);
                        }
                }
            }
            for (float v : mask) { sum += v; square += v*v; }
            float scale = (float)Math.sqrt(square-sum*sum/mask.length);
            for (int i = 0; i < mask.length; i++) mask[i] = (mask[i]-sum/mask.length)/scale;
        }

        float fit(int[][] pixels, int x) {
            float best = 0;
            for (int y = 0; y <= 4; y++) {
                int sum = 0, square = 0, k = 0;
                float dot = 0;
                for (int r = y; r < y+33; r++) {
                    int[] row = pixels[r];
                    for (int c = x; c < x+width; c++) {
                        int v = row[c];
                        sum += v;
                        square += v*v;
                        dot += mask[k++]*v;
                    }
                }
                float variance = square-(float)sum*sum/mask.length;
                if (variance >= 144*mask.length) best = Math.max(best, dot/(float)Math.sqrt(variance));
            }
            return best;
        }

        static int[][] ink(byte[] labels, byte[] gray, int w, int h, int edge,
                float gap, float top, float space) {
            if (edge < 10*gap || edge+3*gap >= w || top < 2.4f*space || top+5*space >= h) return null;
            int[][] ink = new int[37][64];
            int clef = 0;
            int[] row = new int[64];
            for (int y = 0; y < ink.length; y++) {
                int offset = Math.round(top+(y-11.5f)*space/5)*w;
                for (int x = 0; x < row.length; x++) {
                    int p = offset+Math.round(edge+(x-50)*gap/5);
                    if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) clef++;
                    row[x] = ink[y][x] = gray[p]&255;
                }
                java.util.Arrays.sort(row);
                for (int x = 0; x < row.length; x++) ink[y][x] = Math.max(0,row[41]-ink[y][x]);
            }
            return clef >= 20 ? ink : null;
        }

        static float[] rules(byte[] gray, int w, int h, int edge, PlayingTechniqueDetector.Staff staff) {
            float g = staff.gap();
            int left = Math.round(edge-g), right = Math.round(edge+11*g);
            int first = Math.round(staff.top()-2*g), end = Math.round(staff.bottom()+2*g);
            if (first < 0 || end >= h || left < 0 || right >= w) return null;
            int[] profile = new int[end-first+1];
            for (int y = first; y <= end; y++) {
                int sum = 0;
                for (int x = left; x < right; x++) sum += 255-(gray[y*w+x]&255);
                profile[y-first] = sum/(right-left);
            }
            float best = 5, top = 0, space = 0;
            for (int y = Math.round(.5f*g); y <= 3.5f*g; y++)
                for (int span = Math.round(2.6f*g); span < 5.5f*g && y+span < profile.length; span++) {
                    int dark = 0, light = 0, weak = 255, peak = 0;
                    for (int k = 0; k <= 8; k++) {
                        int v = profile[y+Math.round(k*span/8f)];
                        if (k%2 == 0) { dark += v; weak = Math.min(weak,v); }
                        else { light += v; peak = Math.max(peak,v); }
                    }
                    float q = dark/5f-light/4f+.25f*(weak-peak)
                            -.6f*(Math.abs(first+y-staff.top())+Math.abs(first+y+span-staff.bottom()));
                    if (q > best) { best = q; top = first+y; space = span/4f; }
                }
            if (space > 0 && Math.abs(top-staff.top()) > g*.6f && Math.abs(top+4*space-staff.bottom()) > g*.6f)
                return new float[]{staff.top(),g};
            return space == 0 ? null : new float[]{top,space};
        }
    }
}
