// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class OpeningSignatureRuns {
    private OpeningSignatureRuns() {}

    // The two bars of a blurred sharp can each become a note mask. Join
    // them only when both crossed spines survive in both planes and the
    // pitch between the bars has one unambiguous owner in this measure.
    static SharpBars pairedSharpBars(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures) {
        var rejected = sharpCrossbarHeads(gray, w, h, heads, staffs);
        var owners = new java.util.HashSet<Component>();
        var solo = new ArrayList<Component>();
        if (sameRaster(labels, gray) && staffs.stream().anyMatch(t -> t.count == 1)) {
            CourtesyCancellation.singleStaffSharpBars(labels, gray, raw, w, h, heads, staffs, measures, rejected, solo);
        }
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray) || staffs.size() < 2)
            return new SharpBars(rejected, owners, solo);
        for (var upper : heads) {
            int width = upper.maxX() - upper.minX() + 1, height = upper.maxY() - upper.minY() + 1;
            if (width < 1.5f * height) continue;
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, upper.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 24 || width < .8f * gap || width > 1.25f * gap
                    || height > .65f * gap || upper.area() < .18f * gap * gap
                    || upper.area() > .55f * gap * gap) continue;
            for (var lower : heads) {
                float dy = lower.centerY() - upper.centerY();
                if (dy < .65f * gap || dy > 1.22f * gap || Math.abs(lower.centerX() - upper.centerX()) > .42f * gap
                        || lower.maxX() - lower.minX() + 1 > 1.2f * gap || lower.maxY() - lower.minY() + 1 > .66f * gap
                        || lower.area() < .12f * gap * gap || lower.area() > .55f * gap * gap) continue;
                int x = Math.round((Math.min(upper.minX(), lower.minX()) + Math.max(upper.maxX(), lower.maxX())) * .5f);
                int y = Math.round((upper.centerY() + lower.centerY()) * .5f);
                if (!splitSharpInk(labels, gray, raw, w, h, x, y, gap)) continue;
                int m = ScoreGeometry.containingMeasureForStaff(measures, x / (float) w, y / (float) h, staff, h);
                if (m < 0) continue;
                Component owner = null;
                for (var c : heads) {
                    float dx = c.centerX() - x;
                    if (dx < .7f * gap || dx > 2.2f * gap || Math.abs(c.centerY() - y) > .28f * gap) continue;
                    if (owner != null || dx < 1.3f * gap || c.area() < .7f * gap * gap
                            || c.centerX() > measures.get(m).right() * w) {
                        owner = null;
                        break;
                    }
                    owner = c;
                }
                if (owner == null) continue;
                if (!rejected.contains(upper)) rejected.add(upper);
                if (!rejected.contains(lower)) rejected.add(lower);
                owners.add(owner);
                break;
            }
        }
        return new SharpBars(rejected, owners, solo);
    }

    static boolean splitSharpInk(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h
                || !BassClefHeaders.sharpBarInk(labels, gray, raw, w, x, y, gap)) return false;
        // Both ends must clear the surrounding ink. A real stem may
        // cross the bars but continues beyond the accidental.
        int radius = Math.round(.55f * gap);
        for (int sign = -1; sign <= 1; sign += 2) {
            boolean clear = false;
            for (int v = Math.round(1.48f * gap); v < 1.9f * gap; v++) {
                int p = (y + sign * v) * w + x, dx = -radius;
                while (dx <= radius && (gray[p + dx] & 255) > 155 && (raw[p + dx] & 255) > 155) dx++;
                if (dx > radius) {
                    clear = true;
                    break;
                }
            }
            if (!clear) return false;
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            boolean spine = false;
            for (int dx = Math.round(.20f * gap); dx <= .40f * gap; dx++) {
                int hits = 0, marked = 0, reach = Math.round(1.24f * gap);
                for (int v = -reach; v <= reach; v++) {
                    int p = (y + v) * w + x + sign * dx;
                    if (Math.max(gray[p] & 255, raw[p] & 255) >= 161) continue;
                    hits++;
                    if (Math.abs(v) > gap * .75f && labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) marked++;
                }
                if (hits >= 2 * reach && marked >= .26f * gap) {
                    spine = true;
                    break;
                }
            }
            if (!spine) return false;
        }
        return true;
    }

    private static List<Component> sharpCrossbarHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        var rejected = new ArrayList<Component>();
        var centers = new HashMap<Component, Float>();
        for (Component head : heads) {
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .65f
                    || head.area() < gap * gap * .1f
                    || head.maxX() - head.minX() + 1 > gap
                    || head.maxY() - head.minY() + 1 > gap * .85f) continue;
            float center =
                    EnsembleKeySignatures.printedSignatureSharpCenter(
                            gray,
                            width,
                            height,
                            new AccidentalCandidate(head, OmrMeasurePostProcessor.SYMBOL),
                            gap);
            if (Float.isFinite(center) && Math.abs(center - head.centerX()) < gap * .4f)
                centers.put(head, center);
        }
        for (var entry : centers.entrySet()) {
            Component head = entry.getKey();
            float gap = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY()).gap;
            for (var other : centers.entrySet()) {
                Component pair = other.getKey();
                float dy = Math.abs(pair.centerY() - head.centerY());
                if (pair == head
                        || dy < gap * .5f
                        || dy > gap * 1.5f
                        || Math.abs(pair.centerX() - head.centerX()) > gap * .4f
                        || Math.abs(entry.getValue() - other.getValue()) > gap * .3f) continue;
                rejected.add(head);
                break;
            }
        }
        return rejected;
    }

    static List<SignatureGlyph> printedHeaderSymbols(
            byte[] gray, int width, int height, float from, float to, Staff staff) {
        var result =
                new ArrayList<SignatureGlyph>(
                        printedHeaderSymbols(gray, width, height, from, to, staff, false));
        for (var glyph : printedHeaderSymbols(gray, width, height, from, to, staff, true))
            if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && result.stream().noneMatch(g -> Math.abs(g.x() - glyph.x()) < staff.gap * .45f))
                result.add(glyph);
        for (var glyph : printedHeaderSymbols(gray, width, height, from, to, staff, false, true))
            if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && result.stream().noneMatch(g -> Math.abs(g.x() - glyph.x()) < staff.gap * .45f))
                result.add(glyph);
        return result;
    }

    private static List<SignatureGlyph> printedHeaderSymbols(
            byte[] gray, int width, int height, float from, float to, Staff staff, boolean wide) {
        return printedHeaderSymbols(gray, width, height, from, to, staff, wide, false);
    }

    private static List<SignatureGlyph> printedHeaderSymbols(
            byte[] gray,
            int width,
            int height,
            float from,
            float to,
            Staff staff,
            boolean wide,
            boolean separateRules) {
        if (gray == null) return List.of();
        int left = Math.max(0, Math.round(from)), right = Math.min(width - 1, Math.round(to));
        Staff firstFrame = headerPrintedFrame(staff, left);
        Staff lastFrame = headerPrintedFrame(staff, right);
        int
                top =
                        Math.max(
                                0,
                                Math.round(
                                        Math.min(
                                                firstFrame.top - firstFrame.gap * 2.5f,
                                                lastFrame.top - lastFrame.gap * 2.5f))),
                bottom =
                        Math.min(
                                height - 1,
                                Math.round(
                                        Math.max(
                                                firstFrame.bottom + firstFrame.gap * 2.5f,
                                                lastFrame.bottom + lastFrame.gap * 2.5f)));
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 1 || h < 1) return List.of();
        byte[] mask = new byte[w * h];
        byte[] connected = separateRules ? new byte[w * h] : null;
        byte[] crossbars = separateRules ? new byte[w * h] : null;
        int inkLimit = ShadedInkWindow.limit(gray, width, height, left, top, right, bottom, 205);
        int probe = Math.max(2, Math.round(staff.gap * (wide ? .42f : .25f)));
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) > inkLimit) continue;
                boolean rule = false;
                float localBottom = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
                float localGap = staff.pitchGap;
                if (staff.pitchTrack != null) {
                    float[] phase = staff.pitchTrack.at(x);
                    localBottom = phase[0];
                    localGap = phase[1];
                }
                for (int i = 0; i < 5; i++)
                    if (Math.abs(y - localBottom + (4 - i) * localGap)
                            < localGap * (separateRules ? .12f : wide ? .35f : .16f)) rule = true;
                if (separateRules) {
                    boolean originalRule = false;
                    for (int i = 0; i < 5; i++)
                        if (Math.abs(y - localBottom + (4 - i) * localGap) < localGap * .16f)
                            originalRule = true;
                    if (!originalRule
                            || y >= probe
                                    && y + probe < height
                                    && (gray[(y - probe) * width + x] & 255) <= inkLimit
                                    && (gray[(y + probe) * width + x] & 255) <= inkLimit)
                        connected[(y - top) * w + x - left] = OmrMeasurePostProcessor.SYMBOL;
                }
                if (rule && separateRules) {
                    mask[(y - top) * w + x - left] = OmrMeasurePostProcessor.STAFF;
                    continue;
                }
                if (rule
                        && (y < probe
                                || y + probe >= height
                                || (gray[(y - probe) * width + x] & 255) > inkLimit
                                || (gray[(y + probe) * width + x] & 255) > inkLimit)) continue;
                mask[(y - top) * w + x - left] =
                        separateRules
                                ? OmrMeasurePostProcessor.CLEF_OR_KEY
                                : OmrMeasurePostProcessor.SYMBOL;
                if (separateRules && (gray[y * width + x] & 255) <= Math.round(inkLimit * .8f))
                    crossbars[(y - top) * w + x - left] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        var rawGlyphs = new ArrayList<AccidentalCandidate>();
        if (separateRules) {
            // Keep the connected printed body as the boundary; its two spine and
            // two crossbar proof is read with only physical staff stripes suppressed.
            for (var seed : ComponentExtraction.findComponents(connected, w, h, OmrMeasurePostProcessor.SYMBOL)) {
                Component body = headerMaskedBody(mask, w, h, seed, 0);
                if (body != null)
                    rawGlyphs.add(
                            new AccidentalCandidate(body, OmrMeasurePostProcessor.CLEF_OR_KEY));
                Component continued = headerMaskedBody(mask, w, h, seed, staff.gap);
                if (continued != null
                        && (body == null
                                || continued.minY() != body.minY()
                                || continued.maxY() != body.maxY()))
                    rawGlyphs.add(
                            new AccidentalCandidate(
                                    continued, OmrMeasurePostProcessor.CLEF_OR_KEY));
            }
        } else
            for (var c : ComponentExtraction.findComponents(mask, w, h, OmrMeasurePostProcessor.SYMBOL))
                rawGlyphs.add(new AccidentalCandidate(c, OmrMeasurePostProcessor.SYMBOL));
        var result = new ArrayList<SignatureGlyph>();
        for (var candidate : rawGlyphs) {
            Component c = candidate.component();
            if (c.maxX() - c.minX() > staff.gap * 1.65f
                    || c.maxY() - c.minY() > staff.gap * 3.65f
                    || c.area() < staff.gap * staff.gap * .25f) continue;
            float sharpPitch =
                    separateRules
                            ? AccidentalPitchCenters.sharpPitchCenter(mask, w, h, candidate, staff.gap, crossbars)
                            : AccidentalPitchCenters.sharpPitchCenter(mask, w, h, candidate, staff.gap);
            if (separateRules
                    && Float.isFinite(sharpPitch)
                    && result.stream()
                            .anyMatch(g -> Math.abs(g.x() - left - c.centerX()) < staff.gap * .45f))
                continue;
            if (Float.isFinite(sharpPitch))
                result.add(
                        new SignatureGlyph(
                                left + c.centerX(),
                                ScoreNoteEvent.ACCIDENTAL_SHARP,
                                top + sharpPitch,
                                new Component(
                                        c.area(),
                                        left + c.minX(),
                                        left + c.maxX(),
                                        top + c.minY(),
                                        top + c.maxY(),
                                        left + c.centerX(),
                                        top + c.centerY())));
            else if (!separateRules
                    && PrintedFlatGlyph.matches(
                            gray,
                            width,
                            height,
                            left + c.minX(),
                            top + c.minY(),
                            left + c.maxX(),
                            top + c.maxY(),
                            staff.gap))
                result.add(
                        new SignatureGlyph(
                                left + c.centerX(),
                                ScoreNoteEvent.ACCIDENTAL_FLAT,
                                top + AccidentalPitchCenters.flatPitchCenter(mask, w, candidate, staff.gap),
                                new Component(
                                        c.area(),
                                        left + c.minX(),
                                        left + c.maxX(),
                                        top + c.minY(),
                                        top + c.maxY(),
                                        left + c.centerX(),
                                        top + c.centerY())));
        }
        return result;
    }

    private static Component headerMaskedBody(
            byte[] mask, int width, int height, Component seed, float gap) {
        int padding = Math.max(0, Math.round(gap * .45f));
        int minY = seed.minY(), maxY = seed.maxY();
        // Rule removal can disconnect a shaft tip. Permit a short vertical
        // continuation only across a physical staff stripe in the same columns.
        for (int direction : new int[] {-1, 1}) {
            int edge = direction < 0 ? seed.minY() : seed.maxY();
            boolean crossedRule = false;
            for (int step = 0; step <= padding; step++) {
                int y = edge + direction * step;
                if (y < 0 || y >= height) break;
                int rule = 0;
                for (int x = seed.minX(); x <= seed.maxX(); x++)
                    if (mask[y * width + x] == OmrMeasurePostProcessor.STAFF) rule++;
                if (rule >= (seed.maxX() - seed.minX() + 1) * .60f) crossedRule = true;
            }
            if (crossedRule) {
                if (direction < 0) minY = Math.max(0, edge - padding);
                else maxY = Math.min(height - 1, edge + padding);
            }
        }
        int area = 0, left = width, right = -1, top = Integer.MAX_VALUE, bottom = -1;
        long sx = 0, sy = 0;
        for (int y = minY; y <= maxY; y++)
            for (int x = seed.minX(); x <= seed.maxX(); x++)
                if (mask[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    area++;
                    sx += x;
                    sy += y;
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
        return area == 0
                ? null
                : new Component(
                        area, left, right, top, bottom, sx / (float) area, sy / (float) area);
    }

    static Component fragmentedHeaderClef(
            List<AccidentalCandidate> candidates,
            byte[] gray,
            int width,
            int height,
            Staff staff,
            float boundary) {
        Component best = null;
        for (var lower : candidates) {
            Component b = lower.component();
            Staff printed = headerPrintedFrame(staff, b.centerX());
            float g = printed.gap;
            if (b.maxX() >= boundary
                    || b.maxX() < boundary - g * 16
                    || b.maxY() < printed.bottom + g * .5f
                    || b.minY() < printed.top - g * .1f
                    || b.maxY() - b.minY() < g * 2.5f
                    || b.maxY() - b.minY() > g * 6f) continue;
            for (var upper : candidates) {
                Component a = upper.component();
                if (a == b
                        || a.minY() >= printed.top - g * .35f
                        || a.maxY() < printed.top + g * .8f
                        || a.maxY() > printed.bottom
                        || a.maxX() < b.minX()
                        || a.minX() > b.maxX()
                        || Math.abs(a.centerX() - b.centerX()) > g * 1.2f) continue;
                int x0 = Math.min(a.minX(), b.minX()),
                        x1 = Math.max(a.maxX(), b.maxX()),
                        y0 = Math.min(a.minY(), b.minY()),
                        y1 = Math.max(a.maxY(), b.maxY());
                if (x1 - x0 < g * 1.6f
                        || x1 - x0 > g * 3.8f
                        || y1 - y0 < g * 6f
                        || y1 - y0 > g * 9f
                        || a.area() + b.area() < g * g * 3.5f) continue;
                int rules = 0, sampleX = Math.min(width - 1, Math.round(x1 + g));
                Staff rulesFrame = headerPrintedFrame(staff, sampleX);
                if (gray != null)
                    for (int line = 0; line < 5; line++) {
                        int cy = Math.round(rulesFrame.top + line * rulesFrame.gap);
                        boolean ink = false;
                        for (int yy = Math.max(0, Math.round(cy - g * .3f));
                                yy <= Math.min(height - 1, Math.round(cy + g * .3f));
                                yy++) if ((gray[yy * width + sampleX] & 255) <= 205) ink = true;
                        if (ink) rules++;
                    }
                if (rules < 3) continue;
                int area = a.area() + b.area();
                Component c =
                        new Component(
                                area,
                                x0,
                                x1,
                                y0,
                                y1,
                                (a.centerX() * a.area() + b.centerX() * b.area()) / area,
                                (a.centerY() * a.area() + b.centerY() * b.area()) / area);
                if (best == null || c.area() > best.area()) best = c;
            }
        }
        return best;
    }

    /** A separately labelled treble waist can join its upper loop to its lower curl. */
    static Component openingTrebleWithSplitWaist(
            List<AccidentalCandidate> candidates, byte[] gray, int width, int height,
            Staff staff, float boundary, Component rival) {
        if (gray == null) return null;
        var near = candidates.stream()
                .filter(c -> c.component().minX() >= boundary - staff.gap * 16
                        && c.component().maxX() < rival.minX() - staff.gap * .5f
                        && c.component().maxY() >= staff.top - staff.gap
                        && c.component().minY() <= staff.bottom + staff.gap)
                .toList();
        Component best = null;
        for (var candidate : near) {
            if (candidate.label() != OmrMeasurePostProcessor.SYMBOL) continue;
            var waist = candidate.component();
            Staff printed = headerPrintedFrame(staff, waist.centerX());
            float g = printed.gap;
            int w = waist.maxX() - waist.minX() + 1;
            if (g < 10 || g > 26 || w < g * 2f || w > g * 3.8f
                    || waist.minY() < printed.top + g * .35f || waist.minY() > printed.top + g * 1.8f
                    || waist.maxY() < printed.bottom - g * .40f || waist.maxY() > printed.bottom + g * .22f
                    || waist.area() < g * g * 1.7f) continue;
            for (var high : near) {
                if (high == candidate) continue;
                var upper = high.component();
                if (upper.minX() < waist.minX() || upper.maxX() > waist.maxX()
                        || upper.minY() > printed.top - g * .75f
                        || upper.maxY() < printed.top + g * .30f
                        || upper.maxY() > printed.top + g * .90f
                        || waist.minY() - upper.maxY() < 0 || waist.minY() - upper.maxY() > g * .6f
                        || upper.area() < g * g * 1.05f
                        || OctaveClefDigit.holes(gray, width, upper.minX(), upper.minY(),
                                upper.maxX() - upper.minX() + 1, upper.maxY() - upper.minY() + 1) < 1)
                    continue;
                for (var low : near) {
                    if (low.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    var lower = low.component();
                    if (lower.minX() < waist.minX() || lower.maxX() > waist.maxX()
                            || lower.minY() < printed.bottom - g * 1.8f
                            || lower.minY() > waist.maxY() - g * .5f
                            || lower.maxY() < printed.bottom + g * 1.25f
                            || lower.maxY() > printed.bottom + g * 2.25f
                            || lower.area() < g * g * 1.8f) continue;
                    int area = upper.area() + waist.area() + lower.area();
                    var clef = new Component(area, waist.minX(), waist.maxX(), upper.minY(), lower.maxY(),
                            (upper.centerX() * upper.area() + waist.centerX() * waist.area()
                                    + lower.centerX() * lower.area()) / area,
                            (upper.centerY() * upper.area() + waist.centerY() * waist.area()
                                    + lower.centerY() * lower.area()) / area);
                    if (!EnsembleKeySignatures.completeHeaderTreble(clef, staff) || best != null && best.area() >= clef.area())
                        continue;
                    var ink = RawNumeralComponents.captureLongWindow(gray, width, height,
                            clef.minX(), clef.minY(), clef.maxX(), clef.maxY(), 165);
                    if (ink.components().stream().anyMatch(body -> body.top <= upper.minY() + 2
                            && body.bottom >= lower.maxY() - 2 && body.size() >= clef.area() * .8f))
                        best = clef;
                }
            }
        }
        return best;
    }

    /**
     * Prefer a complete treble over a later joined accidental cluster, while retaining the existing
     * damaged-clef fallback when no complete glyph survives.
     */
    static boolean completeHeaderClef(Component glyph, Staff staff) {
        Staff printed = headerPrintedFrame(staff, glyph.centerX());
        return glyph.minY() < printed.top - printed.gap * .35f
                && glyph.maxY() > printed.bottom + printed.gap * .20f;
    }

    /** Staff lines can split a C clef between the central notch and its upper bowl. */
    static Component splitOpeningAlto(List<AccidentalCandidate> pieces,
            byte[] source, byte[] gray, int width, int height, Staff staff, float edge) {
        if (source == null || source == gray || !sameRaster(gray, source)) return null;
        float gap = staff.gap;
        for (var upper : pieces) {
            var a = upper.component();
            if (upper.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || a.maxX() >= edge || a.minX() < edge - 16 * gap
                    || Math.abs(a.minY() - staff.top) > gap * .5f
                    || a.maxY() - a.minY() < gap * 1.3f || a.maxY() - a.minY() > gap * 2.3f
                    || a.maxX() - a.minX() < gap * .55f || a.maxX() - a.minX() > gap * 1.15f) continue;
            for (var middle : pieces) {
                var b = middle.component();
                if (middle.label() != upper.label() || b.maxX() >= a.minX() || b.maxX() < a.minX() - gap * .35f
                        || b.minY() < a.minY() + gap * .5f || b.minY() >= a.maxY()
                        || b.maxY() - a.minY() < gap * 2.6f || b.maxY() - a.minY() > gap * 3.7f
                        || b.maxX() - b.minX() < gap * .5f || b.maxX() - b.minX() > gap * 1.15f) continue;
                var rules = PrintedDirectionStaff.printedRules(
                        source, width, height, a.maxX() + gap * 1.2f, staff.bottom, gap);
                if (rules != null && PrintedCClef.splitAlto(source, gray, width, height,
                        b.minX(), a.maxX(), a.minY(), b.maxY(), rules[0], rules[1]))
                    return new Component(a.area() + b.area(), b.minX(), a.maxX(), a.minY(), b.maxY(),
                            (b.minX() + a.maxX()) * .5f, (a.minY() + b.maxY()) * .5f);
            }
        }
        return null;
    }

    static boolean pairedHeaderFlatShape(byte[] source,byte[] prepared,int width,int height,
            Component glyph,float gap) {
        int wiggle=Math.max(1,Math.round(gap*.13f));
        int witnessed=0;
        for(int dl=-wiggle;dl<=wiggle;dl++) for(int dr=-wiggle;dr<=wiggle;dr++)
            for(int dt=-wiggle;dt<=wiggle;dt++) for(int db=-wiggle;db<=wiggle;db++) {
                if(Math.abs(dl)+Math.abs(dr)+Math.abs(dt)+Math.abs(db)>wiggle*2)continue;
                int l=glyph.minX()+dl,r=glyph.maxX()+dr,t=glyph.minY()+dt,b=glyph.maxY()+db;
                if(PrintedFlatGlyph.matches(source,width,height,l,t,r,b,gap)
                        && PrintedFlatGlyph.matches(prepared,width,height,l,t,r,b,gap)
                        && ++witnessed>=2) return true;
            }
        return false;
    }

    /**
     * A C clef or displaced F clef may leave the complete key before the first bar.
     * Require both printed clef shapes and a complete, pitch-ordered run before the bar.
     */
    static List<AccidentalCandidate> openingHeaderFlats(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, List<Component> heads, Staff staff, float edge) {
        if (gray == null || source == null || gray.length != source.length) return List.of();
        var header = candidates.stream()
                .filter(candidate -> {
                    Component glyph = candidate.component();
                    return candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                            && glyph.maxX() < edge && glyph.minX() > edge - staff.gap * 16
                            && glyph.centerY() > staff.top - staff.gap
                            && glyph.centerY() < staff.bottom + staff.gap
                            && glyph.maxY() - glyph.minY() > staff.gap * 1.5f;
                })
                .sorted(Comparator.comparingInt(candidate -> candidate.component().minX()))
                .toList();
        if (header.size() < 3) return List.of();
        var split = splitOpeningAlto(header, source, gray, width, height, staff, edge);
        if (split != null) {
            header = new ArrayList<>(header);
            header.add(0, new AccidentalCandidate(split, OmrMeasurePostProcessor.CLEF_OR_KEY));
        }
        for (var candidate : header) {
            Component clef = candidate.component();
            Staff frame = headerPrintedFrame(staff, clef.centerX());
            if (clef.maxX() - clef.minX() < frame.gap * 1.15f
                    || clef.maxY() - clef.minY() < frame.gap * 2.6f
                    || clef.maxY() - clef.minY() > frame.gap * 4.8f) continue;
            float[] rules = PrintedDirectionStaff.printedRules(
                    source, width, height, clef.maxX() + frame.gap * 1.2f, frame.bottom, frame.gap);
            if (rules == null) continue;
            int headerClef = clef == split ? ScoreNoteEvent.CLEF_ALTO
                    : PrintedCClef.detect(source, width, height, clef.minX(), clef.maxX(),
                    clef.minY(), clef.maxY(), rules[0], rules[1]);
            if (clef != split && headerClef != ScoreNoteEvent.CLEF_UNKNOWN
                    && headerClef != PrintedCClef.detect(gray, width, height, clef.minX(), clef.maxX(),
                            clef.minY(), clef.maxY(), rules[0], rules[1])) continue;
            if (headerClef == ScoreNoteEvent.CLEF_UNKNOWN)
                headerClef = PrintedCClef.detectShadedOpening(source, gray, width, height,
                        clef.minX(), clef.maxX(), clef.minY(), clef.maxY(), rules[0], rules[1]);
            if (headerClef == ScoreNoteEvent.CLEF_UNKNOWN) {
                // A shifted bass clef may leave all its flats before the playable edge.
                float shift = Math.abs(staff.bottom - rules[0]);
                if (shift < rules[1] * .25f || shift > rules[1] * 1.2f) continue;
                var printed = new Staff(rules[0] - 4 * rules[1], rules[0], rules[1]);
                if (!BassClefHeaders.rawBassClef(clef, gray, width, height, printed, true)) continue;
                int ink = ShadedInkWindow.limit(source, width, height, clef.minX(),
                        Math.round(printed.top), Math.round(clef.maxX() + printed.gap * 1.6f),
                        Math.round(printed.bottom), 165);
                // A resampled dot may touch the bass bowl at the paper threshold.
                // The darker source core must still prove both dots and the tail.
                if (!BassClefHeaders.rawBassClef(clef, source, width, height, printed, true, ink)
                        && (ink <= 130 || !BassClefHeaders.rawBassClef(clef, source, width, height, printed, true, 130)))
                    continue;
                headerClef = ScoreNoteEvent.CLEF_BASS;
            }
            var flats = new ArrayList<AccidentalCandidate>();
            int end = clef.maxX();
            for (var flat : header) {
                Component glyph = flat.component();
                if (glyph.minX() <= clef.maxX()) continue;
                // Component limits are inclusive. Count only the blank columns.
                if (glyph.minX() <= end || glyph.minX() - end - 1 > rules[1] * 1.5f
                        || flats.size() >= 7) return List.of();
                // A missing label between the flat spine and its bowl leaves two pieces.
                // Reunite them only before the next sign and verify the complete ink below.
                if (clef == split && glyph.maxX() - glyph.minX() < rules[1] * .35f) {
                    for (var piece : candidates) {
                        var bowl = piece.component();
                        if (piece.label() != flat.label() || bowl.minX() <= glyph.maxX()
                                || bowl.minX() > glyph.maxX() + rules[1] * .25f
                                || bowl.maxX() - glyph.minX() > rules[1] || bowl.maxX() >= edge
                                || bowl.minY() < glyph.centerY() || bowl.maxY() > glyph.maxY()
                                || bowl.maxY() - bowl.minY() < rules[1] * .5f) continue;
                        glyph = new Component(glyph.area() + bowl.area(), glyph.minX(), bowl.maxX(),
                                glyph.minY(), glyph.maxY(), (glyph.minX() + bowl.maxX()) * .5f, glyph.centerY());
                        flat = new AccidentalCandidate(glyph, flat.label());
                        break;
                    }
                }
                float[] local = PrintedDirectionStaff.printedRules(
                        source, width, height, glyph.centerX(), rules[0], rules[1]);
                if (local == null
                        || (!PrintedFlatGlyph.matches(source, width, height, glyph.minX(), glyph.minY(),
                                glyph.maxX(), glyph.maxY(), local[1])
                            && (clef != split || !PrintedFlatGlyph.headerCore(source, width, height,
                                    glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), local[1])))
                        || !PrintedFlatGlyph.matches(gray, width, height, glyph.minX(), glyph.minY(),
                                glyph.maxX(), glyph.maxY(), local[1])) return List.of();
                float center = AccidentalPitchCenters.flatPitchCenter(labels, width, flat, local[1]);
                float position = (local[0] - center) * 2 / local[1];
                int step = Math.round(position);
                if (Math.abs(position - step) > .45f
                        || Math.floorMod(headerClef + step, 7) != (6 + flats.size() * 3) % 7)
                    return List.of();
                flats.add(flat);
                end = glyph.maxX();
            }
            if (flats.size() < 2) return List.of();
            int headerEnd = end;
            if (heads.stream().anyMatch(head -> head.centerX() > clef.maxX()
                    && head.centerX() < headerEnd && head.centerY() > staff.top - staff.gap
                    && head.centerY() < staff.bottom + staff.gap)) return List.of();
            return List.copyOf(flats);
        }
        return List.of();
    }

    /** At a curved alto header the first of three tight flats can split across the staff rules. */
    static List<AccidentalCandidate> compressedAltoThreeFlatHeader(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, List<Component> heads, Staff staff, float boundary) {
        if (!sameRaster(gray, source) || gray == source) return List.of();
        for (var candidate : candidates) {
            var clef = candidate.component();
            float gap = staff.gap;
            int clefWidth = clef.maxX() - clef.minX() + 1, clefHeight = clef.maxY() - clef.minY() + 1;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || boundary - clef.maxX() < gap * 2.65f || boundary - clef.maxX() > gap * 7.5f
                    || clefWidth < gap * 1.1f || clefWidth > gap * 2.05f
                    || clefHeight < gap * 2.6f || clefHeight > gap * 4.8f
                    || Math.abs(clef.centerY() - (staff.top + staff.bottom) * .5f) > gap) continue;
            float[] rules = PrintedDirectionStaff.printedRules(
                    source, width, height, clef.maxX() + gap * 1.3f, staff.bottom, gap);
            if (rules == null || PrintedCClef.detectShadedOpening(source, gray, width, height, clef.minX(),
                    clef.maxX(), clef.minY(), clef.maxY(), rules[0], rules[1]) != ScoreNoteEvent.CLEF_ALTO) continue;
            var optical = new Staff(rules[0] - 4 * rules[1], rules[0], rules[1]);
            gap = optical.gap;
            float left = clef.maxX() + 1, right = Math.min(boundary, clef.maxX() + gap * 3.25f);
            if (right >= width || heads.stream().anyMatch(h -> h.centerX() > left && h.centerX() <= right + optical.gap
                    && h.centerY() >= optical.top - optical.gap && h.centerY() <= optical.bottom + optical.gap))
                continue;
            var printed = printedHeaderSymbols(source, width, height, left, right, optical, false);
            var prepared = printedHeaderSymbols(gray, width, height, left, right, optical, false);
            if (printed.size() != 2 || prepared.size() != 2
                    || SignatureCancellationInk.countHeaderFlatSpines(labels, source, width, height, left, right, optical, false, true) != 3
                    || SignatureCancellationInk.countHeaderFlatSpines(labels, gray, width, height, left, right, optical, false, true) != 3)
                continue;
            float[] steps = {6, 2};
            boolean agrees = true;
            for (int i = 0; i < steps.length; i++) {
                var raw = printed.get(i);
                var clean = prepared.get(i);
                float y = optical.bottom - steps[i] * gap * .5f;
                if (raw.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT || clean.accidental() != raw.accidental()
                        || Math.abs(raw.x() - clean.x()) > gap * .16f || Math.abs(raw.pitchY() - clean.pitchY()) > gap * .19f
                        || Math.abs(raw.pitchY() - y) > gap * .30f || raw.printedBody() == null)
                    agrees = false;
            }
            if (!agrees) continue;
            var middle = printed.get(0);
            var last = printed.get(1);
            float spacing = last.x() - middle.x();
            if (middle.x() - left < gap * 1.30f || middle.x() - left > gap * 1.85f
                    || spacing < gap * .61f || spacing > gap * .98f) continue;
            var first = fragmentedAltoBFlat(gray, source, width, height,
                    middle.x() - spacing, optical.bottom - 1.5f * gap, middle.printedBody().minX(), gap);
            if (first == null) continue;
            var result = new ArrayList<AccidentalCandidate>(3);
            for (Component glyph : List.of(first, middle.printedBody(), last.printedBody())) {
                int padX = Math.round(gap * .33f), padY = Math.round(gap * .17f);
                var bounds = new Component(glyph.area(), glyph.minX() - padX, glyph.maxX() + padX,
                        glyph.minY() - padY, glyph.maxY() + padY, glyph.centerX(), glyph.centerY());
                result.add(new AccidentalCandidate(bounds, OmrMeasurePostProcessor.CLEF_OR_KEY));
            }
            return result;
        }
        return List.of();
    }

    private static Component fragmentedAltoBFlat(
            byte[] gray, byte[] source, int width, int height, float x, float y, int nextLeft, float gap) {
        int[] lefts = {Math.round(x - .40f * gap), Math.round(x - .48f * gap)};
        int right = Math.min(nextLeft - 2, Math.round(x + gap * .46f));
        int top = Math.round(y - gap * 1.55f), bottom = Math.round(y + gap * .69f);
        if (lefts[1] < 0 || top < 0 || right >= width || bottom >= height) return null;
        for (int left : lefts)
            for (int bottomDelta = -1; bottomDelta <= 1 && bottom + bottomDelta < height; bottomDelta++)
                for (int rightDelta = 0; rightDelta <= 3; rightDelta++) {
                    int lastRow = bottom + bottomDelta, lastColumn = right - rightDelta;
                    if (PrintedFlatGlyph.matches(source, width, height, left, top, lastColumn, lastRow, gap)
                            && PrintedFlatGlyph.matches(gray, width, height, left, top, lastColumn, lastRow, gap))
                        return new Component((lastColumn - left + 1) * (lastRow - top + 1), left, lastColumn,
                                top, lastRow, x, y);
                }
        return null;
    }

    /** Complete a partial opening vote, never a later key change. */
    static PairedSharpHeader.Run pairedOpeningSharps(List<Staff> staffs,
            List<AccidentalCandidate> candidates, byte[] labels, byte[] gray, int width, int height) {
        if (staffs.size() < 4) return null;
        PairedSharpHeader.Run opening = null;
        for (int i = 1; i < staffs.size(); i++) {
            Staff upper = staffs.get(i - 1), lower = staffs.get(i);
            if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1)
                continue;
            var pair = PairedSharpHeader.pair(labels, gray, width, height,
                    upper.top, upper.gap, lower.top, lower.gap);
            if (pair != null && candidates.stream().anyMatch(candidate -> {
                var body = candidate.component();
                return candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && body.maxX() < pair.start() && body.maxX() >= pair.start() - lower.gap * 2
                        && Math.abs(body.minY() - lower.top) < lower.gap
                        && BassClefHeaders.rawBassClef(body, labels, gray, width, height, lower);
            })) {
                if (opening != null) return opening;
                if (i != 1) return null;
                opening = pair;
            } else if (i == 1) return null;
        }
        return null;
    }

    /** Corroborate across separate grand staffs before using a fragmented header. */
    static Map<Staff, PairedSharpHeader.Run> repeatedTrebleSharps(
            List<Staff> staffs, byte[] labels, byte[] gray, int width, int height) {
        if (staffs.size() < 4 || gray == null || labels == null) return Map.of();
        var headers = new IdentityHashMap<Staff, PairedSharpHeader.Run>();
        int[] votes = new int[8];
        for (Staff staff : staffs) {
            if (staff.count != 2 || staff.index != 0) continue;
            var local = headerPrintedFrame(staff, width * .1f);
            var run = PairedSharpHeader.read(labels, gray, width, height, local.top, local.gap);
            if (run == null) continue;
            headers.put(staff, run);
            votes[run.fifths()]++;
        }
        headers.values().removeIf(run -> votes[run.fifths()] < 2);
        return headers;
    }

    // A shared opening pulse distinguishes flags from double beams at the
    // heads of chords. Two independent parts must print all three attacks.
    static void alignOpeningFlags(List<ScoreNoteEvent> events, java.util.Collection<List<Integer>> parts) {
        float origin = -1, step = 0;
        int witnesses = 0;
        for (var part : parts) {
            if (part.size() < 3) continue;
            var a = events.get(part.get(0));
            var b = events.get(part.get(1));
            var c = events.get(part.get(2));
            if (!straightEighth(a) || !straightEighth(b) || !straightEighth(c)) continue;
            float x = a.positionInMeasure(), delta = b.positionInMeasure() - x;
            if (x > .08f || delta < .07f || delta > .18f
                    || Math.abs(c.positionInMeasure() - x - delta * 2) > delta * .12f) continue;
            if (witnesses == 0) { origin = x; step = delta; }
            if (Math.abs(origin - x) < step * .1f && Math.abs(delta - step) < step * .1f) witnesses++;
        }
        if (witnesses < 2) return;
        for (var part : parts) {
            if (part.size() < 3) continue;
            int next = 0;
            while (next < part.size()
                    && Math.abs(events.get(part.get(next)).positionInMeasure() - origin) < step * .12f) next++;
            if (next == 0 || next > 2 || next == part.size()) continue;
            float after = events.get(part.get(next)).positionInMeasure() - origin;
            boolean acrossRest = next == 2 && after > 2.5f*step && after < 4.5f*step
                    && events.get(part.get(0)).followingRestBeats() == 1
                    && events.get(part.get(1)).followingRestBeats() == 1
                    && straightEighth(events.get(part.get(next)));
            if (!acrossRest) {
                if (Math.abs(after - step) > .12f*step) continue;
                while (next < part.size() && Math.abs(events.get(part.get(next)).positionInMeasure()
                        - origin - step) < step * .12f) next++;
                if (next == part.size() || Math.abs(events.get(part.get(next)).positionInMeasure()
                        - origin - 2*step) > step * .12f) continue;
            }
            for (int i = 0; i < next; i++) {
                int index = part.get(i);
                var note = events.get(index);
                // An eighth rest between two consecutive shared columns
                // cannot also follow a full beamed dyad on the same pulse.
                if (!acrossRest && next == 4 && i >= 2 && note.beamCount() == 1
                        && note.followingRestBeats() == .5f && !note.crossStaffBeam()
                        && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                        && (note.articulations() & NoteOrnament.GRACE) == 0)
                    events.set(index, note.withFollowingRest(0));
                if (note.beamCount() == 2 && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                        && note.kind() == ScoreNoteEvent.Kind.PITCHED && !note.crossStaffBeam()
                        && (note.articulations() & NoteOrnament.GRACE) == 0
                        && (acrossRest || note.followingRestBeats() == 0))
                    events.set(index, note.withBeamCount(1));
            }
        }
    }

    private static boolean straightEighth(ScoreNoteEvent note) {
        return note.beamCount() == 1 && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                && !note.crossStaffBeam() && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    static boolean threePrintedBeams(byte[] source, int width, int height, int x, int y, float gap, int up) {
        int radius = Math.round(gap), rows = Math.round(5 * gap);
        if (x < radius || x + radius >= width || y < rows || y + rows >= height) return false;
        int[] profile = new int[rows];
        for (int i = radius; i < rows; i++) {
            int offset = (y - up*i)*width + x;
            for (int j = -radius; j <= radius; j++) profile[i] += source[offset+j] & 255;
            profile[i] /= 2 * radius + 1;
        }
        int step = Math.round(.34f * gap), prior = 0, count = 0;
        for (int i = radius + step; i < rows-step; i++) {
            int v = profile[i];
            if (v > 95 || v >= profile[i-1]) continue;
            int last = i;
            while (last + 1 < rows && profile[last+1] == v) last++;
            if (last + 1 >= rows || v >= profile[last+1]) continue;
            i = (i + last) / 2;
            if (i + step >= rows || profile[i-step] < v+10 || profile[i+step] < v+10) continue;
            if (prior == 0 || i-prior < .5f*gap || i-prior > 1.05f*gap) count = 0;
            if (++count == 3) return true;
            prior = i;
        }
        return false;
    }

    static void resolveMixedEndings(List<DetectedNote> notes, byte[] labels, byte[] gray, byte[] raw,
            int w, int h, java.util.Set<Component> downstems) {
        if (gray == raw || gray == null || raw == null || notes.size() < 3) return;
        record Lane(int measure, int staff, int count) {}
        var rows = new HashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var e = notes.get(i).event();
            rows.computeIfAbsent(new Lane(e.measureIndex(), e.staffIndex(), e.staffCount()),
                    ignored -> new ArrayList<>()).add(i);
        }
        for (var row : rows.values()) {
            if (row.size() < 3) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).head().centerX()));
            for (int k = 0; k + 2 < row.size(); k++) {
                var a = notes.get(row.get(k));
                var b = notes.get(row.get(k + 1));
                var c = notes.get(row.get(k + 2));
                float g = b.staffGap();
                if (a.event().staffCount() >= 3 && a.event().beamCount() == 0 && a.event().unbeamedDurationBeats() == 1
                        && b.event().beamCount() == 1 && c.event().beamCount() == 1
                        && plainRailMember(a.event()) && plainRailMember(b.event()) && plainRailMember(c.event())
                        && b.head().centerX() - a.head().centerX() >= 3*g && b.head().centerX() - a.head().centerX() <= 6*g
                        && (k == 0 || a.head().centerX() - notes.get(row.get(k-1)).head().centerX() >= 2*g)
                        && EnsembleBeamThickness.returnedFlag(labels, gray, raw, w, h,
                                Math.round(a.head().centerX()), Math.round(a.head().centerY()), g)) {
                    notes.set(row.get(k), new DetectedNote(a.event().withBeamAndStem(1,-1,0), a.head(), a.staffGap()));
                    downstems.add(a.head());
                    continue;
                }
                if (a.event().beamCount() == 0 || b.event().beamCount() == 0
                        || a.event().stemDirection() != 0 && b.event().stemDirection() != 0 && c.event().stemDirection() != 0
                        || !plainRailMember(a.event()) || !plainRailMember(b.event()) || !plainRailMember(c.event())
                        || k > 0 && a.head().centerX() - notes.get(row.get(k - 1)).head().centerX() < g
                        || k + 3 < row.size() && notes.get(row.get(k + 3)).head().centerX() - c.head().centerX() < g
                        || !EnsembleBeamThickness.mixedEnding(labels, gray, raw, w, h,
                                Math.round(a.head().centerX()), Math.round(a.head().centerY()),
                                Math.round(b.head().centerX()), Math.round(b.head().centerY()),
                                Math.round(c.head().centerX()), Math.round(c.head().centerY()), g)
                           && !(c.head().area() <= .18f*g*g
                                && SplitBeamRecovery.compactEnding(a.head(),b.head(),c.head(),labels,gray,raw,w,h,g))) continue;
                for (int offset = 0; offset < 3; offset++) {
                    int index = row.get(k + offset);
                    var n = notes.get(index);
                    notes.set(index, new DetectedNote(
                            n.event().withBeamAndStem(offset == 0 ? 1 : 2, -1, 0), n.head(), n.staffGap()));
                    downstems.add(n.head());
                }
                k += 2;
            }
        }
    }

    private static boolean plainRailMember(ScoreNoteEvent event) {
        return event.kind() == ScoreNoteEvent.Kind.PITCHED && event.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && event.unbeamedDurationBeats() <= 1 && event.stemDirection() <= 0
                && !event.crossStaffBeam() && !ScoreNoteTiming.grace(event)
                && event.augmentationDots() == 0 && event.tupletDivisor() == 1;
    }
}
