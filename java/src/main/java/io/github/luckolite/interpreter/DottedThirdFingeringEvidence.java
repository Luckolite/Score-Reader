// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import io.github.luckolite.interpreter.PrintedFingeringWordEvidence.WordDigit;
import static io.github.luckolite.interpreter.PrintedFingeringDigits.firstHeadAt;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/** Optical fingering evidence for alternating dotted thirds on a shared downstem. */
final class DottedThirdFingeringEvidence {
    private DottedThirdFingeringEvidence() {}

    /** Detached digits above the higher head of a complete barred dotted-third run. */
    static void include(List<Mark> marks, List<Head> heads,
            ScorePageInterpretation score, byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return;
        var rows = new ArrayList<List<Head>>(score.measures().size());
        for (var ignored : score.measures()) rows.add(new ArrayList<>());
        for (var head : heads) rows.get(head.note().measureIndex()).add(head);
        var occupied = new HashSet<Integer>();
        var floor = new HashSet<Integer>();
        for (var mark : marks)
            (mark.placement() == Placement.ABOVE ? occupied : floor).add(mark.noteIndex());
        for (int measure = 0; measure < rows.size(); measure++) {
            var row = rows.get(measure);
            boolean halfNoteCadence = row.size() == 18 && halfNoteThird(row.get(16), row.get(17));
            if (row.size() != 32 && !halfNoteCadence) continue;
            if (halfNoteCadence) row = row.subList(0, 16);
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 12 || gap > 23 || bar.cadenceQuarterBeats() != 0 || !completeDottedThirdRow(row, gap)
                    || !ClosedDottedSixteenths.hasClosingRule(raw, width, height, bar)
                    || !ClosedDottedSixteenths.hasClosingRule(normalized, width, height, bar)) continue;
            var established = new ArrayList<EstablishedDigit>();
            for (int i = 0; i < row.size(); i += 2) {
                var a = row.get(i);
                var b = row.get(i + 1);
                var upper = a.y() < b.y() ? a : b;
                var lower = upper == a ? b : a;
                var rawStem = sharedThirdDownstem(raw, width, height, upper, lower, gap);
                if (rawStem == null) continue;
                var normalizedStem = sharedThirdDownstem(normalized, width, height, upper, lower, gap);
                if (normalizedStem == null) continue;
                boolean shortDyad = i % 4 != 0;
                if (shortDyad && !floor.contains(lower.index())) {
                    var zero = thirdFloorZero(raw, width, height, lower, rawStem, gap);
                    var preparedZero = thirdFloorZero(normalized, width, height, lower, normalizedStem, gap);
                    if (zero != null && preparedZero != null && zero.agrees(preparedZero)
                            && unopposedFloorZero(heads, lower, zero, gap))
                        marks.add(new Mark(lower.index(), 0, Placement.BELOW));
                }
                if (occupied.contains(upper.index())) continue;
                float reach = halfNoteCadence ? 2.70f : shortDyad ? 2.10f : 1.65f;
                var glyph = detachedDigitGlyph(raw, width, height, upper, gap, reach);
                if (glyph == null || !singleUpperOneOwner(heads, upper, glyph, gap)) continue;
                var prepared = detachedDigitGlyph(
                        normalized, width, height, upper, gap, reach);
                if (prepared == null || !glyph.agrees(prepared)) continue;
                int digit = clearDottedThirdDigit(raw, width, height, glyph, halfNoteCadence);
                int other = clearDottedThirdDigit(normalized, width, height, prepared, halfNoteCadence);
                if (digit >= 0 && digit == other) {
                    if (halfNoteCadence) established.add(new EstablishedDigit(digit, glyph, prepared));
                } else if (halfNoteCadence && digit < 0 && other < 0) {
                    digit = repeatedCadenceDigit(established, raw, normalized, width, glyph, prepared);
                } else continue;
                if (digit < 0 || !halfNoteCadence && digit != 4
                        && Math.max(upper.y() - glyph.bottom(), upper.y() - prepared.bottom()) > 1.65f * gap)
                    continue;
                marks.add(new Mark(upper.index(), digit, Placement.ABOVE));
            }
        }
    }

    private static boolean halfNoteThird(Head a, Head b) {
        return Math.abs(a.note().staffStep() - b.note().staffStep()) == 2
                && a.note().unbeamedDurationBeats() == 2 && b.note().unbeamedDurationBeats() == 2
                && a.note().beamCount() == 0 && b.note().beamCount() == 0
                && Math.abs(a.x() - b.x()) <= .18 * a.gap();
    }

    private static boolean completeDottedThirdRow(List<Head> row, float gap) {
        for (int i = 0; i < row.size(); i += 2) {
            var a = row.get(i);
            var b = row.get(i + 1);
            var upper = a.y() < b.y() ? a : b;
            var lower = upper == a ? b : a;
            if (Math.abs(a.x() - b.x()) > .18f * gap
                    || lower.y() - upper.y() < .85f * gap || lower.y() - upper.y() > 1.22f * gap
                    || upper.note().staffStep() - lower.note().staffStep() != 2) return false;
            if (i > 0) {
                double advance = a.x() - row.get(i - 2).x();
                if (advance < 1.65f * gap || advance > 3.40f * gap) return false;
            }
            boolean dotted = i % 4 == 0;
            for (var head : List.of(upper, lower)) {
                var note = head.note();
                if (head.harmonic() || note.stemDirection() != -1 || note.tupletDivisor() != 1
                        || note.augmentationDots() != (dotted ? 1 : 0)
                        || note.beamCount() != 2 && (dotted || note.beamCount() != 3)
                        || !ClosedMonophonicSixteenths.regularBeamHead(note, note.beamCount())) return false;
            }
        }
        return true;
    }

    private static int clearDottedThirdDigit(byte[] plane, int width, int height, WordDigit glyph,
            boolean halfNoteCadence) {
        var fit = JoinedDigitTemplates.inspect(plane, width, height, new BitSet(),
                glyph.left(), glyph.top(), glyph.right(), glyph.bottom(), () -> {}, true);
        if (fit == null || fit.digit() < 0 || fit.digit() > 4) return -1;
        if (halfNoteCadence && fit.digit() == 1 && fit.best() >= .625f
                && fit.best() - fit.runner() >= .10f) return 1;
        return fit.best() >= .63f && fit.best() - fit.runner() >= .09f ? fit.digit() : -1;
    }

    private record EstablishedDigit(int digit, WordDigit original, WordDigit prepared) {}

    private static int repeatedCadenceDigit(List<EstablishedDigit> established, byte[] raw, byte[] normalized,
            int width, WordDigit glyph, WordDigit prepared) {
        float[] scores = new float[5];
        for (var reference : established) {
            float fit = Math.min(glyphOverlap(raw, width, glyph, reference.original()),
                    glyphOverlap(normalized, width, prepared, reference.prepared()));
            scores[reference.digit()] = Math.max(scores[reference.digit()], fit);
        }
        int best = 0;
        for (int i = 1; i < scores.length; i++) if (scores[i] > scores[best]) best = i;
        float runner = 0;
        for (int i = 0; i < scores.length; i++) if (i != best) runner = Math.max(runner, scores[i]);
        return scores[best] >= .74f && scores[best] - runner >= .16f ? best : -1;
    }

    private static float glyphOverlap(byte[] ink, int width, WordDigit a, WordDigit b) {
        int shared = 0, union = 0;
        for (int y = 0; y < 32; y++) {
            int aRow = (a.top() + (2*y+1) * (a.bottom()-a.top()+1) / 64) * width;
            int bRow = (b.top() + (2*y+1) * (b.bottom()-b.top()+1) / 64) * width;
            for (int x = 0; x < 20; x++) {
                int aX = a.left() + (2*x+1) * (a.right()-a.left()+1) / 40;
                int bX = b.left() + (2*x+1) * (b.right()-b.left()+1) / 40;
                boolean first = (ink[aRow+aX] & 255) <= 165, second = (ink[bRow+bX] & 255) <= 165;
                if (first && second) shared++;
                if (first || second) union++;
            }
        }
        return union == 0 ? 0 : (float)shared / union;
    }

    private static PairedTremoloInk.Stem sharedThirdDownstem(
            byte[] plane, int width, int height, Head upper, Head lower, float gap) {
        var a = PairedTremoloInk.stem(plane, width, height, (float) upper.x(), (float) upper.y(), gap, -1);
        var b = PairedTremoloInk.stem(plane, width, height, (float) lower.x(), (float) lower.y(), gap, -1);
        return a != null && b != null && Math.abs(a.x() - b.x()) <= 2 && Math.abs(a.endY() - b.endY()) <= 2
                ? b : null;
    }

    private static WordDigit thirdFloorZero(byte[] ink, int width, int height, Head head,
            PairedTremoloInk.Stem stem, float gap) {
        float x = (float) head.x();
        int left = Math.round(x - gap), right = Math.round(x + gap);
        int top = Math.round(stem.endY() - .30f * gap), bottom = Math.round(stem.endY() + 2.85f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || !PrintedFingeringWordEvidence.hasHorizontalBeamAtTip(ink, width, height, stem.x(), stem.endY(), gap)) return null;
        WordDigit result = null;
        var graph = RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                165, () -> {}, () -> {});
        for (var glyph : graph.components()) {
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            if (glyph.left <= left || glyph.right >= right || glyph.top <= top || glyph.bottom >= bottom
                    || w < .79f * gap || w > 1.12f * gap || h < .95f * gap || h > 1.27f * gap
                    || Math.abs((glyph.left + glyph.right) * .5f - x) > .28f * gap
                    || glyph.top < stem.endY() || glyph.top - stem.endY() > .90f * gap
                    || !hasTallClosedHole(ink, width, glyph)) continue;
            var fit = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(),
                    glyph.left, glyph.top, glyph.right, glyph.bottom, () -> {});
            if (fit == null || fit.digit() != 0 || fit.best() < .70f || fit.best() - fit.runner() < .10f) continue;
            if (result != null) return null;
            result = new WordDigit(glyph.left, glyph.top, glyph.right, glyph.bottom);
        }
        return result;
    }

    private static boolean unopposedFloorZero(List<Head> heads, Head lower, WordDigit zero, float gap) {
        if (zero.top() <= lower.bottom() - 1.60f * gap) return false;
        for (int i = firstHeadAt(heads, zero.x() - .60f * gap);
                i < heads.size() && heads.get(i).x() <= zero.x() + .60f * gap; i++) {
            var rival = heads.get(i);
            if (rival.index() != lower.index() && rival.y() > lower.y() - .30f * gap
                    && rival.y() < zero.bottom() + 1.65f * gap) return false;
        }
        return true;
    }

    static WordDigit detachedDigitGlyph(
            byte[] ink, int width, int height, Head head, float gap, float maxSeparation) {
        float x = (float) head.x(), y = (float) head.y();
        int left = Math.round(x - gap), right = Math.round(x + gap);
        int top = Math.round(y - (1.30f + maxSeparation) * gap), bottom = Math.round(y - .56f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        WordDigit result = null;
        var inkParts = RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                165, () -> {}, () -> {});
        for (var glyph : inkParts.components()) {
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            float center = (glyph.left + glyph.right) * .5f;
            float separation = (y - glyph.bottom) / gap;
            if (glyph.left <= left || glyph.right >= right || glyph.top <= top || glyph.bottom >= bottom
                    || h < .80f * gap || h > 1.55f * gap || w < .45f * gap || w > 1.12f * gap
                    || Math.abs(center - x) > .33f * gap || separation < .72f || separation > maxSeparation) continue;
            if (result != null) return null;
            result = new WordDigit(glyph.left, glyph.top, glyph.right, glyph.bottom);
        }
        return result;
    }

    static boolean singleUpperOneOwner(List<Head> heads, Head head, WordDigit digit, float gap) {
        for (int i = firstHeadAt(heads, digit.x() - .44f * gap);
                i < heads.size() && heads.get(i).x() <= digit.x() + .44f * gap; i++) {
            var rival = heads.get(i);
            double distance = (rival.y() - digit.bottom()) / gap;
            if (rival.index() != head.index() && distance >= .63 && distance <= 1.85) return false;
        }
        return true;
    }

    static boolean hasTallClosedHole(byte[] ink, int width, RawNumeralComponents.Component g) {
        int center = (g.left + g.right) / 2;
        int first = -1, last = -1, wideRows = 0;
        int w = g.right - g.left + 1, h = g.bottom - g.top + 1;
        for (int y = g.top; y <= g.bottom; y++) {
            if ((ink[y * width + center] & 255) <= 165) continue;
            int a = center, b = center;
            while (a >= g.left && (ink[y * width + a] & 255) > 165) a--;
            while (b <= g.right && (ink[y * width + b] & 255) > 165) b++;
            if (a < g.left || b > g.right
                    || a < g.left + .15f * w || b > g.right - .15f * w) return false;
            if (last >= 0 && y != last + 1) return false;
            if (first < 0) first = y;
            last = y;
            if (b - a - 1 >= .18f * w) wideRows++;
        }
        return first >= g.top + 2 && first <= g.top + .30f * h && last <= g.bottom - 2
                && last >= g.bottom - .30f * h && wideRows >= .55f * h;
    }
}
