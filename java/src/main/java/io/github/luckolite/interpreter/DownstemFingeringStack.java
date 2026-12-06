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

    private record Digit(int value, WordDigit box) {
        boolean agrees(Digit other) {
            return value == other.value && box.agrees(other.box);
        }
    }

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
        for (int i = 0; i + 1 < owners.length; i++) {
            var a = owners[i];
            var b = owners[i + 1];
            if (!samePair(a, b) || nearColumn(owners, i - 1, a) || nearColumn(owners, i + 2, a)) continue;
            var upper = a.y() < b.y() ? a : b;
            var lower = upper == a ? b : a;
            var source = stack(raw, width, height, upper, lower);
            if (source == null) continue;
            var prepared = raw == gray ? source : stack(gray, width, height, upper, lower);
            if (prepared == null || prepared.size() != source.size()
                    || !source.get(0).agrees(prepared.get(0))) continue;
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
            if (below[upper.index()] == null) marks.add(near);
            if (below[lower.index()] == null) marks.add(far);
            below[upper.index()] = near;
            below[lower.index()] = far;
        }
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

    private static List<Digit> stack(byte[] ink, int width, int height, Head upper, Head lower) {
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
            if (only.top - a.endY() > 1.30f * gap) return null;
            var digit = readDigit(ink, width, height, only);
            return digit == null ? null : List.of(digit);
        }
        if (glyphs.size() != 2) return null;
        glyphs.sort(Comparator.comparingInt(glyph -> glyph.top));
        var near = glyphs.get(0);
        var far = glyphs.get(1);
        int separation = far.top - near.bottom;
        if (near.top - a.endY() > 1.30f * gap || separation < .12f * gap || separation > .50f * gap)
            return null;
        var first = readDigit(ink, width, height, near);
        var second = readDigit(ink, width, height, far);
        return first == null || second == null ? null : List.of(first, second);
    }

    private static Digit readDigit(byte[] ink, int width, int height, RawNumeralComponents.Component g) {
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
        if (scores[best] < .58f || scores[best] < reading.best() || scores[best] - competitor < .055f)
            return null;
        return new Digit(best, new WordDigit(g.left, g.top, g.right, g.bottom));
    }
}
