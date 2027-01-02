// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.PrintedStaffDiscovery.staffRuleAt;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class TremoloStrokeEvidence {
    private TremoloStrokeEvidence() {}

    private static boolean wideCrossedRule(byte[] ink, int w, int h, int x, int y, float g) {
        if (g < 12 || g > 28 || x < 3*g || x+3*g >= w || y < g || y+g >= h) return false;
        int radius = Math.round(2.25f*g), width = 2*radius+1;
        int thick = 0;
        for (int v = y-Math.round(.5f*g); v <= y+.5f*g; v++) {
            int dark = 0;
            for (int u = x-radius; u <= x+radius; u++) if ((ink[v*w+u]&255) < 160) dark++;
            if (dark > width*.88f) thick++;
        }
        return thick >= 2 && thick <= g*.45f;
    }

    /**
     * Isolated thick strokes cross BOTH sides of their own stem and end before neighboring stems.
     * Rhythmic beams and one-sided beam hooks fail those bounds.
     */
    private static int[] tremoloStrokeCounts(
            byte[] gray, int width, int height, Component head, float gap, List<Component> heads) {
        return tremoloStrokeCounts(gray, width, height, head, gap, Float.NaN, heads);
    }

    private static int[] tremoloStrokeCounts(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        return tremoloStrokeCounts(gray, width, height, head, staff, heads, null, null);
    }

    static int[] tremoloStrokeCounts(byte[] gray, int width, int height, Component head,
            Staff staff, List<Component> heads, float[] crossedLedgers, java.util.Set<Component> ruleStrokes) {
        if (staff.pitchTrack != null) {
            float[] local = staff.pitchTrack.at(head.centerX());
            float[] other = staff.pitchTrack.at(head.centerX() + local[1]);
            float slope = (other[0] - local[0]) / local[1];
            return tremoloStrokeCounts(
                    gray,
                    width,
                    height,
                    head,
                    local[1],
                    local[0] - 4 * local[1],
                    slope,
                    heads,
                    staff.pitchTrack,
                    crossedLedgers, ruleStrokes);
        }
        return tremoloStrokeCounts(gray, width, height, head, staff.gap, staff.top, 0, heads, null, crossedLedgers, ruleStrokes);
    }

    private static int[] tremoloStrokeCounts(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float staffTop,
            List<Component> heads) {
        return tremoloStrokeCounts(gray, width, height, head, gap, staffTop, 0, heads);
    }

    private static int[] tremoloStrokeCounts(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float staffTop,
            float staffSlope,
            List<Component> heads) {
        return tremoloStrokeCounts(
                gray, width, height, head, gap, staffTop, staffSlope, heads, null, null);
    }

    private static int[] tremoloStrokeCounts(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float staffTop,
            float staffSlope,
            List<Component> heads,
            StaffPitchTrack track,
            float[] crossedLedgers) {
        return tremoloStrokeCounts(gray, width, height, head, gap, staffTop, staffSlope,
                heads, track, crossedLedgers, null);
    }

    private static int[] tremoloStrokeCounts(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float staffTop,
            float staffSlope,
            List<Component> heads,
            StaffPitchTrack track,
            float[] crossedLedgers, java.util.Set<Component> ruleStrokes) {
        int[] empty = {0, 0};
        if (gray == null || head.maxX() - head.minX() + 1 < gap * .95f) return empty;
        // Shaded paper beyond the actual shaft must not connect nearby lettering.
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int[] stem =
                StemAttachmentEvidence.attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold);
        if (stem == null) return empty;
        int[] continuous = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 1, threshold);
        if (continuous != null
                && continuous[0] == stem[0]
                && continuous[2] == stem[2]
                && DetachedSlurStemCap.matches(
                        gray,
                        width,
                        height,
                        stem[0],
                        stem[1],
                        continuous[1],
                        stem[2],
                        gap,
                        threshold)) stem = continuous;

        int side = Math.max(2, Math.round(gap * .38f)),
                far = Math.max(side + 2, Math.round(gap * 1.4f));
        if (stem[0] - far < 0 || stem[0] + far >= width) return empty;
        int edge = stem[2] > 0 ? head.maxY() : head.minY();
        int a = edge + stem[2] * Math.round(gap * .65f),
                b = stem[1] + stem[2] * Math.round(gap * .15f);
        int first = Math.max(1, Math.min(a, b)), last = Math.min(height - 2, Math.max(a, b));
        int strokeThreshold =
                BeamInkThreshold.at(gray, width, height, stem[0], first, last, gap) + 5;
        java.util.Set<Long> strokeKeys = new java.util.HashSet<>(),
                nearKeys = new java.util.HashSet<>();
        float slashY = -1;
        int run = 0;
        for (int y = first; y <= last + 1; y++) {
            boolean shortStroke =
                    y <= last
                            && (gray[y * width + stem[0] - side] & 255) < strokeThreshold
                            && (gray[y * width + stem[0] + side] & 255) < strokeThreshold;
            if (shortStroke) run++;
            else {
                if (run >= Math.max(2, Math.round(gap * .18f)) && run <= gap * .85f) {
                    float center = y - (run + 1) * .5f;
                    boolean otherHead = false;
                    for (Component other : heads)
                        if (other != head
                                && Math.abs(other.centerX() - stem[0]) < gap * 1.5f
                                && center >= other.minY() - gap * .25f
                                && center <= other.maxY() + gap * .25f) {
                            otherHead = true;
                            break;
                        }
                    int leftKey =
                            otherHead
                                    ? -1
                                    : StemStrokeEvidence.strokeWingKey(
                                            gray,
                                            width,
                                            height,
                                            stem[0],
                                            center,
                                            gap,
                                            -1,
                                            strokeThreshold);
                    int rightKey =
                            otherHead
                                    ? -1
                                    : StemStrokeEvidence.strokeWingKey(
                                            gray,
                                            width,
                                            height,
                                            stem[0],
                                            center,
                                            gap,
                                            1,
                                            strokeThreshold);
                    boolean leftRule =
                            Float.isFinite(staffTop)
                                    && LocalPrintedStaffBand.matches(
                                            gray,
                                            width,
                                            height,
                                            stem[0] - side,
                                            staffTop + staffSlope * (stem[0] - side - head.centerX()),
                                            gap,
                                            strokeThreshold,
                                            y - run,
                                            y - 1,
                                            staffSlope,
                                            track);
                    boolean rightRule =
                            Float.isFinite(staffTop)
                                    && LocalPrintedStaffBand.matches(
                                            gray,
                                            width,
                                            height,
                                            stem[0] + side,
                                            staffTop + staffSlope * (stem[0] + side - head.centerX()),
                                            gap,
                                            strokeThreshold,
                                            y - run,
                                            y - 1,
                                            staffSlope,
                                            track);
                    boolean printedRule =
                            leftRule && rightRule
                                    || (leftRule || rightRule)
                                            && StemStrokeEvidence.levelStrokeAcrossStem(
                                                    gray,
                                                    width,
                                                    height,
                                                    stem[0],
                                                    center,
                                                    gap,
                                                    strokeThreshold,
                                                    staffSlope);
                    if (!printedRule && leftKey >= 0 && rightKey >= 0)
                        printedRule =
                                PrintedRuleInkOwnership.matches(
                                        gray,
                                        width,
                                        height,
                                        stem[0],
                                        y - run,
                                        y - 1,
                                        staffTop,
                                        gap,
                                        staffSlope,
                                        track);
                    // Bright paper can also leave finite thick islands on a printed rule.
                    // Both flanks must retain the other rules' phase and ink budget.
                    if (!printedRule
                            && Float.isFinite(staffTop)
                            && leftKey >= 0
                            && rightKey >= 0
                            && StemStrokeEvidence.levelStrokeAcrossStem(
                                    gray,
                                    width,
                                    height,
                                    stem[0],
                                    center,
                                    gap,
                                    strokeThreshold,
                                    staffSlope)
                            && LocalPrintedStaffBand.matchesBeyondStem(
                                    gray,
                                    width,
                                    height,
                                    stem[0] - side,
                                    staffTop,
                                    gap,
                                    strokeThreshold,
                                    y - run,
                                    y - 1,
                                    staffSlope,
                                    track)
                            && LocalPrintedStaffBand.matchesBeyondStem(
                                    gray,
                                    width,
                                    height,
                                    stem[0] + side,
                                    staffTop,
                                    gap,
                                    strokeThreshold,
                                    y - run,
                                    y - 1,
                                    staffSlope,
                                    track)) printedRule = true;
                    if (!printedRule
                            && leftKey >= 0
                            && rightKey >= 0
                            && !PrintedRuleInkOwnership.matchesLedgerStack(
                                    gray, width, height, stem[0], center,
                                    staffTop + staffSlope * (stem[0] - head.centerX()),
                                    gap, staffSlope, strokeThreshold)
                            && !crossedLedgerAtStroke(crossedLedgers, center, gap, stem[2])
                            && !StemStrokeEvidence.thinStaffRuleThroughStroke(
                                    gray, width, height, stem[0], center, gap, strokeThreshold)) {
                        // A nearby staff rule can seed this same pair of wings twice.
                        long key = ((long) leftKey << 32) | (rightKey & 0xffffffffL);
                        if (strokeKeys.add(key)) slashY = center;
                        if ((stem[1] - center) * stem[2] >= -gap * .2f
                                && (stem[1] - center) * stem[2]
                                        <= Math.max(4, Math.round(gap * 1.85f))) nearKeys.add(key);
                    }
                }
                run = 0;
            }
        }
        // Keep the observed crossing for stem and beam reconciliation. Only
        // a separately proved staff rule may veto the performance mark.
        if (ruleStrokes != null && strokeKeys.size() == 1
                && PrintedRuleInkOwnership.heavyInterior(gray, width, height, stem[0], slashY,
                        staffTop + staffSlope * (stem[0] - head.centerX()), gap, staffSlope, strokeThreshold))
            ruleStrokes.add(head);
        if (strokeKeys.size() == 1)
            // The optional tail preserves the proved slash and its shaft for the beam check.
            return new int[] {1, nearKeys.size(), Math.round(slashY), stem[0], stem[1], stem[2]};
        return strokeKeys.size() > 3 ? empty : new int[] {strokeKeys.size(), nearKeys.size()};
    }

    private static boolean crossedLedgerAtStroke(float[] ledgerRows, float stroke, float gap, int direction) {
        if (ledgerRows == null || direction != 1) return false;
        for (int i = 1; i < ledgerRows.length; i++)
            if (Math.abs(ledgerRows[i] - stroke) <= .16f * gap) return true;
        return false;
    }

    // A terminal hook landing on a staff rule broadens it only inside the beam.
    // A real stroke would also thicken the exposed shoulder beyond the stem.
    private static boolean terminalHookOnRule(byte[] gray, byte[] raw, int w, int h,
            float gap, int[] mark) {
        if (mark[0] != 1 || mark[1] != 1 || mark[5] != -1 || gap < 9 || gap > 40) return false;
        int x = mark[3], row = mark[2], tip = mark[4];
        // Allow a single pixel of uncertainty where the rule thickens a beam edge.
        int[] shaft = {x, tip, -1};
        if (row - tip < gap * 1.1f || row - tip > gap * 1.6f || gray == raw
                || !StemOwnedBeamlet.proves(gray, w, h, shaft, gap)
                        && !StemOwnedBeamlet.proves(gray, w, h, shaft, gap + 1)
                || !FlagRootStaffRule.matches(gray, w, h, row, x, gap, 155)
                || !FlagRootStaffRule.matches(raw, w, h, row, x, gap, 155)) return false;
        int reach = Math.round(gap * .72f), offset = Math.round(gap * .26f);
        if (x + reach >= w || x < reach || row + offset >= h || row < offset) return false;
        for (int dx = Math.round(gap * .4f); dx <= reach; dx++) {
            int index = row * w + x + dx;
            if ((gray[index] & 255) > 155 || (raw[index] & 255) > 155
                    || (gray[index - offset * w] & 255) < 160 || (raw[index - offset * w] & 255) < 125
                    || (gray[index + offset * w] & 255) < 160 || (raw[index + offset * w] & 255) < 125
                    || (gray[index - 2 * dx - offset * w] & 255) > 105
                    || (raw[index - 2 * dx - offset * w] & 255) > 105) return false;
        }
        return true;
    }

    // A downstem beyond the second ledger crosses the top rule and one or
    // more short lines. Distinguish a level, independently registered rule
    // from a slash through the stem, including when both chord heads claim it.
    static boolean upperRuleStroke(byte[] ink, int w, int h, float x, float y,
            float bottom, float g, int row) {
        if (!(g >= 10 && g <= 26 && x > 3*g && x + 3*g < w && y > g
                && bottom + g < h && row-y > 1.6f*g)) return false;
        int cx = Math.round(x), radius = Math.round(.46f*g);
        float top = bottom - 4*g;
        float rule = LedgerLineEvidence.ledgerLineInStaffFrame(ink,w,h,x,cx-radius,cx+radius,top,g,false,160,0);
        if (!Float.isFinite(rule) || !FlagRootStaffRule.matches(ink,w,h,Math.round(rule),cx,g,175)) return false;
        if (Math.abs(row-rule) <= .17f*g)
            return wideCrossedRule(ink,w,h,cx,row,g);
        if (Math.abs(rule-row-g) > .31f*g) return false;
        float inner = LedgerLineEvidence.ledgerLineInStaffFrame(ink,w,h,x,cx-radius,cx+radius,row,g,true,160,0);
        float next = LedgerLineEvidence.ledgerLineInStaffFrame(ink,w,h,x,cx-radius,cx+radius,row-g,g,true,160,0);
        if (!(Math.abs(inner-row) <= .16f*g && inner-next > .76f*g && inner-next < 1.22f*g))
            return false;
        int reach = Math.round(.76f*g), line = Math.round(inner);
        for (int u = cx-reach; u <= cx+reach; u++)
            if ((ink[line*w+u]&255) >= 160) return false;
        return true;
    }

    static boolean strokeOnRuleOrCurve(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff staff, Staff physicalStaff,
            float bottom, float gap, int step, int beamCount, int[] tremolo) {
        if (staff.count == 1 && beamCount == 0 && step >= 12 && tremolo[0] == 1
                && tremolo[1] == 0 && tremolo[5] == 1 && gray != raw && sameRaster(gray, raw)
                && upperRuleStroke(gray, width, height, head.centerX(), head.centerY(), bottom, gap, tremolo[2])
                && upperRuleStroke(raw, width, height, head.centerX(), head.centerY(), bottom, gap, tremolo[2]))
            return true;
        if (tremolo[1] == 0 && tremolo[5] == -1) {
            if (staff.count >= 3 && beamCount == 1 && (step == -1 || step == -6)
                    && PrintedRuleInkOwnership.ensembleCrossing(gray, raw, width, height,
                            tremolo[3], tremolo[2], bottom, gap, step)) return true;
            if (staff.count == 2 && staff.index == 1 && step == -4 && beamCount == 3
                    && innerLedgerOwnsStemStroke(gray, raw, width, height, head, bottom, gap, tremolo[2]))
                return true;
            if (beamCount >= 2 && longCurveOnStrokeRule(gray, raw, width, height, tremolo[3], tremolo[2], gap))
                return true;
        }
        return beamCount == 1 ? ruleInsideDownFlag(labels, gray, raw, width, height, head, physicalStaff, tremolo)
                : beamCount >= 2 && crossedInnerStaffRule(gray, raw, width, height, head, physicalStaff, tremolo);
    }

    /** A long downstem can cross a thin interior staff rule on its way to an owned beam. */
    private static boolean crossedInnerStaffRule(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff, int[] tremolo) {
        if (!sameRaster(gray, raw)) return false;
        if (tremolo[1] != 0)
            return terminalHookOnRule(gray, raw, width, height, staff.pitchGap, tremolo);
        int shaft = tremolo[3], row = tremolo[2];
        if (tremolo[5] == -1 && head.minY() > staff.bottom && tremolo[4] < staff.top
                && head.minY() - row >= 3 * staff.pitchGap && row - tremolo[4] > 2 * staff.pitchGap) {
            for (int line = 1; line <= 3; line++)
                if (Math.abs(staffRuleAt(staff, line, shaft, width) - row) <= staff.pitchGap * .39f)
                    return wideCrossedRule(gray, width, height, shaft, row, staff.pitchGap)
                            && wideCrossedRule(raw, width, height, shaft, row, staff.pitchGap);
        }
        if (tremolo[5] != 1) return false;
        float gap = staff.pitchGap;
        float top = staffRuleAt(staff, 0, shaft, width), bottom = staffRuleAt(staff, 4, shaft, width);
        if (head.maxY() >= top - gap * .2f || tremolo[4] <= bottom + gap * .25f) return false;
        for (int line = 1; line <= 3; line++)
            if (Math.abs(staffRuleAt(staff, line, shaft, width) - row) <= gap * .18f)
                return StemStrokeEvidence.narrowContinuousRule(gray, width, height, shaft, row, gap)
                        && StemStrokeEvidence.narrowContinuousRule(raw, width, height, shaft, row, gap);
        return false;
    }

    /** A narrow curve merging with a continuous staff rule can look like finite tremolo wings. */
    private static boolean longCurveOnStrokeRule(
            byte[] gray, byte[] raw, int width, int height, int shaft, int stroke, float gap) {
        if (!sameRaster(gray, raw) || gap < 10 || gap > 27
                || shaft < gap * 3.2f || shaft + gap * 3.2f >= width
                || stroke < gap * 1.3f || stroke + gap * 1.3f >= height) return false;
        int local = Math.round(gap * .23f);
        for (int rule = stroke - local; rule <= stroke + local; rule++) {
            if (!FlagRootStaffRule.matches(gray, width, height, rule, shaft, gap, 155)
                    || !FlagRootStaffRule.matches(raw, width, height, rule, shaft, gap, 155)) continue;
            for (int direction = -1; direction <= 1; direction += 2)
                for (float slope = .08f; slope <= .161f; slope += .04f) {
                    if (extendedStrokeShoulder(gray, raw, width, shaft, stroke, rule, gap, 1, direction * slope)
                            && extendedStrokeShoulder(gray, raw, width, shaft, stroke, rule, gap, -1, direction * slope))
                        return true;
                }
        }
        return false;
    }

    private static boolean extendedStrokeShoulder(
            byte[] gray, byte[] raw, int width, int shaft, int stroke, int rule,
            float gap, int direction, float slope) {
        int hits = 0, samples = 0;
        int tolerance = Math.round(gap * .11f);
        int away = slope * direction > 0 ? 1 : -1;
        int end = Math.round(gap * 2.65f);
        for (int d = Math.round(gap * 1.75f); d <= end; d++) {
            int x = shaft + d * direction;
            int predicted = Math.round(stroke + slope * d * direction);
            samples++;
            for (int row = predicted - tolerance; row <= predicted + tolerance; row++) {
                int pixel = row * width + x;
                if ((row - rule) * away < 2 || (gray[pixel] & 255) >= 150
                        || (raw[pixel] & 255) >= 150) continue;
                int paper = pixel + away * Math.round(gap * .35f) * width;
                if ((gray[paper] & 255) >= 175 && (raw[paper] & 255) >= 175) {
                    hits++;
                    break;
                }
            }
        }
        return hits >= samples * .68f;
    }

    /** A single apparent upward-shaft tremolo can be the inner ledger of a real lower stack. */
    private static boolean innerLedgerOwnsStemStroke(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap, int strokeY) {
        if (!sameRaster(gray, raw) || gap < 12 || gap > 24
                || head.centerY() - strokeY < .95f * gap || head.centerY() - strokeY > 1.42f * gap) return false;
        var prepared = stemStrokeLedgerRows(gray, width, height, head, bottom, gap, strokeY);
        if (prepared == null) return false;
        var original = stemStrokeLedgerRows(raw, width, height, head, bottom, gap, strokeY);
        if (original == null) return false;
        for (int i = 0; i < prepared.length; i++)
            if (Math.abs(prepared[i] - original[i]) > .13f * gap) return false;
        return true;
    }

    private static float[] stemStrokeLedgerRows(byte[] ink, int width, int height, Component head,
            float bottom, float gap, int strokeY) {
        float staff = LedgerLineEvidence.printedLedgerLine(ink, width, height, head, bottom, gap, false);
        float inner = LedgerLineEvidence.printedLedgerLine(ink, width, height, head, strokeY, gap, true);
        float outer = LedgerLineEvidence.printedLedgerLine(ink, width, height, head, head.centerY(), gap, true);
        int x = Math.round(head.centerX());
        if (!Float.isFinite(staff) || !Float.isFinite(inner) || !Float.isFinite(outer)
                || Math.abs(inner - strokeY) > .14f * gap || Math.abs(outer - head.centerY()) > .15f * gap
                || inner - staff < .86f * gap || inner - staff > 1.24f * gap
                || outer - inner < .95f * gap || outer - inner > 1.33f * gap
                || !FlagRootStaffRule.matches(ink, width, height, Math.round(staff), x, gap, 180)
                || !UpperLedgerChains.shortLedgerRule(ink, width, Math.round(inner), head, gap)
                || !UpperLedgerChains.shortLedgerRule(ink, width, Math.round(outer), head, gap)) return null;
        int radius = Math.round(.82f * gap);
        if (x - radius < 0 || x + radius >= width) return null;
        for (int y = Math.round(inner) - 1; y <= Math.round(inner) + 1; y++) {
            if (y < 0 || y >= height) continue;
            int dark = 0;
            for (int xx = x - radius; xx <= x + radius; xx++)
                if ((ink[y * width + xx] & 255) < 165) dark++;
            if (dark >= .93f * (2 * radius + 1)) return new float[] {staff, inner, outer};
        }
        return null;
    }

    /** A short lower-voice shaft can touch the upper arm of an accent.
     * Trace its exposed taper before classifying the two arms as rails. */
    private static boolean shortAccentedQuarter(byte[] prepared, byte[] raw, int w, int h,
            Component head, float gap) {
        if (prepared == raw || !sameRaster(prepared, raw) || gap < 10 || gap > 26
                || head.area() < gap * gap * .62f || head.maxY() - head.minY() > gap * 1.6f) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        return shortAccentInk(prepared, w, h, x, y, gap) && shortAccentInk(raw, w, h, x, y, gap);
    }

    static boolean shortAccentInk(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x - 1.85f * gap < 0 || x + gap >= w || y < gap || y + 3.35f * gap >= h) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, x, y, Math.round(y + 3 * gap), gap);
        int top = y + Math.round(1.45f * gap), end = y + Math.round(3.23f * gap);
        int a = x - Math.round(1.20f * gap), b = x - Math.round(.78f * gap);
        int above = top, below = end;
        while (above < end && (ink[above*w + a] & 255) >= threshold) above++;
        while (below > above && (ink[below*w + a] & 255) >= threshold) below--;
        if (below - above < .82f * gap || below - above > 1.33f * gap) return false;
        int mid = (above + below)/2, first = above, last = below;
        for(int col = a; col <= b; col++) {
            first = above;
            last = below;
            while (first < mid && (ink[first*w + col] & 255) >= threshold) first++;
            while (last > mid && (ink[last*w + col] & 255) >= threshold) last--;
            if (mid - first < .25f * gap || last - mid < .25f * gap
                    || (ink[mid*w + col] & 255) < threshold) return false;
        }
        // Resampling can leave the outside edges parallel for a column.
        // A converging wedge still closes on its inside edges before the shaft.
        if (first - above + below - last < 1) {
            int near = x - Math.round(.70f * gap);
            if (accentOpening(ink, w, mid, a, above, below, threshold)
                    - accentOpening(ink, w, mid, near, above, below, threshold) < 2) return false;
        }
        int right = x + Math.round(.36f * gap);
        int join = Math.round(.18f * gap);
        for(int col = x; col <= right; col++) {
            if (grayInk(ink,w,col,col,mid - join,mid + join,threshold) < gap * .18f) return false;
        }
        int radius = Math.round(.46f * gap);
        if (grayInk(ink,w,x,right,mid - radius,mid - radius,threshold) > 0
                || grayInk(ink,w,x,right,mid + radius,mid + radius,threshold) > 0) return false;
        int from = y + Math.round(.62f * gap), to = y + Math.round(1.40f * gap);
        int flank = Math.round(.32f * gap);
        for (int axis = x - Math.round(.67f * gap); axis <= x - .18f * gap; axis++) {
            int hits = 0;
            for (int row=from; row<=to; row++) {
                if (grayInk(ink,w,axis-1,axis+1,row,row,threshold) > 0
                        && (ink[row*w + axis - flank] & 255) >= threshold
                        && (ink[row*w + axis + flank] & 255) >= threshold) hits++;
            }
            if (hits >= (to - from + 1) * .72f) return true;
        }
        return false;
    }

    private static int accentOpening(byte[] ink, int w, int mid, int x, int top, int bottom, int threshold) {
        int a = mid, b = mid;
        while (a > top && (ink[a*w + x] & 255) >= threshold) a--;
        while (b < bottom && (ink[b*w + x] & 255) >= threshold) b++;
        return b - a;
    }

    static boolean bareBeamOrCrossing(byte[] prepared, byte[] source, int w, int h,
            Component head, float floor, float gap, int beamCount, int[] tremolo, Staff staff, int step,
            List<Component> heads) {
        if (staff.count == 1 && step == 0 && shortAccentedQuarter(prepared, source, w, h, head, gap))
            return true;
        int[] shaft = StemAttachmentEvidence.attachedRawStem(prepared, w, h, head, gap);
        if (shaft == null || shaft[2] != 1) return false;
        if (StaffLocalRules.bareRuledDownstem(prepared, source, w, h, head.centerX(), head.centerY(),
                head.minX(), head.maxX(), floor, gap, shaft[0], shaft[1])) return true;
        if (staff.count == 2 && staff.index == 1
                && (beamCount == 1 || tremolo[0] == 1 && beamCount <= 2)
                && StaffLocalRules.crossingOnly(prepared, source, w, h, head.centerX(), head.centerY(),
                        gap, step, shaft[0], shaft[1], tremolo)) {
            var original = StemAttachmentEvidence.attachedRawStem(source, w, h, head, gap);
            if (original != null && original[2] == 1 && Math.abs(original[0] - shaft[0]) <= .17f * gap
                    && Math.abs(original[1] - shaft[1]) <= .2f * gap) return true;
        }
        if (staff.count == 2 && staff.index == 1 && (step == 12 || step == 13)
                && source != prepared && sameRaster(prepared, source)
                && StaffLocalRules.bareSecondLedger(prepared, w, h, head.centerX(), head.centerY(), gap,
                        shaft[0], shaft[1], tremolo)
                && StaffLocalRules.bareSecondLedger(source, w, h, head.centerX(), head.centerY(), gap,
                        shaft[0], shaft[1], tremolo)) return true;
        if (staff.count == 2 && staff.index == 1 && step >= 12 && step <= 14
                && beamCount > 0 && (tremolo[0] == 0
                        || tremolo[0] == 1 && tremolo.length == 6 && tremolo[5] == 1 && tremolo[2] >= 0)
                && PlainQuarterShaftInk.bareLedger(prepared, source, w, h, head.centerX(), head.centerY(), gap,
                        tremolo[0] == 0 ? -1 : tremolo[2])) {
            boolean isolated = true;
            for (var other : heads)
                if (other != head && Math.abs(head.centerX() - other.centerX()) < gap * 1.25f
                        && Math.abs(head.centerY() - other.centerY()) < gap * 5) {
                    isolated = false;
                    break;
                }
            if (isolated) return true;
        }
        if (!(beamCount == 1 && tremolo[0] == 0 || beamCount <= 2 && tremolo[0] == 1)) return false;
        // Near a tip, require redundant beam and stroke readings before
        // treating the marks as a single pair of crossed printed rules.
        if (tremolo[1] != 0 && beamCount != 2) return false;
        if (!StaffLocalRules.bareRuledTip(prepared, source, w, h, head.centerX(), head.centerY(),
                head.minX(), head.maxX(), floor, gap, shaft[0], shaft[1], tremolo)) return false;
        var other = StemAttachmentEvidence.attachedRawStem(source, w, h, head, gap);
        return other != null && other[2] == shaft[2] && Math.abs(other[0]-shaft[0]) <= .16f*gap
                && Math.abs(other[1]-shaft[1]) <= .20f*gap;
    }

    /**
     * A numeral/head prediction painted over a stroke can hide that stroke from the original band
     * count. Confirm the actual long beams outside its wings.
     */
    static int reconcileTremoloBeams(
            byte[] gray, byte[] labels, int width, int height, Component head, Staff staff,
            int detected, int[] tremolo) {
        int beyond = beamsBeyondTremolo(gray, labels, width, height, head, staff);
        if (detected == 3 && beyond == 2 && tremolo.length == 6 && tremolo[1] == 0
                && admitsTwoBeamsBeforeSlash(gray, labels, width, height, staff, tremolo))
            return 2;
        return Math.max(detected, beyond);
    }

    /** Look for a real third beam or hook between the tip and the independently proved slash. */
    private static boolean admitsTwoBeamsBeforeSlash(
            byte[] gray, byte[] labels, int width, int height, Staff staff, int[] stroke) {
        float gap = staff.gap;
        int x = stroke[3], tip = stroke[4], direction = stroke[5];
        if ((tip - stroke[2]) * direction < gap * 1.85f) return false;
        int outside = tip + direction * Math.round(gap * .55f);
        int inside = stroke[2] + direction * Math.round(gap * .33f);
        int top = Math.max(0, Math.min(outside, inside));
        int bottom = Math.min(height - 1, Math.max(outside, inside));
        int hookStart = tip - direction * Math.round(gap * 1.18f);
        int hookTop = Math.max(top, Math.min(hookStart, inside));
        int hookBottom = Math.min(bottom, Math.max(hookStart, inside));
        boolean pair = false;
        for (int side : new int[] {-1, 1}) {
            int probes = 0;
            for (float offset : new float[] {.30f, .48f, .68f, .87f, 1.12f}) {
                int sample = x + side * Math.round(gap * offset);
                int bands = SingleShaftChords.thickNonHeadBands(gray, labels, width, height, sample, top, bottom, staff);
                if (bands > 2
                        || bands == 1 && hookBottom > hookTop
                                && SingleShaftChords.thickNonHeadBands(gray, labels, width, height, sample,
                                        hookTop, hookBottom, staff) == 1) return false;
                if (bands == 2) probes++;
            }
            if (probes >= 3) pair = true;
        }
        return pair;
    }

    static int beamsBeyondTremolo(
            byte[] gray, byte[] labels, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int[] stem =
                StemAttachmentEvidence.attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold);
        if (stem == null) return 0;
        int a = stem[1] - stem[2] * Math.round(gap * 2.3f),
                b = stem[1] + stem[2] * Math.round(gap * .6f);
        int top = Math.max(0, Math.min(a, b)),
                bottom = Math.min(height - 1, Math.max(a, b)),
                beams = 0;
        for (float offset : new float[] {-1.45f, -1.7f, 1.45f, 1.7f})
            beams =
                    Math.max(
                            beams,
                            SingleShaftChords.thickNonHeadBands(
                                    gray,
                                    labels,
                                    width,
                                    height,
                                    stem[0] + Math.round(gap * offset),
                                    top,
                                    bottom,
                                    staff));
        return Math.min(3, beams);
    }

    // A down flag and the preceding barline can thicken opposite ends
    // of a rule. Inspect only the two inner wings clear of both marks.
    private static boolean ruleInsideDownFlag(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, int[] stroke) {
        if (staff == null || stroke[5] != 1 || stroke[1] != 1 || gray == raw
                || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return false;
        int x = stroke[3], y = stroke[2];
        float gap = staff.pitchGap;
        if (gap < 10 || gap > 26 || x < gap || x + gap >= w || y < gap || y + gap >= h
                || stroke[4] - y < gap || Math.abs(y - staffRuleAt(staff, 3, x, w)) > gap * .2f)
            return false;
        if (!FlagRootStaffRule.matches(gray, w, h, y, x, gap, 145)
                || !FlagRootStaffRule.matches(raw, w, h, y, x, gap, 145)) return false;
        int radius = Math.round(.4f * gap), max = Math.round(.30f * gap);
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int dx = Math.round(.34f * gap); dx <= .76f * gap; dx++) {
                int dark = 0, ruled = 0;
                for (int v = y - radius; v <= y + radius; v++) {
                    int p = v * w + x + sign * dx;
                    if (Math.min(gray[p] & 255, raw[p] & 255) < 145) dark++;
                    if (Math.max(gray[p] & 255, raw[p] & 255) < 145
                            && labels[p] == OmrMeasurePostProcessor.STAFF) ruled++;
                }
                if (dark > max || ruled == 0) return false;
            }
        }
        return CurvedFlagEvidence.hasCurvedFlag(labels, gray, w, h, head, gap, x, stroke[4], false)
                && CurvedFlagEvidence.hasCurvedFlag(labels, raw, w, h, head, gap, x, stroke[4], false);
    }
}
