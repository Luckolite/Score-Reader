// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import io.github.luckolite.interpreter.ParentheticalFingeringGlyphs.Box;
import io.github.luckolite.interpreter.ParentheticalFingeringGlyphs.Glyph;
import java.util.BitSet;
import java.util.List;
/** Independently proves paired three fingerings below a written dotted-sixteenth line. */
final class DetachedDottedFingerings {
    private DetachedDottedFingerings() {}

    private record DetachedPair(Glyph opening, Glyph closing) {}
    static boolean agreesOnDetachedDottedPair(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, int height) {
        if (row.size() != 16 || raw == null || gray == null
                || raw.length != (long) width * height || gray.length != raw.length
                || row.stream().anyMatch(n -> n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1
                        || n.beamCount() < 2 || n.tupletDivisor() != 1 || n.crossStaffBeam())
                || row.stream().filter(n -> n.augmentationDots() == 1).count() < 6) return false;
        boolean ledger = row.stream().allMatch(n -> n.staffStep() >= 7 && n.stemDirection() == -1);
        boolean opposing = !ledger && raw != gray && opposingDottedLine(row);
        if (!ledger && !opposing) return false;
        var a = ledger ? detachedDottedPair(row, bar, raw, width, height)
                : opposedDottedPair(row, bar, raw, width, height);
        if (a == null) return false;
        var b = raw == gray ? a : ledger ? detachedDottedPair(row, bar, gray, width, height)
                : opposedDottedPair(row, bar, gray, width, height);
        return b != null && ParentheticalFingeringOwnership.agreeAbove(a.opening(), b.opening())
                && ParentheticalFingeringOwnership.agreeAbove(a.closing(), b.closing());
    }

    private static boolean opposingDottedLine(List<ScoreNoteEvent> row) {
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (note.stemDirection() != (i < 8 ? -1 : 1)
                    || note.augmentationDots() != (i % 2 == 0 ? 1 : 0)
                    || i > 0 && row.get(i - 1).positionInMeasure() >= note.positionInMeasure()) return false;
        }
        return row.get(5).staffStep() >= 4 && row.get(11).staffStep() <= 3;
    }

    private static DetachedPair opposedDottedPair(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] ink, int width, int height) {
        float gap = (bar.bottom() - bar.top()) * height / 8.2f;
        if (gap < 10 || gap > 25) return null;
        var first = row.get(5);
        var last = row.get(11);
        float distance = headColumn(bar, last, width) - headColumn(bar, first, width);
        if (distance < 10 * gap || distance > 16 * gap) return null;
        var a = opposedDottedGlyph(ink, width, height, bar, gap, row.get(4), first, true);
        if (a == null) return null;
        var b = opposedDottedGlyph(ink, width, height, bar, gap, row.get(10), last, false);
        float digitOffset = b == null ? 0 : a.digit().top() - b.digit().top();
        return digitOffset >= .7f * gap && digitOffset <= 1.7f * gap
                ? new DetachedPair(a, b) : null;
    }

    private static Glyph opposedDottedGlyph(byte[] ink, int width, int height, MeasureRegion bar,
            float gap, ScoreNoteEvent previous, ScoreNoteEvent owner, boolean opening) {
        float x = headColumn(bar, owner, width), y = owner.pageY() * height;
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, x,
                y + owner.staffStep() * gap * .5f, gap);
        if (rules == null) return null;
        var glyph = ParentheticalFingeringGlyphs.read(ink, width, height,
                Math.round(x - (opening ? 1.55f : .83f) * gap), Math.round(rules[0] + .16f * gap),
                Math.round(x + (opening ? .83f : 1.55f) * gap), Math.round(rules[0] + 3.15f * gap),
                opening, rules[0], gap, List.of(), false, false);
        if (glyph == null || Math.abs((glyph.digit().left() + glyph.digit().right()) * .5f - x) > .32f * gap)
            return null;
        var budget = new PrintedBeamShafts.Budget(50_000);
        var shafts = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        var previousShafts = PrintedBeamShafts.at(ink, width, height, headColumn(bar, previous, width),
                previous.pageY() * height, gap, budget);
        int direction = opening ? 1 : -1;
        if (budget.refused() || shafts.size() != 1 || previousShafts.size() != 1
                || shafts.get(0).direction() != direction || previousShafts.get(0).direction() != direction
                || !WrappedEighthTriplets.matchesBeamRails(
                        ink, width, height, previousShafts.get(0), shafts.get(0), gap, 2)) return null;
        float reference = opening ? shafts.get(0).endY() : rules[0];
        return glyph.curve().top() - reference >= .12f * gap
                && glyph.curve().top() - reference <= .85f * gap ? glyph : null;
    }

    private static DetachedPair detachedDottedPair(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] ink, int width, int height) {
        float gap = (bar.bottom() - bar.top()) * height / 8.2f;
        if (gap < 10 || gap > 25) return null;
        var first = row.get(5);
        var last = row.get(11);
        float x1 = headColumn(bar, first, width), x2 = headColumn(bar, last, width);
        if (x2 - x1 < 10 * gap || x2 - x1 > 16 * gap) return null;
        var a = detachedDottedGlyph(ink, width, height, bar, gap, row.get(4), first, null);
        if (a == null) return null;
        var b = detachedDottedGlyph(ink, width, height, bar, gap, row.get(10), last, a);
        if (b == null || Math.abs(a.digit().top() - b.digit().top()) > .36f * gap
                || Math.abs(a.digit().bottom() - b.digit().bottom()) > .36f * gap) return null;
        return new DetachedPair(a, b);
    }

    private static Glyph detachedDottedGlyph(byte[] ink, int width, int height, MeasureRegion bar,
            float gap, ScoreNoteEvent previous, ScoreNoteEvent owner, Glyph openingGlyph) {
        float x = headColumn(bar, owner, width), y = owner.pageY() * height;
        float estimatedFloor = y + owner.staffStep() * gap * .5f;
        var rules = ClosedDottedSixteenths.localDottedPairStaff(ink, width, height, x, estimatedFloor, gap);
        // The sloping beam can cover the staff next to the owner. Sample the same staff alongside it.
        float beside = x - 4 * gap;
        if (rules == null && beside > bar.left() * width)
            rules = ClosedDottedSixteenths.localDottedPairStaff(ink, width, height, beside, estimatedFloor, gap);
        if (rules == null || Math.abs(rules[0] - estimatedFloor) > .5f * gap) return null;
        var glyph = readDetachedQuartetGlyph(ink, width, height, x, rules[0], gap,
                openingGlyph == null, openingGlyph);
        if (glyph == null) return null;
        var budget = new PrintedBeamShafts.Budget(50_000);
        var shafts = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        var preceding = PrintedBeamShafts.at(ink, width, height,
                headColumn(bar, previous, width), previous.pageY() * height, gap, budget);
        return !budget.refused() && shafts.size() == 1 && preceding.size() == 1
                && shafts.get(0).direction() == 1 && preceding.get(0).direction() == 1
                && WrappedEighthTriplets.matchesBeamRails(ink, width, height, preceding.get(0), shafts.get(0), gap, 2)
                ? glyph : null;
    }

    private static float headColumn(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    private static Glyph readDetachedQuartetGlyph(byte[] ink, int width, int height,
            float x, float floor, float gap, boolean opening, Glyph reference) {
        float halfWidth = 1.62f * gap;
        int left = Math.round(x - halfWidth), right = Math.round(x + halfWidth);
        int top = Math.round(floor + .12f * gap), bottom = Math.round(floor + 2.35f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        var parts = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 165)
                .components().stream().filter(c -> c.size() >= .17f * gap * gap).toList();
        if (parts.size() != 2) return null;
        var a = parts.get(0);
        var b = parts.get(1);
        var parenthesis = (a.left < b.left) == opening ? a : b;
        var digit = parenthesis == a ? b : a;
        int gapBetween = opening ? digit.left - parenthesis.right : parenthesis.left - digit.right;
        var box = new Box(digit.left, digit.top, digit.right, digit.bottom);
        if (parenthesis.left <= left || parenthesis.right >= right || parenthesis.bottom >= bottom
                || Math.abs(x - (digit.left + digit.right) * .5f) > .32f * gap
                || gapBetween < .15f * gap || gapBetween > .48f * gap
                || parenthesis.top > digit.top - .12f * gap || parenthesis.bottom < digit.bottom - .12f * gap
                || ParentheticalFingeringGlyphs.curve(parenthesis, width, gap, new BitSet(), false) != (opening ? 1 : -1)
                || box.width() < .63f * gap || box.width() > .98f * gap
                || box.height() < .93f * gap || box.height() > 1.32f * gap) return null;
        var fit = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        if (fit == null || fit.scores()[3] < .65f
                || fit.best() - fit.scores()[3] > .08f) return null;
        boolean lower = FingeringThreeInk.opening(ink, width, null, box.left(), box.top(),
                box.width(), box.height(), .57f, .83f);
        if (!FingeringThreeInk.opening(ink, width, null, box.left(), box.top(),
                box.width(), box.height(), .17f, .46f)) return null;
        if (!lower && (reference == null || !matchesPairedDetachedThree(ink, width, box, reference.digit()))) return null;
        return new Glyph(box, new Box(parenthesis.left, parenthesis.top, parenthesis.right, parenthesis.bottom),
                opening, false);
    }

    private static boolean matchesPairedDetachedThree(byte[] ink, int width, Box box, Box reference) {
        var shape = MatchedDetachedThreeShape.vector(ink, width, box.left(), box.top(), box.right(), box.bottom());
        var other = MatchedDetachedThreeShape.vector(
                ink, width, reference.left(), reference.top(), reference.right(), reference.bottom());
        float similarity = 0;
        for (int i = 0; i < shape.length; i++) similarity += shape[i] * other[i];
        return similarity >= Math.max(.90f, JoinedDigitTemplates.maxEightSimilarity(shape) + .12f);
    }

}
