// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/** Match terminal fingering digits against independent examples from the same page. */
final class TerminalFingeringDigits {
    private TerminalFingeringDigits() {}

    record TerminalDigitReference(int digit, int measure, float[] raw, float[] normalized) {}
    record TerminalDigitShape(float[] pixels, BitSet maskedRows, int literal, boolean narrow, TerminalDigitCrop crop) {}
    record TerminalDigitCrop(int left, int top, int right, int bottom) {
        boolean contains(float x, float y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }

        boolean agrees(TerminalDigitCrop other) {
            return Math.abs(left - other.left) <= 2 && Math.abs(right - other.right) <= 2
                    && Math.abs(top - other.top) <= 2 && Math.abs(bottom - other.bottom) <= 2;
        }

        float[] samples(byte[] ink, int width) {
            return MatchedDetachedThreeShape.vector(ink, width, left, top, right, bottom);
        }

        boolean provesThree(byte[] ink, int width, int height) {
            var mask = new BitSet();
            var fit = JoinedDigitTemplates.inspect(ink, width, height, mask, left, top, right, bottom, () -> {});
            return fit != null && (fit.digit() == 3
                    || FingeringThreeInk.proves(ink, width, mask, left, top, right, bottom, fit));
        }
    }

    private static boolean readsDetachedTwo(TerminalDigitCrop box, byte[] raster, int width, int height) {
        var read = JoinedDigitTemplates.inspect(raster, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        return read != null && read.digit() == 2 && read.best() >= .73f && read.best() - read.runner() >= .10f;
    }

    static List<TerminalDigitReference> terminalDigitReferences(
            List<Mark> marks, Head[] indexed, byte[] raw, byte[] normalized, int width, int height) {
        var result = new ArrayList<TerminalDigitReference>();
        var occupied = new HashSet<Integer>();
        for (var mark : marks) {
            if (mark.placement() != Placement.BELOW || mark.digit() < 1 || mark.digit() > 4) continue;
            occupied.add(mark.noteIndex());
            var head = indexed[mark.noteIndex()];
            if (head == null) continue;
            var a = terminalDigitReference(raw, width, height, head);
            var b = terminalDigitReference(normalized, width, height, head);
            if (a != null && b != null)
                result.add(new TerminalDigitReference(mark.digit(), head.note().measureIndex(),
                        a.samples(raw, width), b.samples(normalized, width)));
        }
        // A clear detached two or optically open three can supply an independent reference.
        for (var head : indexed) {
            if (head == null || occupied.contains(head.index()) || head.harmonic()
                    || head.note().stemDirection() != -1 || head.note().beamCount() == 0
                    || head.y() > head.bottom() - 6.3 * head.gap()) continue;
            var a = terminalDigitReference(raw, width, height, head);
            var b = terminalDigitReference(normalized, width, height, head);
            if (a == null || !a.equals(b)) continue;
            int digit = a.provesThree(raw, width, height) && b.provesThree(normalized, width, height) ? 3 : 0;
            if (digit == 0 && head.note().beamCount() >= 2 && readsDetachedTwo(a, raw, width, height)
                    && readsDetachedTwo(b, normalized, width, height)) digit = 2;
            if (digit > 0) result.add(new TerminalDigitReference(digit, head.note().measureIndex(),
                    a.samples(raw, width), b.samples(normalized, width)));
        }
        return result;
    }

    private static TerminalDigitCrop terminalDigitReference(byte[] ink, int width, int height, Head head) {
        float gap = (float) ((head.bottom() - head.top()) / 8.2);
        if (gap < 10 || gap > 27) return null;
        float floor = (float) head.bottom() - 2.1f * gap;
        int left = (int) Math.round(head.x() - .84 * gap), right = (int) Math.round(head.x() + .84 * gap);
        int top = Math.round(floor + .20f * gap), bottom = Math.round(floor + 2.14f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        var image = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 165);
        var candidates = image.components().stream().filter(c -> c.left > left && c.right < right
                && c.top > top && c.bottom < bottom
                && terminalDigitExtent(c.right - c.left + 1, c.bottom - c.top + 1, gap)).toList();
        if (candidates.size() != 1) return null;
        var glyph = candidates.get(0);
        return new TerminalDigitCrop(glyph.left, glyph.top, glyph.right, glyph.bottom);
    }

    static TerminalDigitShape terminalDigitShape(
            byte[] ink, int width, int height, Head head, StaffPitchTrack track) {
        var staff = track.at((float) head.x());
        float floor = staff[0], gap = staff[1];
        if (gap < 10 || gap > 27 || head.y() > floor - 4 * gap) return null;
        var stem = PairedTremoloInk.stem(ink, width, height, head.x(), head.y(), gap, -1);
        if (stem == null) return null;
        int left = (int) Math.round(head.x() - .72 * gap), right = (int) Math.round(head.x() + .72 * gap);
        int top = Math.round(stem.endY() + .34f * gap);
        int bottom = Math.round(floor + 1.85f * gap), flank = Math.round(.55f * gap);
        if (left - flank < 0 || right + flank >= width || top < 0 || top >= bottom || bottom >= height)
            return null;
        var ruled = new BitSet();
        int[] columnInk = new int[right - left + 1];
        for (int y = top; y <= bottom; y++) {
            float line = (floor - y) / gap;
            if (line >= -.23f && line <= 4.23f && Math.abs(line - Math.round(line)) <= .23f) {
                int leftInk = 0, rightInk = 0;
                for (int k = 1; k <= flank; k++) {
                    if ((ink[y * width + left - k] & 255) < 205) leftInk++;
                    if ((ink[y * width + right + k] & 255) < 205) rightInk++;
                }
                if (Math.min(leftInk, rightInk) >= flank * .66f) {
                    ruled.set(y);
                    continue;
                }
            }
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) >= 155) continue;
                columnInk[x - left]++;
            }
        }
        int l = left, r = right;
        while (l < right && columnInk[l - left] < 2) l++;
        while (r > left && columnInk[r - left] < 2) r--;
        if (l >= r) return null;
        int t = bottom, b = top;
        for (int y = top; y <= bottom; y++) {
            if (ruled.get(y)) continue;
            for (int x = l; x <= r; x++) {
                if ((ink[y * width + x] & 255) >= 155) continue;
                t = Math.min(t, y);
                b = Math.max(b, y);
                break;
            }
        }
        if (l <= left || r >= right || t <= top || b >= bottom || head.x() < l || head.x() > r
                || !terminalDigitExtent(r - l + 1, b - t + 1, gap)) return null;
        var mask = new BitSet(24);
        for (int y = 0; y < 24; y++)
            if (ruled.get(t + (int) ((y + .5f) * (b - t + 1) / 24))) mask.set(y);
        if (mask.cardinality() > 6) return null;
        var pixels = new BitSet();
        for (int y = ruled.nextSetBit(t); y >= 0 && y <= b; y = ruled.nextSetBit(y + 1))
            pixels.set(y * width + l, y * width + r + 1);
        var fit = JoinedDigitTemplates.inspect(ink, width, height, pixels, l, t, r, b, () -> {});
        int literal = fit != null && fit.digit() >= 1 && fit.digit() <= 4
                && fit.best() >= .68f && fit.best() - fit.runner() >= .10f ? fit.digit() : -1;
        return new TerminalDigitShape(MatchedDetachedThreeShape.vector(ink, width, l, t, r, b),
                mask, literal, r - l + 1 <= (b - t + 1) * .58f, new TerminalDigitCrop(l, t, r, b));
    }

    static boolean terminalDigitExtent(int width, int height, float gap) {
        return width >= .52f * gap && width <= 1.15f * gap && height >= .89f * gap && height <= 1.65f * gap;
    }

    static int matchTerminalDigit(TerminalDigitShape shape, List<TerminalDigitReference> references,
            int measure, boolean normalized) {
        if (shape == null) return -1;
        if (shape.literal() > 0) return shape.literal();
        var scores = new double[5];
        for (var reference : references) {
            if (reference.measure() == measure) continue;
            var sample = normalized ? reference.normalized() : reference.raw();
            double dot = 0, u = 0, v = 0;
            for (int i = 0; i < shape.pixels().length; i++) {
                if (shape.maskedRows().get(i / 16)) continue;
                double a = shape.pixels()[i], b = sample[i];
                dot += a * b;
                u += a * a;
                v += b * b;
            }
            scores[reference.digit()] = Math.max(scores[reference.digit()], dot / Math.sqrt(u * v));
        }
        int best = 0;
        double rival = 0;
        for (int i = 1; i <= 4; i++) {
            if (scores[i] > scores[best]) {
                rival = scores[best];
                best = i;
            } else rival = Math.max(rival, scores[i]);
        }
        if (best == 1 && shape.narrow() && !shape.maskedRows().isEmpty()
                && scores[1] >= .69 && scores[1] - rival >= .16) return 1;
        return scores[best] >= (shape.maskedRows().isEmpty() ? .84 : .75)
                && scores[best] - rival > .07 ? best : -1;
    }
}
