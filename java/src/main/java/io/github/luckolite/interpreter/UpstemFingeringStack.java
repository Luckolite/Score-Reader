// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.DownstemFingeringStack.Digit;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import io.github.luckolite.interpreter.PrintedFingeringWordEvidence.WordDigit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Reads detached digits below a low chord with a shared upstem. */
final class UpstemFingeringStack {
    private UpstemFingeringStack() {}

    static void include(List<Mark> marks, Head[] owners, Mark[] below, boolean[] above,
            byte[] raw, byte[] gray, int width, int height,
            List<Digit> references, List<Digit> preparedReferences) {
        for (int i = 0; i + 1 < owners.length; i++) {
            var a = owners[i];
            var b = owners[i + 1];
            if (a == null || b == null) continue;
            var upper = a.y() < b.y() ? a : b;
            var lower = upper == a ? b : a;
            if (!pair(upper, lower) || nearColumn(owners, i - 1, upper)
                    || nearColumn(owners, i + 2, upper)
                    || (below[upper.index()] != null && below[lower.index()] != null)) continue;
            boolean opposed = above[upper.index()];
            if (!opposed && upper.note().augmentationDots() != 1) continue;
            var source = read(raw, width, height, upper, lower, opposed, references);
            if (source.isEmpty()) continue;
            var prepared = raw == gray ? source : read(gray, width, height, upper, lower, opposed, preparedReferences);
            if (prepared.size() != source.size() || !source.get(0).agrees(prepared.get(0))) continue;
            if (source.size() == 1) {
                add(marks, below, lower.index(), source.get(0).value());
                continue;
            }
            if (!source.get(1).agrees(prepared.get(1))
                    || !compatible(below[upper.index()], source.get(0).value())
                    || !compatible(below[lower.index()], source.get(1).value())) continue;
            add(marks, below, upper.index(), source.get(0).value());
            add(marks, below, lower.index(), source.get(1).value());
        }
    }

    private static boolean compatible(Mark previous, int value) {
        return previous == null || previous.digit() == value;
    }

    private static void add(List<Mark> marks, Mark[] below, int index, int value) {
        if (below[index] != null) return;
        var mark = new Mark(index, value, Placement.BELOW);
        below[index] = mark;
        marks.add(mark);
    }

    private static boolean nearColumn(Head[] owners, int index, Head head) {
        return index >= 0 && index < owners.length && owners[index] != null
                && owners[index].note().measureIndex() == head.note().measureIndex()
                && Math.abs(owners[index].x() - head.x()) <= .25 * head.gap();
    }

    private static boolean pair(Head upper, Head lower) {
        var a = upper.note();
        var b = lower.note();
        double gap = upper.gap();
        return gap >= 11 && gap <= 24 && PrintedFingeringDigits.ordinaryAttack(upper)
                && PrintedFingeringDigits.ordinaryAttack(lower)
                && a.measureIndex() == b.measureIndex() && a.staffCount() == 1 && b.staffCount() == 1
                && a.stemDirection() == 1 && b.stemDirection() == 1 && a.beamCount() == 2 && b.beamCount() == 2
                && a.augmentationDots() == b.augmentationDots() && a.augmentationDots() <= 1
                && a.tupletDivisor() == 1 && b.tupletDivisor() == 1
                && a.clefBottomDiatonic() == b.clefBottomDiatonic()
                && b.staffStep() >= -3 && b.staffStep() <= -1 && a.staffStep() - b.staffStep() == 5
                && Math.abs(upper.x() - lower.x()) <= .21 * gap
                && Math.abs(lower.y() - upper.y() - 2.5 * gap) <= .25 * gap
                && Math.abs(upper.onset() - lower.onset()) <= 1.0 / 96;
    }

    private static List<Digit> read(byte[] raster, int width, int height, Head upper, Head lower,
            boolean opposed, List<Digit> references) {
        float gap = (float) (upper.gap() * 8 / 8.2);
        float x = (float) lower.x(), y = (float) lower.y();
        var a = PairedTremoloInk.stem(raster, width, height, (float) upper.x(), (float) upper.y(), gap, 1);
        var b = PairedTremoloInk.stem(raster, width, height, x, y, gap, 1);
        if (a == null || b == null || Math.abs(a.x() - b.x()) > 2 || Math.abs(a.endY() - b.endY()) > 2)
            return List.of();
        int left = Math.round(x - 1.06f * gap), right = Math.round(x + 1.06f * gap);
        int top = Math.round(y + 1.55f * gap), bottom = Math.round(y + (opposed ? 4.10f : 5.0f) * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return List.of();
        var glyphs = new ArrayList<RawNumeralComponents.Component>(2);
        for (var g : RawNumeralComponents.capture(raster, width, height, left, top, right, bottom,
                168, () -> {}, () -> {}).components()) {
            int tall = g.bottom - g.top + 1, wide = g.right - g.left + 1;
            if (tall < .9f * gap || Math.abs((g.left + g.right) * .5f - x) > .38f * gap) continue;
            if (g.left <= left || g.right >= right || g.top <= top || g.bottom >= bottom
                    || tall > 1.36f * gap || wide < .44f * gap || wide > 1.11f * gap) return List.of();
            glyphs.add(g);
        }
        if (glyphs.size() != (opposed ? 1 : 2)) return List.of();
        glyphs.sort(Comparator.comparingInt(g -> g.top));
        var first = glyphs.get(0);
        float reach = (first.top - y) / gap;
        if (reach < 1.8f || reach > (opposed ? 2.65f : 2.38f)) return List.of();
        var near = digit(raster, width, height, first, references);
        if (near == null) return List.of();
        if (opposed) return List.of(near);
        var second = glyphs.get(1);
        int separation = second.top - first.bottom;
        if (separation < .12f * gap || separation > .43f * gap) return List.of();
        var far = digit(raster, width, height, second, references);
        return far == null ? List.of() : List.of(near, far);
    }

    private static Digit digit(byte[] raster, int width, int height, RawNumeralComponents.Component glyph,
            List<Digit> references) {
        var pixels = DownstemFingeringStack.sample(raster, width, glyph);
        int digit = DownstemFingeringStack.referenceDigit(pixels, references, .77f, .13f);
        if (digit < 0) return null;
        var reading = JoinedDigitTemplates.inspect(raster, width, height, new BitSet(),
                glyph.left, glyph.top, glyph.right, glyph.bottom, () -> {}, true);
        if (reading == null || reading.scores()[digit] < .48f || reading.best() - reading.scores()[digit] > .11f)
            return null;
        return new Digit(digit, new WordDigit(glyph.left, glyph.top, glyph.right, glyph.bottom), pixels);
    }
}
