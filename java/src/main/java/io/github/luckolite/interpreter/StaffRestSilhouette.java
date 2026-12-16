// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Reconsider stemless predictions as a whole glyph, including split rest hooks. */
final class StaffRestSilhouette {
    private StaffRestSilhouette() {}

    record Claim(ScoreRestEvent rest, List<ScoreNoteEvent> aliases) {
        boolean owns(ScoreNoteEvent event) {
            return aliases.get(0) == event || aliases.size() == 2 && aliases.get(1) == event;
        }
    }

    private record Template(int[] rows, int top, int left) {}

    // Bravura (SIL OFL 1.1, Steinberg Media Technologies GmbH), U+E4E5,
    // U+E4F6 and U+E4E6. Ten samples per staff space, low bit at left.
    private static final int[] MODERN = {
            0x6, 0xe, 0x1c, 0x18, 0x38, 0x78, 0xf0, 0x1f0,
            0x1f8, 0x1f8, 0x1fc, 0xfc, 0xfe, 0x7e, 0x7e, 0x7c,
            0x78, 0x70, 0x70, 0xe0, 0x1fe, 0x1ff, 0x3ff, 0x63f,
            0x1f, 0x1e, 0x1e, 0x1c, 0x38, 0x30,
    };
    private static final int[] HISTORIC = {
            0x1c0, 0x3e3, 0x3e7, 0x3fe, 0x3fe, 0x1ec, 0x8, 0x18,
            0x30, 0x30, 0x60, 0x40, 0xde, 0x1ff, 0x1ff, 0x39f,
            0x31e, 0x0,
    };
    private static final int[] EIGHTH = {
            0x20e, 0x31f, 0x3df, 0x1ff, 0x1fe, 0x1c0, 0xc0, 0xc0,
            0xe0, 0xe0, 0x60, 0x70, 0x70, 0x30, 0x38, 0x38,
            0x18,
    };

    private static final List<Template> QUARTERS = new ArrayList<>();
    private static final List<Template> EIGHTHS = new ArrayList<>();

    static {
        variants(QUARTERS, MODERN, 11, 24, 4, 0);
        variants(QUARTERS, HISTORIC, 10, 18, 3, 0);
        variants(EIGHTHS, EIGHTH, 10, 18, 3, 2);
    }

    private static void variants(List<Template> to, int[] glyph, int width, int start, int step, int offset) {
        for (int h = start; h <= start + 2 * step; h += step) {
            for (int w = 10; w <= 14; w += 2) {
                int[] rows = new int[h];
                for (int y = 0; y < h; y++) {
                    int row = glyph[(2 * y + 1) * glyph.length / (2 * h)];
                    for (int x = 0; x < w; x++) {
                        int bit = (2 * x + 1) * width / (2 * w);
                        rows[y] |= ((row >>> bit) & 1) << x;
                    }
                }
                to.add(new Template(rows, 18 - h / 2 + offset, 16 - w / 2));
            }
        }
    }

    private static float match(int[] ink, int area, List<Template> variants) {
        float best = 0;
        for (var shape : variants) {
            for (int y = Math.max(0, shape.top - 3); y <= Math.min(36 - shape.rows.length, shape.top + 3); y++) {
                int total = area;
                for (int j = 0; j < shape.rows.length; j++)
                    if (ink[y + j] != -1) total += Integer.bitCount(shape.rows[j]);
                for (int x = shape.left - 5; x <= shape.left + 5; x++) {
                    int shared = 0;
                    for (int j = 0; j < shape.rows.length; j++) {
                        int row = ink[y + j];
                        if (row != -1) shared += Integer.bitCount(row & (shape.rows[j] << x));
                    }
                    best = Math.max(best, 2f * shared / total);
                }
            }
        }
        return best;
    }

    // Sample both sides independently of the central shape to identify staff lines.
    private static int sides(byte[] image, int row, float x, float step) {
        int count = 0;
        for (int i = 11; i <= 30; i++) {
            if ((image[row + Math.round(x - i * step)] & 255) < 155) count++;
            if ((image[row + Math.round(x + i * step)] & 255) < 155) count++;
        }
        return count;
    }

    private static int classify(byte[] image, int w, float x, float middle, float gap) {
        float step = gap / 10;
        int best = 0, center = Math.round(middle);
        for (int dy = -5; dy <= 5; dy++) {
            int support = -Math.abs(dy);
            for (int i = -10; i <= 10; i += 10)
                support += sides(image, w * Math.round(middle + (i + dy) * step), x, step);
            if (support > best) {
                center = Math.round(middle + dy * step);
                best = support;
            }
        }
        if (best < 52) return 0;
        int[] ink = new int[36];
        int area = 0, skipped = 0;
        for (int j = 0; j < ink.length; j++) {
            int row = w * Math.round(center + (j - 18) * step);
            if (sides(image, row, x, step) >= 18) {
                ink[j] = -1;
                skipped++;
                continue;
            }
            for (int i = 0; i < 32; i++)
                if ((image[row + Math.round(x + (i - 16) * step)] & 255) < 155) ink[j] |= 1 << i;
            area += Integer.bitCount(ink[j]);
        }
        if (skipped > 12 || area < 65 || area > 325) return 0;
        // Dice overlap excludes staff lines. Reject competing durations with similar support.
        float q = match(ink, area, QUARTERS), e = match(ink, area, EIGHTHS);
        if (Math.max(q, e) < .65f || Math.abs(q - e) < .09f) return 0;
        return q > e ? 1 : 2;
    }

    static List<Claim> find(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            byte[] prepared, byte[] raw, int w, int h) {
        if (staffs == null || staffs.size() != 2 || prepared == null || raw == null || raw == prepared
                || prepared.length != (long) w * h || raw.length != prepared.length) return List.of();
        var claims = new ArrayList<Claim>();
        var bars = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) bars.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(n);
        for (var n : notes) {
            if (!candidate(n) || n.measureIndex() < 0 || n.measureIndex() >= measures.size()) continue;
            var staff = staffs.get(n.staffIndex());
            if (staff.count() != 2 || staff.index() != n.staffIndex()) continue;
            var bar = measures.get(n.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            float x = bar.left() * w + width * n.positionInMeasure();
            var track = staff.pitchTrack() == null ? null : staff.pitchTrack().at(x);
            float gap = track == null ? staff.gap() : track[1];
            float middle = (track == null ? staff.bottom() : track[0]) - 2 * gap;
            if (!(gap >= 8 && gap <= 32 && width > gap && Math.abs(n.pageY() * h - middle) < 1.35f * gap
                    && middle > 2.6f * gap && middle < h - 2.6f * gap)) continue;
            var aliases = new ArrayList<ScoreNoteEvent>();
            // Require the entire isolated group. Only its first member may claim it.
            boolean seen = false;
            for (var other : bars.get(n.measureIndex())) {
                if (other == n) seen = true;
                if (other.staffIndex() != n.staffIndex()
                        || Math.abs(other.positionInMeasure() - n.positionInMeasure()) * width > gap) continue;
                if (!seen || !candidate(other) || Math.abs(other.pageY() - n.pageY()) * h > 1.7f * gap) {
                    aliases.clear();
                    break;
                }
                aliases.add(other);
            }
            if (aliases.isEmpty() || aliases.size() > 2) continue;
            float pos = n.positionInMeasure();
            if (aliases.size() == 2) pos = .5f * (pos + aliases.get(1).positionInMeasure());
            x = bar.left() * w + width * pos;
            if (!(x > 3.1f * gap && x < w - 3.1f * gap)) continue;
            int type = classify(prepared, w, x, middle, gap);
            if (type == 0 || classify(raw, w, x, middle, gap) != type) continue;
            boolean present = false;
            for (var r : rests)
                if (r.measureIndex() == n.measureIndex() && r.staffIndex() == n.staffIndex()
                        && Math.abs(r.positionInMeasure() - pos) * width < gap) present = true;
            if (!present) claims.add(new Claim(new ScoreRestEvent(n.measureIndex(), pos, middle / h,
                    (type == 1 ? 2.5f : 1.7f) * gap / h, n.staffIndex(), 2, 1.0 / type), aliases));
        }
        return claims;
    }

    private static boolean candidate(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() >= 0 && n.staffIndex() < 2
                && n.stemDirection() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !ScoreNoteTiming.grace(n);
    }
}
