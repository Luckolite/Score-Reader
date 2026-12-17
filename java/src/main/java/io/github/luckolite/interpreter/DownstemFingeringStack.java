// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import io.github.luckolite.interpreter.PrintedFingeringWordEvidence.WordDigit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Reads the upper-head and lower-head digits in a detached stack under a common beam. */
final class DownstemFingeringStack {
    private DownstemFingeringStack() {}

    record Digit(int value, WordDigit box, BitSet pixels) {
        boolean agrees(Digit other) {
            return value == other.value && box.agrees(other.box);
        }
    }

    private record Pair(Head upper, Head lower) {}

    static void include(List<Mark> marks, List<Head> heads, int noteCount,
            byte[] raw, byte[] gray, int width, int height) {
        if (raw == null || gray == null || raw.length != (long) width * height
                || gray.length != raw.length) return;
        var owners = new Head[noteCount];
        for (var head : heads) owners[head.index()] = head;
        var below = new Mark[noteCount];
        var above = new boolean[noteCount];
        for (var mark : marks) {
            if (mark.placement() == Placement.BELOW) below[mark.noteIndex()] = mark;
            else above[mark.noteIndex()] = true;
        }
        var references = new ArrayList<Digit>();
        var preparedReferences = new ArrayList<Digit>();
        var pending = new ArrayList<Pair>();
        for (int i = 0; i + 1 < owners.length; i++) {
            var a = owners[i];
            var b = owners[i + 1];
            if (!samePair(a, b) || nearColumn(owners, i - 1, a) || nearColumn(owners, i + 2, a)) continue;
            var upper = a.y() < b.y() ? a : b;
            var lower = upper == a ? b : a;
            var source = stack(raw, width, height, upper, lower, List.of());
            var prepared = source == null || raw == gray ? source
                    : stack(gray, width, height, upper, lower, List.of());
            if (source == null || prepared == null || prepared.size() != source.size()
                    || !source.get(0).agrees(prepared.get(0))) {
                if (above[upper.index()] && below[lower.index()] == null) pending.add(new Pair(upper, lower));
                continue;
            }
            if (source.size() == 1) {
                if (above[upper.index()] && below[lower.index()] == null) {
                    var far = new Mark(lower.index(), source.get(0).value(), Placement.BELOW);
                    below[lower.index()] = far;
                    marks.add(far);
                }
                continue;
            }
            if (!source.get(1).agrees(prepared.get(1))) continue;
            var near = new Mark(upper.index(), source.get(0).value(), Placement.BELOW);
            var far = new Mark(lower.index(), source.get(1).value(), Placement.BELOW);
            if ((below[upper.index()] != null && !near.equals(below[upper.index()]))
                    || (below[lower.index()] != null && !far.equals(below[lower.index()]))) continue;
            references.addAll(source);
            preparedReferences.addAll(prepared);
            if (below[upper.index()] == null) marks.add(near);
            if (below[lower.index()] == null) marks.add(far);
            below[upper.index()] = near;
            below[lower.index()] = far;
        }
        // Use independently read stacks as same-print samples for ambiguous opposing digits.
        if (references.isEmpty()) return;
        for (var pair : pending) {
            var lower = pair.lower();
            if (below[lower.index()] != null) continue;
            var source = stack(raw, width, height, pair.upper(), lower, references);
            if (source == null || source.size() != 1) continue;
            var prepared = raw == gray ? source
                    : stack(gray, width, height, pair.upper(), lower, preparedReferences);
            if (prepared == null || prepared.size() != 1 || !source.get(0).agrees(prepared.get(0))) continue;
            var mark = new Mark(lower.index(), source.get(0).value(), Placement.BELOW);
            below[lower.index()] = mark;
            marks.add(mark);
        }
        UpstemFingeringStack.include(marks, owners, below, above, raw, gray, width, height,
                references, preparedReferences);
    }

    private static boolean nearColumn(Head[] heads, int index, Head head) {
        return index >= 0 && index < heads.length && heads[index] != null
                && heads[index].note().measureIndex() == head.note().measureIndex()
                && Math.abs(heads[index].x() - head.x()) <= .25 * head.gap();
    }

    private static boolean samePair(Head a, Head b) {
        if (a == null || b == null || a.gap() < 11 || a.gap() > 24
                || !PrintedFingeringDigits.ordinaryAttack(a) || !PrintedFingeringDigits.ordinaryAttack(b)
                || a.note().measureIndex() != b.note().measureIndex()
                || a.note().staffCount() != 1 || b.note().staffCount() != 1
                || a.note().stemDirection() != -1 || b.note().stemDirection() != -1
                || a.note().beamCount() < 2 || a.note().beamCount() != b.note().beamCount()
                || a.note().augmentationDots() != b.note().augmentationDots()
                || a.note().tupletDivisor() != 1 || b.note().tupletDivisor() != 1
                || a.note().clefBottomDiatonic() != b.note().clefBottomDiatonic()
                || Math.abs(a.x() - b.x()) > .21 * a.gap()
                || Math.abs(a.onset() - b.onset()) > 1.0 / 96) return false;
        int interval = Math.abs(a.note().staffStep() - b.note().staffStep());
        return (interval == 2 || interval == 5)
                && Math.abs(Math.abs(a.y() - b.y()) / a.gap() - interval * .5) < .25;
    }

    private static List<Digit> stack(byte[] ink, int width, int height, Head upper, Head lower, List<Digit> references) {
        float gap = (float) (upper.gap() * 8 / 8.2);
        float x = (float) upper.x();
        var a = PairedTremoloInk.stem(ink, width, height, x, (float) upper.y(), gap, -1);
        var b = PairedTremoloInk.stem(ink, width, height, (float) lower.x(), (float) lower.y(), gap, -1);
        if (a == null || b == null || Math.abs(a.x() - b.x()) > 2 || Math.abs(a.endY() - b.endY()) > 2
                || !PrintedFingeringWordEvidence.hasHorizontalBeamAtTip(ink, width, height, a.x(), a.endY(), gap))
            return null;
        int left = Math.round(x - .90f * gap), right = Math.round(x + .90f * gap);
        int top = Math.max(a.endY(), b.endY()) + 2, bottom = Math.round(top + 4.6f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        // Only examine a rule crossing for a chord with a separately verified upper digit.
        int rail = references.isEmpty() ? -1 : crossedRailBottom(ink, width, left, top, right, gap);
        if (rail >= 0) top = rail + 1;
        var glyphs = new ArrayList<RawNumeralComponents.Component>(2);
        for (var c : RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                168, () -> {}, () -> {}).components()) {
            int tall = c.bottom - c.top + 1, wide = c.right - c.left + 1;
            if (tall < .72f * gap) continue;
            if (c.left <= left || c.right >= right || c.top < top || c.bottom >= bottom
                    || tall > 1.35f * gap || wide < .44f * gap || wide > 1.17f * gap
                    || Math.abs((c.left + c.right) * .5f - x) > .40f * gap) return null;
            glyphs.add(c);
        }
        if (glyphs.size() == 1) {
            var only = glyphs.get(0);
            float reach = (only.top - a.endY()) / gap;
            boolean distant = reach > 1.30f;
            if (distant && (references.isEmpty() || reach > 1.75f
                    || upper.note().augmentationDots() != 1
                    || upper.note().staffStep() - lower.note().staffStep() != 5)) return null;
            boolean clipped = rail >= 0 && only.top - rail <= 2;
            if (rail >= 0 && !clipped && !distant) return null;
            var digit = readDigit(ink, width, height, only, references, clipped);
            if (digit == null || (distant && (clipped || digit.value() != 3
                    || !matchesPrintedThree(digit.pixels(), references, .74f, .12f)))) return null;
            return List.of(digit);
        }
        if (rail >= 0 || glyphs.size() != 2) return null;
        glyphs.sort(Comparator.comparingInt(glyph -> glyph.top));
        var near = glyphs.get(0);
        var far = glyphs.get(1);
        int separation = far.top - near.bottom;
        if (near.top - a.endY() > 1.30f * gap || separation < .12f * gap || separation > .50f * gap)
            return null;
        var first = readDigit(ink, width, height, near, List.of(), false);
        var second = readDigit(ink, width, height, far, List.of(), false);
        return first == null || second == null ? null : List.of(first, second);
    }

    private static int crossedRailBottom(byte[] ink, int width, int left, int top, int right, float gap) {
        if (left < 3 || right + 3 >= width) return -1;
        int start = -1, end = -1;
        for (int y = top; y <= top + .85f * gap; y++) {
            int row = y * width;
            boolean spans = (ink[row + left - 3] & 255) <= 168 && (ink[row + left + 2] & 255) <= 168
                    && (ink[row + right - 2] & 255) <= 168 && (ink[row + right + 3] & 255) <= 168;
            if (spans) {
                if (start < 0) start = y;
                end = y;
            } else if (start >= 0) {
                break;
            }
        }
        return end - start >= 1 && end - start <= .25f * gap ? end : -1;
    }

    private static Digit readDigit(byte[] ink, int width, int height, RawNumeralComponents.Component g,
            List<Digit> references, boolean clipped) {
        var reading = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(),
                g.left, g.top, g.right, g.bottom, () -> {}, true);
        if (reading == null || reading.independentInk() < 150) return null;
        var scores = reading.scores();
        int best = 0;
        for (int i = 1; i < 5; i++)
            if (scores[i] > scores[best]) best = i;
        float competitor = 0;
        for (int i = 0; i < 5; i++)
            if (i != best) competitor = Math.max(competitor, scores[i]);
        var pixels = sample(ink, width, g);
        if (clipped) {
            if (best != 3 || scores[3] < .58f || reading.best() - scores[3] > .11f
                    || !matchesPrintedThree(pixels, references, .78f, .11f)) return null;
        } else if (scores[best] < .58f || scores[best] < reading.best() || scores[best] - competitor < .055f) {
            if (best != 3 || scores[8] != reading.best() || reading.best() - scores[3] > .075f
                    || !matchesPrintedThree(pixels, references, .74f, .12f)) return null;
        }
        return new Digit(best, new WordDigit(g.left, g.top, g.right, g.bottom), pixels);
    }

    static BitSet sample(byte[] ink, int width, RawNumeralComponents.Component g) {
        int wide = g.right - g.left + 1, tall = g.bottom - g.top + 1;
        var pixels = new BitSet(640);
        for (int y = 0; y < 32; y++) {
            int row = (g.top + (2 * y + 1) * tall / 64) * width;
            for (int x = 0; x < 20; x++)
                if ((ink[row + g.left + (2 * x + 1) * wide / 40] & 255) <= 168) pixels.set(y * 20 + x);
        }
        return pixels;
    }

    private static boolean matchesPrintedThree(BitSet pixels, List<Digit> references, float threshold, float separation) {
        return referenceDigit(pixels, references, threshold, separation) == 3;
    }

    static int referenceDigit(BitSet pixels, List<Digit> references, float threshold, float separation) {
        var fits = new float[5];
        for (var digit : references) {
            var shared = (BitSet) pixels.clone();
            shared.and(digit.pixels());
            int count = shared.cardinality();
            int union = pixels.cardinality() + digit.pixels().cardinality() - count;
            if (union > 0) fits[digit.value()] = Math.max(fits[digit.value()], (float) count / union);
        }
        int best = 0;
        for (int i = 1; i < fits.length; i++)
            if (fits[i] > fits[best]) best = i;
        float rival = 0;
        for (int i = 0; i < fits.length; i++)
            if (i != best) rival = Math.max(rival, fits[i]);
        return fits[best] >= threshold && fits[best] - rival >= separation ? best : -1;
    }
}
