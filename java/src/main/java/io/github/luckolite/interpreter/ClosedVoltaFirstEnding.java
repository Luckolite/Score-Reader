// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Reads a closed first ending whose right edge belongs to an independently proved repeat. */
final class ClosedVoltaFirstEnding {
    private static final float[] CONTRAST_LEVELS = {.18f, .25f, .32f, .39f, .46f, .53f};

    private record Hook(int x, int roofY) {}
    private record Proof(Hook left, Hook right, RawNumeralComponents.Component digit) {}

    private ClosedVoltaFirstEnding() {}

    static PrintedEndingBrackets.Mark recover(PrintedRepeatGlyphs.Mark repeat, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        int last = repeat.boundary() - 1;
        if (!repeat.outgoing() || repeat.staffIndex() != 0 || last < 0 || last >= measures.size()
                || gray == null || raw == null || gray.length != (long) width * height || raw.length != gray.length)
            return null;
        var bar = measures.get(last);
        var staff = staffs.stream().filter(s -> s.index() == 0 && s.count() == repeat.staffCount()
                && s.gap() >= 8 && s.gap() <= 35
                && s.top() >= bar.top() * height - s.gap() * .8f
                && s.bottom() <= bar.bottom() * height + s.gap() * .8f).toList();
        if (staff.size() != 1) return null;
        var owner = staff.get(0);
        int left = Math.round(bar.left() * width), right = Math.round(bar.right() * width);
        Proof a = prove(raw, width, height, owner, left, right);
        Proof b = prove(gray, width, height, owner, left, right);
        if (a == null || b == null || !near(a.left(), b.left(), owner.gap())
                || !near(a.right(), b.right(), owner.gap())
                || Math.abs(a.digit().left - b.digit().left) > .24f * owner.gap()
                || Math.abs(a.digit().top - b.digit().top) > .24f * owner.gap()) return null;
        if (PrintedRepeatGlyphs.boundary(measures, owner, a.left().x(), false, width, height) != last
                || PrintedRepeatGlyphs.boundary(measures, owner, a.right().x(), true, width, height)
                    != repeat.boundary()) return null;
        return new PrintedEndingBrackets.Mark(last, repeat.boundary(), List.of(1), "1.",
                a.left().x() / (float) width, 0, repeat.staffCount(), false, false);
    }

    /** The real closing repeat and following second ending constrain a multi-bar first ending. */
    static PrintedEndingBrackets.Mark recoverPaired(PrintedRepeatGlyphs.Mark repeat,
            List<MeasureRegion> measures, PlayingTechniqueDetector.Staff staff,
            byte[] gray, byte[] raw, int width, int height) {
        int last = repeat.boundary() - 1;
        if (last < 0 || last >= measures.size() || gray == raw || raw == null
                || gray == null || raw.length != (long) width * height || gray.length != raw.length) return null;
        float center = (staff.top() + staff.bottom()) * .5f / height, gap = staff.gap();
        int right = Math.round(repeat.x() * width);
        PrintedEndingBrackets.Mark found = null;
        for (int index = last; index >= 0; index--) {
            var opening = measures.get(index);
            if (center < opening.top() - gap / height || center > opening.bottom() + gap / height) break;
            int left = Math.round(opening.left() * width);
            if (right - left < gap * 8) continue;
            var prepared = pairedRoof(gray, width, height, staff, left, right, true);
            if (prepared == null || PrintedRepeatGlyphs.boundary(measures, staff, prepared.left().x(), false,
                    width, height) != index) continue;
            var original = pairedRoof(raw, width, height, staff, left, right, false);
            if (original == null || !near(prepared.left(), original.left(), gap)
                    || !near(prepared.right(), original.right(), gap)
                    || Math.abs(prepared.digit().left - original.digit().left) > gap * .24f
                    || Math.abs(prepared.digit().top - original.digit().top) > gap * .24f
                    || PrintedRepeatGlyphs.boundary(measures, staff, original.left().x(), false,
                            width, height) != index
                    || PrintedRepeatGlyphs.boundary(measures, staff, prepared.right().x(), true,
                            width, height) != repeat.boundary()
                    || PrintedRepeatGlyphs.boundary(measures, staff, original.right().x(), true,
                            width, height) != repeat.boundary()) continue;
            if (found != null) return null;
            found = new PrintedEndingBrackets.Mark(index, repeat.boundary(), List.of(1), "1",
                    prepared.left().x() / (float) width, staff.index(), staff.count(), false, false);
        }
        return found;
    }

    record EndingPair(PrintedEndingBrackets.Mark first, PrintedEndingBrackets.Mark second) {}

    private record OpenRoof(int y, int right, SelectorBox digit) {}

    private record SelectorBox(int left, int top, float margin) {}

    /**
     * A proved back-repeat on a single staff can join an interrupted first roof to an
     * open second roof. Both inputs must show the hooks, the numerals and the roof geometry.
     */
    static EndingPair recoverCoveredPair(PrintedRepeatGlyphs.Mark repeat, List<MeasureRegion> measures,
            PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int width, int height) {
        int boundary = repeat.boundary();
        if (boundary <= 0 || boundary >= measures.size() || !repeat.outgoing()
                || repeat.staffCount() != 1 || staff.count() != 1 || staff.index() != repeat.staffIndex()
                || width <= 0 || height <= 0 || raw == gray || raw == null || gray == null
                || raw.length != (long) width * height || gray.length != raw.length) return null;
        float gap = staff.gap(), center = (staff.top() + staff.bottom()) * .5f / height;
        if (!Float.isFinite(gap) || gap < 5 || gap > Math.min(width, height) / 8f) return null;
        var second = measures.get(boundary);
        if (center < second.top() || center > second.bottom()) return null;
        if (boundary + 1 < measures.size()) {
            var next = measures.get(boundary + 1);
            if (center >= next.top() && center <= next.bottom()) return null;
        }
        int edge = Math.round(repeat.x() * width), rowEnd = Math.round(second.right() * width);
        if (rowEnd - edge < 6 * gap || rowEnd + Math.round(gap) >= width) return null;
        EndingPair found = null;
        for (int index = boundary - 1; index >= 0; index--) {
            var opening = measures.get(index);
            if (center < opening.top() - gap / height || center > opening.bottom() + gap / height) break;
            int left = Math.round(opening.left() * width);
            if (edge - left < gap * 8) continue;
            Hook start = hook(gray, width, height, staff, left, 1);
            Hook sourceStart = hook(raw, width, height, staff, left, 1);
            if (start == null || sourceStart == null || !near(start, sourceStart, gap)
                    || PrintedRepeatGlyphs.boundary(measures, staff, start.x(), false, width, height) != index
                    || PrintedRepeatGlyphs.boundary(measures, staff, sourceStart.x(), false, width, height) != index)
                continue;
            var one = selector(gray, width, height, start, gap, true, true);
            var sourceOne = selector(raw, width, height, sourceStart, gap, true, false);
            if (one == null || sourceOne == null || Math.abs(one.left - sourceOne.left) > .24f * gap
                    || Math.abs(one.top - sourceOne.top) > .24f * gap) continue;
            Hook close = hook(gray, width, height, staff, edge, -1, start);
            Hook sourceClose = hook(raw, width, height, staff, edge, -1, sourceStart);
            if (close == null || sourceClose == null || !near(close, sourceClose, gap)
                    || PrintedRepeatGlyphs.boundary(measures, staff, close.x(), true, width, height) != boundary
                    || PrintedRepeatGlyphs.boundary(measures, staff, sourceClose.x(), true, width, height) != boundary)
                continue;
            var after = openRoof(gray, width, height, close, rowEnd, gap);
            var sourceAfter = openRoof(raw, width, height, sourceClose, rowEnd, gap);
            if (after == null || sourceAfter == null || Math.abs(after.y() - sourceAfter.y()) > .24f * gap
                    || Math.abs(after.right() - sourceAfter.right()) > .25f * gap
                    || Math.abs(after.digit().left() - sourceAfter.digit().left()) > .24f * gap
                    || Math.abs(after.digit().top() - sourceAfter.digit().top()) > .24f * gap) continue;
            if (!sharedCoveredRoof(gray, raw, width, height, start, close, sourceStart, sourceClose, gap)) continue;
            if (found != null) return null;
            found = new EndingPair(
                    new PrintedEndingBrackets.Mark(index, boundary, List.of(1), "1",
                            start.x() / (float) width, staff.index(), staff.count(), false, false),
                    new PrintedEndingBrackets.Mark(boundary, boundary + 1, List.of(2), "2",
                            close.x() / (float) width, staff.index(), staff.count(), true, true));
        }
        return found;
    }

    private static OpenRoof openRoof(byte[] ink, int width, int height, Hook edge, int rowEnd, float gap) {
        int from = edge.x() + Math.round(.55f * gap), limit = rowEnd + Math.round(.65f * gap);
        int phase = Math.max(2, Math.round(.36f * gap));
        int bestY = -1, hits = 0, bestRight = -1;
        for (int y = edge.roofY() - phase; y <= edge.roofY() + phase; y++) {
            if (y < 0 || y + gap * 2 >= height) continue;
            int count = 0, end = -1;
            for (int x = from; x < limit; x++) {
                if ((ink[y * width + x] & 255) < 112) {
                    count++;
                    end = x;
                }
            }
            if (count > hits) {
                hits = count;
                bestY = y;
                bestRight = end;
            }
        }
        if (hits < (rowEnd - from) * .90f || Math.abs(bestRight - rowEnd) > gap * .50f) return null;
        int depth = Math.round(gap * 1.25f), near = Math.max(1, Math.round(gap * .14f));
        for (int x = bestRight - near; x <= bestRight + near; x++) {
            int dark = 0;
            for (int d = 4; d <= depth; d++) if ((ink[(bestY + d) * width + x] & 255) < 140) dark++;
            if (dark >= gap * .55f) return null;
        }
        var digit = contrastTwo(ink, width, height, edge.x(), bestY, gap);
        return digit == null ? null : new OpenRoof(bestY, bestRight, digit);
    }

    private static boolean sharedCoveredRoof(byte[] gray, byte[] raw, int width, int height,
            Hook first, Hook last, Hook sourceFirst, Hook sourceLast, float gap) {
        int curvature = Math.round(.5f * gap);
        for (int bow = -curvature; bow <= curvature; bow++) {
            if (coveredRoof(gray, width, height, first, last, gap, bow)
                    && coveredRoof(raw, width, height, sourceFirst, sourceLast, gap, bow)) return true;
        }
        return false;
    }

    /** Sample a bounded bow. Within a short interruption the neighborhood must still contain ink. */
    private static boolean coveredRoof(byte[] ink, int width, int height, Hook a, Hook b, float gap, int bow) {
        int radius = Math.max(2, Math.round(gap * .21f)), flank = radius + 3;
        int inset = Math.round(gap * .45f), clutter = Math.round(gap * 1.15f);
        int dx = b.x() - a.x(), dy = b.roofY() - a.roofY();
        if (dx <= 0 || Math.abs(dy) > dx * .035f) return false;
        int ordinary = 0, missing = 0, blank = 0;
        for (int d = inset; d < dx - inset; d++) {
            float t = d / (float) dx;
            int x = a.x() + d, y = Math.round(a.roofY() + dy * t + 4 * bow * t * (1 - t));
            if (y < clutter || y + clutter >= height) return false;
            if (nearRoofInk(ink, width, x, y, radius) && ((ink[(y - flank) * width + x] & 255) >= 148
                    || (ink[(y + flank) * width + x] & 255) >= 148)) {
                ordinary++;
                missing = blank = 0;
            } else {
                // A run of n ambiguous pixel centers spans n - 1 pixels. The
                // independent blank-ink guard below still counts every white column.
                if (++missing - 1 > 4.6f * gap) return false;
                if (nearRoofInk(ink, width, x, y, clutter)) blank = 0;
                else if (++blank > .61f * gap) return false;
            }
        }
        return ordinary >= (dx - 2 * inset) * .77f;
    }

    /** Find a stable isolated numeral over several thresholds between local ink and paper. */
    private static SelectorBox contrastTwo(byte[] ink, int width, int height, int close, int roof, float gap) {
        return contrastDigit(ink, width, height, close, roof, gap, 2, false);
    }

    private static final float[] TURN_LEVELS = {.12f, .16f, .20f, .24f, .28f, .32f, .36f, .4f, .44f, .48f, .52f};

    private static SelectorBox contrastDigit(byte[] ink, int width, int height, int close, int roof,
            float gap, int value, boolean turned) {
        var tight = contrastDigit(ink, width, height, close, roof, gap, value, turned, false);
        if (tight != null || !turned || value != 2) return tight;
        // If the foot meets the window edge, retry below the original box.
        // A curled two still has to win at several levels in both exposures.
        return contrastDigit(ink, width, height, close, roof, gap, value, true, true);
    }

    private static SelectorBox contrastDigit(byte[] ink, int width, int height, int close, int roof,
            float gap, int value, boolean turned, boolean extended) {
        int left = close + Math.round((!turned ? .66f : .23f) * gap), right = close + Math.round(2.9f * gap);
        int top = roof + Math.max(2, Math.round((!turned ? .12f : .28f) * gap));
        int bottom = roof + Math.round((!turned ? 1.9f : extended ? 2.4f : 2.2f) * gap);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return null;
        int w = right - left + 1, h = bottom - top + 1;
        if ((long) w * h > 16_384) return null;
        int[] histogram = new int[256];
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) histogram[ink[y * width + x] & 255]++;
        int dark = quantile(histogram, w * h / 20), paper = quantile(histogram, w * h * 4 / 5);
        if (paper - dark < 50) return null;
        byte[] mask = new byte[w * h];
        var boxes = new ArrayList<SelectorBox>();
        var looped = extended ? new ArrayList<SelectorBox>() : null;
        SelectorBox best = null;
        float[] levels = turned ? TURN_LEVELS : CONTRAST_LEVELS;
        // A fine diagonal can join the foot of a two before the next
        // coarse step. Sample intermediate levels with the same shape gates.
        int steps = turned && value == 2 ? 2 : 1;
        for (int i = 0; i <= (levels.length - 1) * steps; i++) {
            float contrast = levels[i / steps];
            if (i % steps != 0) contrast = (contrast + levels[i / steps + 1]) * .5f;
            int threshold = dark + Math.round((paper - dark) * contrast);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++)
                    mask[y * w + x] = (byte) ((ink[(top + y) * width + left + x] & 255) < threshold ? 0 : 255);
            }
            var graph = RawNumeralComponents.capture(mask, w, h, 0, 0, w - 1, h - 1, () -> {}, () -> {});
            SelectorBox candidate = null;
            for (var component : graph.components()) {
                int glyphWidth = component.right - component.left + 1;
                int glyphHeight = component.bottom - component.top + 1;
                if (component.left == 0 || component.top == 0 || component.right == w - 1
                        || component.bottom == h - 1
                        || component.left > (!turned ? .92f : 1.3f) * gap || component.top > (!turned ? .66f : .8f) * gap
                        || glyphWidth < (value == 1 ? .28f : .40f) * gap || glyphWidth > 1.45f * gap
                        || glyphHeight < .76f * gap || glyphHeight > (!turned ? 1.64f : 1.8f) * gap) continue;
                var reading = JoinedDigitTemplates.inspect(mask, w, h, new BitSet(),
                        component.left, component.top, component.right, component.bottom, () -> {}, true);
                if (reading == null) continue;
                // The tight box on a slender one can clip its serif when
                // downsampled. Re-register on the preceding pixel only if the
                // original winner agrees and the padded read is unambiguous.
                if (turned && value == 1 && glyphWidth <= glyphHeight * .6f
                        && reading.scores()[1] == reading.best() && reading.digit() < 0) {
                    var padded = JoinedDigitTemplates.inspect(mask, w, h, new BitSet(),
                            component.left - 1, component.top - 1, component.right, component.bottom, () -> {}, true);
                    if (padded != null && padded.digit() == 1) reading = padded;
                    else if (component.left >= 2 && glyphHeight >= 20) {
                        var wide = JoinedDigitTemplates.inspect(mask, w, h, new BitSet(),
                                component.left - 2, component.top - 1, component.right, component.bottom, () -> {}, true);
                        if (wide != null && wide.digit() == 1) reading = wide;
                    }
                }
                float margin = reading.best() - reading.runner();
                if (reading.best() != reading.scores()[value]) {
                    if (reading.best() > .70f && margin > .11f) return null;
                    continue;
                }
                if (margin < .015f) continue;
                if (reading.best() < (!turned ? .59f : .55f)) {
                    if (!extended || reading.best() < .46f || !loopedTwo(component, w)) continue;
                    looped.add(new SelectorBox(left + component.left, top + component.top, margin));
                }
                if (candidate != null) return null;
                candidate = new SelectorBox(left + component.left, top + component.top, margin);
            }
            if (candidate == null) continue;
            boxes.add(candidate);
            if (best == null || candidate.margin() > best.margin()) best = candidate;
        }
        if (best == null || !extended && best.margin() < .04f) return null;
        if (best.margin() < .04f) {
            int votes = 0;
            for (var box : looped) {
                if (Math.abs(best.left() - box.left()) <= .19f * gap
                        && Math.abs(best.top() - box.top()) <= .19f * gap) votes++;
            }
            if (votes < 2) return null;
        }
        int matching = 0;
        for (var box : boxes) {
            if (Math.abs(best.left() - box.left()) <= .19f * gap
                    && Math.abs(best.top() - box.top()) <= .19f * gap) matching++;
        }
        return matching >= 2 ? best : null;
    }

    // Some engraving fonts draw a curled two. Its hollow upper bowl
    // must turn down to the left before widening into a horizontal foot.
    private static boolean loopedTwo(RawNumeralComponents.Component glyph, int stride) {
        int width = glyph.right - glyph.left + 1, height = glyph.bottom - glyph.top + 1;
        if (height < 12 || width < .55f * height || width > .9f * height) return false;
        int[] rows = new int[height];
        for (int i = 0; i < glyph.size(); i++) {
            int pixel = glyph.pixel(i), y = pixel / stride - glyph.top, x = pixel % stride - glyph.left;
            if (x < .30f * width) rows[y] |= 1;
            if (x >= .35f * width && x < .54f * width) rows[y] |= 2;
            if (x >= .56f * width && x < .78f * width) rows[y] |= 4;
            if (x >= .78f * width) rows[y] |= 8;
        }
        int bowl = 0, neck = 0, foot = 0;
        for (int i = 0; i < height; i++) {
            if (i < .5f * height && (rows[i] & 7) == 5) bowl++;
            if (i >= .5f * height && i < .76f * height && (rows[i] & 3) != 0 && (rows[i] & 4) == 0) neck++;
            if (i >= .72f * height && rows[i] == 15) foot++;
        }
        return bowl >= 2 && neck >= 2 && foot >= 1;
    }

    private static int quantile(int[] histogram, int rank) {
        for (int value = 0; value < histogram.length; value++) {
            rank -= histogram[value];
            if (rank < 0) return value;
        }
        return histogram.length - 1;
    }


    private static Proof pairedRoof(byte[] ink, int width, int height,
            PlayingTechniqueDetector.Staff staff, int left, int right, boolean requireClearOne) {
        Hook start = hook(ink, width, height, staff, left, 1);
        if (start == null) return null;
        Hook end = hook(ink, width, height, staff, right, -1, start);
        int radius = Math.max(2, Math.round(staff.gap() * .21f));
        if (end == null || !roof(ink, width, height, start, end, staff.gap(), radius)) return null;
        var digit = selector(ink, width, height, start, staff.gap(), true, requireClearOne);
        return digit == null ? null : new Proof(start, end, digit);
    }

    private static boolean near(Hook a, Hook b, float gap) {
        return Math.abs(a.x() - b.x()) <= .24f * gap && Math.abs(a.roofY() - b.roofY()) <= .24f * gap;
    }

    private static Proof prove(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff,
            int left, int right) {
        float gap = staff.gap();
        if (right - left < gap * 8) return null;
        var a = hook(ink, width, height, staff, left, 1);
        var b = hook(ink, width, height, staff, right, -1);
        if (a == null || b == null || !roof(ink, width, height, a, b, gap)) return null;
        var one = selector(ink, width, height, a, gap);
        return one == null ? null : new Proof(a, b, one);
    }

    private static Hook hook(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff,
            int nominal, int armDirection) {
        return hook(ink, width, height, staff, nominal, armDirection, null);
    }

    private static Hook hook(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff,
            int nominal, int armDirection, Hook left) {
        return hook(ink, width, height, staff, nominal, armDirection, left, 2.12f);
    }

    private static Hook hook(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff,
            int nominal, int armDirection, Hook left, float clearance) {
        return hook(ink, width, height, staff, nominal, armDirection, left, clearance, 7f);
    }

    private static Hook hook(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff,
            int nominal, int armDirection, Hook left, float clearance, float reach) {
        float gap = staff.gap();
        int xInset = Math.round(.9f * gap), arm = Math.round(2.9f * gap), depth = Math.round(1.55f * gap);
        int top = Math.max(2, Math.round(staff.top() - reach * gap));
        int bottom = Math.min(height - depth - 2, Math.round(staff.top() - clearance * gap));
        Hook best = null;
        int most = -1;
        for (int x = nominal - xInset; x <= nominal + xInset; x++) {
            int armEnd = x + armDirection * arm;
            if (x < 1 || x >= width - 1 || armEnd < 0 || armEnd >= width) continue;
            for (int y = top; y <= bottom; y++) {
                if (left != null && Math.abs(y - left.roofY()) > (x - left.x()) * .035f) continue;
                int strength = hookStrength(ink, width, x, y, armDirection, arm, depth);
                if (strength <= most) continue;
                most = strength;
                best = new Hook(x, y);
            }
        }
        return best;
    }

    private static int hookStrength(byte[] ink, int width, int x, int y, int direction, int arm, int depth) {
        if (!darkCenter(ink, width, x, y)) return -1;
        int horizontal = 0, vertical = 0;
        for (int k = 3; k <= arm; k++) if (nearRoofInk(ink, width, x + direction * k, y)) horizontal++;
        if (horizontal < (arm - 2) * .78f) return -1;
        for (int k = 1; k <= depth; k++) if (darkCenter(ink, width, x, y + k)) vertical++;
        return vertical < .83f * depth ? -1 : vertical + horizontal;
    }

    private static boolean darkCenter(byte[] ink, int width, int x, int y) {
        int p = y * width + x;
        return (ink[p] & 255) < 151 || (ink[p - 1] & 255) < 147 || (ink[p + 1] & 255) < 147;
    }

    private static boolean nearRoofInk(byte[] ink, int width, int x, int y) {
        return nearRoofInk(ink, width, x, y, 2);
    }

    private static boolean nearRoofInk(byte[] ink, int width, int x, int y, int radius) {
        for (int dy = -radius; dy <= radius; dy++)
            if ((ink[(y + dy) * width + x] & 255) < 152) return true;
        return false;
    }

    private static boolean roof(byte[] ink, int width, int height, Hook a, Hook b, float gap) {
        return roof(ink, width, height, a, b, gap, 2);
    }

    private static boolean roof(byte[] ink, int width, int height, Hook a, Hook b, float gap, int radius) {
        int flank = radius + 3;
        int dx = b.x() - a.x(), dy = b.roofY() - a.roofY();
        if (dx <= 0 || Math.abs(dy) > dx * .035f) return false;
        int inset = Math.round(gap * .45f), gapLimit = Math.round(gap * .58f);
        int hits = 0, misses = 0;
        for (int dxFromStart = inset; dxFromStart < dx - inset; dxFromStart++) {
            int x = a.x() + dxFromStart;
            int y = Math.round(a.roofY() + dy * dxFromStart / (float) dx);
            if (y < flank || y + flank >= height) return false;
            if (nearRoofInk(ink, width, x, y, radius) && ((ink[(y - flank) * width + x] & 255) >= 148
                    || (ink[(y + flank) * width + x] & 255) >= 148)) {
                hits++;
                misses = 0;
            } else if (++misses > gapLimit) return false;
        }
        return hits >= (dx - 2 * inset) * .88f;
    }

    private static RawNumeralComponents.Component selector(byte[] ink, int width, int height,
            Hook hook, float gap) {
        return selector(ink, width, height, hook, gap, false, true);
    }

    private static RawNumeralComponents.Component selector(byte[] ink, int width, int height,
            Hook hook, float gap, boolean allowPlain, boolean requireClearOne) {
        int x0 = hook.x() + Math.round(.34f * gap), x1 = hook.x() + Math.round(3.16f * gap);
        int y0 = hook.roofY() + Math.round(.29f * gap), y1 = hook.roofY() + Math.round(2.42f * gap);
        if (x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return null;
        var components = RawNumeralComponents.capture(ink, width, height, x0, y0, x1, y1, () -> {}, () -> {})
                .components();
        RawNumeralComponents.Component result = null;
        for (var digit : components) {
            int glyphHeight = digit.bottom - digit.top + 1, glyphWidth = digit.right - digit.left + 1;
            if (digit.left == x0 || digit.left - hook.x() > gap * 1.4f
                    || digit.top == y0 || digit.bottom == y1 || digit.top - hook.roofY() > gap * 1.05f
                    || glyphHeight < gap * .9f || glyphHeight > gap * 1.97f
                    || glyphWidth < gap * .24f || glyphWidth > glyphHeight * .68f
                    || !serifOne(digit, width)) continue;
            var reading = JoinedDigitTemplates.inspect(ink, width, height, new java.util.BitSet(),
                    digit.left, digit.top, digit.right, digit.bottom, () -> {}, true);
            if (reading == null || reading.scores()[1] != reading.best()) continue;
            if (requireClearOne && (reading.digit() != 1 || reading.best() < .58f
                    || reading.best() - reading.runner() < .07f)) continue;
            if (!requireClearOne && reading.best() < .55f) continue;
            if (allowPlain && !hasFollowingSelector(ink, width, height, components, digit, y1, gap)) {
                if (result != null) return null;
                result = digit;
                continue;
            }
            for (var dot : components) {
                if (!period(dot, digit, gap) || hasFollowingSelector(ink, width, height, components, dot, y1, gap))
                    continue;
                if (result != null) return null;
                result = digit;
            }
        }
        return result;
    }

    private static boolean serifOne(RawNumeralComponents.Component digit, int width) {
        int height = digit.bottom - digit.top + 1;
        int[] columns = new int[digit.right - digit.left + 1];
        for (int i = 0; i < digit.size(); i++) columns[digit.pixel(i) % width - digit.left]++;
        int left = columns.length, right = -1;
        for (int x = 0; x < columns.length; x++) if (columns[x] >= .79f * height) {
            left = Math.min(left, x);
            right = x;
        }
        if (left == 0 || right - left < 1 || right == columns.length - 1) return false;
        int cap = 0, footLeft = 0, footRight = 0;
        for (int i = 0; i < digit.size(); i++) {
            int p = digit.pixel(i), x = p % width - digit.left, y = p / width - digit.top;
            if (x < left && y < .52f * height) cap++;
            if (x < left && y >= .75f * height) footLeft++;
            if (x > right && y >= .75f * height) footRight++;
        }
        return cap >= 3 && footLeft >= 3 && footRight >= 3;
    }

    private static boolean period(RawNumeralComponents.Component dot, RawNumeralComponents.Component digit, float gap) {
        int distance = dot.left - digit.right;
        int w = dot.right - dot.left + 1, h = dot.bottom - dot.top + 1;
        return distance > 0 && distance <= .68f * gap && h >= .16f * gap && w >= .16f * gap
                && w <= .49f * gap && h <= .49f * gap && Math.abs(dot.bottom - digit.bottom) <= .23f * gap;
    }

    private static boolean hasFollowingSelector(byte[] ink, int width, int height,
            List<RawNumeralComponents.Component> components, RawNumeralComponents.Component period,
            int bottom, float gap) {
        for (var part : components) {
            if (part.left <= period.right || part.left - period.right > gap
                    || part.bottom - part.top + 1 < .68f * gap) continue;
            if (part.bottom != bottom || !shaftContinues(ink, width, height, part, bottom, gap)) return true;
        }
        return false;
    }

    private static boolean shaftContinues(byte[] ink, int width, int height,
            RawNumeralComponents.Component part, int start, float gap) {
        int needed = Math.round(gap * 1.1f);
        if (part.left < 1 || part.right >= width - 1 || start + needed >= height) return false;
        for (int x = part.left; x <= part.right; x++) {
            if (!darkCenter(ink, width, x, start)) continue;
            int inkRows = 0;
            for (int y = start + 1; y <= start + needed; y++) if (darkCenter(ink, width, x, y)) inkRows++;
            if (inkRows >= .83f * needed) return true;
        }
        return false;
    }

    static float faintRoof(byte[] gray, byte[] source, int w, int h, PlayingTechniqueDetector.Staff staff,
            float left, float right, int pass, List<PlayingTechniqueDetector.Word> words) {
        float gap = staff.gap();
        int a = Math.round(left * w), b = Math.round(right * w);
        int y0 = Math.max(Math.round(gap), Math.round(staff.top() - 8 * gap));
        int y1 = Math.min(h - Math.round(gap) - 1, Math.round(staff.top() - 2.4f * gap));
        int reach = Math.round(2.75f * gap);
        if (a < reach || b + reach >= w || b - a < gap * 8 || y1 <= y0) return -1;
        int roof = -1, best = 0, stride = Math.round(gap * .35f) * w;
        for (int y = y0; y <= y1; y++) {
            int score = 0, dark = 0;
            for (int x = a + reach; x < b - reach; x++) {
                int p = y * w + x;
                int shade = gray[p] & 255;
                if (shade <= 205 && (source[p] & 255) <= 215
                        && (shade < 118 || shade + 18 < Math.min(gray[p - stride] & 255, gray[p + stride] & 255))) dark++;
                score += 255 - shade;
            }
            if (dark < .91f * (b - a - 2 * reach)) continue;
            if (roof >= 0 && y - roof > gap * .5f) return -1;
            if (score > best) { best = score; roof = y; }
        }
        if (roof < 0 || roof + Math.round(3 * gap) >= h) return -1;
        if (pass != 2 && faintHook(gray, source, w, b, roof, gap, -1) < 0) return -1;
        if (pass == 2) {
            // Do not truncate a longer second ending at the first barline.
            int tail = 0;
            for (int dx = Math.round(gap); dx < reach; dx++) {
                int p = roof * w + b + dx;
                if ((gray[p] & 255) < 205 && (source[p] & 255) < 218) tail++;
            }
            if (tail > gap) return -1;
        }
        if (pass == 0) return left;
        int x = faintHook(gray, source, w, a, roof, gap, 1);
        if (x < 0 || x + 4 * gap >= w) return -1;
        boolean read = false;
        for (var word : words) {
            float center = (word.left() + word.right()) * .5f * w;
            float y = (word.top() + word.bottom()) * .5f * h;
            if (center < x || center > x + 3 * gap || y < roof || y > roof + 2.6f * gap) continue;
            var labels = PrintedEndingBrackets.passes(word.text().strip());
            if (labels.isEmpty()) continue;
            if (labels.size() != 1 || labels.get(0) != pass) return -1;
            read = true;
        }
        if (!read && (!faintDigit(gray, w, h, x, roof, gap, pass)
                || !faintDigit(source, w, h, x, roof, gap, pass))) return -1;
        return x / (float) w;
    }

    private static int faintHook(byte[] gray, byte[] source, int w, int edge, int y, float gap, int side) {
        int best = 0, winner = -1;
        for (int x = edge - Math.round(2.6f * gap); x <= edge + Math.round(2.6f * gap); x++) {
            int down = 0;
            for (int d = 1; d <= 1.55f * gap; d++) {
                int p = (y + d) * w + x;
                if ((gray[p] & 255) < 205 && (source[p] & 255) < 218) down++;
            }
            if (down < 1.25f * gap) continue;
            int support = 0;
            for (int d = 1; d <= 2 * gap; d++) {
                int p = y * w + x + d * side;
                if ((gray[p] & 255) < 205 && (source[p] & 255) < 218) support++;
            }
            if (support < 1.75f * gap || support + down <= best) continue;
            best = support + down;
            winner = x;
        }
        return winner;
    }

    // Restrict the second numeral to its own column when its foot touches the period.
    private static boolean faintDigit(byte[] ink, int w, int h, int x, int y, float gap, int value) {
        if (value == 1) return contrastDigit(ink, w, h, x, y, gap, 1, true) != null;
        int size = Math.round(3 * gap) + 1;
        byte[] patch = new byte[size * size];
        java.util.Arrays.fill(patch, (byte) 255);
        for (int i = 0; i < size; i++)
            System.arraycopy(ink, (i + y) * w + x, patch, i * size, Math.round(1.7f * gap));
        return contrastDigit(patch, size, size, 0, 0, gap, 2, true) != null;
    }

    // The first ending closes at a system break. The following open roof
    // belongs to the new row and has its own printed selector and slope.
    static EndingPair acrossBreak(List<MeasureRegion> bars, int boundary, PlayingTechniqueDetector.Staff high,
            PlayingTechniqueDetector.Staff low, byte[] prepared, byte[] source, int w, int h) {
        int left = Math.round(bars.get(boundary - 1).left() * w), right = Math.round(bars.get(boundary - 1).right() * w);
        var first = closedHook(prepared, source, w, h, high, left, right);
        return first == null ? null : nextEnding(bars, boundary, low, prepared, source, w, h, first.x());
    }

    static EndingPair projectedBreak(List<MeasureRegion> bars, int boundary, PlayingTechniqueDetector.Staff high,
            PlayingTechniqueDetector.Staff low, byte[] prepared, byte[] source, int w, int h,
            byte[] flat, byte[] originalFlat, int rows, int edge) {
        int left = Math.round(bars.get(boundary - 1).left() * w);
        var first = closedHook(flat, originalFlat, w, rows, high, left, edge);
        return first == null ? null : nextEnding(bars, boundary, low, prepared, source, w, h, first.x());
    }

    private static Hook closedHook(byte[] prepared, byte[] source, int w, int h, PlayingTechniqueDetector.Staff high,
            int left, int right) {
        float gap = high.gap();
        if (right - left < 8 * gap) return null;
        var first = acrossHook(prepared, w, h, high, left);
        var original = acrossHook(source, w, h, high, left);
        if (first == null || original == null || !near(first, original, gap)
                || !pairedDigit(first, original, prepared, source, w, h, gap, 1)) return null;
        var close = hook(prepared, w, h, high, right, -1, first);
        var closeRaw = hook(source, w, h, high, right, -1, original);
        // Whitening can leave the tip of a sloping roof slightly below the
        // normal clearance. Require the entire new corner at the same pixels
        // in both exposures and keep the original proof on the source.
        if (close == null && closeRaw != null) {
            close = hook(prepared, w, h, high, right, -1, first, 1.55f);
            if (close == null || Math.abs(close.x() - closeRaw.x()) > gap * .3f
                    || Math.abs(close.roofY() - closeRaw.roofY()) > gap * .45f
                    || hookStrength(source, w, close.x(), close.roofY(), -1,
                            Math.round(2.9f * gap), Math.round(1.55f * gap)) < 0) return null;
            closeRaw = close;
        } else if (close == null && closeRaw == null) {
            // A low roof must still have two matching hooks and complete
            // ink on each plane. Use the opening corner's clearance.
            close = hook(prepared, w, h, high, right, -1, first, 1.55f);
            closeRaw = hook(source, w, h, high, right, -1, original, 1.55f);
        }
        if (close == null || closeRaw == null || !near(close, closeRaw, gap)
                || !roof(prepared, w, h, first, close, gap) || !roof(source, w, h, original, closeRaw, gap)) return null;
        return first;
    }

    private static EndingPair nextEnding(List<MeasureRegion> bars, int boundary, PlayingTechniqueDetector.Staff low,
            byte[] prepared, byte[] source, int w, int h, int firstX) {
        int start = Math.round(bars.get(boundary).left() * w);
        var next = acrossHook(prepared, w, h, low, start);
        var nextRaw = acrossHook(source, w, h, low, start);
        if (next == null || nextRaw == null || !near(next, nextRaw, low.gap())
                || !pairedDigit(next, nextRaw, prepared, source, w, h, low.gap(), 2)) return null;
        int end = -1;
        for (int i = boundary; i < bars.size(); i++) {
            var bar = bars.get(i);
            float mid = (low.top() + low.bottom()) / (2 * h);
            if (mid < bar.top() || mid > bar.bottom()) break;
            int edge = Math.round(bar.right() * w);
            if (!openTail(prepared, w, h, next, edge, low.gap())
                    || !openTail(source, w, h, nextRaw, edge, low.gap())) continue;
            if (end >= 0) return null;
            end = i + 1;
        }
        if (end < 0) return null;
        return new EndingPair(
                new PrintedEndingBrackets.Mark(boundary - 1, boundary, List.of(1), "1", firstX / (float) w, 0, 1),
                new PrintedEndingBrackets.Mark(boundary, end, List.of(2), "2", next.x() / (float) w, 0, 1, true, false));
    }

    private static Hook acrossHook(byte[] ink, int width, int height, PlayingTechniqueDetector.Staff staff, int x) {
        return hook(ink, width, height, staff, x, 1, null, 1.55f);
    }

    private static boolean pairedDigit(Hook first, Hook second, byte[] prepared, byte[] source,
            int w, int h, float gap, int value) {
        var a = contrastDigit(prepared, w, h, first.x(), first.roofY(), gap, value, true);
        var b = contrastDigit(source, w, h, second.x(), second.roofY(), gap, value, true);
        return a != null && b != null && Math.abs(a.left() - b.left()) <= .24f * gap
                && Math.abs(a.top() - b.top()) <= .24f * gap;
    }

    private static boolean openTail(byte[] ink, int w, int h, Hook start, int edge, float gap) {
        int width = edge - start.x(), arm = Math.round(gap);
        if (width < 6 * gap || edge + 2 * arm >= w) return false;
        int extent = Math.round(.035f * width);
        for (int y = start.roofY() - extent; y <= start.roofY() + extent; y++) {
            if (y < 4 || y + 2 * gap >= h || !nearRoofInk(ink, w, edge - arm, y)
                    || !roof(ink, w, h, start, new Hook(edge, y), gap)) continue;
            int stop = edge + arm;
            while (stop > edge - arm && !nearRoofInk(ink, w, stop, y)) stop--;
            if (stop <= edge - arm || stop >= edge + arm) continue;
            int below = 0;
            for (int d = 3; d < gap; d++) if (darkCenter(ink, w, stop, y + d)) below++;
            if (below < gap * .35f) return true;
        }
        return false;
    }

    // With adjoining brackets the first hook and the shared upright can
    // be almost a line of music apart. Restrict the search to the local
    // staff so the opposite edge cannot snap to an earlier row.
    static EndingPair inlinePair(List<MeasureRegion> bars, int boundary, int end,
            PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int w, int h) {
        return inlinePair(bars, boundary, end, staff, gray, raw, w, h, false);
    }

    static EndingPair onStrip(List<MeasureRegion> bars, int boundary, int end,
            PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int w, int h) {
        return inlinePair(bars, boundary, end, staff, gray, raw, w, h, true);
    }

    private static EndingPair inlinePair(List<MeasureRegion> bars, int boundary, int end,
            PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int w, int h, boolean strip) {
        float reach = strip ? 4.25f : 4.8f;
        float gap = staff.gap(), cy = (staff.top() + staff.bottom()) * .5f / h;
        int right = Math.round(bars.get(boundary - 1).right() * w);
        int finish = Math.round(bars.get(end - 1).right() * w);
        EndingPair result = null;
        for (int i = boundary - 1; i >= 0; i--) {
            var bar = bars.get(i);
            if (cy < bar.top() || cy > bar.bottom()) break;
            int left = Math.round(bar.left() * w);
            if (right - left < gap * 8) continue;
            var a = hook(gray, w, h, staff, left, 1, null, 1.4f, reach);
            if (a == null) continue;
            var b = hook(raw, w, h, staff, left, 1, null, 1.4f, reach);
            if (b == null || !near(a, b, gap) || !pairedDigit(a, b, gray, raw, w, h, gap, 1)) continue;
            var c = hook(gray, w, h, staff, right, -1, a, 1.4f, reach);
            var d = hook(raw, w, h, staff, right, -1, b, 1.4f, reach);
            if (c == null || d == null || !near(c, d, gap)
                    || !sharedCoveredRoof(gray, raw, w, h, a, c, b, d, gap)) continue;
            // The second numeral is inset beyond the common upright.
            int pad = Math.round(.35f * gap), lift = Math.round(.15f * gap);
            if (!pairedDigit(new Hook(c.x() + pad, c.roofY() - lift), new Hook(d.x() + pad, d.roofY() - lift),
                    gray, raw, w, h, gap, 2)) continue;
            boolean closed = end > boundary + 1;
            if (closed ? !pairedReturn(gray, raw, w, h, c, d, finish, gap, strip)
                    : !openTail(gray, w, h, c, finish, gap) || !openTail(raw, w, h, d, finish, gap)) continue;
            if (result != null) return null;
            result = new EndingPair(
                    new PrintedEndingBrackets.Mark(i, boundary, List.of(1), "1", a.x() / (float) w, 0, 1),
                    new PrintedEndingBrackets.Mark(boundary, end, List.of(2), "2", c.x() / (float) w, 0, 1, !closed, true));
        }
        return result;
    }

    // The return hook may lean. Require the connected roof and downstroke on
    // both source planes, not just a long horizontal fragment above the staff.
    private static boolean pairedReturn(byte[] gray, byte[] raw, int w, int h, Hook a, Hook b, int end, float gap, boolean strip) {
        int left = end - Math.round((strip ? 3.8f : 1.9f) * gap), right = end + Math.round(.7f * gap);
        if (left <= a.x() + 5 * gap || right + gap >= w) return false;
        int drift = Math.round((end - a.x()) * .035f);
        for (int x = left; x <= right; x++) {
            for (int y = a.roofY() - drift; y <= a.roofY() + drift; y++) {
                if (y < 3 || y + 2 * gap >= h || !darkCenter(gray, w, x, y) || !darkCenter(raw, w, x, y))
                    continue;
                for (int slope = 0; slope <= 2; slope++) {
                    int hits = 0;
                    for (int dy = 2; dy <= 1.35f * gap; dy++) {
                        int col = x + Math.round(slope * .16f * dy);
                        if (darkCenter(gray, w, col, y + dy) && darkCenter(raw, w, col, y + dy)) hits++;
                    }
                    if (hits >= .86f * gap && roof(gray, w, h, a, new Hook(x, y), gap)
                            && roof(raw, w, h, b, new Hook(x, y), gap)) return true;
                }
            }
        }
        return false;
    }
}
