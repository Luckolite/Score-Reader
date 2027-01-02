// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.isNaturalGlyph;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.isSharpGlyph;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.WrittenAccidentalSelection.accidentalReferenceHead;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class DoubleSharpEvidence {
    private DoubleSharpEvidence() {}

    /** A two-plane compact cross must belong to a single, independently stemmed note. */
    static java.util.Set<Object> verifiedPrintedDoubleSharps(
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> accidentals,
            List<Component> heads,
            List<ScoreNoteEvent> notes,
            Map<Object, WrittenAccidentalChoice> choices,
            List<AccidentalCandidate> staffBoundCrosses) {
        var result =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<Object, Boolean>());
        if (labels == null
                || gray == null
                || source == null
                || labels.length != gray.length
                || gray.length != (long) width * height
                || source.length != gray.length
                || heads.size() != notes.size()) return result;
        if (!staffBoundCrosses.isEmpty()) {
            accidentals = new ArrayList<>(accidentals);
            accidentals.addAll(staffBoundCrosses);
        }
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            var head = heads.get(i);
            if (head == null
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.stemDirection() == 0
                    || note.crossStaffBeam()
                    || note.harmonicSemitones() != 0
                    || note.tiedFromPrevious()
                    || note.measureIndex() < 0
                    || note.measureIndex() >= measures.size()) continue;
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 < .85f * gap
                    || head.area() < .55f * gap * gap
                    || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) == null
                    || StemAttachmentEvidence.attachedRawStem(source, width, height, head, gap) == null) continue;
            float left = measures.get(note.measureIndex()).left() * width;
            Component owned = null;
            var matchingCrops = new ArrayList<Component>();
            for (var accidental : accidentals) {
                var cross = accidental.component();
                if (cross.minX() < Math.max(0, left)
                        || cross.minY() < 0
                        || cross.maxX() >= width
                        || cross.maxY() >= height
                        || !doubleSharpBesideHead(cross, head, gap)
                        || !DoubleSharpGlyph.matchesRaw(
                                gray,
                                width,
                                height,
                                cross.minX(),
                                cross.minY(),
                                cross.maxX(),
                                cross.maxY(),
                                gap)
                        || !DoubleSharpGlyph.matchesRaw(
                                source,
                                width,
                                height,
                                cross.minX(),
                                cross.minY(),
                                cross.maxX(),
                                cross.maxY(),
                                gap)
                        || !hasDoubleSharpGlyphSupport(labels, gray, source, width, cross, gap))
                    continue;
                matchingCrops.add(cross);
                if (owned == null || doubleSharpCropArea(cross) > doubleSharpCropArea(owned))
                    owned = cross;
            }
            if (owned == null) continue;
            var outer = doubleSharpBounds(owned);
            boolean conflictingCrops = false;
            for (var crop : matchingCrops) {
                if (crop != owned
                        && !sameDoubleSharpInk(owned, crop)
                        && !DoubleSharpGlyph.sameNestedInk(
                                gray, source, width, height, outer, doubleSharpBounds(crop), gap)) {
                    conflictingCrops = true;
                    break;
                }
            }
            if (conflictingCrops) continue;
            var pick = choices.get(head);
            // The ordinary picker can see several labelled unions of one complete cross.
            if (pick == null
                    || pick.head() != head
                    || pick.ambiguous()
                            && (pick.accidental() != ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                                    || !(pick.glyph() instanceof Component chosen)
                                    || (!sameDoubleSharpInk(chosen, owned)
                                            && !matchingCrops.contains(chosen)))) continue;
            boolean unique = true;
            for (int j = 0; j < notes.size(); j++) {
                if (j == i || heads.get(j) == null) continue;
                var other = notes.get(j);
                if (other.kind() == ScoreNoteEvent.Kind.PITCHED
                        && other.measureIndex() == note.measureIndex()
                        && other.staffIndex() == note.staffIndex()
                        && doubleSharpBesideHead(owned, heads.get(j), gap)) {
                    unique = false;
                    break;
                }
            }
            if (unique) result.add(head);
        }
        return result;
    }

    static boolean doubleSharpBesideHead(Component cross, Component head, float gap) {
        float distance = head.minX() - cross.maxX();
        return distance >= .12f * gap
                && distance <= 1.35f * gap
                && Math.abs((cross.minY() + cross.maxY()) * .5f - head.centerY()) <= .35f * gap;
    }

    static DoubleSharpGlyph.Crop doubleSharpBounds(Component crop) {
        return new DoubleSharpGlyph.Crop(crop.minX(), crop.minY(), crop.maxX(), crop.maxY());
    }

    static int doubleSharpCropArea(Component crop) {
        return (crop.maxX() - crop.minX() + 1) * (crop.maxY() - crop.minY() + 1);
    }

    static boolean sameDoubleSharpInk(Component first, Component second) {
        int x = Math.min(first.maxX(), second.maxX()) - Math.max(first.minX(), second.minX()) + 1;
        int y = Math.min(first.maxY(), second.maxY()) - Math.max(first.minY(), second.minY()) + 1;
        return x > 0
                && y > 0
                && x * y
                        >= .75f * Math.max(doubleSharpCropArea(first), doubleSharpCropArea(second));
    }

    static boolean hasDoubleSharpGlyphSupport(
            byte[] labels, byte[] gray, byte[] source, int width, Component cross, float gap) {
        int members = 0;
        for (int y = cross.minY(); y <= cross.maxY(); y++) {
            for (int x = cross.minX(); x <= cross.maxX(); x++) {
                int index = y * width + x;
                byte label = labels[index];
                if ((label == OmrMeasurePostProcessor.CLEF_OR_KEY
                                || label == OmrMeasurePostProcessor.SYMBOL)
                        && (gray[index] & 255) < 155
                        && (source[index] & 255) < 155) members++;
            }
        }
        return members >= .28f * gap * gap;
    }

    /** Keep a complete native natural component when a merged candidate includes ledger fringe. */
    static Component originalNaturalCore(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component merged, Component head, float gap, List<Object> fragments) {
        if (fragments == null || fragments.size() < 2 || fragments.size() > 3
                || raw == null || gray == null || raw.length != gray.length) return null;
        Component core = null;
        for (Object fragment : fragments) {
            var component = (Component) fragment;
            if (component.area() >= merged.area() * .90f) {
                if (core != null) return null;
                core = component;
            } else if (component.area() > gap * gap * .07f
                    || component.minX() < head.minX() - gap * .32f
                    || component.maxX() > head.minX() + gap * .12f) return null;
        }
        if (core == null || head.minX() - core.maxX() < gap * .22f
                || head.minX() - core.maxX() > gap * .48f
                || Math.abs(core.centerY() - head.centerY()) > gap * .18f) return null;
        var glyph = new AccidentalCandidate(core, OmrMeasurePostProcessor.CLEF_OR_KEY);
        return isNaturalGlyph(labels, width, height, glyph, gap)
                && AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, core, head, gap)
                && AccidentalRailEvidence.rawNaturalAtSeed(raw, width, height, core, head, gap) ? core : null;
    }

    static java.util.Set<Object> verifiedNaturalUnions(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            java.util.IdentityHashMap<Object, Float> gaps,
            java.util.IdentityHashMap<Object, WrittenAccidentalChoice> choices) {
        var proved =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<Object, Boolean>());
        if (gray == null) return proved;
        for (var entry : gaps.entrySet()) {
            var head = (Component) entry.getKey();
            var choice = choices.get(head);
            if (choice == null
                    || choice.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || choice.ambiguous()
                    || !(choice.glyph() instanceof Component glyph)) continue;
            var merged = new AccidentalCandidate(glyph, (byte) 0);
            float gap = entry.getValue();
            if (isNaturalGlyph(labels, width, height, merged, gap)
                    && AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, glyph, head, gap)) {
                proved.add(head);
            }
        }
        return proved;
    }

    /** Reconnect narrow cuts in an accidental's semantic mask using the printed ink. */
    static List<AccidentalCandidate> joinLocalAccidentalFragments(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Staff> staffs) {
        return joinLocalAccidentalFragments(labels, gray, width, height, candidates, staffs, null);
    }

    static List<AccidentalCandidate> joinLocalAccidentalFragments(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Staff> staffs,
            java.util.IdentityHashMap<Object, List<Object>> fragments) {
        List<AccidentalCandidate> sameLabel =
                joinAccidentalFragments(
                        labels, gray, width, height, candidates, staffs, false, fragments);
        List<AccidentalCandidate> result = new ArrayList<>();
        List<Component> nearby = new ArrayList<>();
        var neighbors = new AccidentalNeighbors(candidates);
        // Preserve compact crosses before a greedy union can absorb nearby ledger ink.
        // Only complete four-arm glyphs qualify; partial islands remain ordinary candidates.
        for (int i = 0; i < candidates.size(); i++) {
            Component a = candidates.get(i).component();
            Staff staff = nearestHeadStaff(staffs, a.centerY());
            if (staff == null) continue;
            nearby.clear();
            int span = (int) (staff.gap * 1.4f);
            int count = neighbors.collect(a, i, span, span);
            for (int j = 0; j < count; j++) {
                Component b = candidates.get(neighbors.indices[j]).component();
                if (Math.max(a.maxX(), b.maxX()) - Math.min(a.minX(), b.minX()) + 1 <= span
                        && Math.max(a.maxY(), b.maxY()) - Math.min(a.minY(), b.minY()) + 1 <= span) nearby.add(b);
            }
            for (int j = 0; j < nearby.size(); j++)
                for (int k = j; k < nearby.size(); k++) {
                    Component b = nearby.get(j), c = nearby.get(k);
                    int l = Math.min(a.minX(), Math.min(b.minX(), c.minX())),
                            r = Math.max(a.maxX(), Math.max(b.maxX(), c.maxX()));
                    int t = Math.min(a.minY(), Math.min(b.minY(), c.minY())),
                            v = Math.max(a.maxY(), Math.max(b.maxY(), c.maxY()));
                    if (gray != null
                            ? DoubleSharpGlyph.matchesRaw(
                                    gray, width, height, l, t, r, v, staff.gap)
                            : DoubleSharpGlyph.matches(
                                    labels, width, height, l, t, r, v, (byte) 0, staff.gap))
                        result.add(
                                new AccidentalCandidate(
                                        new Component(
                                                a.area() + b.area() + (j == k ? 0 : c.area()),
                                                l,
                                                r,
                                                t,
                                                v,
                                                (l + r) / 2f,
                                                (t + v) / 2f),
                                        (byte) 0));
                }
        }
        // Joining a stray staff fragment can spoil a complete sharp or natural.
        // Retain the intact reading ahead of repaired alternatives at the same edge.
        for (AccidentalCandidate candidate : candidates) {
            Staff staff = nearestHeadStaff(staffs, candidate.component().centerY());
            if (staff != null
                    && (isSharpGlyph(labels, width, height, candidate, staff.pitchGap)
                            || isNaturalGlyph(labels, width, height, candidate, staff.pitchGap)
                            || DoubleSharpGlyph.matchesRaw(
                                    gray,
                                    width,
                                    height,
                                    candidate.component().minX(),
                                    candidate.component().minY(),
                                    candidate.component().maxX(),
                                    candidate.component().maxY(),
                                    staff.gap))) result.add(candidate);
        }
        result.addAll(sameLabel);
        // Proved sharp crossbars must remain available as a pair after a greedy
        // union of their faint connecting shafts loses the individual seeds.
        for (AccidentalCandidate candidate : candidates)
            if (candidate.label() == OmrMeasurePostProcessor.NOTEHEAD) result.add(candidate);
        // Keep the original glyphs: a cross-label union can also include a
        // nearby rule fragment and must not replace an already legible natural.
        for (AccidentalCandidate candidate :
                joinAccidentalFragments(
                        labels, gray, width, height, sameLabel, staffs, true, fragments))
            if (candidate.label() == 0) result.add(candidate);
        return result;
    }

    private static List<AccidentalCandidate> joinAccidentalFragments(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Staff> staffs,
            boolean mixedLabels,
            java.util.IdentityHashMap<Object, List<Object>> fragments) {
        if (gray == null || gray.length != labels.length) return candidates;
        List<AccidentalCandidate> joined = new ArrayList<>(candidates);
        var available = new AccidentalNeighbors(joined);
        for (int i = 0; i < joined.size(); i++) {
            AccidentalCandidate a = joined.get(i);
            if (a == null) continue;
            Staff staff = nearestHeadStaff(staffs, a.component().centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            int reach = Math.max(2, Math.round(gap * .42f));
            float maximumWidth = gap * 1.65f, maximumHeight = gap * 3.70f;
            if (a.component().maxX() - a.component().minX() + 1 > maximumWidth
                    || a.component().maxY() - a.component().minY() + 1 > maximumHeight) continue;
            boolean merged;
            do {
                merged = false;
                int count = available.collect(a.component(), i, (int) maximumWidth, (int) maximumHeight);
                for (int next = 0; next < count; next++) {
                    int j = available.indices[next];
                    AccidentalCandidate b = joined.get(j);
                    if (!mixedLabels && a.label() != b.label()) continue;
                    Component ac = a.component(), bc = b.component();
                    int left = Math.min(ac.minX(), bc.minX()), right = Math.max(ac.maxX(), bc.maxX());
                    int top = Math.min(ac.minY(), bc.minY()), bottom = Math.max(ac.maxY(), bc.maxY());
                    if (right - left + 1 > maximumWidth
                            || bottom - top + 1 > maximumHeight
                            || Math.max(ac.minX(), bc.minX()) - Math.min(ac.maxX(), bc.maxX()) > reach
                            || Math.max(ac.minY(), bc.minY()) - Math.min(ac.maxY(), bc.maxY()) > reach)
                        continue;
                    boolean connected = false;
                    int firstX = Math.max(ac.minX(), bc.minX() - reach);
                    int lastX = Math.min(ac.maxX(), bc.maxX() + reach);
                    int firstY = Math.max(ac.minY(), bc.minY() - reach);
                    int lastY = Math.min(ac.maxY(), bc.maxY() + reach);
                    for (int y = firstY; y <= lastY && !connected; y++)
                        for (int x = firstX; x <= lastX && !connected; x++) {
                            if (!a.matches(labels[y * width + x])) continue;
                            for (int by = Math.max(bc.minY(), y - reach);
                                    by <= Math.min(bc.maxY(), y + reach) && !connected;
                                    by++)
                                for (int bx = Math.max(bc.minX(), x - reach);
                                        bx <= Math.min(bc.maxX(), x + reach);
                                        bx++) {
                                    if (!b.matches(labels[by * width + bx])) continue;
                                    int steps = Math.max(Math.abs(bx - x), Math.abs(by - y));
                                    if (steps == 0) continue;
                                    boolean ink = true;
                                    for (int k = 1; k < steps; k++) {
                                        int px = Math.round(x + (bx - x) * (float) k / steps),
                                                py = Math.round(y + (by - y) * (float) k / steps);
                                        if ((gray[py * width + px] & 255) > 180) {
                                            ink = false;
                                            break;
                                        }
                                    }
                                    if (ink) {
                                        connected = true;
                                        break;
                                    }
                                }
                        }
                    if (!connected) continue;
                    int area = ac.area() + bc.area();
                    a =
                            new AccidentalCandidate(
                                    new Component(
                                            area,
                                            left,
                                            right,
                                            top,
                                            bottom,
                                            (ac.centerX() * ac.area() + bc.centerX() * bc.area()) / area,
                                            (ac.centerY() * ac.area() + bc.centerY() * bc.area()) / area),
                                    (byte) (a.label() == b.label() ? a.label() : 0));
                    if (fragments != null) {
                        var originals = new ArrayList<>(fragments.getOrDefault(ac, List.of(ac)));
                        originals.addAll(fragments.getOrDefault(bc, List.of(bc)));
                        fragments.put(a.component(), List.copyOf(originals));
                    }
                    joined.set(i, a);
                    joined.set(j, null);
                    merged = true;
                    break;
                }
            } while (merged);
        }
        joined.removeIf(candidate -> candidate == null);
        return joined;
    }

    /**
     * Bounds the fragment search by the largest permitted union. The index
     * contains only the original left edges. Joining can move the current
     * candidate, but later surviving candidates retain their original edges.
     */
    private static final class AccidentalNeighbors {
        private final List<AccidentalCandidate> candidates;
        private final long[] byLeft;
        private final int[] indices;

        AccidentalNeighbors(List<AccidentalCandidate> candidates) {
            this.candidates = candidates;
            byLeft = new long[candidates.size()];
            indices = new int[byLeft.length];
            for (int i = 0; i < byLeft.length; i++) {
                byLeft[i] = ((long) candidates.get(i).component().minX() << 32) | i;
            }
            Arrays.sort(byLeft);
        }

        int collect(Component a, int after, int width, int height) {
            int minX = a.maxX() - width + 1, maxX = a.minX() + width - 1;
            int minY = a.maxY() - height + 1, maxY = a.minY() + height - 1;
            if (minX > maxX || minY > maxY) return 0;
            int start = Arrays.binarySearch(byLeft, (long) minX << 32);
            if (start < 0) start = -start - 1;
            int count = 0;
            for (int i = start; i < byLeft.length && (int) (byLeft[i] >> 32) <= maxX; i++) {
                int index = (int) byLeft[i];
                if (index <= after) continue;
                var candidate = candidates.get(index);
                if (candidate == null) continue;
                int y = candidate.component().minY();
                if (minY <= y && y <= maxY) indices[count++] = index;
            }
            Arrays.sort(indices, 0, count);
            return count;
        }
    }

    /** A low, slanted sharp may lose the center of one thin spine in the staff rule.
     * Its two oblique crossbars and outer staggered stems remain independently visible. */
    static Component shortSlantedSharpOnRule(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component head, List<Component> heads, List<Component> glyphs, float gap) {
        if (gray == original || !sameRaster(gray, original) || gap < 14 || gap > 28) return null;
        Component result = null;
        for (var glyph : glyphs) {
            int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
            float clearance = head.minX() - glyph.maxX();
            if (w < gap * .60f || w > gap * .84f || h < gap * 1.30f || h > gap * 1.50f
                    || glyph.area() < gap * gap * .38f
                    || clearance < gap * .05f || clearance > gap * .47f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .18f
                    || glyph.minX() < 1 || glyph.maxX() >= width - 1
                    || glyph.minY() < 2 || glyph.maxY() >= height - 2) continue;
            if (heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > glyph.centerX() && peer.centerX() < head.centerX()
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * 1.2f)) continue;
            if (!narrowSharpEndPolarity(gray, width, glyph, 15)
                    || !narrowSharpEndPolarity(original, width, glyph, 8)
                    || !shortSlantedSharpBands(labels, gray, original, width, glyph, head.centerY(), gap)) continue;
            if (result != null) return null;
            result = glyph;
        }
        return result;
    }

    /** Read the two slanted bars when the preceding ledger head covers the sharp's upper end. */
    static Component sharpClippedByPrecedingLedger(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, List<Component> heads, List<Component> glyphs, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 13 || gap > 25) return null;
        Component result = null;
        for (var glyph : glyphs) {
            int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
            float clearance = head.minX() - glyph.maxX();
            float drop = glyph.centerY() - head.centerY();
            if (w < gap * .61f || w > gap * .83f || h < gap * 1.71f || h > gap * 2.19f
                    || glyph.area() < gap * gap * .43f || clearance < 1 || clearance > gap * .17f
                    || drop < gap * .25f || drop > gap * .50f || glyph.minY() < 2
                    || glyph.maxY() >= height - 2) continue;
            if (heads.stream().noneMatch(previous -> previous != head
                    && previous.centerX() < glyph.centerX() && previous.maxX() >= glyph.minX() + gap * .27f
                    && previous.maxY() >= glyph.minY() + gap * .25f
                    && head.centerX() - previous.centerX() >= gap * .95f
                    && head.centerX() - previous.centerX() <= gap * 1.50f
                    && head.centerY() - previous.centerY() >= gap * .45f
                    && head.centerY() - previous.centerY() <= gap * .80f)) continue;
            if (heads.stream().anyMatch(peer -> peer != head && peer.centerX() > glyph.centerX()
                    && peer.centerX() <= head.centerX() + gap * .4f
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .45f)) continue;
            int left = glyph.minX() - Math.round(gap * .12f);
            if (left < 0 || glyph.maxX() >= width
                    || !shortSlantedSharpBands(labels, gray, raw, width, glyph, head.centerY() + gap * .25f, gap)
                    || !rawSharpInBounds(gray, width, height, head, gap,
                            left, glyph.maxX(), glyph.minY(), glyph.maxY(), false)
                    || !rawSharpInBounds(raw, width, height, head, gap,
                            left, glyph.maxX(), glyph.minY(), glyph.maxY(), false)) continue;
            if (result != null) return null;
            result = glyph;
        }
        return result;
    }

    private static boolean shortSlantedSharpBands(byte[] labels, byte[] gray, byte[] raw, int width,
            Component glyph, float headY, float gap) {
        int left = glyph.minX() + Math.round(gap * .09f), right = glyph.maxX() - Math.round(gap * .09f);
        float middle = (left + right) * .5f;
        int first = Math.round(headY - gap * .50f), last = Math.round(headY - gap * .24f);
        int minSeparation = Math.round(gap * .39f), maxSeparation = Math.round(gap * .54f);
        for (float slope : new float[] {.22f, .32f, .42f}) {
            for (int upper = first; upper <= last; upper++) {
                for (int lower = upper + minSeparation; lower <= upper + maxSeparation; lower++) {
                    int topHits = 0, bottomHits = 0, valleys = 0;
                    for (int sample = 0; sample < 7; sample++) {
                        int x = Math.round(left + (right - left) * sample / 6f);
                        int shift = Math.round(slope * (middle - x));
                        int top = upper + shift, bottom = lower + shift;
                        if (top <= glyph.minY() || bottom >= glyph.maxY()) continue;
                        int a = top * width + x, b = bottom * width + x;
                        int upperGray = maskedSharpStroke(gray, labels, a, width);
                        int lowerGray = maskedSharpStroke(gray, labels, b, width);
                        int upperRaw = maskedSharpStroke(raw, labels, a, width);
                        int lowerRaw = maskedSharpStroke(raw, labels, b, width);
                        if (upperGray < 154 && upperRaw < 179) topHits++;
                        if (lowerGray < 154 && lowerRaw < 179) bottomHits++;
                        if (sample == 0 || sample == 6) continue;
                        int v = ((upper + lower + 1) / 2 + shift) * width + x;
                        int grayValley = ((gray[v - width] & 255) + (gray[v] & 255) + (gray[v + width] & 255)) / 3;
                        int rawValley = ((raw[v - width] & 255) + (raw[v] & 255) + (raw[v + width] & 255)) / 3;
                        if (grayValley - Math.max(upperGray, lowerGray) >= 28
                                && rawValley - Math.max(upperRaw, lowerRaw) >= 16) valleys++;
                    }
                    if (topHits >= 6 && bottomHits >= 6 && valleys >= 4) return true;
                }
            }
        }
        return false;
    }

    private static int maskedSharpStroke(byte[] ink, byte[] labels, int at, int width) {
        int tone = 255;
        for (int dx = -width; dx <= width; dx += width)
            if (labels[at + dx] == OmrMeasurePostProcessor.CLEF_OR_KEY)
                tone = Math.min(tone, ink[at + dx] & 255);
        return tone;
    }

    /** A narrow sharp above the rule can lose its ordinary mask aspect ratio while
     * preserving two opposing stem ends and two separated optical crossbars. */
    static Component tallNarrowSharpBefore(byte[] gray, byte[] original, int width, int height,
            Component head, List<Component> heads, List<Component> glyphs, float gap) {
        if (gray == original || !sameRaster(gray, original) || gap < 13 || gap > 28) return null;
        Component result = null;
        for (var glyph : glyphs) {
            int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
            if (w < gap * .52f || w > gap * .70f || h < gap * 1.72f || h > gap * 2.10f
                    || glyph.area() < gap * gap * .40f
                    || head.minX() - glyph.maxX() < gap * .15f || head.minX() - glyph.maxX() > gap * .62f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .20f
                    || glyph.minX() < 1 || glyph.maxX() >= width - 1
                    || glyph.minY() < 0 || glyph.maxY() >= height) continue;
            if (heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > glyph.centerX() && peer.centerX() < head.centerX()
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * 1.2f)) continue;
            if (!tallNarrowSharpBands(gray, width, glyph, 35, 18)
                    || !tallNarrowSharpBands(original, width, glyph, 21, 8)) continue;
            if (result != null) return null;
            result = glyph;
        }
        return result;
    }

    private static boolean tallNarrowSharpBands(
            byte[] ink, int width, Component glyph, int bodyContrast, int endContrast) {
        int mid = (glyph.minX() + glyph.maxX() + 1) / 2;
        int h = glyph.maxY() - glyph.minY() + 1;
        int upper = 255, lower = 255, gapTone = -1, gapRow = -1;
        int upperHits = 0, lowerHits = 0;
        for (int row = Math.round(h * .28f); row <= Math.round(h * .70f); row++) {
            int y = glyph.minY() + row, at = width * y + mid;
            int level = ((ink[at - 1] & 255) + (ink[at] & 255) + (ink[at + 1] & 255)) / 3;
            if (row <= h * .43f) {
                upper = Math.min(upper, level);
                if (level < 145) upperHits++;
            } else if (row < h * .56f) {
                if (level > gapTone) {
                    gapTone = level;
                    gapRow = y;
                }
            } else {
                lower = Math.min(lower, level);
                if (level < 145) lowerHits++;
            }
        }
        if (gapRow < 0 || upperHits < 2 || lowerHits < 2 || gapTone - Math.max(upper, lower) < bodyContrast)
            return false;
        int leftStem = 255, rightStem = 255;
        for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
            int level = ink[gapRow * width + x] & 255;
            if (x <= mid - 2) leftStem = Math.min(leftStem, level);
            if (x >= mid + 2) rightStem = Math.min(rightStem, level);
        }
        if (gapTone - Math.max(leftStem, rightStem) < endContrast) return false;
        return narrowSharpEndPolarity(ink, width, glyph, endContrast);
    }

    private static boolean narrowSharpEndPolarity(byte[] ink, int width, Component glyph, int endContrast) {
        int h = glyph.maxY() - glyph.minY() + 1, topPolarity = 0, bottomPolarity = 0;
        int topStart = Math.round(h * .07f), topEnd = Math.round(h * .24f);
        int bottomStart = Math.round(h * .82f), bottomEnd = Math.round(h * .95f);
        for (int row = topStart; row < topEnd; row++)
            topPolarity += narrowSharpWingDifference(ink, width * (glyph.minY() + row), glyph);
        for (int row = bottomStart; row < bottomEnd; row++)
            bottomPolarity -= narrowSharpWingDifference(ink, width * (glyph.minY() + row), glyph);
        return topPolarity >= 3 * (topEnd - topStart) * endContrast
                && bottomPolarity >= 3 * (bottomEnd - bottomStart) * endContrast;
    }

    private static int narrowSharpWingDifference(byte[] ink, int row, Component glyph) {
        int contrast = 0;
        for (int dx = 0; dx < 3; dx++)
            contrast += (ink[row + glyph.minX() + dx] & 255) - (ink[row + glyph.maxX() - dx] & 255);
        return contrast;
    }

    /** A compact printed sharp survives in its accidental mask even when the staff rule
     * joins its middle to the owner. Reprove the masked contour independently on both planes. */
    static Component compactSharpThroughStaffRule(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component head, List<Component> heads, List<Component> glyphs, float gap) {
        if (gray == original || !sameRaster(gray, original) || gap < 13 || gap > 28) return null;
        Component result = null;
        for (var glyph : glyphs) {
            int shapeWidth = glyph.maxX() - glyph.minX() + 1, shapeHeight = glyph.maxY() - glyph.minY() + 1;
            float clearance = head.minX() - glyph.maxX();
            if (shapeWidth < gap * .47f || shapeWidth > gap * .64f
                    || shapeHeight < gap * 1.55f || shapeHeight > gap * 2.07f
                    || clearance < gap * .13f || clearance > gap * .52f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .23f
                    || glyph.minY() >= head.centerY() - gap * .66f || glyph.maxY() <= head.centerY() + gap * .63f
                    || !isSharpGlyph(labels, width, height,
                            new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY), gap * .80f))
                continue;
            if (heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > glyph.centerX() && peer.centerX() < head.centerX()
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * 1.2f)) continue;
            int cx = Math.round(glyph.centerX());
            boolean crossed = false;
            for (int y = Math.round(head.centerY() - gap * .15f); y <= head.centerY() + gap * .15f; y++)
                if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, cx, gap, 175)
                        && StemStrokeEvidence.rawRuleBeyondFlag(original, width, y, cx, gap, 190)) crossed = true;
            if (!crossed || !maskedCompactSharpInk(labels, gray, width, glyph, gap, 165)
                    || !maskedCompactSharpInk(labels, original, width, glyph, gap, 195)) continue;
            if (result != null) return null;
            result = glyph;
        }
        return result;
    }

    private static boolean maskedCompactSharpInk(byte[] labels, byte[] ink, int width,
            Component glyph, float gap, int threshold) {
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        byte[] mask = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int at = (glyph.minY() + y) * width + glyph.minX() + x;
                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY && (ink[at] & 255) < threshold)
                    mask[y * w + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        for (var shape : ComponentExtraction.findComponents(mask, w, h, OmrMeasurePostProcessor.CLEF_OR_KEY))
            if (isSharpGlyph(mask, w, h, new AccidentalCandidate(shape, OmrMeasurePostProcessor.CLEF_OR_KEY),
                    gap * .80f)) return true;
        return false;
    }

    /** Restore shared stem/crossbar pixels only inside an accidental-labelled glyph. */
    static boolean rawSharpFromSeed(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        return rawSharpFromSeedEvidence(gray, width, height, candidates, head, gap, false);
    }

    /** Two adjacent flats can share a mask or lose the left bowl to a ledger label. */
    static Component pairedPrintedDoubleFlat(byte[] gray, byte[] raw, int width, int height,
            List<Component> glyphs, Component head, List<Component> heads, float gap, Object chosen) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 24) return null;
        Component owner = null;
        for (var glyph : glyphs) {
            float above = head.centerY() - glyph.minY();
            if (above < gap * 1.38f || above > gap * 1.86f) continue;
            var right = chosen instanceof Component selected ? selected : glyph;
            int clear = head.minX() - right.maxX(), span = right.maxX() - glyph.minX() + 1;
            if (clear < 0 || clear > gap * .45f || span < gap * 1.56f || span > gap * 2.02f
                    || right.maxY() - head.centerY() < gap * .50f || right.maxY() - head.centerY() > gap * .84f
                    || chosen != null && (Math.abs(glyph.minY() - right.minY()) > gap * .22f
                        || glyph.maxX() >= right.minX() || right.minX() - glyph.maxX() > gap * .34f
                        || glyph.maxY() < head.centerY() - gap * .18f)) continue;
            int cut = (glyph.minX() + right.maxX()) / 2;
            if (!pairedFlatBowl(gray, raw, width, height, glyph.minX(), glyph.minY(), cut, right.maxY(), gap)
                    || !pairedFlatBowl(gray, raw, width, height, cut + 1, right.minY(), right.maxX(), right.maxY(), gap))
                continue;
            if (owner != null) return null;
            for (var peer : heads)
                if (peer != head && peer.centerX() >= glyph.minX() - gap * .20f
                        && peer.centerX() <= head.centerX() + gap * .55f
                        && Math.abs(peer.centerY() - head.centerY()) <= gap * .82f) return null;
            owner = right;
        }
        return owner;
    }

    private static boolean pairedFlatBowl(byte[] gray, byte[] raw, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        return PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap)
                && (PrintedFlatGlyph.matches(raw, width, height, left, top, right, bottom, gap)
                    || PrintedFlatGlyph.matchesPaleInlineFlat(raw, width, height, left, top, right, bottom, gap));
    }

    /** Keep an isolated flat when the wider sharp window borrows a neighboring shaft. */
    // Remove both readings of the same box before raw-sharp recovery can borrow it again.
    // A thin segment of a leaning barline can be labelled as a flat.
    // Only discard a mask entirely between adjacent printed measures
    // when the same narrow stroke continues well past it on both images.
    private static boolean separatorFragment(byte[] gray, byte[] raw, int w, int h,
            Component part, float gap, List<MeasureRegion> bars) {
        int span = part.maxY() - part.minY() + 1;
        if (gap < 8 || gap > 28 || span < gap * 1.6f || span > gap * 3
                || part.maxX() - part.minX() + 1 > gap * .66f
                || part.minX() < 2 * gap || part.maxX() + 2 * gap >= w
                || part.minY() < 2 * gap || part.maxY() + 2 * gap >= h) return false;
        for (int i = 1; i < bars.size(); i++) {
            var a = bars.get(i - 1);
            var b = bars.get(i);
            float left = a.right() * w, right = b.left() * w;
            if (part.minX() < left || part.maxX() > right || right - left > gap * 1.6f
                    || part.centerY() < Math.max(a.top(), b.top()) * h
                    || part.centerY() > Math.min(a.bottom(), b.bottom()) * h) continue;
            int flank = Math.round(gap * .46f);
            int reach = Math.round(gap * 1.82f);
            for (int slope = -3; slope <= 3; slope++) {
                int hits = 0, clear = 0;
                for (int dy = -reach; dy <= reach; dy++) {
                    int x = Math.round(part.centerX() + slope * .05f * dy);
                    int p = (Math.round(part.centerY()) + dy) * w + x;
                    if ((gray[p] & 255) >= 145 || (raw[p] & 255) >= 130) continue;
                    hits++;
                    if ((gray[p-flank] & 255) >= 145 && (gray[p+flank] & 255) >= 145
                            && (raw[p-flank] & 255) >= 108 && (raw[p+flank] & 255) >= 108) clear++;
                }
                if (hits >= .92f * (2 * reach + 1) && clear >= .46f * (2 * reach + 1)) return true;
            }
        }
        return false;
    }

    static void rejectRuleUnions(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<AccidentalCandidate> candidates, List<Staff> staffs, List<MeasureRegion> bars) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        for (int i = candidates.size() - 1; i >= 0; i--) {
            var candidate = candidates.get(i);
            var glyph = candidate.component();
            var staff = nearestHeadStaff(staffs, glyph.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (separatorFragment(gray, raw, width, height, glyph, gap, bars)) {
                candidates.remove(i);
                continue;
            }
            if (candidate.label() != 0) continue;
            if (gap < 11 || gap > 26 || glyph.maxY() - glyph.minY() < 1.85f * gap
                    || glyph.maxY() - glyph.minY() > 2.45f * gap || glyph.maxX() - glyph.minX() < .85f * gap
                    || glyph.maxX() - glyph.minX() > 1.65f * gap
                    || !brokenRuleSharp(gray, width, height, glyph.minX(), glyph.maxX(), glyph.minY(), glyph.maxY(), gap)
                    || !brokenRuleSharp(raw, width, height, glyph.minX(), glyph.maxX(), glyph.minY(), glyph.maxY(), gap)
                    || !Float.isFinite(AccidentalPitchCenters.sharpPitchCenter(labels, width, height, candidate, gap))) continue;
            for (int j = i - 1; j >= 0; j--) {
                var seed = candidates.get(j);
                if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                var original = seed.component();
                if (original.minX() == glyph.minX() && original.maxX() == glyph.maxX()
                        && original.minY() == glyph.minY() && original.maxY() == glyph.maxY()
                        && glyph.area() > original.area() && glyph.area() - original.area() <= original.area() / 12) {
                    candidates.remove(i);
                    candidates.remove(j);
                    i--;
                    break;
                }
            }
        }
    }

    // A union of three staff fragments and a blot can score as a sharp. A real sharp
    // still has upright strokes between the rails. Require a break in each space.
    static boolean brokenRuleSharp(byte[] ink, int width, int height, int left, int right,
            int top, int bottom, float gap) {
        int extension = Math.round(.76f * gap), pad = Math.round(.23f * gap);
        int a = left - extension, b = right + extension;
        if (a < 0 || b >= width || top < pad || bottom + pad >= height) return false;
        int previous = -1;
        for (int n = 0; n < 3; n++) {
            int y = top + (bottom - top) * n / 2;
            int line = -1;
            for (int row = y - pad; row <= y + pad; row++)
                if (RasterEvidence.grayInk(ink, width, a, b, row, row, 115) >= (b - a + 1) * .95f) {
                    line = row;
                    break;
                }
            if (line < 0) return false;
            if (previous >= 0) {
                int clear = 0;
                for (int row = previous + pad; row <= line - pad; row++)
                    if (RasterEvidence.grayInk(ink, width, left, right, row, row, 110) <= 2) clear++;
                if (clear == 0) return false;
            }
            previous = line;
        }
        return true;
    }

    static boolean hasSingleUpperFlatSpine(
            byte[] gray, int width, Component glyph, float gap) {
        if (gray == null || glyph == null
                || glyph.maxX() - glyph.minX() + 1 > gap * 1.2f
                || glyph.maxY() - glyph.minY() + 1 < gap * 1.55f) return false;
        int upperRows = Math.round(gap * .36f);
        int spineWidth = Math.round(gap * .29f);
        for (int y = glyph.minY(); y < glyph.minY() + upperRows; y++) {
            boolean spine = false;
            for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
                int value = gray[y * width + x] & 255;
                if (x < glyph.minX() + spineWidth) {
                    if (value < 180) spine = true;
                } else if (value < 205) return false;
            }
            if (!spine) return false;
        }
        return true;
    }

    static boolean completeRawSharpFromSeed(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        return rawSharpFromSeedEvidence(gray, width, height, candidates, head, gap, true);
    }

    private static boolean rawSharpFromSeedEvidence(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            boolean completeOnly) {
        if (gray == null) return false;
        for (AccidentalCandidate seed : candidates) {
            Component c = seed.component();
            if ((seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY && seed.label() != 0)
                    || head.minX() - c.maxX() > gap * 1.35f
                    || head.minX() - c.maxX() < gap * .10f
                            && (head.minX() - c.maxX() < gap * -.15f
                                    || c.centerX() > head.minX() - gap * .45f)
                    || Math.abs(c.centerY() - head.centerY()) > gap * .9f
                    || c.maxY() - c.minY() + 1 < gap * 1.55f
                    || c.maxY() - c.minY() + 1 > gap * 3.65f
                    || c.maxX() - c.minX() + 1 < gap * .65f
                    || c.maxX() - c.minX() + 1 > gap * 1.8f) continue;
            if (seed.label() == 0
                    && rawSharpInBounds(
                            gray, width, height, head, gap, c.minX(), c.maxX(), c.minY(), c.maxY(), true))
                return true;
            int side = Math.max(1, Math.round(gap * .3f)),
                    end = Math.max(1, Math.round(gap * 1.1f));
            int right =
                    Math.min(
                            width - 1, Math.min(c.maxX() + side, Math.round(head.minX() - gap * .15f)));
            if (rawSharpInBounds(
                    gray,
                    width,
                    height,
                    head,
                    gap,
                    Math.max(0, c.minX() - side),
                    right,
                    Math.max(0, c.minY() - end),
                    Math.min(height - 1, c.maxY() + end),
                    true)) return true;
            boolean extended = false;
            for (AccidentalCandidate other : candidates) {
                Component whole = other.component();
                if (other.label() != 0
                        || whole == c
                        || whole.minX() > c.minX()
                        || whole.maxX() < c.maxX()
                        || whole.minY() > c.minY()
                        || whole.maxY() < c.maxY()
                        || whole.area() <= c.area() * 1.05f
                        || whole.maxY() - whole.minY() <= c.maxY() - c.minY() + gap * .15f
                        || whole.maxX() - whole.minX() > c.maxX() - c.minX() + gap * .25f) continue;
                if (!rawSharpInBounds(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        whole.minX(),
                        whole.maxX(),
                        whole.minY(),
                        whole.maxY(),
                        true)) extended = true;
            }
            if (!completeOnly
                    && head.minX() - c.maxX() >= gap * .10f
                    && seed.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && !extended
                    && rawSharpInBounds(
                            gray, width, height, head, gap, c.minX(), c.maxX(), c.minY(), c.maxY(), false))
                return true;
        }
        List<Component> bars = new ArrayList<>();
        for (AccidentalCandidate candidate : candidates) {
            Component c = candidate.component();
            if (c.maxX() > head.minX() - gap * .10f
                    || head.minX() - c.maxX() > gap * 1.6f
                    || Math.abs(c.centerY() - head.centerY()) > gap * 1.3f
                    || c.maxY() - c.minY() > gap
                    || c.maxX() - c.minX() < gap * .35f
                    || c.maxX() - c.minX() > gap * 1.25f) continue;
            bars.add(c);
        }
        // Lost thin spines leave two separate semantic crossbars. Their aligned
        // pair locates a crop; the printed sharp still has to prove its shape.
        for (Component upper : bars)
            for (Component lower : bars) {
                float dy = lower.centerY() - upper.centerY();
                if (dy < gap * .5f
                        || dy > gap * 1.5f
                        || Math.abs(upper.centerX() - lower.centerX()) > gap * .5f) continue;
                int left = Math.max(0, Math.round(Math.min(upper.minX(), lower.minX()) - gap * .4f));
                int right =
                        Math.min(
                                width - 1,
                                Math.min(
                                        Math.round(head.minX() - gap * .15f),
                                        Math.round(Math.max(upper.maxX(), lower.maxX()) + gap * .4f)));
                int top = Math.max(0, Math.round(upper.minY() - gap * 1.1f));
                int bottom = Math.min(height - 1, Math.round(lower.maxY() + gap * 1.1f));
                if (right <= left || bottom <= top) continue;
                if (rawSharpInBounds(
                        gray, width, height, head, gap, left, right, top, bottom, true, true))
                    return true;
            }
        return false;
    }

    static boolean printedSharpBeforeDyad(
            byte[] gray, int width, int height, int seam, float x, float y, float gap) {
        int left = seam - Math.round(gap * .3f);
        int right = Math.min(seam + Math.round(gap * 1.3f), Math.round(x - gap * .72f));
        int top = Math.round(y - gap * 1.55f), bottom = Math.round(y + gap * 1.8f);
        if (left < 0 || right <= left || right >= width || top < 0 || bottom >= height)
            return false;
        var upperHead = accidentalReferenceHead(x, y, gap);
        return rawSharpInBounds(
                gray, width, height, upperHead, gap, left, right, top, bottom, true, true);
    }

    /** Verify a complete pitch-local sharp in front of an already established stopped head. */
    static boolean printedStoppedHarmonicSharp(
            byte[] ink, int width, int height, float x, float y, float gap) {
        int left = Math.round(x - 2f * gap), right = Math.round(x - .7f * gap);
        int top = Math.round(y - 1.78f * gap), bottom = Math.round(y + 1.5f * gap);
        if (ink == null || ink.length != (long) width * height || gap < 10 || gap > 25
                || left < 0 || right >= width || top < 0 || bottom >= height) return false;
        return rawSharpInBounds(ink, width, height, accidentalReferenceHead(x, y, gap), gap,
                left, right, top, bottom, true, true);
    }

    // A fitted terminal dyad can have staggered sharps with overlapping outer envelopes.
    // Its beam and seam independently bound these two pitch-local crops.
    static boolean printedTerminalDyadSharp(
            byte[] gray, int width, int height, float x, float y, float gap, boolean lower) {
        int left = Math.round(x - gap * 2.4f);
        int right = Math.round(x - gap * (lower ? 1.14f : .86f));
        int top = Math.round(y - gap * 1.55f), bottom = Math.round(y + gap * 1.35f);
        if (left < 0 || right >= width || left >= right || top < 0 || bottom >= height)
            return false;
        return rawSharpInBounds(gray, width, height, accidentalReferenceHead(x, y, gap), gap,
                left, right, top, bottom, false);
    }

    /** Complete, detached flat in a bounded window beside an already retained pitch. */
    static boolean provesBoundedFlatInk(byte[] gray, int width, int height, float y, float gap,
            int left, int right) {
        int top = Math.round(y - 2.65f * gap), bottom = Math.round(y + 1.1f * gap);
        if (left < 0 || left >= right || right >= width || top < 0 || bottom >= height) return false;
        int w = right - left + 1, h = bottom - top + 1;
        for (int threshold : new int[] {170, 190, 215}) {
            byte[] ink = ChordAccidentalEvidence.flatInkAtThreshold(gray, width, height, left, right, top, bottom, gap, threshold);
            for (var part : ComponentExtraction.findComponents(ink, w, h, OmrMeasurePostProcessor.SYMBOL)) {
                if (part.area() < gap * gap * .31f || part.minX() == 0 || part.maxX() == w - 1
                        || part.minY() == 0 || part.maxY() == h - 1) continue;
                byte[] isolated = AccidentalPitchCenters.retainExactComponent(ink, w, h, part, OmrMeasurePostProcessor.SYMBOL);
                var glyph = new AccidentalCandidate(part, OmrMeasurePostProcessor.SYMBOL);
                if (AccidentalPitchCenters.isFlatGlyph(isolated, w, h, glyph, gap)
                        && !isSharpGlyph(isolated, w, h, glyph, gap)
                        && !isNaturalGlyph(isolated, w, h, glyph, gap)
                        && Math.abs(top + AccidentalPitchCenters.flatPitchCenter(isolated, w, glyph, gap) - y) <= gap * .40f
                        && !ChordAccidentalEvidence.rawStrokeLeavesCropAtThreshold(gray, width, height, isolated, w, h,
                                left, top, gap, threshold)) return true;
            }
        }
        return false;
    }

    static boolean provesBoundedNaturalInk(
            byte[] gray, int width, int height, float x, float y, float gap, int left, int right) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height
                || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(gap)
                || x < 0 || x >= width || y < 0 || y >= height || gap <= 0)
            return false;
        if (left < 0 || right >= width || right <= left) return false;
        var head = accidentalReferenceHead(x, y, gap);
        // Only the seed's horizontal limits are used by the raw contour proof.
        var seed = new Component(0, left, right, 0, 0, (left + right) * .5f, y);
        return AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, seed, head, gap, 0);
    }

    static boolean rawSharpInBounds(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int left,
            int right,
            int top,
            int bottom,
            boolean checkEdges) {
        return rawSharpInBounds(
                gray, width, height, head, gap, left, right, top, bottom, checkEdges, false);
    }

    static boolean rawSharpInBounds(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int left,
            int right,
            int top,
            int bottom,
            boolean checkEdges,
            boolean pairedCrossbars) {
        return Float.isFinite(rawSharpPitchInBounds(
                gray, width, height, head, gap, left, right, top, bottom, checkEdges, pairedCrossbars));
    }

    static float rawSharpPitchInBounds(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int left,
            int right,
            int top,
            int bottom,
            boolean checkEdges,
            boolean pairedCrossbars) {
        int w = right - left + 1, h = bottom - top + 1;
        int reach = Math.max(3, Math.round(gap * .6f)), probe = Math.max(2, Math.round(gap * .2f));
        // Preserve the original exclusive cutoffs for complete semantic seeds.
        for (int threshold : checkEdges ? new int[] {180, 225} : new int[] {179, 224}) {
            byte[] mask = new byte[w * h];
            int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
            long sx = 0, sy = 0;
            for (int y = top; y <= bottom; y++) {
                int outside = 0, total = 0;
                for (int x = Math.max(0, left - reach);
                        x <= Math.min(width - 1, right + reach);
                        x++)
                    if (x < left || x > right) {
                        total++;
                        if ((gray[y * width + x] & 255) <= threshold) outside++;
                    }
                boolean rule = total > 0 && outside > total * .8f;
                for (int x = left; x <= right; x++) {
                    if ((gray[y * width + x] & 255) > threshold) continue;
                    if (rule
                            && (y < probe
                                    || y + probe >= height
                                    || (gray[(y - probe) * width + x] & 255) > threshold
                                    || (gray[(y + probe) * width + x] & 255) > threshold)) continue;
                    int xx = x - left, yy = y - top;
                    mask[yy * w + xx] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    area++;
                    sx += xx;
                    sy += yy;
                    minX = Math.min(minX, xx);
                    maxX = Math.max(maxX, xx);
                    minY = Math.min(minY, yy);
                    maxY = Math.max(maxY, yy);
                }
            }
            if (area == 0) continue;
            Component glyph =
                    new Component(
                            area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
            if (checkEdges) {
                Component core =
                        new Component(
                                1,
                                left,
                                right,
                                Math.round(head.centerY() - gap * .75f),
                                Math.round(head.centerY() + gap * .75f),
                                (left + right) * .5f,
                                head.centerY());
                glyph = AccidentalRailEvidence.retainSeedConnectedInk(mask, w, h, core, left, top);
                if (glyph == null
                        || ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, mask, w, h, left, top, gap))
                    continue;
            }
            float center =
                    AccidentalPitchCenters.sharpPitchCenter(
                            mask,
                            w,
                            h,
                            new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY),
                            gap);
            if (Float.isFinite(center) && Math.abs(center + top - head.centerY()) < gap * .4f)
                return top + center;
        }
        // Preserve the ordinary faint-ink proof before trying stronger paired-bar closing.
        for (int faintPass = 0; checkEdges && faintPass < (pairedCrossbars ? 2 : 1); faintPass++) {
            byte[] faint =
                    faintPass == 1
                            ? FaintSharpInk.cropPairedCrossbars(
                                    gray, width, height, left, top, right, bottom, gap)
                            : FaintSharpInk.crop(
                                    gray, width, height, left, top, right, bottom, gap);
            if (faint != null) {
                for (Component glyph :
                        ComponentExtraction.findComponents(faint, w, h, OmrMeasurePostProcessor.CLEF_OR_KEY)) {
                    if (glyph.minX() == 0
                            || glyph.maxX() == w - 1
                            || glyph.minY() == 0
                            || glyph.maxY() == h - 1) continue;
                    float center =
                            AccidentalPitchCenters.sharpPitchCenter(
                                    faint,
                                    w,
                                    h,
                                    new AccidentalCandidate(
                                            glyph, OmrMeasurePostProcessor.CLEF_OR_KEY),
                                    gap);
                    if (Float.isFinite(center) && Math.abs(center + top - head.centerY()) < gap * .4f)
                        return top + center;
                }
            }
        }
        return Float.NaN;
    }
}
