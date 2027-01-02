// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ComponentExtraction.findComponents;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class HeaderSymbolCleanup {
    private HeaderSymbolCleanup() {}

    /** The model can label the loose lower curl of a treble clef as a small head. */
    static boolean isTrebleCurlFragment(
            Component head, List<Staff> staffs, List<Component> glyphs) {
        Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        if (head.maxX() - head.minX() + 1 > gap * .95f
                || head.maxY() - head.minY() + 1 > gap * .8f
                || head.area() > gap * gap * .5f
                || head.centerY() < staff.bottom + gap * .2f
                || head.centerY() > staff.bottom + gap * 2) return false;
        for (Component glyph : glyphs)
            if (glyph.maxY() - glyph.minY() > gap * 4.8f
                    && glyph.maxX() - glyph.minX() > gap * 1.25f
                    && glyph.minY() < staff.top - gap * .35f
                    && glyph.maxY() > staff.bottom
                    && Math.abs(glyph.centerY() - (staff.top + staff.bottom) * .5f) < gap * 1.1f
                    && head.minX() <= glyph.maxX() + gap * .4f
                    && head.maxX() >= glyph.minX()
                    && head.centerX() <= glyph.maxX() + gap * .75f) return true;
        return false;
    }

    /**
     * Excludes proven non-note header ink before OCR rest reconciliation, without modifying input
     * masks.
     */
    static byte[] normalizeHeaderSymbols(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        if (labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || labels.length != (long) width * height
                || gray.length != labels.length
                || measures == null
                || measures.isEmpty()) return labels;
        labels = PairedInlineCommonTime.normalize(labels, gray, width, height, measures);
        List<Staff> staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        List<Component> heads =
                findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
        var opening = measures.get(0);
        var openingHeader = pairedOpeningFourInk(gray, width, height, opening, staffs, heads);
        var pairedOpeningFour = openingHeader == null ? null : openingHeader.meter();
        if (openingHeader != null) {
            var openingClefs = OpeningTrebleInk.normalize(labels, gray, width, height, openingHeader.left(),
                    pairedOpeningFour);
            openingClefs = OpeningBassInk.normalize(openingClefs, gray, width, height, openingHeader.left(),
                    pairedOpeningFour);
            if (openingClefs != labels) {
                labels = openingClefs;
                heads = findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        List<Component> glyphs =
                findComponents(labels, width, height, OmrMeasurePostProcessor.CLEF_OR_KEY);
        List<Component> symbols =
                findComponents(labels, width, height, OmrMeasurePostProcessor.SYMBOL);
        byte[] result = labels;
        for (Component head : heads) {
            int[] bounds =
                    (pairedOpeningFour != null && pairedOpeningFour.owns(
                            head.centerX(), head.centerY(), head.minX(), head.maxX()))
                            || (pairedOpeningFour != null && pairedOpeningFour.ownsDashedRuleHead(
                                    gray, width, height, head.centerX(), head.centerY(), opening.right() * width))
                            || PairedOpeningFourInk.openStroke(gray, width, height, opening.left() * width,
                                    staffs, head.centerX(), head.centerY(), head.maxX() - head.minX() + 1, head.maxY() - head.minY() + 1)
                            || pairedMeterIsland(labels, width, height, opening, staffs,
                                    head.centerX(), head.centerY(), head.minX(), head.maxX())
                            || PrintedNoteContrast.paperTexture(
                                    gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY())
                            ? new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()}
                            : null;
            if (bounds == null) bounds = OrnamentHeadExclusions.uprightTextBowlBounds(gray, width, height, head, staffs);
            if (bounds == null && OrnamentHeadExclusions.staffTextBounds(gray, width, height, head, staffs) != null)
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null)
                bounds = HeaderMeterInk.commonTimeGlyphBounds(labels, gray, width, height, head, staffs, glyphs);
            if (bounds == null && HeaderMeterInk.isTempoUnitHead(gray, width, height, head, staffs))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && HeaderMeterInk.isRoundedHeaderMeter(labels, gray, width, height, head, staffs, glyphs))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && HeaderMeterInk.isStackedOpeningMeterFragment(
                            gray, width, height, head, staffs, measures, glyphs))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && HeaderMeterInk.isOpeningTwoOverFourFragment(
                            gray, width, height, head, staffs, measures, glyphs))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null && OrnamentHeadExclusions.isHeavyRestBarFragment(gray, width, height, head, staffs))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && HeaderHeadExclusions.isHeaderFlatHead(labels, gray, width, height, head, staffs, glyphs, heads))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && DoubleBarAccidentals.isOwnedHeaderCrossbar(
                            labels, gray, width, height, head, staffs, heads, glyphs, symbols))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null && HeaderHeadExclusions.isForteHookHead(gray, width, height, head, staffs, symbols))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null
                    && isZigzagOrnamentHead(labels, gray, width, height, head, staffs, heads))
                bounds = new int[] {head.minX(), head.maxX(), head.minY(), head.maxY()};
            if (bounds == null) continue;
            for (int y = bounds[2]; y <= bounds[3]; y++)
                for (int x = bounds[0]; x <= bounds[1]; x++) {
                    int at = y * width + x;
                    if (result[at] == OmrMeasurePostProcessor.NOTEHEAD) {
                        if (result == labels) result = labels.clone();
                        // Keep source ink for OCR; do not promote removed fragments to accidental
                        // candidates.
                        result[at] = 0;
                    }
                }
        }
        // Header cleanup only clears notehead labels, so the other lists still describe result.
        return DoubleBarAccidentals.normalizeDoubleBarSharps(result, gray, width, height, measures, staffs,
                result == labels ? heads : null, glyphs, symbols);
    }

    // A small note label can leak into a stacked meter. Require four vertically
    // aligned symbol bodies across the grand staff, with no competing shaft.
    static boolean pairedMeterIsland(byte[] labels, int width, int height, MeasureRegion opening,
            List<Staff> staffs, float x, float y, int left, int right) {
        float dx = x - opening.left() * width;
        if (dx < 0 || dx > 80 || staffs.size() < 2) return false;
        Staff a = staffs.get(0), b = staffs.get(1);
        float gap = (a.gap + b.gap) * .5f;
        if (a.count != 2 || b.count != 2 || a.index != 0 || b.index != 1 || gap < 10
                || Math.abs(a.gap - b.gap) > gap * .12f || dx > 2.4f * gap
                || right - left + 1 > gap || a.top < opening.top() * height - gap
                || b.bottom > opening.bottom() * height + gap
                || !(y >= a.top && y <= a.bottom || y >= b.top && y <= b.bottom)) return false;
        for (Staff staff : List.of(a, b)) {
            for (int half = 0; half < 2; half++) {
                int top = Math.round(staff.top + (half * 2 + .12f) * staff.gap);
                int end = Math.round(staff.top + (half * 2 + 1.88f) * staff.gap);
                int start = Math.round(x - .68f * gap), stop = Math.round(x + .68f * gap);
                if (top < 0 || end > height || start < 0 || stop > width) return false;
                int symbols = 0, heads = 0, stems = 0;
                for (int row = top; row < end; row++) {
                    for (int col = start; col < stop; col++) {
                        switch (labels[row * width + col]) {
                            case OmrMeasurePostProcessor.SYMBOL -> symbols++;
                            case OmrMeasurePostProcessor.NOTEHEAD -> heads++;
                            case OmrMeasurePostProcessor.STEM_OR_REST -> stems++;
                        }
                    }
                }
                int area = (end - top) * (stop - start);
                if (symbols < area * .42f || heads > area * .20f || stems > area * .05f) return false;
            }
        }
        return true;
    }

    private static PairedOpeningFourInk.Header pairedOpeningFourInk(byte[] gray, int width, int height,
            MeasureRegion measure, List<Staff> staffs, List<Component> heads) {
        for (int i = 0; i + 1 < staffs.size(); i++) {
            Staff upper = staffs.get(i), lower = staffs.get(i + 1);
            float gap = (upper.gap + lower.gap) * .5f;
            if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                    || gap < 20 || gap > 42 || Math.abs(upper.gap - lower.gap) > gap * .12f
                    || upper.top < measure.top() * height - gap || lower.bottom > measure.bottom() * height + gap)
                continue;
            float start = measure.left() * width;
            if (pairedMeterAliases(heads, upper, lower, start + gap * 3.7f, start + gap * 6.7f)) {
                var meter = PairedOpeningFourInk.find(gray, width, height, start, upper.bottom, lower.bottom, gap);
                if (meter != null) return new PairedOpeningFourInk.Header(start, meter);
            }
            if (pairedMeterAliases(heads, upper, lower, start - gap * .30f, start + gap * 2.15f)) {
                var clipped = PairedOpeningFourInk.clippedStart(
                        gray, width, height, start, upper.bottom, lower.bottom, gap);
                if (clipped != null) return clipped;
            }
        }
        return null;
    }

    private static boolean pairedMeterAliases(List<Component> heads, Staff upper, Staff lower,
            float first, float last) {
        boolean upperAlias = false, lowerAlias = false;
        for (Component head : heads) {
            if (head.centerX() < first || head.centerX() > last) continue;
            upperAlias |= head.centerY() >= upper.top && head.centerY() <= upper.bottom;
            lowerAlias |= head.centerY() >= lower.top && head.centerY() <= lower.bottom;
        }
        return upperAlias && lowerAlias;
    }

    /**
     * A bounded zigzag above a larger note can contain a false semantic oval. Its dark center must
     * fall, rise, and fall again across four distinct lobes.
     */
    /** Complete raw zigzag ownership when a model oval covers only one lobe. */
    static boolean isZigzagOrnamentHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> heads) {
        return OrnamentHeadExclusions.isStrictZigzagOrnamentHead(labels, gray, width, height, head, staffs, heads)
                || OrnamentHeadExclusions.isCompleteZigzagOrnamentHead(labels, gray, width, height, head, staffs, heads);
    }
}
