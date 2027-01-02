// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedOpenOval;
import static io.github.luckolite.interpreter.HollowHeadEvidence.hollowDyadBody;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class HollowChordRecovery {
    private HollowChordRecovery() {}

    static StemmedPair openSecondAt(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, int center, int mid, Staff staff) {
        float g = staff.pitchGap;
        if (center < 2 * g || center >= width - 2 * g || mid < 3 * g || mid >= height - 3 * g)
            return null;
        int start = Math.round(g), end = (int) Math.ceil(2.7f * g);
        int required = (int) Math.ceil(1.2f * g);
        int seam = -1, stem = 0, best = 0, possible = 0;
        for (int x = Math.round(center - .25f * g); x <= Math.round(center + .25f * g); x++) {
            for (int direction = -1; direction <= 1; direction += 2) {
                int hits = 0, ink = 0, visible = 0;
                // Skip the rest of a column once even an unbroken line would fall short.
                    for (int dy = start; dy < end && visible + end - dy >= required; dy++) {
                    int at = (mid - direction * dy) * width + x;
                    if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                    if (Math.min(gray[at] & 255, raw[at] & 255) < 155) visible++;
                    int value = Math.max(gray[at] & 255, raw[at] & 255);
                    if (value < 155) {
                        hits++;
                        ink += 255 - value;
                    }
                }
                if (visible >= required) {
                    if (possible == -direction) return null;
                    possible = direction;
                }
                if (hits < required) continue;
                if (ink > best) {
                    best = ink;
                    seam = x;
                    stem = direction;
                }
            }
        }
        if (stem == 0) return null;
        int mixed = 0, needed = (int) Math.ceil(.25f * g * g);
        for (int y = Math.round(mid - g); y <= mid + g && mixed < needed; y++) {
            for (int x = Math.round(seam - 1.15f * g); x <= seam + 1.15f * g; x++) {
                int at = y * width + x;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && Math.max(gray[at] & 255, raw[at] & 255) < 155) mixed++;
            }
        }
        if (mixed < needed) return null;
        float bottom = staff.pitchBottom + staff.pitchSlope * (seam - width * .5f);
        int near = Math.round((bottom - mid) * 2 / g - .5f);
        for (int offset = -1; offset <= 1; offset++) {
            int step = near + offset;
            if (step < -3 || step > 10) continue;
            float lower = bottom - step * .5f * g;
            if (Math.abs(lower - .25f * g - mid) > .36f * g) continue;
            // A wide stem can cover several columns. Try only positions on its printed shaft.
            int tolerance = Math.round(.1f * g);
            for (int phase = 0; phase <= 2 * tolerance; phase++) {
                int axis = seam + ((phase & 1) == 0 ? phase / 2 : -(phase + 1) / 2);
                if (phase != 0) {
                    int at = (mid - stem * Math.round(1.7f * g)) * width + axis;
                    if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST
                            || Math.max(gray[at] & 255, raw[at] & 255) >= 155) continue;
                }
                var left = openSecondMember(gray, raw, width, axis - .55f * g, lower, g);
                if (left == null) continue;
                var right = openSecondMember(gray, raw, width, axis + .55f * g, lower - .5f * g, g);
                if (right == null) continue;
                if ((step < -1 || step >= 9)
                        && !FilledHeadContours.ownedHeadLedger(gray, raw, width, height, (step & 1) == 0 ? left : right, g)) continue;
                return new StemmedPair(List.of(left, right), stem);
            }
        }
        return null;
    }

    /** Only accept a printed second attached to this axis, on both paper planes. */
    static boolean openSecondOnAxis(byte[] gray, byte[] raw, int width, int height, int axis,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        int radius = Math.round(.15f * gap);
        if (!(gap >= 12 && gap <= 36) || axis < gap * 2 || axis >= width - gap * 2) return false;
        for (int x = axis - radius; x <= axis + radius; x++) {
            int run = 0;
            for (int y = Math.round(staff.top()); y <= staff.bottom(); y++) {
                int at = y * width + x;
                run = Math.max(gray[at] & 255, raw[at] & 255) < 155 ? run + 1 : 0;
                if (run >= gap * 1.5f) break;
            }
            if (run < gap * 1.5f) continue;
            for (int step = -4; step <= 11; step++) {
                float lower = staff.bottom() - step * .5f * gap;
                if (lower < gap * 2 || lower >= height - gap) continue;
                if (openSecondMember(gray, raw, width, x - .55f * gap, lower, gap) != null
                        && openSecondMember(gray, raw, width, x + .55f * gap, lower - .5f * gap, gap) != null)
                    return true;
            }
        }
        return false;
    }

    /** Recover a lone open head split into symbol fragments at a capped shaft. */
    static void recoverIsolatedOpenHeads(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Staff> staffs, List<Component> symbols, List<Component> heads, Map<Component, Integer> shafts) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || labels.length != (long) width * height) return;
        boolean large = false;
        for (var staff : staffs) if (staff.pitchGap >= 16) large = true;
        if (!large) return;
        for (Component seed : symbols) {
            if (seed.area() < 40 || seed.maxX() - seed.minX() < 8) continue;
            Staff staff = nearestHeadStaff(staffs, seed.centerY());
            if (staff == null) continue;
            float g = staff.pitchGap;
            int w = seed.maxX() - seed.minX() + 1, h = seed.maxY() - seed.minY() + 1;
            if (g < 16 || g > 36 || w < .55f * g || w > 1.4f * g || h < .32f * g || h > 1.15f * g
                    || seed.area() < g * g * .14f || seed.area() > g * g * .55f
                    || seed.centerX() < 2 * g || seed.centerX() >= width - 2 * g
                    || seed.centerY() < 4.75f * g || seed.centerY() >= height - 4.75f * g) continue;
            float bottom = staff.pitchBottom + staff.pitchSlope * (seed.centerX() - width * .5f);
            // A bowl in a space can be tested for a clear outline between the staff rules.
            int step = Math.round((bottom - seed.centerY()) / g - .5f) * 2 + 1;
            if (step < 1 || step > 7) continue;
            int y = Math.round(bottom - step * .5f * g);
            if (Math.abs(seed.centerY() - y) > .38f * g) continue;
            // Both sides are possible until the shaft is traced. Reject opposing stems.
            int direction = 0, axis = -1, best = 0;
            for (int side = -1; side <= 1; side += 2) {
                for (int dx = Math.round(.32f * g); dx <= .78f * g; dx++) {
                    int x = Math.round(seed.centerX()) + side * dx;
                    int ink = 0;
                    for (int dy = Math.round(.8f * g); dy <= 3.3f * g; dy++) {
                        int at = (y - side * dy) * width + x;
                        int shade = Math.max(gray[at] & 255, raw[at] & 255);
                        if (shade >= 155 || labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) {
                            ink = 0;
                            break;
                        }
                        ink += 255 - shade;
                    }
                    if (ink == 0) continue;
                    if (direction == -side) {
                        best = -1;
                        break;
                    }
                    if (ink > best) {
                        best = ink;
                        axis = x;
                        direction = side;
                    }
                }
            }
            if (best <= 0) continue;
            boolean near = false;
            for (var head : heads)
                if (Math.abs(head.centerX() - seed.centerX()) < 1.65f * g
                        && Math.abs(head.centerY() - seed.centerY()) < 1.5f * g) {
                    near = true;
                    break;
                }
            if (near) continue;
            float center = axis - direction * .55f * g;
            Component recovered = openSecondMember(gray, raw, width, center, y, g);
            if (recovered == null || !isolatedHalfOutline(labels, gray, raw, width, recovered, direction, g)) continue;
            heads.add(recovered);
            shafts.put(recovered, direction);
        }
    }

    private static boolean isolatedHalfOutline(byte[] labels, byte[] gray, byte[] raw, int width,
            Component head, int side, float gap) {
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int mixed = 0, rim = 0;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int at = y * width + x;
                if (Math.max(gray[at] & 255, raw[at] & 255) >= 155) continue;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) mixed++;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) rim++;
            }
        if (mixed < .28f * gap * gap || rim < .018f * gap * gap) return false;
        for (int dy = -Math.round(1.25f * gap); dy <= 4.05f * gap; dy++) {
            float row = dy / gap;
            if (Math.abs(row - Math.round(row - .5f) - .5f) < .15f) continue;
            int y = cy - side * dy;
            for (int dx = -Math.round(.92f * gap); dx <= 1.19f * gap; dx++) {
                float column = dx / gap;
                if (Math.abs(row) <= .59f && Math.abs(column) < .69f) continue;
                if (row >= 0 && row < 3.68f && Math.abs(column - .55f) < .15f) continue;
                int at = y * width + cx + side * dx;
                if (Math.min(gray[at] & 255, raw[at] & 255) < 155) return false;
            }
        }
        return true;
    }

    private static Component openSecondMember(byte[] gray, byte[] raw, int width, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y), rx = Math.round(.55f * gap), ry = Math.round(.51f * gap);
        if (miniatureSlit(gray, width, cx, cy, gap) < 78
                || miniatureSlit(raw, width, cx, cy, gap) < 78) return null;
        var member = new Component(Math.round(.76f * gap * gap), cx - rx, cx + rx, cy - ry, cy + ry, x, y);
        return enclosedHollowInk(gray, width, member, true) && enclosedHollowInk(raw, width, member, true)
                ? member : null;
    }

    // At very small sizes a half-note bowl can be classified as an isolated symbol.
    // Require the shaft at the seam, two diagonally open bowls, and independent ink.
    static void recoverSmallHollowSeconds(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<Component> heads,
            List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (!sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) width * height) return;
        if (!MergedHeadGroups.hasCompactStaff(staffs)) return;
        int original = heads.size();
        for (int i = 0; i < original; i++) {
            var head = heads.get(i);
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.pitchGap;
            if (!(gap >= 5 && gap <= 8) || head.area() < .38f * gap * gap
                    || head.area() > 1.55f * gap * gap || head.maxX() - head.minX() + 1 > 1.75f * gap
                    || head.maxY() - head.minY() > 1.35f * gap
                    || head.centerX() < 3 * gap || head.centerX() >= width - 3 * gap
                    || head.centerY() < 4 * gap || head.centerY() >= height - 4 * gap) continue;
            for (int side = -1; side <= 1; side += 2) {
                int seam = -1, best = 0;
                for (int dx = 1; dx <= .95f * gap; dx++) {
                    int x = Math.round(head.centerX()) + side * dx;
                    int evidence = 0, ink = 0;
                    for (int dy = Math.round(1.1f * gap); dy <= 2.8f * gap; dy++) {
                        int p = (Math.round(head.centerY()) - side * dy) * width + x;
                        if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST
                                && (gray[p] & 255) < 200) {
                            evidence++;
                            ink += 255 - (gray[p] & 255);
                        }
                    }
                    if (evidence > gap * 1.2f && ink > best) {
                        seam = x;
                        best = ink;
                    }
                }
                if (seam < 0) continue;
                int x = seam + side * Math.round(.56f * gap);
                float ref = head.centerY();
                int y = Math.round(ref - side * gap * .5f);
                int dx = Math.round(.5f * gap), dy = Math.round(.43f * gap);
                int symbols = 0, ink = 0;
                for (int yy = y - dy; yy <= y + dy; yy++)
                    for (int xx = x - dx; xx <= x + dx; xx++) {
                        int at = yy * width + xx;
                        if ((gray[at] & 255) >= 175) continue;
                        if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                        ink++;
                    }
                if (symbols < .15f * gap * gap || ink < .42f * gap * gap) continue;
                int near = seam - side * Math.round(.56f * gap);
                if (miniatureSlit(gray, width, x, y, gap) < 55
                        || miniatureSlit(gray, width, near, Math.round(ref), gap) < 55
                        || raw != gray && (miniatureSlit(raw, width, x, y, gap) < 55
                                || miniatureSlit(raw, width, near, Math.round(ref), gap) < 55)) continue;
                boolean occupied = false;
                for (var other : heads)
                    if (other != head && Math.abs(other.centerX() - x) < .65f * gap
                            && Math.abs(other.centerY() - y) < .58f * gap) {
                        occupied = true;
                        break;
                    }
                if (occupied) continue;
                var found = new Component(ink, x - dx, x + dx, y - dy, y + dy, x, y);
                heads.add(found);
                recovered.add(found);
                halfShafts.put(found, side);
                break;
            }
        }
    }

    // A hollow notehead has a bright diagonal opening between two dark edges.
    // A solid head or a bright patch along just one edge cannot establish a companion.
    static int miniatureSlit(byte[] gray, int width, int x, int y, float gap) {
        return miniatureSlitAtRadius(gray, width, x, y, Math.round(.32f * gap));
    }

    static int miniatureSlitAtRadius(byte[] gray, int width, int x, int y, int r) {
        int best = 0;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                int light = 0, above = 0, below = 0;
                for (int dx = -r; dx <= r; dx++) {
                    int p = (y + oy - Math.round(dx * .54f)) * width + x + ox + dx;
                    light += gray[p] & 255;
                    above += gray[p - r * width] & 255;
                    below += gray[p + r * width] & 255;
                }
                best = Math.max(best, (light - Math.max(above, below)) / (r * 2 + 1));
            }
        }
        return best;
    }

    /** A column of independently printed dots can recover the hollow bodies on one capped chord stem. */
    // Open chords can leave one joined symbol mask or two isolated masks in alternate spaces.
    // Recover them before key detection can claim their local accidentals.
    static void recoverFragmentedHollowPairs(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<Component> symbols, List<Component> heads,
            List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (!sameRaster(gray, raw) || gray.length != (long) width * height) return;
        for (var symbol : symbols) {
            int dx = symbol.maxX() - symbol.minX() + 1, dy = symbol.maxY() - symbol.minY() + 1;
            if (dx < 12 || dy < dx * .58f || dy > 2 * dx || symbol.area() < dx * (float) dy * .2f) continue;
            var owner = nearestHeadStaff(staffs, symbol.centerY());
            if (owner == null) continue;
            float gap = owner.pitchGap;
            if (!(gap >= 12 && gap <= 40) || dx < gap || dx > 1.45f * gap
                    || dy < gap * .85f || dy > gap * 2.18f) continue;
            boolean split = dy < gap * 1.15f;
            if (!split && dy < dx) continue;
            int x = Math.round((symbol.minX() + symbol.maxX()) * .5f);
            float phase = split ? .5f : 0;
            float center = owner.bottom - (Math.round((owner.bottom - symbol.centerY()) / gap - phase) + phase) * gap;
            float offset = split ? gap : gap * .5f;
            int line = Math.round(split ? center - gap : center);
            if (x < gap || x + gap >= width || line < gap * 2 || line + gap * 2 >= height
                    || line - offset < owner.top - .7f * gap || line + offset > owner.bottom + .7f * gap) continue;
            if (split && Math.abs(center - symbol.centerY()) > gap * .18f) continue;
            var first = fragmentedHollowBody(labels, gray, raw, width, height, x,
                    Math.round(line - offset), gap);
            if (first == null || split && !fragmentedPartner(labels, width, x, Math.round(line - gap), gap)) continue;
            var second = fragmentedHollowBody(labels, gray, raw, width, height, x,
                    Math.round(line + offset), gap);
            if (second == null) continue;
            if (first.stem[2] != second.stem[2] || Math.abs(first.stem[0] - second.stem[0]) > gap * .15f
                    || Math.abs(first.stem[1] - second.stem[1]) > gap * .2f) continue;
            int shaft = first.stem[0], direction = first.stem[2], marked = 0;
            if (shaft <= 0 || shaft + 1 >= width || Math.abs(first.stem[1] - line) < gap * 2) continue;
            float start = offset + .65f * gap;
            if (split && (line < 2.5f * gap || line + 2.5f * gap >= height)) continue;
            for (int i = Math.round(start); i < offset + 1.5f * gap; i++) {
                int at = (line + direction * i) * width + shaft;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) marked++;
            }
            if (marked < .55f * gap) continue;
            boolean occupied = false;
            for (var head : heads)
                if (Math.abs(head.centerX() - x) < .85f * gap && Math.abs(head.centerY() - line) < offset + .7f * gap
                        && (head.area() > .20f * gap * gap
                            || split && Math.abs(head.centerY() - line) < .55f * gap)) occupied = true;
            if (occupied) continue;
            heads.removeIf(h -> Math.abs(h.centerX() - x) < .7f * gap && Math.abs(h.centerY() - line) < offset + .5f * gap);
            for (var body : List.of(first, second)) {
                heads.add(body.head);
                recovered.add(body.head);
                halfShafts.put(body.head, -body.stem[2]);
            }
        }
    }

    private static boolean fragmentedPartner(byte[] labels, int width, int x, int y, float gap) {
        int half = Math.round(.5f * gap), marked = 0;
        for (int row = y - half; row <= y + half; row++)
            for (int col = x - half; col <= x + half; col++)
                if (labels[row * width + col] == OmrMeasurePostProcessor.SYMBOL) marked++;
        return marked >= .3f * gap * gap;
    }

    private record FragmentedHollow(Component head, int[] stem) {}

    private static FragmentedHollow fragmentedHollowBody(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, int x, int y, float gap) {
        int dx = Math.round(.6f * gap), dy = Math.round(.46f * gap);
        int headMass = 0;
        for (int row = y - dy; row <= y + dy; row++)
            for (int col = x - dx; col <= x + dx; col++)
                if (labels[row * width + col] == OmrMeasurePostProcessor.NOTEHEAD) headMass++;
        if (headMass < gap * gap * .05f || headMass > gap * gap * .38f) return null;
        if (!pairedOvalCounter(gray, width, x, y, gap) || !pairedOvalCounter(raw, width, x, y, gap)) return null;
        var head = new Component(Math.round(.44f * gap * gap), x - dx, x + dx, y - dy, y + dy, x, y);
        var stem = dottedChordStem(gray, width, height, head, gap);
        var other = dottedChordStem(raw, width, height, head, gap);
        if (stem == null || other == null || stem[2] != other[2]
                || Math.abs(stem[0] - other[0]) > gap * .14f || Math.abs(stem[1] - other[1]) > gap * .19f
                || !printedOpenOval(labels, gray, width, height, head, gap)
                || !printedOpenOval(labels, raw, width, height, head, gap)) return null;
        return new FragmentedHollow(head, stem);
    }

    private static boolean pairedOvalCounter(byte[] plane, int width, int x, int y, float gap) {
        for (int side = -1; side <= 1; side++) {
            int dx = Math.round(.24f * gap * side), dy = -Math.round(.5f * dx);
            int at = (y + dy) * width + x + dx;
            int end = Math.round(gap * .58f);
            for (int d = -1; d <= 1; d += 2) {
                int i = 0;
                while (i < end && (plane[at + d * i * width] & 255) > 175) i++;
                if (i < .12f * gap || i > .38f * gap) return false;
                int start = i;
                while (i < end && (plane[at + d * i * width] & 255) < 180) i++;
                if (i - start < .09f * gap) return false;
            }
        }
        return true;
    }

    static void recoverDottedHollowBassChords(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<MeasureRegion> measures, List<Component> symbols,
            List<Component> heads, List<Component> recovered, Map<Component, Integer> halfShafts,
            Map<Component, HollowChordBody> dotted) {
        if (raw == null || gray == null) return;
        for (var staff : staffs) {
            float gap = staff.gap;
            if (staff.count != 2 || staff.index != 1 || gap < 14 || gap > 34) continue;
            for (var bar : measures) {
                if (staff.top < bar.top() * height || staff.bottom > bar.bottom() * height) continue;
                int left = Math.round(bar.left() * width + gap * 1.65f);
                int right = Math.min(Math.round(bar.right() * width), left + Math.round(gap * 3.7f));
                int top = Math.max(0, Math.round(staff.top - gap * .48f));
                int bottom = Math.min(height - 1, Math.round(staff.bottom + gap * 1.4f));
                if (left < 1 || right >= width - 1 || right - left < gap * 2) continue;
                long seeds = symbols.stream().filter(sym -> sym.centerX() >= left && sym.centerX() <= right
                        && sym.centerY() >= top && sym.centerY() <= bottom && dottedChordMark(sym, gap))
                        .limit(2).count();
                if (seeds < 2) continue;
                var marks = DetachedDotEvidence.darkDotComponentsInBox(gray, width, left, right, top, bottom, gap, 165).stream()
                        .filter(dot -> dottedChordMark(dot, gap)).toList();
                if (marks.size() < 3 || marks.size() > 12) continue;
                List<HollowChordBody> proof = List.of();
                for (var anchor : marks) {
                    var column = marks.stream().filter(dot -> Math.abs(dot.centerX() - anchor.centerX()) <= gap * .18f)
                            .sorted(Comparator.comparingDouble(Component::centerY)).toList();
                    if (column.size() < 3 || column.size() > 5) continue;
                    // A second row of marks owns double-dot rhythm, outside this proof.
                    if (column.stream().allMatch(dot -> marks.stream().anyMatch(other ->
                            other.centerX() - dot.centerX() >= gap * .32f
                                    && other.centerX() - dot.centerX() <= gap * .95f
                                    && Math.abs(other.centerY() - dot.centerY()) <= gap * .18f))) continue;
                    if (!proof.isEmpty()) continue;
                    if (raw != gray && !confirmedDotColumn(raw, width, left, right, top, bottom, gap, column)) continue;
                    var picks = new ArrayList<List<HollowChordBody>>(column.size());
                    for (var dot : column)
                        picks.add(hollowChordBodies(labels, gray, raw, width, height, dot, gap));
                    var paths = new ArrayList<List<HollowChordBody>>();
                    matchHollowChord(picks, 0, new ArrayList<>(), paths, gap);
                    proof = paths.stream().max(Comparator.comparingDouble(path ->
                            path.stream().mapToDouble(HollowChordBody::score).sum())).orElse(List.of());
                }
                if (proof.isEmpty()) continue;
                for (var body : proof) {
                    Component head = body.head();
                    heads.removeIf(old -> Math.abs(old.centerX() - head.centerX()) < gap * .84f
                            && Math.abs(old.centerY() - head.centerY()) < gap * .61f);
                    heads.add(head);
                    recovered.add(head);
                    halfShafts.put(head, -body.stem()[2]);
                    dotted.put(head, body);
                }
            }
        }
    }

    static boolean dottedHollowChordOwnsRest(ScoreRestEvent rest, List<DetectedNote> notes,
            java.util.Set<Component> dottedHeads, List<MeasureRegion> measures, byte[] gray, byte[] raw,
            int width, int height) {
        if (dottedHeads.isEmpty() || rest.isFullMeasure() || rest.durationBeats() != 1
                || rest.staffIndex() != 1 || rest.staffCount() != 2) return false;
        var bar = measures.get(rest.measureIndex());
        float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
        float center = rest.pageY() * height, half = rest.pageHeight() * height / 2;
        int members = 0;
        float top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY, gap = 0;
        for (var note : notes) {
            var event = note.event();
            if (event.measureIndex() != rest.measureIndex() || event.staffIndex() != rest.staffIndex()
                    || event.staffCount() != rest.staffCount() || !dottedHeads.contains(note.head())) continue;
            float distance = note.head().centerX() - x;
            if (distance < note.staffGap() * 1.25f || distance > note.staffGap() * 2.65f) continue;
            top = Math.min(top, note.head().centerY());
            bottom = Math.max(bottom, note.head().centerY());
            gap = note.staffGap();
            members++;
        }
        return members >= 3 && half >= gap && half <= gap * 1.9f
                && ScoreArpeggioDetector.ownsQuarterRestBesideChord(
                        gray, width, height, x, center - half, center + half, top, bottom, gap)
                && (raw == gray || ScoreArpeggioDetector.ownsQuarterRestBesideChord(
                        raw, width, height, x, center - half, center + half, top, bottom, gap));
    }

    static boolean retainsProvedChordDot(HollowChordBody body, ScoreNoteEvent note,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<Component> accidentals,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        if (body == null || note.augmentationDots() != 1 || gray == null || raw == null) return false;
        Component dot = body.dot();
        boolean competing = false;
        for (var accidental : accidentals) {
            if (dot.centerX() < accidental.minX() || dot.centerX() > accidental.maxX()
                    || dot.centerY() < accidental.minY() || dot.centerY() > accidental.maxY()) continue;
            if (!accidentalReusesChordDot(gray, width, height, accidental, dot, body.stem()[0], gap)
                    || raw != gray && !accidentalReusesChordDot(
                            raw, width, height, accidental, dot, body.stem()[0], gap)) return false;
            competing = true;
        }
        if (!competing) return false;
        for (var rest : rests) {
            if (rest.measureIndex() != note.measureIndex() || rest.staffIndex() != note.staffIndex()
                    || rest.staffCount() != note.staffCount()) continue;
            var bar = measures.get(rest.measureIndex());
            float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (Math.abs(dot.centerX() - x) <= gap * .65f
                    && Math.abs(dot.centerY() - rest.pageY() * height) <= rest.pageHeight() * height * .5f)
                return false;
        }
        return true;
    }

    /** Once the measured rule and chord shaft are accounted for, the claim must be the same dot. */
    private static boolean accidentalReusesChordDot(byte[] gray, int width, int height,
            Component claim, Component dot, int shaftX, float gap) {
        int flank = Math.round(gap), pad = Math.max(1, Math.round(gap * .09f));
        int shaftRadius = Math.max(1, Math.round(gap * .14f));
        if (gap < 8 || claim.minX() < flank || claim.maxX() + flank >= width
                || claim.minY() < 0 || claim.maxY() >= height || gray.length != (long) width * height
                || claim.maxX() - claim.minX() + 1 > gap * 1.45f
                || claim.maxY() - claim.minY() + 1 > gap * 1.45f
                || Math.abs(claim.area() - dot.area()) > gap * gap * .03f
                || claim.minX() > dot.minX() + pad || claim.maxX() < dot.maxX() - pad
                || claim.minY() > dot.minY() + pad || claim.maxY() < dot.maxY() - pad
                || AccidentalDotInk.matches(
                        gray, width, height, dot.minX(), dot.minY(), dot.maxX(), dot.maxY(), gap)) return false;
        int matching = 0, extras = 0;
        for (int y = claim.minY(); y <= claim.maxY(); y++) {
            int at = y * width;
            int left = 0, right = 0;
            for (int d = 1; d <= flank; d++) {
                if ((gray[at + claim.minX() - d] & 255) < 185) left++;
                if ((gray[at + claim.maxX() + d] & 255) < 185) right++;
            }
            if (Math.min(left, right) >= flank * .52f) continue;
            for (int x = claim.minX(); x <= claim.maxX(); x++) {
                if ((gray[at + x] & 255) >= 165 || Math.abs(shaftX - x) <= shaftRadius) continue;
                if (x >= dot.minX() - pad && x <= dot.maxX() + pad
                        && y >= dot.minY() - pad && y <= dot.maxY() + pad) matching++;
                else if (++extras > Math.max(1, Math.round(dot.area() * .045f))) return false;
            }
        }
        return matching >= dot.area() * .80f;
    }

    private static boolean confirmedDotColumn(byte[] raw, int width, int left, int right, int top,
            int bottom, float gap, List<Component> column) {
        var marks = DetachedDotEvidence.darkDotComponentsInBox(raw, width, left, right, top, bottom, gap, 165);
        for (var dot : column)
            if (marks.stream().noneMatch(other -> dottedChordMark(other, gap)
                    && Math.abs(other.centerX() - dot.centerX()) <= gap * .17f
                    && Math.abs(other.centerY() - dot.centerY()) <= gap * .17f)) return false;
        return true;
    }

    private static boolean dottedChordMark(Component dot, float gap) {
        int w = dot.maxX() - dot.minX() + 1, h = dot.maxY() - dot.minY() + 1;
        return w >= gap * .31f && h >= gap * .31f && w <= gap * .63f && h <= gap * .63f
                && Math.max(w, h) <= Math.min(w, h) * 1.37f && dot.area() >= w * h * .56f;
    }

    private static List<HollowChordBody> hollowChordBodies(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component dot, float gap) {
        var scores = new ArrayList<HollowChordBody>();
        int stride = Math.max(1, Math.round(gap * .08f));
        int center = Math.round(dot.centerX() - gap * 1.48f), radius = Math.round(gap * .19f);
        for (int y = Math.round(dot.centerY() - gap * .65f);
                y <= Math.round(dot.centerY() + gap * .65f); y += stride) {
            for (int x = center - radius; x <= center + radius; x += stride) {
                float source = hollowChordBodyScore(gray, width, height, x, y, gap);
                if (source < .60f) continue;
                float other = raw == gray ? source : hollowChordBodyScore(raw, width, height, x, y, gap);
                if (other < .60f) continue;
                int l = Math.round(x - gap * .70f), r = Math.round(x + gap * .70f);
                int t = Math.round(y - gap * .55f), b = Math.round(y + gap * .55f);
                var head = new Component(Math.round(gap * gap * .44f), l, r, t, b, x, y);
                int[] stem = dottedChordStem(gray, width, height, head, gap);
                if (stem == null || !freeChordStemTip(gray, width, height, head, gap, stem)) continue;
                if (raw != gray) {
                    int[] rawStem = dottedChordStem(raw, width, height, head, gap);
                    if (rawStem == null || rawStem[2] != stem[2]
                            || Math.abs(rawStem[0] - stem[0]) > gap * .14f
                            || Math.abs(rawStem[1] - stem[1]) > gap * .19f
                            || !freeChordStemTip(raw, width, height, head, gap, rawStem)) continue;
                }
                if (!printedOpenOval(labels, gray, width, height, head, gap)) continue;
                scores.add(new HollowChordBody(head, dot, stem,
                        Math.min(source, other) - .04f * Math.abs(y - dot.centerY()) / gap));
            }
        }
        scores.sort(Comparator.comparingDouble(HollowChordBody::score).reversed());
        var distinct = new ArrayList<HollowChordBody>();
        for (var candidate : scores) {
            if (distinct.stream().anyMatch(other -> Math.abs(other.head().centerY() - candidate.head().centerY())
                    <= gap * .31f)) continue;
            distinct.add(candidate);
            if (distinct.size() == 3) break;
        }
        return distinct;
    }

    private static void matchHollowChord(List<List<HollowChordBody>> choices, int dot,
            List<HollowChordBody> chain, List<List<HollowChordBody>> paths, float gap) {
        if (dot == choices.size()) {
            paths.add(List.copyOf(chain));
            return;
        }
        for (var entry : choices.get(dot)) {
            if (!chain.isEmpty()) {
                var first = chain.get(0);
                var prior = chain.get(chain.size() - 1);
                if (entry.head().centerY() - prior.head().centerY() < gap * .70f
                        || Math.abs(entry.head().centerX() - first.head().centerX()) > gap * .24f
                        || entry.stem()[2] != first.stem()[2]
                        || Math.abs(entry.stem()[0] - first.stem()[0]) > gap * .14f
                        || Math.abs(entry.stem()[1] - first.stem()[1]) > gap * .21f) continue;
            }
            chain.add(entry);
            matchHollowChord(choices, dot + 1, chain, paths, gap);
            chain.remove(chain.size() - 1);
        }
    }

    private static int[] dottedChordStem(byte[] gray, int width, int height, Component head, float gap) {
        // The head nearest the common cap can have a shorter visible stem than its siblings.
        return StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap,
                Math.max(1, Math.round(gap * .16f)), 170, 9, null, 1.85f);
    }

    private static boolean freeChordStemTip(byte[] gray, int width, int height,
            Component head, float gap, int[] stem) {
        int x = stem[0], y = stem[1], dir = stem[2];
        if (x < gap || x + gap >= width || y < gap || y + gap >= height
                || (y - head.centerY()) * dir < gap * 1.6f) return false;
        int start = Math.max(2, Math.round(gap * .20f)), finish = Math.round(gap * .76f);
        for (int atY = y - Math.round(gap * .45f); atY <= y + Math.round(gap * .45f); atY++) {
            for (int side : new int[] {-1, 1}) {
                int ink = 0;
                for (int i = start; i <= finish; i++)
                    if ((gray[atY * width + x + side * i] & 255) < 170) ink++;
                if (ink >= (finish - start + 1) * .64f) return false;
            }
        }
        return true;
    }

    /** A clipped semantic fragment can put the lower member of a ruled hollow third in the next space. */
    static float[] recenterRuledBassHalf(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float staffBottom, float gap, int step) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 25 || step < 1 || step > 5
                || (step & 1) == 0 || head.maxY() - head.minY() > gap * .75f
                || head.maxX() - head.minX() > gap * 1.28f) return null;
        float rule = staffBottom - (step + 1) * gap / 2;
        float below = head.centerY() - rule;
        if (below < gap * .24f || below > gap * .42f
                || head.minY() < rule - gap * .08f || head.minY() > rule + gap * .19f) return null;
        var shape = pairedRuledHalfBody(gray, raw, width, height, head.centerX(), rule, gap);
        if (shape == null) return null;
        var down = PairedTremoloInk.stem(gray, width, height, shape[0], shape[1], gap, -1, 195);
        var rawDown = PairedTremoloInk.stem(raw, width, height, shape[0], shape[1], gap, -1, 195);
        if (!joinedRuledHalfShaft(down, rawDown, gap)
                || shape[0] - down.x() < gap * .40f || shape[0] - down.x() > gap * .72f
                || down.endY() - shape[1] < 2.6f * gap || down.endY() - shape[1] > 3.7f * gap) return null;
        Component partner = null;
        for (var candidate : heads) {
            if (candidate == head || Math.abs(candidate.centerX() - shape[0]) > gap * .29f
                    || Math.abs(candidate.centerY() - (rule - gap)) > gap * .25f
                    || !PrintedCadenceDurations.hollowPocket(gray, width, height, candidate.centerX(), candidate.centerY(), gap)
                    || !PrintedCadenceDurations.hollowPocket(raw, width, height, candidate.centerX(), candidate.centerY(), gap)
                    || !joinedRuledHalfShaft(rawDown,
                            PairedTremoloInk.stem(raw, width, height, candidate.centerX(), candidate.centerY(), gap, -1, 195),
                            gap)) continue;
            if (partner != null) return null;
            partner = candidate;
        }
        return partner == null ? null : shape;
    }

    private static boolean joinedRuledHalfShaft(PairedTremoloInk.Stem a, PairedTremoloInk.Stem b, float gap) {
        return a != null && b != null && Math.abs(a.x() - b.x()) <= gap * .16f
                && Math.abs(a.endY() - b.endY()) <= gap * .20f;
    }

    static float[] pairedRuledHalfBody(byte[] gray, byte[] raw, int width, int height,
            float x, float rule, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height
                || !(gap >= 12 && gap <= 25)) return null;
        int center = Math.round(x), row = Math.round(rule);
        int xRadius = Math.round(gap * .24f), yRadius = Math.round(gap * .11f);
        float best = .60f;
        float[] answer = null;
        for (int y = row - yRadius; y <= row + yRadius; y++) {
            if (!FlagRootStaffRule.matches(gray, width, height, y, center, gap, 188)
                    || !FlagRootStaffRule.matches(raw, width, height, y, center, gap, 188)) continue;
            for (int column = center - xRadius; column <= center + xRadius; column++) {
                float score = Math.min(hollowChordBodyScore(gray, width, height, column, y, gap),
                        hollowChordBodyScore(raw, width, height, column, y, gap));
                if (score <= best) continue;
                best = score;
                answer = new float[]{column, y};
            }
        }
        return answer;
    }

    private static float hollowChordBodyScore(byte[] gray, int width, int height,
            int x, int y, float gap) {
        int flank = Math.round(gap), rx = Math.round(gap * .84f), ry = Math.round(gap * .90f);
        if (x < flank * 2 || x + flank * 2 >= width || y < ry || y + ry >= height) return 0;
        int[] dark = new int[4], ring = new int[4];
        int paper = 0, core = 0, outside = 0, outer = 0;
        float xScale = 1f / (gap * .72f), yScale = 1f / (gap * .49f);
        for (int dy = -ry; dy <= ry; dy++) {
            int at = (y + dy) * width + x;
            int left = 0, right = 0;
            for (int dx = flank; dx < 2 * flank; dx++) {
                if ((gray[at - dx] & 255) < 185) left++;
                if ((gray[at + dx] & 255) < 185) right++;
            }
            if (left >= flank * .76f && right >= flank * .76f) continue;
            for (int dx = -rx; dx <= rx; dx++) {
                float u = dx * xScale, v = (dy + dx * .48f) * yScale, radius = u * u + v * v;
                int value = gray[at + dx] & 255;
                if (radius < .42f) {
                    core++;
                    if (value >= 190) paper++;
                } else if (radius >= .52f && radius <= 1.15f) {
                    int quadrant = (u > 0 ? 2 : 0) + (v > 0 ? 1 : 0);
                    ring[quadrant]++;
                    if (value < 165) dark[quadrant]++;
                } else if (radius >= 1.30f && radius <= 1.92f) {
                    outer++;
                    if (value < 165) outside++;
                }
            }
        }
        if (core < gap * gap * .15f || paper < core * .67f) return 0;
        float minimum = 1, total = 0;
        for (int q = 0; q < 4; q++) {
            if (ring[q] < gap * gap * .06f || dark[q] < ring[q] * .37f) return 0;
            float fraction = (float) dark[q] / ring[q];
            minimum = Math.min(minimum, fraction);
            total += fraction;
        }
        return .5f * paper / core + .1375f * total + .15f * minimum
                - .3f * outside / Math.max(1, outer);
    }

    /** One anchored flag can belong to a filled ledger triad with a left-displaced lower second. */
    static OpeningBassFlagChord openingBassFlagChord(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component parent, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures, ExactComponentMembers.Collector collector) {
        if (gray == raw || !sameRaster(gray, raw)) return null;
        var staff = nearestHeadStaff(staffs, parent.centerY());
        if (staff == null || staff.count != 2 || staff.index != 1) return null;
        float gap = staff.pitchGap;
        int span = parent.maxX() - parent.minX() + 1, heightOfHead = parent.maxY() - parent.minY() + 1;
        if (gap < 12 || gap > 25 || span < gap * 1.72f || span > gap * 2.42f
                || heightOfHead < gap * 1.37f || heightOfHead > gap * 1.91f
                || parent.centerY() > staff.top || parent.centerY() < staff.top - gap * 1.1f) return null;
        int bar = ScoreGeometry.containingMeasureForStaff(measures, parent.centerX() / width, parent.centerY() / height, staff, height);
        if (bar < 0) return null;
        var bounds = measures.get(bar);
        float inset = parent.centerX() - bounds.left() * width;
        if (inset < gap * .82f || inset > gap * 1.90f) return null;
        var frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, parent);
        gap = frame[1];
        float ledger = frame[0] - gap * 5;
        int cut = (parent.minX() + parent.maxX()) / 2;
        var lower = CompactLedgerSteps.horizontalHeadSlice(labels, width, parent, parent.minX(), cut);
        var middle = CompactLedgerSteps.horizontalHeadSlice(labels, width, parent, cut + 1, parent.maxX());
        if (lower == null || middle == null || Math.abs(middle.centerY() - ledger) > gap * .24f
                || lower.centerY() - middle.centerY() < gap * .36f || lower.centerY() - middle.centerY() > gap * .70f
                || middle.centerX() - lower.centerX() < gap * .83f || middle.centerX() - lower.centerX() > gap * 1.23f
                || !pairedFilledOpeningHead(gray, raw, width, height, lower, gap)
                || !pairedFilledOpeningHead(gray, raw, width, height, middle, gap)) return null;
        Component upper = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - middle.centerX()) > gap * .22f
                    || Math.abs(middle.centerY() - peer.centerY() - gap * 2) > gap * .29f
                    || !pairedFilledOpeningHead(gray, raw, width, height, peer, gap)) continue;
            if (upper != null) return null;
            upper = peer;
        }
        if (upper == null || !openingBassFlagShaft(labels, gray, raw, width, height, lower, middle, upper, gap))
            return null;
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return null;
        lower = CompactLedgerSteps.horizontalHeadSlice(labels, width, parent, parent.minX(), cut, lineage);
        middle = CompactLedgerSteps.horizontalHeadSlice(labels, width, parent, cut + 1, parent.maxX(), lineage);
        return lineage.commit(List.of(lower, middle)) ? new OpeningBassFlagChord(lower, middle, upper) : null;
    }

    private static boolean pairedFilledOpeningHead(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        return FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                && FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap);
    }

    static boolean openingBassFlagAt(byte[] gray, byte[] raw, int width, int height,
            float x, float lowY, float middleY, float upperY, float gap) {
        int center = Math.round(x), radius = Math.round(gap * .53f), halfHeight = Math.round(gap * .42f);
        var low = hollowDyadBody(center - Math.round(gap), Math.round(lowY), radius, halfHeight);
        var middle = hollowDyadBody(center, Math.round(middleY), radius, halfHeight);
        var upper = hollowDyadBody(center, Math.round(upperY), radius, halfHeight);
        return openingBassFlagShaft(null, gray, raw, width, height, low, middle, upper, gap);
    }

    private static boolean openingBassFlagShaft(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component lower, Component middle, Component upper, float gap) {
        int begin = Math.round(lower.centerY() + gap * .94f);
        int firstTip = Math.round(lower.centerY() + gap * 3.16f);
        int lastTip = Math.round(lower.centerY() + gap * 3.66f);
        int firstAxis = Math.round(middle.centerX() - gap * .65f);
        int lastAxis = Math.round(middle.centerX() - gap * .40f);
        if (firstAxis < gap || lastAxis + gap * 2 >= width || upper.centerY() < gap
                || lastTip + gap >= height) return false;
        for (int axis = firstAxis; axis <= lastAxis; axis++) {
            if (Math.abs(axis - upper.minX()) > gap * .22f
                    || !openingFlagShaftRun(gray, width, axis, lower, middle, upper, gap)
                    || !openingFlagShaftRun(raw, width, axis, lower, middle, upper, gap)) continue;
            for (int tip = firstTip; tip <= lastTip; tip++)
                if (BassDyadRecovery.oneTerminalFlagRoot(gray, width, axis, begin, tip, gap)
                        && BassDyadRecovery.oneTerminalFlagRoot(raw, width, axis, begin, tip, gap)
                        && CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, middle, gap, axis, tip, false, true)
                        && CurvedFlagEvidence.hasCurvedFlag(null, raw, width, height, middle, gap, axis, tip, false, true))
                    return true;
        }
        return false;
    }

    private static boolean openingFlagShaftRun(byte[] ink, int width, int axis,
            Component lower, Component middle, Component upper, float gap) {
        return ShadedLedgerRule.shaftBetween(ink, width, axis,
                        upper.centerY() + gap * .67f, middle.centerY() - gap * .61f, gap, .56f)
                && ShadedLedgerRule.shaftBetween(ink, width, axis,
                        lower.centerY() + gap * .63f, lower.centerY() + gap * 1.76f, gap, .56f);
    }

    /** Split the lower displaced member from a ledger half chord only on its common downshaft. */
    static DisplacedLedgerHalf displacedLedgerHalf(byte[] gray, byte[] raw, int width, int height,
            Component joined, List<Component> heads, float bottom, float gap, int step) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 25 || step < 9 || step > 10) return null;
        float first = bottom - 5 * gap;
        if (Math.abs(joined.centerY() - first) > gap * .28f) return null;
        DisplacedLedgerHalf found = null;
        for (var high : heads) {
            if (high == joined || Math.abs(high.centerX() - joined.centerX()) > gap * .49f
                    || Math.abs(high.centerY() - (first - 2 * gap)) > gap * .25f) continue;
            int x = Math.round(high.centerX()), wing = Math.round(gap * .43f);
            if (x - 3 * gap < 0 || x + 2 * gap >= width || first - 3 * gap < 0
                    || first + 5 * gap >= height) continue;
            float ledger = 0;
            boolean ruled = true;
            for (int i = 0; i < 3; i++) {
                float y = first - i * gap;
                var anchor = hollowDyadBody(x, Math.round(y), wing, Math.round(gap * .39f));
                float a = LedgerLineEvidence.printedLedgerLine(gray, width, height, anchor, y, gap, true);
                float b = LedgerLineEvidence.printedLedgerLine(raw, width, height, anchor, y, gap, true);
                if (!(Math.abs(a - b) <= gap * .16f)) {
                    ruled = false;
                    break;
                }
                if (i == 0) ledger = (a + b) * .5f;
            }
            if (!ruled
                    || !PrintedCadenceDurations.hollowPocket(gray, width, height, x, ledger, gap)
                    || !PrintedCadenceDurations.hollowPocket(raw, width, height, x, ledger, gap)
                    || !PrintedCadenceDurations.hollowPocket(gray, width, height, high.centerX(), high.centerY(), gap)
                    || !PrintedCadenceDurations.hollowPocket(raw, width, height, high.centerX(), high.centerY(), gap))
                continue;
            var firstGray = PairedTremoloInk.stem(gray, width, height, x, ledger, gap, -1, 195);
            var firstRaw = PairedTremoloInk.stem(raw, width, height, x, ledger, gap, -1, 195);
            if (!BassVoiceRecovery.sameHalfChordShaft(firstGray, firstRaw, gap)
                    || !BassVoiceRecovery.sameHalfChordShaft(firstGray,
                            PairedTremoloInk.stem(gray, width, height, high.centerX(), high.centerY(), gap, -1, 195), gap)
                    || !BassVoiceRecovery.sameHalfChordShaft(firstRaw,
                            PairedTremoloInk.stem(raw, width, height, high.centerX(), high.centerY(), gap, -1, 195), gap)
                    || firstGray.endY() - ledger < gap * 3.65f || firstGray.endY() - ledger > gap * 4.65f)
                continue;
            var low = displacedHalfSpaceBody(gray, raw, width, height,
                    (firstGray.x() + firstRaw.x()) * .5f, ledger + gap * .51f, gap);
            if (low == null || Math.abs(low[1] - (bottom - 4.5f * gap)) > gap * .24f) continue;
            var lower = hollowDyadBody(Math.round(low[0]), Math.round(low[1]), wing, Math.round(gap * .44f));
            if (heads.stream().anyMatch(n -> n != joined && n.centerX() < joined.centerX()
                    && Math.abs(n.centerX() - lower.centerX()) <= gap * .30f
                    && Math.abs(n.centerY() - lower.centerY()) <= gap * .29f)) continue;
            if (found != null) return null;
            found = new DisplacedLedgerHalf(lower, ledger);
        }
        return found;
    }

    static float[] displacedHalfSpaceBody(byte[] gray, byte[] raw, int width, int height,
            float shaft, float expectedY, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height
                || !(gap >= 12 && gap <= 25)) return null;
        int x = Math.round(shaft - .47f * gap), y = Math.round(expectedY);
        int xr = Math.round(.16f * gap), yr = Math.round(.14f * gap);
        float best = .68f;
        float[] found = null;
        for (int row = y - yr; row <= y + yr; row++) {
            for (int column = x - xr; column <= x + xr; column++) {
                float strength = Math.min(hollowChordBodyScore(gray, width, height, column, row, gap),
                        hollowChordBodyScore(raw, width, height, column, row, gap));
                if (strength <= best
                        || !PrintedCadenceDurations.hollowPocket(gray, width, height, column, row, gap)
                        || !PrintedCadenceDurations.hollowPocket(raw, width, height, column, row, gap)) continue;
                best = strength;
                found = new float[]{column, row};
            }
        }
        return found;
    }

    /** Labelled bottom-line half heads can own a second oval through the first ledger. */
    /** A filled quarter can stand left of the hollow third it shares with a second voice. */
    static void recoverOpposedBassLedgerHalf(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<MeasureRegion> measures,
            List<Component> heads, List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        int count = heads.size();
        for (int i = 0; i < count; i++) {
            var lower = heads.get(i);
            var staff = nearestHeadStaff(staffs, lower.centerY());
            if (staff == null || staff.count != 2 || staff.index != 1) continue;
            float gap = staff.pitchGap;
            if (gap < 12 || gap > 26 || lower.area() < gap * gap * .30f
                    || Math.abs(staff.top - lower.centerY() - gap * .30f) > gap * .33f) continue;
            float x = lower.centerX();
            float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, lower);
            gap = frame[1];
            if (gap < 12 || gap > 26 || !WrittenTwoBeatSpans.pairedOpenHalfAt(
                    gray, raw, width, height, x, lower.centerY(), gap)) continue;
            var preparedDown = attachedRawStem(gray, width, height, lower, gap);
            var originalDown = attachedRawStem(raw, width, height, lower, gap);
            if (preparedDown == null || originalDown == null
                    || preparedDown[2] != 1 || originalDown[2] != 1
                    || Math.abs(preparedDown[0] - originalDown[0]) > gap * .12f
                    || Math.abs(preparedDown[1] - originalDown[1]) > gap * .20f
                    || Math.abs(preparedDown[0] - lower.minX()) > gap * .20f
                    || preparedDown[1] - lower.centerY() < gap * 1.8f) continue;

            int bar = ScoreGeometry.containingMeasureForStaff(measures, x / width, lower.centerY() / height, staff, height);
            if (bar < 0 || HeaderHeadExclusions.sparseOvalBorrowsDivider(raw, gray, width, height,
                    measures, staffs, staff, lower, preparedDown)) continue;
            for (int j = 0; j < count; j++) {
                var quarter = heads.get(j);
                float dx = x - quarter.centerX(), dy = lower.centerY() - quarter.centerY();
                if (dx < gap * .86f || dx > gap * 1.30f || dy < gap * 1.0f || dy > gap * 1.30f
                        || Math.abs(frame[0] - quarter.centerY() - gap * 5.55f) > gap * .25f
                        || Math.abs(preparedDown[0] - quarter.maxX()) > gap * .24f
                        || ScoreGeometry.containingMeasureForStaff(measures, quarter.centerX() / width,
                                quarter.centerY() / height, staff, height) != bar
                        || !FilledHeadContours.printedFilledOval(gray, width, quarter, gap)
                        || !FilledHeadContours.printedFilledOval(raw, width, quarter, gap)) continue;
                var upper = hollowDyadBody(Math.round(x), Math.round(quarter.centerY()),
                        Math.round(gap * .62f), Math.round(gap * .61f));
                if (upper.minX() < gap || upper.maxX() + gap >= width
                        || upper.minY() < 0 || upper.maxY() >= height
                        || hasOpposedBassHalfHead(heads, upper, gap)
                        || !WrittenTwoBeatSpans.pairedOpenHalfAt(gray, raw, width, height,
                                upper.centerX(), upper.centerY(), gap)
                        || !printedOpenOval(labels, gray, width, height, upper, gap)
                        || !printedOpenOval(labels, raw, width, height, upper, gap)
                        || !opposedBassLedgerHalfInk(gray, width, height, upper, quarter,
                                frame[0], gap, preparedDown[0])
                        || !opposedBassLedgerHalfInk(raw, width, height, upper, quarter,
                                frame[0], gap, originalDown[0])) continue;
                heads.add(upper);
                recovered.add(upper);
                halfShafts.put(upper, -1);
                break;
            }
        }
    }

    private static boolean hasOpposedBassHalfHead(List<Component> heads, Component upper, float gap) {
        return heads.stream().anyMatch(head -> head.area() >= gap * gap * .23f
                && Math.abs(head.centerX() - upper.centerX()) < gap * .46f
                && Math.abs(head.centerY() - upper.centerY()) < gap * .39f);
    }

    private static boolean opposedBassLedgerHalfInk(byte[] ink, int width, int height,
            Component half, Component quarter, float staffBottom, float gap, int downAxis) {
        var up = attachedRawStem(ink, width, height, quarter, gap);
        if (up == null || up[2] != -1 || up[0] >= downAxis
                || downAxis - up[0] > gap * .26f || quarter.centerY() - up[1] < gap * 1.8f) return false;
        // The short ledger and adjacent quarter can provide an apparent diagonal aperture alone.
        // The far rim above the ledger must also be printed in each plane.
        int left = Math.round(half.centerX() + gap * .20f), right = half.maxX();
        int top = Math.round(half.centerY() - gap * .43f);
        int bottom = Math.round(half.centerY() + gap * .24f);
        int rows = 0;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) >= 165) continue;
                rows++;
                break;
            }
        }
        return rows >= gap * .32f
                && Float.isFinite(LedgerShaftOwnership.opposedUnisonLedger(ink, width, height, half, quarter, staffBottom, gap));
    }

    // A filled first-ledger head can absorb the upper rim of a hollow third.
    // The lower counter changes sides across its rule and closes above a free shaft.
    static boolean lowerLedgerCounter(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) w * h || !(gap >= 12 && gap <= 24
                && x > 2 * gap && x < w - 2 * gap && y > 2 * gap && y < h - 3 * gap)
                || !PrintedNoteValues.secondRails(gray, raw, w, h, x, y, gap)) return false;
        int shaft = 0;
        for (int dx = Math.round(.42f * gap); dx <= .8f * gap; dx++) {
            int hits = 0;
            for (int dy = Math.round(.6f * gap); dy <= 2.45f * gap; dy++) {
                int i = (y + dy) * w + x - dx;
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[i] & 255) < 185 && (raw[i] & 255) < 205) hits++;
            }
            shaft = Math.max(shaft, hits);
        }
        return shaft >= 1.58f * gap && ledgerCounterInk(gray, w, x, y, gap)
                && ledgerCounterInk(raw, w, x, y, gap);
    }

    private static boolean ledgerCounterInk(byte[] plane, int w, int x, int y, float gap) {
        int left = Math.round(.27f * gap), right = Math.round(.30f * gap);
        for (int side : new int[]{-1, 1}) {
            int rows = 0;
            for (int dy = Math.round(.14f * gap); dy <= .31f * gap; dy++) {
                int at = (y + side * dy) * w + x;
                int a = plane[at + side * right] & 255, b = plane[at - side * left] & 255;
                if (a < 150 && b > 180 && b - a > 65) rows++;
            }
            if (rows < gap * .13f) return false;
        }
        int rim = 0, foot = Math.round(.64f * gap);
        for (int dx = Math.round(-.34f * gap); dx <= .05f * gap; dx++) {
            int at = y * w + x + dx;
            if ((plane[at + Math.round(.39f * gap) * w] & 255) < 170
                    && (plane[at + foot * w] & 255) > 205) rim++;
        }
        return rim >= .23f * gap;
    }

    static void recoverFirstLedgerHalfCompanions(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Staff> staffs,
            List<Component> heads, List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (gray == null || raw == null) return;
        int originalCount = heads.size();
        for (int i = 0; i < originalCount; i++) {
            Component seed = heads.get(i);
            Staff staff = nearestHeadStaff(staffs, seed.centerY());
            if (staff == null || staff.index != 0 || staff.count != 2) continue;
            float[] track = staff.pitchTrack == null ? null : staff.pitchTrack.at(seed.centerX());
            float gap = track == null ? staff.gap : track[1];
            float staffBottom = track == null ? staff.bottom : track[0];
            if (Math.abs(seed.centerY() - staffBottom - gap) < .22f * gap
                    && seed.maxY() - seed.minY() >= 1.18f * gap && seed.maxY() - seed.minY() <= 1.7f * gap
                    && seed.maxX() - seed.minX() >= gap && seed.maxX() - seed.minX() <= 1.5f * gap) {
                int x = Math.round(seed.centerX()), y = Math.round(staffBottom + 2 * gap);
                if (lowerLedgerCounter(labels, gray, raw, width, height, x, y, gap)
                        && heads.stream().noneMatch(h -> Math.abs(h.centerX() - x) < .65f * gap
                                && Math.abs(h.centerY() - y) < .45f * gap)) {
                    int r = Math.round(.62f * gap), d = Math.round(.48f * gap);
                    int ink = 0;
                    for (int yy = y - d; yy <= y + d; yy++)
                        for (int xx = x - r; xx <= x + r; xx++)
                            if ((gray[yy * width + xx] & 255) < 170) ink++;
                    var lower = new Component(ink, x - r, x + r, y - d, y + d, x, y);
                    heads.add(lower);
                    recovered.add(lower);
                    halfShafts.put(lower, -1);
                }
                continue;
            }
            if (gap < 12 || gap > 40 || Math.abs(seed.centerY() - staffBottom) > gap * .24f
                    || seed.maxX() - seed.minX() + 1 < gap || seed.maxX() - seed.minX() + 1 > gap * 1.5f
                    || seed.maxY() - seed.minY() + 1 < gap * .7f
                    || seed.maxY() - seed.minY() + 1 > gap * 1.3f) continue;

            int seedPixel = Math.round(seed.centerY()) * width + Math.round(seed.centerX());
            if (labels[seedPixel] != OmrMeasurePostProcessor.NOTEHEAD) continue;
            float x = seed.centerX(), y = seed.centerY() + gap;
            int left = Math.round(x - gap * .68f), right = Math.round(x + gap * .68f);
            int top = Math.round(y - gap * .55f), bottom = Math.round(y + gap * .55f);
            if (left < 0 || right >= width || top < 0 || bottom >= height) continue;
            int symbol = 0, ink = 0, modelHead = 0;
            for (int yy = top; yy <= bottom; yy++) {
                for (int xx = left; xx <= right; xx++) {
                    int at = yy * width + xx;
                    if ((gray[at] & 255) >= 170) continue;
                    ink++;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbol++;
                    if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD
                            && Math.abs(yy - y) < gap * .35f) modelHead++;
                }
            }
            if (modelHead != 0 || ink < gap * gap * .32f || symbol * 5 < ink * 4
                    || !WholeHeadPocketEvidence.shortLedgerPocket(
                            gray, width, height, left, top, right, bottom, x, y, gap)
                    || (raw != gray && !WholeHeadPocketEvidence.shortLedgerPocket(
                            raw, width, height, left, top, right, bottom, x, y, gap))) continue;
            var lower = new Component(ink, left, right, top, bottom, x, y);
            if (!ownsFirstLedgerHalfShaft(gray, width, height, seed, lower, gap)
                    || (raw != gray && !ownsFirstLedgerHalfShaft(raw, width, height, seed, lower, gap))
                    || heads.stream().anyMatch(h -> Math.abs(h.centerX() - x) < gap * .55f
                            && Math.abs(h.centerY() - y) < gap * .4f)) continue;
            heads.add(lower);
            recovered.add(lower);
            halfShafts.put(lower, 1);
        }
    }

    /** A ledger or slur can absorb the upper hollow third of two opposed voices. */
    static Map<Component, Integer> recoverHollowLedgerThirds(byte[] labels, byte[] gray,
            byte[] raw, int width, int height, List<Staff> staffs, List<Component> heads,
            List<Component> recovered) {
        var result = new IdentityHashMap<Component, Integer>();
        if (!sameRaster(gray, raw) || gray == raw || staffs.size() < 2) return result;
        int count = heads.size();
        for (int i = 0; i < count; i++) {
            Component lower = heads.get(i);
            Staff staff = nearestHeadStaff(staffs, lower.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0) continue;
            float gap = staff.gap;
            if (gap < 14 || gap > 24 || lower.area() < gap * gap * .64f
                    || lower.maxX() - lower.minX() + 1 < gap * .96f
                    || lower.maxX() - lower.minX() + 1 > gap * 1.40f
                    || lower.centerY() > staff.top + gap * 1.25f || lower.centerY() < staff.top - gap * 2.9f)
                continue;
            float[] track = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, lower);
            gap = track[1];
            if (!(gap >= 14 && gap <= 24)) continue;
            float top = track[0] - gap * 4;
            float depth = (top - lower.centerY()) / gap;
            int step = 10 + Math.round(depth * 2);
            if (step < 10 || step > 14 || Math.abs(depth - (step - 10) * .5f) > .23f
                    || !hollowThirdBody(labels, gray, width, height, lower, gap)
                    || !hollowThirdBody(labels, raw, width, height, lower, gap)) continue;
            int[] down = attachedRawStem(gray, width, height, lower, gap);
            if (down == null || down[2] != 1 || down[0] > lower.centerX() - gap * .28f
                    || down[1] - lower.centerY() < gap * 2) continue;
            float y = lower.centerY() - gap * 1.10f;
            Component upper = null;
            boolean conflict = false;
            for (Component peer : heads) {
                if (Math.abs(peer.centerX() - lower.centerX()) > gap * .72f
                        || Math.abs(peer.centerY() - y) > gap * .44f || peer.area() < gap * gap * .14f) continue;
                if (upper != null || Math.abs(peer.centerX() - lower.centerX()) > gap * .21f
                        || Math.abs(peer.centerY() - y) > gap * .24f
                        || peer.area() < gap * gap * .55f) {
                    conflict = true;
                    break;
                }
                upper = peer;
            }
            if (conflict) continue;
            boolean missing = upper == null;
            if (missing) {
                int start = Math.round(y - gap * .55f);
                if (start < 0) continue;
                int end = Math.round(y + gap * .55f);
                int ink = 0;
                for (int row = start; row <= end; row++)
                    for (int x = lower.minX(); x <= lower.maxX(); x++)
                        if ((gray[row * width + x] & 255) < 165) ink++;
                upper = new Component(ink, lower.minX(), lower.maxX(), start, end, lower.centerX(), y);
            }
            float rule = upper.centerY() + ((step & 1) == 0 ? gap * .10f : gap * .52f);
            int stem = UpperLedgerChains.expandedDyadStem(gray, width, height, upper, gap);
            if (stem < 0 || Math.abs(stem - UpperLedgerChains.expandedDyadStem(raw, width, height, upper, gap)) > gap * .15f
                    || !UpperLedgerChains.attachedDyadLedgerWing(gray, width, height, upper, rule, gap)
                    || !UpperLedgerChains.attachedDyadLedgerWing(raw, width, height, upper, rule, gap)
                    || !hollowThirdBody(labels, gray, width, height, upper, gap)
                    || !hollowThirdBody(labels, raw, width, height, upper, gap)) continue;
            if (missing) {
                recovered.add(upper);
                heads.add(upper);
            }
            result.put(upper, step);
        }
        return result;
    }

    private static boolean hollowThirdBody(byte[] labels, byte[] plane, int width, int height,
            Component head, float gap) {
        return printedOpenOval(labels, plane, width, height, head, gap)
                && HollowLedgerCenter.straddlesShadedStaffRule(
                        plane, width, height, head.centerX(), head.centerY(), gap);
    }

    private static boolean ownsFirstLedgerHalfShaft(
            byte[] gray, int width, int height, Component seed, Component lower, float gap) {
        int[] upper = attachedRawStem(gray, width, height, seed, gap);
        int[] shaft = attachedRawStem(gray, width, height, lower, gap);
        return upper != null && shaft != null && upper[2] == -1 && shaft[2] == -1
                && Math.abs(upper[0] - shaft[0]) <= gap * .10f
                && Math.abs(upper[1] - shaft[1]) <= gap * .13f
                && lower.centerY() - shaft[1] <= gap * 5
                && enclosedHollowInk(gray, width, seed, true)
                && independentHollowContours(gray, width, height, lower, gap);
    }

    // A stem and an adjacent curved mark can enclose the space between
    // two staff rules. Preserve any independent head or printed central rim.
    static boolean ruleOnlySparsePocket(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Component box, float gap) {
        if (gray == source || !sameRaster(gray, source) || !sameRaster(gray, labels)
                || gray.length != (long) width * height || !(gap >= 5 && gap <= 40)) return false;
        int flank = Math.round(gap);
        if (box.minX() < flank || box.maxX() + flank >= width || box.minY() < 0 || box.maxY() >= height)
            return false;
        int center = (box.minX() + box.maxX()) / 2, radius = Math.round(.17f * gap);
        int first = -1, last = -1;
        for (int y = box.minY(); y <= box.maxY(); y++) {
            int row = y * width;
            boolean ink = false;
            int darkest = 255;
            for (int x = box.minX(); x <= box.maxX(); x++) {
                if (labels[row + x] == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if (Math.abs(x - center) <= radius) {
                    darkest = Math.min(darkest, source[row + x] & 255);
                    if ((gray[row + x] & 255) < 185 || darkest < 185) ink = true;
                }
            }
            if (!ink) continue;
            // A faded rule may cross the prepared ink threshold alone.
            // Require the original to continue at the same tone on both
            // sides, darker than the pocket, with a matching staff label.
            int limit = 185;
            if (darkest >= 185 && darkest <= 210
                    && (source[((box.minY() + box.maxY()) / 2) * width + center] & 255) >= darkest + 20
                    && (labels[row + center] == OmrMeasurePostProcessor.STAFF
                            || y > 0 && labels[row - width + center] == OmrMeasurePostProcessor.STAFF
                            || y + 1 < height && labels[row + width + center] == OmrMeasurePostProcessor.STAFF))
                limit = darkest + 5;
            int left = 0, right = 0;
            for (int d = 1; d <= flank; d++) {
                int l = row + box.minX() - d, r = row + box.maxX() + d;
                if ((gray[l] & 255) < 185 && (source[l] & 255) < limit) left++;
                if ((gray[r] & 255) < 185 && (source[r] & 255) < limit) right++;
            }
            if (left < .8f * flank || right < .8f * flank) return false;
            if (first < 0) first = y;
            last = y;
        }
        return first >= 0 && last - first >= .75f * gap && last - first <= 1.25f * gap;
    }

    static boolean independentHollowContours(
            byte[] gray, int width, int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        int flank = Math.max(1, Math.round(gap));
        if (head.minX() < flank || head.maxX() + flank >= width) return false;
        boolean[] leftRule = new boolean[h], rightRule = new boolean[h], rule = new boolean[h];
        for (int y = 0; y < h; y++) {
            int left = 0, right = 0;
            for (int d = 1; d <= flank; d++) {
                if ((gray[(head.minY() + y) * width + head.minX() - d] & 255) < 185) left++;
                if ((gray[(head.minY() + y) * width + head.maxX() + d] & 255) < 185) right++;
            }
            leftRule[y] = left >= flank * .8f;
            rightRule[y] = right >= flank * .8f;
            rule[y] = leftRule[y] && rightRule[y];
        }
        // A rule edge can be obscured on one side by the nearby glyph. Extend only
        // a bilaterally observed band through contiguous support on either flank.
        for (int y = 0; y < h; y++)
            if (rule[y]) {
                for (int yy = y - 1; yy >= 0 && (leftRule[yy] || rightRule[yy]); yy--)
                    rule[yy] = true;
                for (int yy = y + 1; yy < h && (leftRule[yy] || rightRule[yy]); yy++)
                    rule[yy] = true;
            }
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h], spans = new int[h];
        for (int seed = 0; seed < w * h; seed++) {
            if (seen[seed]
                    || (gray[(head.minY() + seed / w) * width + head.minX() + seed % w] & 255) < 185)
                continue;
            int size = 1, read = 0;
            boolean edge = false;
            seen[seed] = true;
            queue[0] = seed;
            while (read < size) {
                int at = queue[read++], x = at % w, y = at / w;
                edge |= x == 0 || x == w - 1 || y == 0 || y == h - 1;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                        int next = yy * w + xx;
                        if (!seen[next]
                                && (gray[(head.minY() + yy) * width + head.minX() + xx] & 255) >= 185) {
                            seen[next] = true;
                            queue[size++] = next;
                        }
                    }
            }
            if (!edge) for (int i = 0; i < size; i++) spans[queue[i] / w]++;
        }
        int first = -1, last = -1, peak = 0;
        for (int y = 0; y < h; y++)
            if (!rule[y] && spans[y] > 0) {
                if (first < 0) first = spans[y];
                last = spans[y];
                peak = Math.max(peak, spans[y]);
            }
        return first >= 0 && peak > first && peak > last;
    }

    /** A closed white pocket, not the exterior beside a diagonal tremolo stroke. */
    static boolean enclosedHollowInk(byte[] gray, int width, Component head) {
        return enclosedHollowInk(gray, width, head, false);
    }

    static boolean enclosedHollowInk(
            byte[] gray, int width, Component head, boolean interiorOnly) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1, total = 0;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int seed = 0; seed < w * h; seed++) {
            if (seen[seed]
                    || (gray[(head.minY() + seed / w) * width + head.minX() + seed % w] & 255) < 185)
                continue;
            int size = 1, read = 0;
            boolean edge = false;
            queue[0] = seed;
            seen[seed] = true;
            while (read < size) {
                int at = queue[read++], x = at % w, y = at / w;
                edge |= x == 0 || x == w - 1 || y == 0 || y == h - 1;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                        int next = yy * w + xx;
                        if (!seen[next]
                                && (gray[(head.minY() + yy) * width + head.minX() + xx] & 255) >= 185) {
                            seen[next] = true;
                            queue[size++] = next;
                        }
                    }
            }
            if (!edge && size >= 2) {
                if (!interiorOnly) total += size;
                else
                    for (int i = 0; i < size; i++) {
                        int x = head.minX() + queue[i] % w, y = head.minY() + queue[i] / w;
                        // Adjacent filled heads can enclose an exterior corner. Only the
                        // central oval supplies this ruled-head recovery evidence.
                        if (Math.abs(x - head.centerX()) <= w * .3f
                                && Math.abs(y - head.centerY()) <= h * .3f) total++;
                    }
            }
        }
        return total >= 5;
    }

    record OpeningBassFlagChord(Component lower, Component middle, Component upper) {}

    record DisplacedLedgerHalf(Component lower, float ledger) {}
}
