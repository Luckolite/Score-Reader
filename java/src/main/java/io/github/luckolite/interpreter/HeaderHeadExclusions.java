// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.Comparator;
import java.util.List;

final class HeaderHeadExclusions {
    private HeaderHeadExclusions() {}

    static int croppedFifths(int historicFifths, List<ScoreKeyChange> initialKeys,
            SplitHeader splitHeader, List<Staff> staffs, List<DetectedNote> detected,
            byte[] gray, byte[] annotationGray, int width, int height) {
        if (historicFifths == 0 && initialKeys.isEmpty() && splitHeader.terminalFlat() != null
                && !detected.isEmpty() && staffs.get(0).pitchTrack != null) {
            Component sign = splitHeader.terminalFlat();
            var frame = EnsembleKeySignatures.headerPrintedFrame(staffs.get(0), sign.centerX());
            if (detected.stream().allMatch(n -> n.head().centerX() > sign.maxX() + 2.3f*frame.gap)
                    && detected.get(0).event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                    && completeFlatRun(gray, annotationGray, width, height, sign.centerX(), frame.bottom, frame.gap))
                historicFifths = -3;
        }
        return historicFifths;
    }

    static boolean completeFlatRun(byte[] a, byte[] b, int w, int h, float x, float bottom, float g) {
        if (!(g >= 9 && g <= 32 && x > 0 && x + 2.4f*g < w && bottom >= 5*g && bottom < h)) return false;
        // A fourth flat has a tall spine on the upper staff. Require paper
        // beyond the third sign so a longer signature cannot be truncated.
        for (int col = Math.round(x+.7f*g); col <= x+2.3f*g; col++) {
            int count = 0;
            for (int y = Math.round(bottom-4.8f*g); y < bottom-2.3f*g; y++)
                if (Math.min(a[y*w+col]&255,b[y*w+col]&255) < 165
                        || Math.min(a[y*w+col+1]&255,b[y*w+col+1]&255) < 165) count++;
            if (count > .95f*g) return false;
        }
        return true;
    }

    static boolean flatSpineAndBowl(byte[] a, byte[] b, int w, int h, float gap, float cx, float cy) {
        if (cx < gap || cx+gap >= w || cy < gap*2 || cy+gap >= h) return false;
        int top = Math.round(cy - 1.43f*gap), bottom = Math.round(cy+.36f*gap);
        int best = 0;
        for (int x = Math.round(cx-.61f*gap); x <= cx-.19f*gap; x++) {
            for (int tilt = -1; tilt <= 1; tilt++) {
                int hits = 0, clear = 0;
                for (int y = top; y <= bottom; y++) {
                    int k = y*w+x+Math.round((y-cy)*tilt*.105f);
                    if (Math.max(a[k]&255,b[k]&255)<140) hits++;
                    if (y < cy-.62f*gap) {
                        int right = k + Math.round(.43f*gap);
                        if (Math.min(a[right]&255,b[right]&255)>143) clear++;
                    }
                }
                if (clear >= gap*.33f) best = Math.max(best,hits);
            }
        }
        if (best < .88f*(bottom-top+1)) return false;
        int bowl = 0, paper = 0;
        for (int y = Math.round(cy-.32f*gap); y <= cy+.36f*gap; y++) {
            int k = y*w + Math.round(cx);
            if (Math.min(a[k+Math.round(.50f*gap)]&255,b[k+Math.round(.50f*gap)]&255)>145) paper++;
            for (int dx = Math.round(.14f*gap); dx <= .4f*gap; dx++) {
                if (Math.max(a[k+dx]&255,b[k+dx]&255)<140) { bowl++; break; }
            }
        }
        return paper > .31f*gap && bowl > .28f*gap;
    }

    static boolean corroboratedHeaderFlat(byte[] prepared, byte[] source,
            int w, int h, Component body, float gap) {
        for (int y = body.maxY() - 1; y <= body.maxY() + 1; y++)
            if (PrintedFlatGlyph.matches(prepared, w, h, body.minX(), body.minY(), body.maxX(), y, gap)
                    && (PrintedFlatGlyph.matches(source, w, h, body.minX(), body.minY(), body.maxX(), y, gap)
                            || PrintedFlatGlyph.headerCore(source, w, h, body.minX(), body.minY(), body.maxX(), y, gap)))
                return true;
        return OpeningSignatureRuns.pairedHeaderFlatShape(source, prepared, w, h, body, gap);
    }

    /**
     * A key flat can be split between an accidental spine and a note-labelled bowl. Require a
     * nearby printed clef, semantic spine evidence and the complete raw flat.
     */
    private static boolean isHeaderFlatHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs) {
        return isHeaderFlatHead(labels, gray, width, height, head, staffs, glyphs, null);
    }

    static boolean isHeaderFlatHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs,
            List<Component> heads) {
        if (gray == null || gray.length != width * height) return false;
        Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (head.maxX() - head.minX() + 1 > gap
                || head.maxY() - head.minY() + 1 > gap
                || head.area() > gap * gap * .55f
                || head.centerY() < staff.top - gap
                || head.centerY() > staff.bottom + gap) return false;
        boolean header = false;
        int headerRight = -1;
        for (Component original : glyphs) {
            Component c =
                    BassClefHeaders.joinTrebleCurl(
                            BassClefHeaders.joinSmallTrebleFragments(original, glyphs, staff), glyphs, staff);
            c = joinHeaderClefFragments(c, glyphs, staff);
            if (c.maxX() >= head.minX() || head.minX() - c.maxX() > gap * 4) continue;
            float gh = c.maxY() - c.minY() + 1, gw = c.maxX() - c.minX() + 1;
            boolean treble =
                    gh >= gap * 4.8f
                            && gh <= gap * 8.8f
                            && gw >= gap * 1.25f
                            && gw <= gap * 3.4f
                            && c.area() >= gap * gap * 1.65f
                            && c.minY() < staff.top - gap * .35f
                            && c.maxY() > staff.bottom + gap * .2f
                            && Math.abs(c.centerY() - (staff.top + staff.bottom) * .5f) < gap * 1.1f;
            if (treble || BassClefHeaders.rawBassClef(c, gray, width, height, staff)) {
                header = true;
                headerRight = c.maxX();
                break;
            }
        }
        if (!header) return false;
        for (Component original : glyphs) {
            Component seed = joinHeaderFlatSpine(original, glyphs, head, gap);
            // A label may contain the flat's upper body while NOTEHEAD paints only its lower tip.
            // Keep the old narrow-spine route; this alternative still needs the complete raw flat,
            // connected containment, finished strokes, and separation from the first real attack.
            float seedWidth = seed.maxX() - seed.minX() + 1, seedHeight = seed.maxY() - seed.minY() + 1;
            boolean bodySeed =
                    seed.minX() <= head.maxX()
                            && seed.maxX() >= head.minX()
                            && seed.minY() < head.minY()
                            && seed.maxY() <= head.maxY()
                            && seedWidth >= gap * .24f
                            && seedWidth <= gap * 1.75f
                            && seedHeight >= gap * 1.20f
                            && seedHeight <= gap * 3.35f
                            && seedHeight >= seedWidth * 1.28f
                            && seed.area() >= gap * gap * .16f
                            && seed.area() <= gap * gap * 1.65f;
            boolean narrowSpine =
                    seed.minX() < head.minX()
                            && seed.maxX() >= head.minX() - gap * .6f
                            && seedWidth <= gap * .85f;
            if ((!narrowSpine && !bodySeed)
                    || seedHeight < gap * .55f
                    || seed.minY() > head.centerY() - gap * .9f
                    || seed.maxY() < head.minY() - gap * .9f) continue;
            boolean wholeBodyRoute = !narrowSpine && bodySeed;
            for (int threshold : new int[] {180, 235}) {
                int margin = Math.max(1, Math.round(gap * .16f));
                int left = Math.max(0, Math.min(seed.minX(), head.minX()) - margin);
                int right =
                        Math.min(
                                width - 1,
                                Math.max(seed.maxX(), head.maxX())
                                        + (threshold == 180 ? margin : Math.round(gap * .5f)));
                int top = Math.max(0, Math.round(head.centerY() - gap * 2.7f));
                int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .8f));
                int w = right - left + 1, h = bottom - top + 1;
                if (w <= 0 || h <= 0) continue;
                byte[] ink = new byte[w * h];
                int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
                long sx = 0, sy = 0;
                int reach = Math.max(3, Math.round(gap * .6f)),
                        probe = Math.max(2, Math.round(gap * .2f));
                for (int y = top; y <= bottom; y++) {
                    int outside = 0, dark = 0;
                    for (int x = Math.max(0, left - reach);
                            x <= Math.min(width - 1, right + reach);
                            x++)
                        if (x < left || x > right) {
                            outside++;
                            if ((gray[y * width + x] & 255) <= threshold) dark++;
                        }
                    boolean rule = outside > 0 && dark >= outside * .8f;
                    for (int x = left; x <= right; x++) {
                        if ((gray[y * width + x] & 255) > threshold) continue;
                        if (rule
                                && (y < probe
                                        || y + probe >= height
                                        || (gray[(y - probe) * width + x] & 255) > threshold
                                        || (gray[(y + probe) * width + x] & 255) > threshold))
                            continue;
                        if (threshold > 180) {
                            int contrastReach = Math.round(gap * .6f);
                            if (x >= contrastReach
                                    && x + contrastReach < width
                                    && headerInkContrast(gray, width, x, y, contrastReach) < 12
                                    && (!rule
                                            || headerInkContrast(
                                                            gray,
                                                            width,
                                                            x,
                                                            y - probe,
                                                            contrastReach)
                                                    < 12
                                            || headerInkContrast(
                                                            gray,
                                                            width,
                                                            x,
                                                            y + probe,
                                                            contrastReach)
                                                    < 12)) continue;
                        }
                        int xx = x - left, yy = y - top;
                        ink[yy * w + xx] = OmrMeasurePostProcessor.SYMBOL;
                        area++;
                        sx += xx;
                        sy += yy;
                        minX = Math.min(minX, xx);
                        maxX = Math.max(maxX, xx);
                        minY = Math.min(minY, yy);
                        maxY = Math.max(maxY, yy);
                    }
                }
                if (threshold > 180 || wholeBodyRoute) {
                    Component connected = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, top);
                    if (connected == null) continue;
                    area = connected.area();
                    minX = connected.minX();
                    maxX = connected.maxX();
                    minY = connected.minY();
                    maxY = connected.maxY();
                    sx = Math.round(connected.centerX() * area);
                    sy = Math.round(connected.centerY() * area);
                }
                if (area == 0) continue;
                var flat =
                        new AccidentalCandidate(
                                new Component(
                                        area,
                                        minX,
                                        maxX,
                                        minY,
                                        maxY,
                                        sx / (float) area,
                                        sy / (float) area),
                                OmrMeasurePostProcessor.SYMBOL);
                if (wholeBodyRoute) {
                    if (head.minX() < left + minX - 1
                            || head.maxX() > left + maxX + 1
                            || head.minY() < top + minY - 1
                            || head.maxY() > top + maxY + 1
                            || ChordAccidentalEvidence.rawStrokeLeavesCropAtThreshold(
                                    gray,
                                    width,
                                    height,
                                    ink,
                                    w,
                                    h,
                                    left,
                                    top,
                                    gap,
                                    Math.max(224, threshold))) continue;
                    // The real caller supplies the current pool; the compatibility seam computes
                    // that same immutable mask pool only for this additional body route.
                    List<Component> actualHeads =
                            heads != null
                                    ? heads
                                    : ComponentExtraction.findComponents(
                                            labels,
                                            width,
                                            height,
                                            OmrMeasurePostProcessor.NOTEHEAD);
                    float first = Float.MAX_VALUE;
                    for (Component main : actualHeads) {
                        boolean contained =
                                main.minX() >= left + minX - 1
                                        && main.maxX() <= left + maxX + 1
                                        && main.minY() >= top + minY - 1
                                        && main.maxY() <= top + maxY + 1;
                        if (!contained
                                && main.minX() > headerRight
                                && main.area() > gap * gap * .35f
                                && main.maxX() - main.minX() + 1 > gap * .75f
                                && main.maxY() - main.minY() + 1 > gap * .4f
                                && main.centerY() >= staff.top - gap * 3
                                && main.centerY() <= staff.bottom + gap * 3)
                            first = Math.min(first, main.minX());
                    }
                    if (!Float.isFinite(first)
                            || first == Float.MAX_VALUE
                            || first <= left + maxX + gap * 1.5f) continue;
                }
                // A fragmented note label may cover only the lower tip of a
                // proven flat bowl, away from the accidental's pitch center.
                if (!AccidentalPitchCenters.isNaturalGlyph(ink, w, h, flat, gap)
                        && !AccidentalPitchCenters.isSharpGlyph(ink, w, h, flat, gap)
                        && AccidentalPitchCenters.isFlatGlyph(ink, w, h, flat, gap)
                        && (threshold == 180
                                ? Math.abs(top + AccidentalPitchCenters.flatPitchCenter(ink, w, flat, gap) - head.centerY())
                                        <= gap * .5f
                                : head.centerY() >= top + minY + (maxY - minY + 1) * .55f
                                        && head.centerY() <= top + maxY)) return true;
            }
        }
        return false;
    }

    /** A verified dense signature can extend well beyond the usual clef-to-flat window. */
    static boolean denseFlatHeaderOwnsHead(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Component head, List<Staff> staffs, List<MeasureRegion> measures,
            List<Component> glyphs, List<Component> heads) {
        if (gray == null || source == null || gray.length != (long) width * height
                || source.length != gray.length || head.centerX() > width * .25f) return false;
        Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (gap < 10 || gap > 25 || head.maxX() - head.minX() + 1 > gap * .72f
                || head.maxY() - head.minY() + 1 > gap * .65f || head.area() > gap * gap * .38f)
            return false;
        float staffMiddle = (staff.top + staff.bottom) * .5f / height;
        var first = measures.stream().filter(m -> staffMiddle >= m.top() && staffMiddle <= m.bottom())
                .min(Comparator.comparingDouble(MeasureRegion::left)).orElse(null);
        if (first == null || Math.abs(head.centerX() - first.left() * width) > gap * 2.7f) return false;
        var clef = glyphs.stream().filter(c -> c.maxX() < head.minX() && head.minX() - c.maxX() >= gap * 4
                && head.minX() - c.maxX() <= gap * 8 && EnsembleKeySignatures.completeHeaderTreble(c, staff))
                .max(Comparator.comparingInt(Component::maxX)).orElse(null);
        if (clef == null) return false;
        var possible = glyphs.stream().filter(g -> g.centerX() > clef.maxX() && g.centerX() <= head.maxX()
                && g.centerY() >= staff.top - gap * .55f && g.centerY() <= staff.bottom + gap * .25f
                && g.minX() >= clef.maxX() && g.maxX() <= head.maxX() + gap * .2f
                && g.maxY() - g.minY() + 1 >= gap * 1.25f
                && g.maxY() - g.minY() + 1 <= gap * 3.25f
                && AccidentalPitchCenters.isFlatGlyph(labels, width, height,
                        new AccidentalCandidate(g, OmrMeasurePostProcessor.CLEF_OR_KEY), gap))
                .sorted(Comparator.comparingDouble(Component::centerX)).toList();
        if (possible.size() < 4 || possible.size() > 7) return false;
        var bowl = possible.get(possible.size() - 1);
        int left = Math.min(head.minX(), bowl.minX()), right = Math.max(head.maxX(), bowl.maxX());
        int top = Math.min(head.minY(), bowl.minY()), bottom = Math.max(head.maxY(), bowl.maxY());
        if (head.minX() < bowl.minX() + gap * .28f || head.maxX() > bowl.maxX() + 2
                || head.minY() < bowl.minY() + gap * 1.25f || head.maxY() > bowl.maxY() + 1) return false;

        var attack = heads.stream().filter(n -> n.minX() > head.maxX()
                && n.centerY() >= staff.top - gap * 3.5f && n.centerY() <= staff.bottom + gap * 2
                && n.area() >= gap * gap * .52f && n.maxX() - n.minX() + 1 >= gap * .85f
                && n.maxY() - n.minY() + 1 >= gap * .65f)
                .min(Comparator.comparingInt(Component::minX)).orElse(null);
        if (attack == null || attack.minX() - right < gap * 1.5f || attack.minX() - right > gap * 4.5f)
            return false;
        float sample = (right + attack.minX()) * .5f;
        var rules = PrintedDirectionStaff.printedRules(gray, width, height, sample, staff.pitchBottom, gap);
        var rawRules = PrintedDirectionStaff.printedRules(source, width, height, sample, staff.pitchBottom, gap);
        if (rules == null || rawRules == null || Math.abs(rawRules[0] - rules[0]) > 1
                || Math.abs(rawRules[1] - rules[1]) > .5f) return false;
        int[] flatOrder = {4, 7, 3, 6, 2, 5, 1}; // Treble staff steps from its lowest rule.
        float previous = clef.maxX();
        int rawBodies = 0;
        for (int i = 0; i < possible.size(); i++) {
            var glyph = possible.get(i);
            float distance = glyph.centerX() - previous;
            if (distance < gap * .73f || distance > gap * (i == 0 ? 1.82f : 1.52f)) return false;
            var flat = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
            float center = AccidentalPitchCenters.flatPitchCenter(labels, width, flat, gap);
            if (Math.abs(center - (rules[0] - flatOrder[i] * rules[1] * .5f)) > rules[1] * .30f)
                return false;
            previous = glyph.centerX();
            if (PrintedFlatGlyph.matches(gray, width, height, glyph.minX(), glyph.minY(),
                            glyph.maxX(), glyph.maxY(), gap)
                    && PrintedFlatGlyph.matches(source, width, height, glyph.minX(), glyph.minY(),
                            glyph.maxX(), glyph.maxY(), gap)) rawBodies++;
        }
        return rawBodies >= 3
                && PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap)
                && PrintedFlatGlyph.matches(source, width, height, left, top, right, bottom, gap);
    }

    static float headerInkContrast(byte[] gray, int width, int x, int y, int reach) {
        return ((gray[y * width + x - reach] & 255) + (gray[y * width + x + reach] & 255)) * .5f
                - (gray[y * width + x] & 255);
    }

    /**
     * Reconnect upper and lower clef pieces only around an already large body. The complete
     * header-clef checks still decide whether this is a clef.
     */
    static Component joinHeaderClefFragments(
            Component body, List<Component> glyphs, Staff staff) {
        float gap = staff.gap;
        if (body.maxY() - body.minY() < gap * 3
                || body.maxY() - body.minY() > gap * 7
                || body.maxX() - body.minX() < gap * 1.3f
                || body.maxX() - body.minX() > gap * 3.2f
                || body.area() < gap * gap * 1.65f
                || body.minY() > staff.top + gap * .5f
                || body.minY() < staff.top - gap * 3) return body;
        Component joined = body;
        for (Component part : glyphs) {
            if (part.minX() >= joined.minX()
                    && part.maxX() <= joined.maxX()
                    && part.minY() >= joined.minY()
                    && part.maxY() <= joined.maxY()) continue;
            if (part == body
                    || part.minX() < body.minX() - gap * .2f
                    || part.maxX() > body.maxX() + gap * .6f
                    || part.minY() < body.minY() - gap * 2.5f
                    || part.maxY() > body.maxY() + gap * 2
                    || part.minY() > joined.maxY() + gap * 1.2f
                    || part.maxY() < joined.minY() - gap * 1.2f) continue;
            int area = joined.area() + part.area();
            joined =
                    new Component(
                            area,
                            Math.min(joined.minX(), part.minX()),
                            Math.max(joined.maxX(), part.maxX()),
                            Math.min(joined.minY(), part.minY()),
                            Math.max(joined.maxY(), part.maxY()),
                            (joined.centerX() * joined.area() + part.centerX() * part.area()) / area,
                            (joined.centerY() * joined.area() + part.centerY() * part.area()) / area);
        }
        return joined;
    }

    /** Staff labels can interrupt a flat spine into several narrow pieces. */
    private static Component joinHeaderFlatSpine(
            Component seed, List<Component> glyphs, Component head, float gap) {
        if (seed.maxX() - seed.minX() + 1 > gap * .85f) return seed;
        Component joined = seed;
        for (Component part : glyphs) {
            if (part.minX() >= joined.minX()
                    && part.maxX() <= joined.maxX()
                    && part.minY() >= joined.minY()
                    && part.maxY() <= joined.maxY()) continue;
            if (part == seed
                    || part.minX() < seed.minX() - gap * .2f
                    || part.maxX() > seed.maxX() + gap * .2f
                    || part.minY() < head.centerY() - gap * 2.7f
                    || part.maxY() > head.centerY() + gap * .65f
                    || part.minY() > joined.maxY() + gap * .65f
                    || part.maxY() < joined.minY() - gap * .65f
                    || Math.max(joined.maxX(), part.maxX()) - Math.min(joined.minX(), part.minX()) + 1
                            > gap * .85f) continue;
            int area = joined.area() + part.area();
            joined =
                    new Component(
                            area,
                            Math.min(joined.minX(), part.minX()),
                            Math.max(joined.maxX(), part.maxX()),
                            Math.min(joined.minY(), part.minY()),
                            Math.max(joined.maxY(), part.maxY()),
                            (joined.centerX() * joined.area() + part.centerX() * part.area()) / area,
                            (joined.centerY() * joined.area() + part.centerY() * part.area()) / area);
        }
        return joined;
    }

    static boolean isForteHookHead(
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> symbols) {
        if (gray == null || gray.length != width * height) return false;
        Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (head.minY() < staff.pitchBottom + gap * .75f
                || head.centerY() > staff.pitchBottom + gap * 3.5f
                || head.maxX() - head.minX() + 1 > gap
                || head.maxY() - head.minY() + 1 > gap * .8f
                || head.area() > gap * gap * .55f
                || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) != null) return false;
        for (Component body : symbols) {
            if (body.area() < head.area() * 2
                    || body.maxY() < head.maxY() + gap * 1.2f
                    || body.minY() > head.maxY() + gap * .3f
                    || body.maxY() > head.maxY() + gap * 3
                    || body.minX() > head.minX() - gap * .6f
                    || body.maxX() < head.minX()
                    || body.maxX() > head.maxX() + gap * .5f
                    || body.maxX() - body.minX() < gap) continue;
            int margin = Math.max(2, Math.round(gap * .2f));
            int left = Math.max(0, Math.min(body.minX(), head.minX()) - margin);
            int right = Math.min(width - 1, Math.max(body.maxX(), head.maxX()) + margin);
            int top = Math.max(0, Math.min(body.minY(), head.minY()) - margin);
            int bottom = Math.min(height - 1, Math.max(body.maxY(), head.maxY()) + margin);
            int w = right - left + 1, h = bottom - top + 1;
            if (w > gap * 3.2f || h > gap * 4.2f) continue;
            byte[] ink = new byte[w * h];
            for (int y = top; y <= bottom; y++)
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) <= 205) ink[(y - top) * w + x - left] = 5;
            Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, top);
            if (glyph == null
                    || ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, ink, w, h, left, top, gap))
                continue;
            int gh = glyph.maxY() - glyph.minY() + 1, gw = glyph.maxX() - glyph.minX() + 1;
            if (gh < gap * 1.8f
                    || gh > gap * 3.8f
                    || gw < gap
                    || gw > gap * 3
                    || head.centerY() > top + glyph.minY() + gh * .3f) continue;
            if (ForteInkShape.matches(ink, w, glyph.minX(), glyph.maxX(), glyph.minY(), glyph.maxY(), gap))
                return true;
        }
        return false;
    }

    /** Adjacent rules and an accidental can enclose paper beside a grand-staff divider. */
    static boolean sparseOvalBorrowsDivider(byte[] source, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, Staff owner, Component oval, int[] shaft) {
        if (source == null || source == gray || source.length != gray.length
                || owner.count != 2 || owner.index != 0 || shaft[2] != 1
                || shaft[0] < oval.minX() || shaft[0] > oval.centerX()) return false;
        int next = staffs.indexOf(owner) + 1;
        if (next >= staffs.size()) return false;
        var lower = staffs.get(next);
        float gap = owner.gap;
        if (lower.count != 2 || lower.index != 1 || lower.top - owner.bottom < gap * 2
                || lower.top - owner.bottom > gap * 12 || shaft[1] < lower.top - gap * .18f) return false;
        float y = oval.centerY() / height;
        for (int i = 1; i < measures.size(); i++) {
            var left = measures.get(i - 1);
            var right = measures.get(i);
            float edge = (left.right() + right.left()) * .5f * width;
            if (y < Math.max(left.top(), right.top()) || y > Math.min(left.bottom(), right.bottom())
                    || Math.abs(shaft[0] - edge) > gap * .28f
                    || oval.centerX() < edge || oval.centerX() - edge > gap * .80f) continue;
            return OmrMeasurePostProcessor.verticalRuleAt(source, width, shaft[0],
                    Math.round(owner.top), Math.round(lower.bottom), gap)
                    && !HollowChordRecovery.independentHollowContours(source, width, height, oval, gap);
        }
        return false;
    }

    static boolean sparseOvalBorrowsExtendedRule(byte[] source, byte[] gray,
            int width, int height, List<MeasureRegion> measures, Staff staff, Component oval, int[] shaft) {
        if (source == null || source == gray || source.length != gray.length) return false;
        float gap = staff.gap;
        int top = Math.round(staff.top - gap), bottom = Math.round(staff.bottom + gap);
        if (top < 0 || bottom >= height) return false;
        float y = oval.centerY() / height;
        int tolerance = Math.max(1, Math.round(gap * .16f));
        for (int i = 1; i < measures.size(); i++) {
            var before = measures.get(i - 1);
            var after = measures.get(i);
            float left = before.right() * width, right = after.left() * width;
            if (oval.centerX() <= left || oval.centerX() >= right
                    || y < Math.max(before.top(), after.top()) || y > Math.min(before.bottom(), after.bottom())
                    || Math.min(Math.abs(shaft[0] - left), Math.abs(shaft[0] - right)) > tolerance) continue;
            // A divider survives beyond both staff edges; a finite note stem beside it does not own it.
            for (int x = shaft[0] - tolerance; x <= shaft[0] + tolerance; x++) {
                if (OmrMeasurePostProcessor.verticalRuleAt(source, width, x, top, bottom, gap)
                        && OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top, bottom, gap))
                    return !HollowChordRecovery.independentHollowContours(source, width, height, oval, gap);
            }
        }
        return false;
    }
}
