// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalRailEvidence.rawNaturalAtSeed;
import static io.github.luckolite.interpreter.DoubleSharpEvidence.rawSharpPitchInBounds;
import static io.github.luckolite.interpreter.NaturalSignEvidence.stackedAccidentalCrossbars;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class StackedAccidentalEvidence {
    private StackedAccidentalEvidence() {}

    static boolean overlappingAccidentalComponent(Component candidate, Component glyph) {
        return Math.max(candidate.minX(), glyph.minX()) <= Math.min(candidate.maxX(), glyph.maxX())
                && Math.max(candidate.minY(), glyph.minY()) <= Math.min(candidate.maxY(), glyph.maxY());
    }

    /** Separate the two staggered sharps in a shared symbol box. */
    /** Classifies the separate signs in a shared accidental component. */
    private static int stackedAccidentalForWideDyad(
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> glyphs,
            Component head,
            List<Component> heads,
            float gap,
            float staffTop) {
        return stackedAccidentalForWideDyad(
                gray, source, width, height, glyphs, head, heads, gap, staffTop, false);
    }

    private static int stackedAccidentalForWideDyad(
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> glyphs,
            Component head,
            List<Component> heads,
            float gap,
            float staffTop,
            boolean crossesStaff) {
        return stackedAccidentalForWideDyad(
                gray,
                source,
                width,
                height,
                glyphs,
                head,
                heads,
                gap,
                staffTop,
                crossesStaff,
                null);
    }

    static int stackedAccidentalForWideDyad(
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> glyphs,
            Component head,
            List<Component> heads,
            float gap,
            float staffTop,
            boolean crossesStaff,
            List<SourceLocalAccidental.SplitAccidental> splitProofs) {
        if (gray == null
                || source == null
                || width <= 0
                || height <= 0
                || (long) width * height != gray.length
                || gray.length != source.length
                || !Float.isFinite(gap + staffTop)
                || gap < 12
                || gap > 24
                || !stackedAccidentalHeadBand(head.centerY(), staffTop, gap, crossesStaff))
            return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        for (var glyph : glyphs) {
            int span = glyph.maxX() - glyph.minX() + 1;
            int depth = glyph.maxY() - glyph.minY() + 1;
            float clear = head.minX() - glyph.maxX();
            if (span < gap * .88f
                    || span > gap * 1.22f
                    || depth < gap * 4.8f
                    || depth > gap * 6.1f
                    || clear < gap * .08f
                    || clear > gap * .30f
                    || Math.abs(glyph.centerY() - head.centerY())
                            > gap * (crossesStaff ? 1.70f : 1.60f)) continue;
            float filledHeadGap = gap + (crossesStaff ? 1f : .5f);
            if (!filledBeamEndpointCore(gray, width, height, head, filledHeadGap))
                return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
            if (shaft == null || shaft[2] != 1) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            Component peer = null;
            for (var other : heads) {
                float separation = Math.abs(other.centerY() - head.centerY());
                float otherClear = other.minX() - glyph.maxX();
                if (!stackedAccidentalHeadBand(other.centerY(), staffTop, gap, crossesStaff)
                        || crossesStaff && (head.centerY() < staffTop) == (other.centerY() < staffTop)
                        || Math.abs(other.centerX() - head.centerX()) > gap * .17f
                        || separation < gap * 2.38f
                        || separation > gap * 2.88f
                        || otherClear < gap * .08f
                        || otherClear > gap * .30f
                        || !filledBeamEndpointCore(gray, width, height, other, filledHeadGap)
                        || !UpperLedgerEvidence.sameDownwardLedgerShaft(
                                shaft, attachedRawStem(gray, width, height, other, gap, 2, 170)))
                    continue;
                if (peer != null) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                peer = other;
            }
            if (peer == null) continue;
            float top = Math.min(head.centerY(), peer.centerY()),
                    bottom = Math.max(head.centerY(), peer.centerY());
            if (Math.abs(glyph.centerY() - (top + bottom) * .5f) > gap * .35f
                    || top - glyph.minY() < gap * 1.0f
                    || top - glyph.minY() > gap * 1.65f
                    || glyph.maxY() - bottom < gap * 1.0f
                    || glyph.maxY() - bottom > gap * 1.72f) continue;
            if (crossesStaff
                    && (!FlagRootStaffRule.matches(
                                    source,
                                    width,
                                    height,
                                    Math.round(bottom),
                                    Math.round(glyph.centerX()),
                                    gap,
                                    165)
                            || !FlagRootStaffRule.matches(
                                    source,
                                    width,
                                    height,
                                    Math.round(bottom - gap),
                                    Math.round(glyph.centerX()),
                                    gap,
                                    165))) continue;
            var strips = splitProofs == null ? null : new SourceLocalAccidental.AccidentalStrips[2];
            int upper =
                    stackedAccidentalCrossbars(
                            gray, source, width, height, glyph, top, gap, crossesStaff, strips, 0);
            int lower =
                    stackedAccidentalCrossbars(
                            gray,
                            source,
                            width,
                            height,
                            glyph,
                            bottom,
                            gap,
                            crossesStaff,
                            strips,
                            1);
            if (crossesStaff
                    && (upper != ScoreNoteEvent.ACCIDENTAL_SHARP
                            || lower != ScoreNoteEvent.ACCIDENTAL_SHARP)) continue;
            if (upper != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && lower != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (upper == ScoreNoteEvent.ACCIDENTAL_SHARP
                            || lower == ScoreNoteEvent.ACCIDENTAL_SHARP)) {
                boolean first = head.centerY() < peer.centerY();
                if (strips != null
                        && strips[0] != null
                        && strips[1] != null
                        && soleStackedAccidentalGlyph(glyphs, glyph, gap))
                    splitProofs.add(
                            new SourceLocalAccidental.SplitAccidental(
                                    glyph,
                                    first ? head : peer,
                                    first ? peer : head,
                                    strips[0],
                                    strips[1]));
                return first ? upper : lower;
            }
        }
        return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    /** The same connected glyph can contain two signs on an up- or down-stem beamed sixth. */
    static int ownedStackedAccidentalsOnBeamedSixth(
            byte[] gray, byte[] source, int width, int height, List<Component> glyphs,
            Component head, List<Component> heads, float gap, ExactComponentMembers.Collector members,
            List<SourceLocalAccidental.SplitAccidental> proofs) {
        int unknown = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (source == null || gray.length != (long) width * height || source.length != gray.length
                || !Float.isFinite(gap) || gap < 12 || gap > 24) return unknown;
        SourceLocalAccidental.SplitAccidental accepted = null;
        for (var glyph : glyphs) {
            int wide = glyph.maxX() - glyph.minX() + 1;
            int tall = glyph.maxY() - glyph.minY() + 1;
            float clear = head.minX() - glyph.maxX();
            boolean wider = wide > gap * 1.23f;
            if (wide < gap * .82f || wide > gap * 1.53f || tall < gap * 4.65f || tall > gap * 6.15f
                    || clear < 0 || clear > gap * .33f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * 1.78f) continue;
            Component peer = null;
            for (var other : heads) {
                float dy = Math.abs(other.centerY() - head.centerY()), otherClear = other.minX() - glyph.maxX();
                if (dy < gap * 2.36f || dy > gap * 2.86f
                        || Math.abs(other.centerX() - head.centerX()) > gap * .16f
                        || otherClear < 0 || otherClear > gap * .33f
                        || Math.abs(glyph.centerY() - (head.centerY() + other.centerY()) * .5f) > gap * .42f)
                    continue;
                if (peer != null) return unknown;
                peer = other;
            }
            if (peer == null || !sameAccidentalDyadShaft(gray, width, height, head, peer, gap)
                    || !sameAccidentalDyadShaft(source, width, height, head, peer, gap)) continue;
            var up = head.centerY() < peer.centerY() ? head : peer;
            var low = up == head ? peer : head;
            if (up.centerY() - glyph.minY() < gap * .65f || glyph.maxY() - low.centerY() < gap * 1.05f
                    || up.centerY() - glyph.minY() > gap * 1.65f
                    || glyph.maxY() - low.centerY() > gap * 1.90f) continue;
            var strips = new SourceLocalAccidental.AccidentalStrips[2];
            int a = coveredStackedAccidental(gray, source, width, height, glyph, up, gap, strips, 0);
            if (a != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            int b = coveredStackedAccidental(gray, source, width, height, glyph, low, gap, strips, 1);
            if (b == unknown && croppedLowerNaturalOfStack(gray, source, width, height, glyph, low, gap, strips))
                b = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (wider && b == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && lowerNaturalTailOfStack(gray, source, width, height, gap, strips[1])) {
                var ink = strips[1];
                b = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                strips[1] = new SourceLocalAccidental.AccidentalStrips(
                        b, ink.left(), ink.right(), ink.rise(), ink.topFirst(), ink.topLast(),
                        ink.bottomFirst(), ink.bottomLast());
            }
            if (b == unknown || wider && b != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || strips[0].bottom() >= strips[1].top()
                    || strips[0].right() >= up.minX() || strips[1].right() >= low.minX()) continue;
            var footprint = members.producerFootprint(
                    glyph, new ExactComponentMembers.Budget(16_384, 65_536));
            if (footprint == null || footprint.originalIdentity() != glyph
                    || footprint.parentIdentity() != null) continue;
            var labeledPixels = new java.util.HashSet<Integer>();
            for (int pixel : footprint.pixels()) labeledPixels.add(pixel);
            if (!strips[0].represented(labeledPixels, width) || !strips[1].represented(labeledPixels, width))
                continue;
            if (accepted != null) return unknown;
            accepted = new SourceLocalAccidental.SplitAccidental(glyph, up, low, strips[0], strips[1]);
        }
        if (accepted == null) return unknown;
        var pair = accepted;
        if (proofs.stream().noneMatch(found -> found.parent() == pair.parent())) proofs.add(pair);
        return pair.upper() == head ? pair.upperInk().kind() : pair.lowerInk().kind();
    }

    /** A joined upper sign can extend the lower natural's apparent left or right spine. */
    private static boolean lowerNaturalTailOfStack(
            byte[] gray, byte[] raw, int width, int height, float gap,
            SourceLocalAccidental.AccidentalStrips sign) {
        int first = Math.round(gap * .38f), last = Math.round(gap * .85f);
        int xLeft = sign.left() + 1, xRight = sign.right() - 1;
        float axis = (xLeft + xRight) * .5f;
        int leftBase = sign.bottomLast() + Math.round(-sign.rise() * .1f * (xLeft - axis));
        int rightBase = sign.bottomLast() + Math.round(-sign.rise() * .1f * (xRight - axis));
        if (xLeft < 1 || xRight >= width - 1 || Math.min(leftBase, rightBase) + first < 0
                || Math.max(leftBase, rightBase) + last >= height) return false;
        int common = 0, minimum = Math.max(3, Math.round(gap * .31f));
        for (int i = first; i <= last; i++) {
            int leftY = leftBase + i, rightY = rightBase + i;
            if (FlagRootStaffRule.matches(gray, width, height, leftY, Math.round(axis), gap, 165)
                    && FlagRootStaffRule.matches(raw, width, height, leftY, Math.round(axis), gap, 165))
                continue;
            boolean leftPaper = true, rightInk = false;
            for (int dx = -1; dx <= 1; dx++) {
                int pixel = leftY * width + xLeft + dx;
                leftPaper &= (gray[pixel] & 255) > 180 && (raw[pixel] & 255) > 180;
                rightInk |= NaturalSignEvidence.bothPlanesInk(gray, raw, width, xRight + dx, rightY);
            }
            common = leftPaper && rightInk ? common + 1 : 0;
            if (common >= minimum) return true;
        }
        return false;
    }

    /** A lower natural can have narrower strokes than the sharp joined above it. */
    private static boolean croppedLowerNaturalOfStack(
            byte[] gray, byte[] raw, int width, int height, Component parent, Component lower,
            float gap, SourceLocalAccidental.AccidentalStrips[] strips) {
        int maxX = Math.min(parent.maxX(), lower.minX() - 1);
        int minWidth = Math.round(gap * .44f);
        for (int left = parent.minX() + 1; left <= parent.minX() + Math.round(gap * .40f); left++) {
            for (int right = left + minWidth; right <= maxX && right - left <= gap * .81f; right++) {
                var slice = new Component(parent.area(), left, right, parent.minY(), parent.maxY(),
                        (left + right) * .5f, parent.centerY());
                strips[1] = null;
                if (coveredStackedAccidental(gray, raw, width, height, slice, lower, gap, strips, 1)
                        == ScoreNoteEvent.ACCIDENTAL_NATURAL) return true;
            }
        }
        return false;
    }

    private static int coveredStackedAccidental(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component note, float gap,
            SourceLocalAccidental.AccidentalStrips[] strips, int index) {
        int plain = stackedAccidentalCrossbars(gray, raw, width, height, glyph,
                note.centerY(), gap, false, strips, index);
        int unknown = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (plain == unknown) return unknown;
        int withoutRules = stackedAccidentalCrossbars(gray, raw, width, height, glyph,
                note.centerY(), gap, true, null, 0);
        return withoutRules == unknown || withoutRules == plain ? plain : unknown;
    }

    /** Both literal crossed signs have separate strips within an upstem sixth's wide source mask. */
    static int wideJoinedSharpPair(
            byte[] gray, byte[] raw, int width, int height, List<Component> glyphs,
            Component head, List<Component> heads, float gap, ExactComponentMembers.Collector members,
            List<SourceLocalAccidental.SplitAccidental> proofs) {
        int unknown = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (raw == null || gray == null || raw.length != gray.length || gap < 13 || gap > 22) return unknown;
        SourceLocalAccidental.SplitAccidental verified = null;
        for (var glyph : glyphs) {
            int widthOfGlyph = glyph.maxX() - glyph.minX() + 1, heightOfGlyph = glyph.maxY() - glyph.minY() + 1;
            float clearance = head.minX() - glyph.maxX();
            if (widthOfGlyph < gap * 1.37f || widthOfGlyph > gap * 1.82f
                    || heightOfGlyph < gap * 5.15f || heightOfGlyph > gap * 6.12f
                    || clearance < -gap * .20f || clearance > gap * .45f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * 1.74f) continue;
            Component peer = null;
            for (var other : heads) {
                float dy = Math.abs(other.centerY() - head.centerY());
                if (dy < gap * 2.35f || dy > gap * 2.76f
                        || Math.abs(other.centerX() - head.centerX()) > gap * .16f
                        || Math.abs(glyph.centerY() - (head.centerY() + other.centerY()) * .5f) > gap * .30f)
                    continue;
                if (peer != null) return unknown;
                peer = other;
            }
            if (peer == null || !provedSharedUpstem(gray, width, height, head, peer, gap)
                    || !provedSharedUpstem(raw, width, height, head, peer, gap)) continue;
            var upper = head.centerY() < peer.centerY() ? head : peer;
            var lower = upper == head ? peer : head;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(16_384, 65_536));
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
                continue;
            var pixels = new java.util.HashSet<Integer>();
            for (int pixel : footprint.pixels()) pixels.add(pixel);
            var top = stableStackedSharp(gray, raw, width, height, glyph, upper, gap, pixels);
            var bottom = stableStackedSharp(gray, raw, width, height, glyph, lower, gap, pixels);
            if (top == null || bottom == null || top.bottom() >= bottom.top()) continue;
            if (verified != null) return unknown;
            verified = new SourceLocalAccidental.SplitAccidental(glyph, upper, lower, top, bottom);
        }
        if (verified == null) return unknown;
        var pair = verified;
        if (proofs.stream().noneMatch(p -> p.parent() == pair.parent())) proofs.add(pair);
        return ScoreNoteEvent.ACCIDENTAL_SHARP;
    }

    static boolean provedSharedUpstem(byte[] gray, int width, int height, Component a, Component b,
            float gap) {
        var budget = new PrintedBeamShafts.Budget(50_000);
        var first = PrintedBeamShafts.at(gray, width, height, a.centerX(), a.centerY(), gap, budget);
        var second = PrintedBeamShafts.at(gray, width, height, b.centerX(), b.centerY(), gap, budget);
        int matches = 0;
        for (var x : first)
            for (var y : second)
                if (x.direction() == -1 && y.direction() == -1
                        && Math.max(x.left(), y.left()) <= Math.min(x.right(), y.right())
                        && Math.abs(x.endY() - y.endY()) <= gap * .30f) matches++;
        return matches == 1 || (matches == 0 && sameAccidentalDyadShaft(gray, width, height, a, b, gap));
    }

    private static SourceLocalAccidental.AccidentalStrips stableStackedSharp(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component note,
            float gap, java.util.Set<Integer> pixels) {
        int trim = Math.max(1, Math.round(gap * .31f));
        int rise = Math.max(1, Math.round(gap * .18f));
        int fixed = 0;
        SourceLocalAccidental.AccidentalStrips saved = null;
        for (int dy = -rise; dy <= rise; dy++) {
            int supported = 0;
            SourceLocalAccidental.AccidentalStrips match = null;
            for (int left = 0; left <= trim && supported < 4; left++) {
                for (int right = 0; right <= trim; right++) {
                    var crop = new Component(glyph.area(), glyph.minX() + left, glyph.maxX() - right,
                            glyph.minY(), glyph.maxY(), glyph.centerX(), glyph.centerY());
                    var strips = new SourceLocalAccidental.AccidentalStrips[1];
                    int a = stackedAccidentalCrossbars(gray, raw, width, height, crop, note.centerY() + dy,
                            gap, false, strips, 0);
                    if (a != ScoreNoteEvent.ACCIDENTAL_SHARP || strips[0] == null
                            || strips[0].rise() > 2 || strips[0].right() >= note.minX() || !strips[0].represented(pixels, width)) continue;
                    int b = stackedAccidentalCrossbars(gray, raw, width, height, crop, note.centerY() + dy,
                            gap, true, null, 0);
                    if (b == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                        match = strips[0];
                        if (++supported == 4) break;
                    }
                }
            }
            if (supported >= 4) {
                if (saved == null || Math.abs(dy) == 0) saved = match;
                if (++fixed >= 3) return saved;
            }
        }
        return null;
    }

    /** Keep a narrow natural separate from a neighboring shaft or the lower sharp in a sixth. */
    static void recoverCompactNaturalSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Map<Component, Component> naturals,
            Map<Component, Component> sharps) {
        if (raw == null || gray == null || raw.length != gray.length) return;
        for (int start = 0; start + 1 < notes.size(); start++) {
            var a = notes.get(start);
            var b = notes.get(start + 1);
            if (!sharesAccidentalAttack(a, b)
                    || start > 0 && sharesAccidentalAttack(notes.get(start - 1), a)
                    || start + 2 < notes.size() && sharesAccidentalAttack(a, notes.get(start + 2))) continue;
            var upper = a.head().centerY() < b.head().centerY() ? a : b;
            var lower = upper == a ? b : a;
            float gap = upper.staffGap();
            int current = upper.event().writtenAccidental();
            boolean alreadyNatural = current == ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (gap < 13 || gap > 22 || upper.event().staffCount() != 1 || lower.event().staffCount() != 1
                    || upper.event().beamCount() != 2 || lower.event().beamCount() != 2
                    || upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || lower.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || upper.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || lower.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || upper.event().staffStep() - lower.event().staffStep() != 5
                    || Math.abs(upper.head().centerX() - lower.head().centerX()) > gap * .12f
                    || (!alreadyNatural && current != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            && current != ScoreNoteEvent.ACCIDENTAL_SHARP)
                    || naturals.containsKey(upper.head())
                    || !provedSharedUpstem(gray, width, height, upper.head(), lower.head(), gap)
                    || !provedSharedUpstem(raw, width, height, upper.head(), lower.head(), gap)) continue;
            Component choice = null;
            boolean ownedLower = false;
            for (var glyph : glyphs) {
                float clear = upper.head().minX() - glyph.maxX();
                float wide = (glyph.maxX() - glyph.minX() + 1) / gap;
                float tall = (glyph.maxY() - glyph.minY() + 1) / gap;
                boolean separate = wide >= .87f && wide <= 1.09f && tall >= 2.13f && tall <= 2.48f
                        && Math.abs(glyph.centerY() - upper.head().centerY()) <= gap * .31f
                        && clear >= 0 && clear <= gap * .24f;
                boolean joined = wide >= 1.45f && wide <= 1.74f && tall >= 5.38f && tall <= 6.05f
                        && clear >= 0 && clear <= gap * .25f
                        && Math.abs(glyph.centerY() - (upper.head().centerY() + lower.head().centerY()) * .5f)
                                <= gap * .25f
                        && lower.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                if (alreadyNatural) {
                    boolean narrow = wide >= .85f && wide <= 1.07f && tall >= 2.72f && tall <= 3.30f
                            && clear >= -gap * .17f && clear <= gap * .31f
                            && Math.abs(glyph.centerY() - upper.head().centerY()) <= gap * .28f;
                    if (!narrow || !provedLiteralNaturalBesideHead(
                            members, gray, raw, width, height, glyph, upper.head(), gap)) continue;
                    if (choice != null) { choice = null; break; }
                    choice = glyph;
                    continue;
                }
                if (!separate && !joined) continue;
                var foot = members.producerFootprint(glyph, new ExactComponentMembers.Budget(16_384, 65_536));
                if (foot == null || foot.originalIdentity() != glyph || foot.parentIdentity() != null) continue;
                var pixelSet = new java.util.HashSet<Integer>();
                for (int pixel : foot.pixels()) pixelSet.add(pixel);
                var upperSharp = stableStackedSharp(gray, raw, width, height, glyph, upper.head(), gap, pixelSet);
                if (upperSharp != null) continue;
                int naturalLeft = glyph.minX() + Math.round(gap * (joined ? .56f : .17f));
                int naturalRight = Math.min(glyph.maxX(), upper.head().minX() - Math.round(gap * .18f));
                int naturalBottom = Math.min(glyph.maxY(), Math.round(upper.head().centerY() + gap * 1.5f));
                if (!pairedNaturalCrops(gray, raw, width, height, upper.head(), gap, naturalLeft,
                        naturalRight, glyph.minY(), naturalBottom)) continue;
                if (joined && stableStackedSharp(gray, raw, width, height, glyph, lower.head(), gap, pixelSet) == null)
                    continue;
                if (choice != null) { choice = null; break; }
                choice = glyph;
                ownedLower = joined;
            }
            if (choice == null) continue;
            naturals.put(upper.head(), choice);
            if (ownedLower) sharps.put(lower.head(), choice);
        }
    }

    /** A preceding beam shaft can join the model mask of the upper flat above a separate natural. */
    static Map<Component, Component> upperFlatsAboveNaturalOnSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height) {
        var owners = new IdentityHashMap<Component, Component>();
        if (raw == null || gray == null || raw.length != gray.length) return owners;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (!sharesAccidentalAttack(a, b)
                    || (i > 0 && sharesAccidentalAttack(notes.get(i - 1), a))
                    || (i + 2 < notes.size() && sharesAccidentalAttack(a, notes.get(i + 2)))) continue;
            var upper = a.head().centerY() < b.head().centerY() ? a : b;
            var lower = upper == a ? b : a;
            float gap = upper.staffGap();
            if (gap < 13 || gap > 22 || upper.event().staffCount() != 1 || lower.event().staffCount() != 1
                    || upper.event().beamCount() != 2 || lower.event().beamCount() != 2
                    || upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || lower.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || upper.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || lower.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || upper.event().staffStep() - lower.event().staffStep() != 5
                    || Math.abs(upper.head().centerX() - lower.head().centerX()) > gap * .12f
                    || upper.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || lower.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || !provedSharedUpstem(gray, width, height, upper.head(), lower.head(), gap)
                    || !provedSharedUpstem(raw, width, height, upper.head(), lower.head(), gap)) continue;
            Component flat = null;
            boolean independentNatural = false;
            for (var glyph : glyphs) {
                float clear = upper.head().minX() - glyph.maxX();
                float wide = (glyph.maxX() - glyph.minX() + 1) / gap;
                float tall = (glyph.maxY() - glyph.minY() + 1) / gap;
                if (clear < -gap * .08f || clear > gap * .29f) continue;
                if (wide >= .85f && wide <= 1.07f && tall >= 2.92f && tall <= 3.28f
                        && Math.abs(glyph.centerY() - lower.head().centerY()) < gap * .28f
                        && AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, glyph, lower.head(), gap)
                        && AccidentalRailEvidence.rawNaturalAtSeed(raw, width, height, glyph, lower.head(), gap)) {
                    independentNatural = true;
                }
                if (wide < 1.70f || wide > 2.0f || tall < 3.11f || tall > 3.43f
                        || upper.head().centerY() - glyph.minY() < gap * 1.54f
                        || upper.head().centerY() - glyph.minY() > gap * 1.90f
                        || glyph.maxY() - upper.head().centerY() < gap * 1.32f
                        || glyph.maxY() - upper.head().centerY() > gap * 1.60f) continue;
                if (!ownsFlatAboveLowerNatural(glyph, upper.head(), gap, members, gray, raw, width, height)) continue;
                if (flat != null) { flat = null; break; }
                flat = glyph;
            }
            if (flat != null && independentNatural) owners.put(upper.head(), flat);
        }
        return owners;
    }

    private static boolean ownsFlatAboveLowerNatural(
            Component glyph, Component note, float gap, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height) {
        var foot = members.producerFootprint(glyph, new ExactComponentMembers.Budget(16_384, 65_536));
        if (foot == null || foot.originalIdentity() != glyph || foot.parentIdentity() != null) return false;
        int left = glyph.minX() + Math.round(gap * .76f);
        int right = Math.min(note.minX() - 1, glyph.maxX() + Math.round(gap * .22f));
        int top = glyph.minY() - Math.round(gap * .16f);
        int bottom = Math.round(note.centerY() + gap * .82f);
        int pad = Math.round(gap * 1.6f);
        int x0 = left - pad, y0 = top - pad;
        int w = right - left + 1 + 2 * pad, h = bottom - top + 1 + 2 * pad;
        if (x0 < 0 || y0 < 0 || x0 + w > width || y0 + h > height || left >= right || top >= bottom)
            return false;
        var ownedInk = new byte[w * h];
        java.util.Arrays.fill(ownedInk, (byte) 255);
        for (int pixel : foot.pixels()) {
            int x = pixel % width, y = pixel / width;
            if (x >= left && x <= right && y >= top && y <= bottom)
                ownedInk[(y - y0) * w + x - x0] = (byte) Math.max(gray[pixel] & 255, raw[pixel] & 255);
        }
        return PrintedFlatGlyph.matches(ownedInk, w, h, pad, pad, right - x0, bottom - y0, gap)
                && PrintedFlatGlyph.matches(ownedInk, w, h, pad + 1, pad + 1, right - x0, bottom - y0 - 1, gap);
    }

    /** Confirm the written natural even if its semantic crop touches the following head. */
    private static boolean provedLiteralNaturalBesideHead(
            ExactComponentMembers.Collector members, byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, float gap) {
        var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8_192, 32_768));
        if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
            return false;
        int right = Math.min(glyph.maxX(), head.minX() + Math.round(gap * .15f));
        var constrainedHead = new Component(head.area(), Math.max(head.minX(), right + Math.round(gap * .15f)),
                head.maxX(), head.minY(), head.maxY(), head.centerX(), head.centerY());
        return pairedNaturalCrops(gray, raw, width, height, constrainedHead, gap, glyph.minX(),
                right, glyph.minY(), glyph.maxY());
    }

    private static boolean pairedNaturalCrops(
            byte[] gray, byte[] raw, int width, int height, Component head, float gap,
            int left, int right, int top, int bottom) {
        int supported = 0;
        for (int trim = 0; trim < 3; trim++) {
            for (int end = 0; end < 3; end++) {
                if (right - end - left - trim < gap * .52f) continue;
                var seed = new Component(Math.round(gap * gap), left + trim, right - end, top, bottom,
                        (left + trim + right - end) * .5f, (top + bottom) * .5f);
                if (rawNaturalAtSeed(gray, width, height, seed, head, gap, 0, 180)
                        && rawNaturalAtSeed(raw, width, height, seed, head, gap, 0, 180)
                        && ++supported == 3) return true;
            }
        }
        return false;
    }

    static boolean sameAccidentalDyadShaft(
            byte[] gray, int width, int height, Component head, Component peer, float gap) {
        if (!filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(gray, width, height, peer, gap)) return false;
        var a = attachedRawStem(gray, width, height, head, gap, 2, 170);
        var b = attachedRawStem(gray, width, height, peer, gap, 2, 170);
        return a != null && b != null && a[2] == b[2]
                && Math.abs(a[0] - b[0]) <= 2 && Math.abs(a[1] - b[1]) <= 2;
    }

    static Map<Component, Component> naturalHeadsInBeamedThirds(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Map<Component, Component> sharpFragments) {
        Map<Component, Component> recovered = new IdentityHashMap<>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height) return recovered;
        for (int start = 0; start < notes.size(); ) {
            var a = notes.get(start);
            var first = a.event();
            int end = start + 1;
            while (end < notes.size() && sharesAccidentalAttack(a, notes.get(end))) end++;
            if (end == start + 2) {
                var b = notes.get(start + 1);
                float gap = a.staffGap();
                boolean beamed = first.staffCount() == 1 && first.beamCount() >= 2 && b.event().beamCount() >= 2
                        && first.kind() == ScoreNoteEvent.Kind.PITCHED
                        && b.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && ((first.articulations() | b.event().articulations()) & NoteOrnament.GRACE) == 0;
                var upper = a.head().centerY() < b.head().centerY() ? a : b;
                var lower = upper == a ? b : a;
                int interval = upper.event().staffStep() - lower.event().staffStep();
                float separation = lower.head().centerY() - upper.head().centerY();
                if (beamed && interval == 5 && separation >= gap * 2.32f && separation <= gap * 2.76f
                        && lower.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        && upper.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    var glyph = upperNaturalOverSeparateNatural(
                            glyphs, members, gray, raw, width, height, upper.head(), lower.head(), gap);
                    if (glyph != null) recovered.put(upper.head(), glyph);
                } else if (beamed && interval == 2 && separation >= gap * .90f && separation <= gap * 1.20f) {
                    if (lower.event().visualSize() == ScoreNoteEvent.VisualSize.FULL
                            && upper.event().visualSize() == ScoreNoteEvent.VisualSize.FULL
                            && lower.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            && upper.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        recoverCancelledSharpInThird(glyphs, members, lower.head(), upper.head(),
                                gray, raw, width, height, gap, recovered, sharpFragments);
                    for (int index = start; index < end; index++) {
                        var note = notes.get(index);
                        var peer = index == start ? b : a;
                        int accidental = note.event().writtenAccidental();
                        if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                || accidental == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                            var glyph = naturalInBeamedThird(
                                        glyphs, members, note.head(), peer.head(),
                                        peer.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL,
                                        gray, raw, width, height, gap);
                            if (glyph == null && accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                    && peer.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                                    && note.head().centerY() > peer.head().centerY())
                                glyph = lowerNaturalBesideCompactUpperSharp(glyphs, members, note.head(),
                                        peer.head(), gray, raw, width, height, gap);
                            if (glyph != null) recovered.put(note.head(), glyph);
                        }
                    }
                }
            }
            start = end;
        }
        return recovered;
    }

    /** Two original natural signs can overlap in height while retaining separate source members. */
    private static Component upperNaturalOverSeparateNatural(
            List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Component upper, Component lower, float gap) {
        if (gap < 12 || gap > 24) return null;
        var budget = new ExactComponentMembers.Budget(16_384, 65_536);
        Component lowerNatural = null;
        for (var glyph : glyphs) {
            if (!compactSeparateNatural(glyph, lower, gap)) continue;
            var footprint = members.producerFootprint(glyph, budget);
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null
                    || !lowerNaturalInJoinedSigns(gray, width, height, glyph, lower, upper, gap)
                    || !lowerNaturalInJoinedSigns(raw, width, height, glyph, lower, upper, gap)) continue;
            if (lowerNatural != null) return null;
            lowerNatural = glyph;
        }
        if (lowerNatural == null || !sameAccidentalDyadShaft(gray, width, height, upper, lower, gap)
                || !sameAccidentalDyadShaft(raw, width, height, upper, lower, gap)) return null;
        Component upperNatural = null;
        for (var glyph : glyphs) {
            if (!compactSeparateNatural(glyph, upper, gap)
                    || glyph.maxY() - lowerNatural.minY() > gap * .58f
                    || Math.abs(glyph.centerX() - lowerNatural.centerX()) > gap * .40f
                    || coveredStackedAccidental(gray, raw, width, height, glyph, lower, gap, null, 0)
                            == ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
            var footprint = members.producerFootprint(glyph, budget);
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
                continue;
            var strips = new SourceLocalAccidental.AccidentalStrips[1];
            if (coveredStackedAccidental(gray, raw, width, height, glyph, upper, gap, strips, 0)
                    != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
            var pixels = new java.util.HashSet<Integer>();
            for (int pixel : footprint.pixels()) pixels.add(pixel);
            if (!strips[0].represented(pixels, width)) continue;
            if (upperNatural != null) return null;
            upperNatural = glyph;
        }
        return upperNatural;
    }

    private static boolean compactSeparateNatural(Component glyph, Component head, float gap) {
        int width = glyph.maxX() - glyph.minX() + 1, height = glyph.maxY() - glyph.minY() + 1;
        int clearance = head.minX() - glyph.maxX();
        return width >= gap * .70f && width <= gap * 1.14f
                && height >= gap * 2.55f && height <= gap * 3.27f
                && clearance >= 1 && clearance <= gap * .50f
                && Math.abs(glyph.centerY() - head.centerY()) <= gap * .25f;
    }

    /** A cancellation natural and its sharp can touch at the upper note of a tightly spaced third. */
    private static void recoverCancelledSharpInThird(
            List<Component> glyphs, ExactComponentMembers.Collector members,
            Component lower, Component upper, byte[] gray, byte[] raw, int width, int height, float gap,
            Map<Component, Component> naturals, Map<Component, Component> sharps) {
        if (gap < 13 || gap > 22 || Math.abs(upper.centerX() - lower.centerX()) > gap * .18f) return;
        Component natural = null, compound = null;
        for (var cluster : glyphs) {
            int span = cluster.maxX() - cluster.minX() + 1, tall = cluster.maxY() - cluster.minY() + 1;
            if (span < gap * 1.85f || span > gap * 2.35f || tall < gap * 2.55f || tall > gap * 3.20f
                    || cluster.maxX() - upper.minX() < -gap * .23f || cluster.maxX() - upper.minX() > gap * .25f
                    || Math.abs(cluster.centerY() - upper.centerY()) > gap * .24f) continue;
            var ownership = members.producerFootprint(cluster, new ExactComponentMembers.Budget(8192, 32768));
            if (ownership == null || ownership.originalIdentity() != cluster || ownership.parentIdentity() != null)
                continue;
            for (var left : glyphs) {
                int clearance = cluster.minX() - left.maxX();
                int leftWidth = left.maxX() - left.minX() + 1;
                int leftHeight = left.maxY() - left.minY() + 1;
                if (clearance < 1 || clearance > gap * .34f
                        || leftWidth < gap * .85f || leftWidth > gap * 1.14f
                        || leftHeight < gap * 2.55f || leftHeight > gap * 3.16f
                        || Math.abs(left.centerY() - lower.centerY()) > gap * .23f) continue;
                var footprint = members.producerFootprint(left, new ExactComponentMembers.Budget(8192, 32768));
                if (footprint == null || footprint.originalIdentity() != left || footprint.parentIdentity() != null)
                    continue;
                if (!ownsCancelledSharpInThird(gray, width, height, lower, upper, left, cluster, gap)
                        || !ownsCancelledSharpInThird(raw, width, height, lower, upper, left, cluster, gap))
                    continue;
                if (compound != null) return;
                natural = left;
                compound = cluster;
            }
        }
        if (compound != null) {
            naturals.put(lower, natural);
            sharps.put(upper, compound);
        }
    }

    private static boolean ownsCancelledSharpInThird(
            byte[] plane, int width, int height, Component lower, Component upper,
            Component natural, Component compound, float gap) {
        if (!sameAccidentalDyadShaft(plane, width, height, lower, upper, gap)) return false;
        int prefixLeft = compound.minX() - Math.round(gap * .19f);
        int prefixRight = prefixLeft + Math.round(gap * .82f);
        int lowerLeft = natural.minX() - Math.round(gap * .13f);
        int lowerRight = lowerLeft + Math.round(gap * .76f);
        int sharpLeft = compound.minX() + Math.round(gap * .79f);
        int sharpRight = Math.min(upper.minX() - 1, compound.maxX() - Math.round(gap * .13f));
        int sharpTop = compound.minY() - Math.round(gap * .25f);
        int lowerBottom = natural.maxY() - Math.round(gap * .25f);
        if (lowerLeft < 0 || sharpRight >= width || sharpRight - sharpLeft < gap * .72f
                || sharpTop < 0 || lowerBottom >= height || compound.maxY() >= height) return false;
        var lowerSeed = new Component(1, lowerLeft, lowerRight, natural.minY(), lowerBottom,
                (lowerLeft + lowerRight) * .5f, (natural.minY() + lowerBottom) * .5f);
        var prefix = new Component(1, prefixLeft, prefixRight, compound.minY(), compound.maxY(),
                (prefixLeft + prefixRight) * .5f, (compound.minY() + compound.maxY()) * .5f);
        return cancellationNaturalAtAperture(plane, width, height, lowerSeed, lower, upper, gap, 0)
                && cancellationNaturalAtAperture(plane, width, height, prefix, upper, lower, gap, 1)
                && DoubleSharpEvidence.rawSharpInBounds(plane, width, height, upper, gap,
                        sharpLeft, sharpRight, sharpTop, compound.maxY(), false, true)
                && !DoubleSharpEvidence.rawSharpInBounds(plane, width, height, lower, gap,
                        sharpLeft, sharpRight, sharpTop, compound.maxY(), false, true);
    }

    /** The semantic edge can include an extra row or column beside the two optical spines. */
    private static boolean cancellationNaturalAtAperture(
            byte[] plane,
            int width,
            int height,
            Component seed,
            Component owner,
            Component competing,
            float gap,
            int horizontalInset) {
        if (lowerNaturalInJoinedSigns(plane, width, height, seed, owner, competing, gap)) return true;
        var inset = new Component(
                1, seed.minX() + horizontalInset, seed.maxX() + horizontalInset,
                seed.minY() + 1, seed.maxY(), seed.centerX() + horizontalInset, seed.centerY() + .5f);
        return lowerNaturalInJoinedSigns(plane, width, height, inset, owner, competing, gap);
    }

    static Map<Component, Component> sharpFragmentsBesideBeamedSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height) {
        Map<Component, Component> recovered = new IdentityHashMap<>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height) return recovered;
        for (int start = 0; start < notes.size(); ) {
            var first = notes.get(start);
            int end = start + 1;
            while (end < notes.size() && sharesAccidentalAttack(first, notes.get(end))) end++;
            if (end == start + 2) {
                var second = notes.get(start + 1);
                var upper = first.head().centerY() < second.head().centerY() ? first : second;
                var lower = upper == first ? second : first;
                float gap = upper.staffGap();
                float dy = lower.head().centerY() - upper.head().centerY();
                if (gap >= 12 && gap <= 24 && upper.event().staffCount() == 1
                        && upper.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && lower.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && upper.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && Math.min(upper.event().beamCount(), lower.event().beamCount()) >= 2
                        && ((upper.event().articulations() | lower.event().articulations()) & NoteOrnament.GRACE) == 0
                        && upper.event().staffStep() - lower.event().staffStep() == 5
                        && dy >= gap * 2.32f && dy <= gap * 2.72f) {
                    var glyph = sharpFragmentBesideUpperHead(glyphs, members, upper.head(), lower.head(),
                            gray, raw, width, height, gap);
                    if (glyph != null) recovered.put(upper.head(), glyph);
                }
            }
            start = end;
        }
        return recovered;
    }

    /** A compact semantic fragment at the upper oval still needs both crossed stems in the source. */
    private static Component sharpFragmentBesideUpperHead(
            List<Component> glyphs, ExactComponentMembers.Collector members, Component upper, Component lower,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        Component found = null;
        for (var glyph : glyphs) {
            float right = upper.centerX() - glyph.maxX();
            int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
            if (right < gap * .56f || right > gap * .81f || glyph.maxX() >= upper.minX()
                    || wide < gap * .50f || wide > gap * .82f || tall < gap * .75f || tall > gap * 1.15f
                    || glyph.area() < gap * gap * .23f || glyph.area() > gap * gap * .43f
                    || upper.centerY() - glyph.centerY() < gap * .27f
                    || upper.centerY() - glyph.centerY() > gap * .62f) continue;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8_192, 32_768));
            if (footprint == null || footprint.originalIdentity() != glyph
                    || footprint.parentIdentity() != null
                    || !sameAccidentalDyadShaft(gray, width, height, upper, lower, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, upper, lower, gap)) continue;
            int seam = glyph.minX() + Math.round(gap * .125f);
            if (!DoubleSharpEvidence.printedSharpBeforeDyad(gray, width, height, seam, upper.centerX(), upper.centerY(), gap)
                    || !DoubleSharpEvidence.printedSharpBeforeDyad(raw, width, height, seam, upper.centerX(), upper.centerY(), gap)
                    || DoubleSharpEvidence.printedSharpBeforeDyad(raw, width, height, seam, lower.centerX(), lower.centerY(), gap))
                continue;
            if (found != null) return null;
            found = glyph;
        }
        return found;
    }

    /** Both sharps in a staggered sixth need their own pitch-local ink on a shared parent. */
    static Map<Component, Component> staggeredSharpsOnBeamedSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height) {
        var recovered = new IdentityHashMap<Component, Component>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height)
            return recovered;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (!sharesDividerDyadAttack(a, b)
                    || i > 0 && sharesDividerDyadAttack(a, notes.get(i - 1))
                    || i + 2 < notes.size() && sharesDividerDyadAttack(a, notes.get(i + 2))) continue;
            var upper = a.head().centerY() < b.head().centerY() ? a : b;
            var lower = upper == a ? b : a;
            float gap = lower.staffGap();
            float distance = lower.head().centerY() - upper.head().centerY();
            if (gap < 12 || gap > 24 || lower.event().staffCount() != 1
                    || upper.event().beamCount() != 2 || lower.event().beamCount() != 2
                    || upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || lower.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || upper.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || lower.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ((upper.event().articulations() | lower.event().articulations()) & NoteOrnament.GRACE) != 0
                    || upper.event().staffStep() - lower.event().staffStep() != 5
                    || distance < gap * 2.44f || distance > gap * 2.74f) continue;
            var glyph = staggeredSharpBody(glyphs, members, gray, raw, width, height, upper.head(), lower.head(), gap);
            if (glyph != null) {
                recovered.put(upper.head(), glyph);
                recovered.put(lower.head(), glyph);
            }
        }
        return recovered;
    }

    private static Component staggeredSharpBody(
            List<Component> glyphs, ExactComponentMembers.Collector members, byte[] gray,
            byte[] raw, int width, int height, Component upper, Component lower, float gap) {
        Component owner = null;
        for (var glyph : glyphs) {
            int clearance = Math.min(upper.minX(), lower.minX()) - glyph.maxX();
            int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
            if (clearance < 1 || clearance > .28f * gap || wide < 1.98f * gap || wide > 2.33f * gap
                    || tall < 5.18f * gap || tall > 5.85f * gap
                    || glyph.area() < 3.22f * gap * gap || glyph.area() > 4.16f * gap * gap
                    || upper.centerY() - glyph.minY() < 1.25f * gap || upper.centerY() - glyph.minY() > 1.75f * gap
                    || glyph.maxY() - lower.centerY() < 1.17f * gap || glyph.maxY() - lower.centerY() > 1.68f * gap)
                continue;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null
                    || !sameAccidentalDyadShaft(gray, width, height, upper, lower, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, upper, lower, gap)) continue;
            int left = glyph.minX() + Math.round(.56f * gap), right = glyph.maxX() - Math.round(.25f * gap);
            int top = Math.round(upper.centerY() - 1.65f * gap), bottom = Math.round(upper.centerY() + 1.36f * gap);
            if (left < 0 || right >= width || top < 0 || bottom >= height) continue;
            var signs = new SourceLocalAccidental.AccidentalStrips[1];
            if (coveredStackedAccidental(gray, raw, width, height, glyph, lower, gap, signs, 0)
                            != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || signs[0].top() <= bottom || signs[0].right() >= left + .39f * gap)
                continue;
            var pixels = new java.util.HashSet<Integer>();
            for (int pixel : footprint.pixels()) pixels.add(pixel);
            if (!signs[0].represented(pixels, width)
                    || !ownedStaggeredUpperSharp(gray, width, height, upper, gap,
                            left, right, top, bottom, footprint.pixels())
                    || !ownedStaggeredUpperSharp(raw, width, height, upper, gap,
                            left, right, top, bottom, footprint.pixels())) continue;
            if (owner != null) return null;
            owner = glyph;
        }
        return owner;
    }

    private static boolean ownedStaggeredUpperSharp(
            byte[] plane, int width, int height, Component upper, float gap,
            int left, int right, int top, int bottom, int[] pixels) {
        float pitch = rawSharpPitchInBounds(
                plane, width, height, upper, gap, left, right, top, bottom, false, false);
        if (!Float.isFinite(pitch) || Math.abs(pitch - upper.centerY()) > .20f * gap) return false;
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 1.16f * gap || w > 1.52f * gap || h < 2.8f * gap || h > 3.2f * gap) return false;
        var clipped = new byte[w * h];
        java.util.Arrays.fill(clipped, (byte) 255);
        for (int pixel : pixels) {
            int x = pixel % width - left, y = pixel / width - top;
            if (x >= 0 && x < w && y >= 0 && y < h) clipped[y * w + x] = plane[pixel];
        }
        var local = WrittenAccidentalSelection.accidentalReferenceHead(upper.centerX() - left, upper.centerY() - top, gap);
        float owned = rawSharpPitchInBounds(clipped, w, h, local, gap, 0, w - 1, 0, h - 1, false, false);
        return Math.abs(owned + top - upper.centerY()) <= .20f * gap && Math.abs(owned + top - pitch) <= 2;
    }

    /** Separate a first lower sharp from the divider and shared shaft that clip its label. */
    static Map<Component, Component> dividerJoinedLowerSharps(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            List<Staff> staffs, List<MeasureRegion> measures, byte[] gray, byte[] source,
            int width, int height) {
        var recovered = new IdentityHashMap<Component, Component>();
        if (source == null || source.length != gray.length || gray.length != (long) width * height)
            return recovered;
        int previous = -1;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = notes.get(i);
            int bar = a.event().measureIndex();
            if (bar == previous) continue;
            previous = bar;
            var b = notes.get(i + 1);
            if (bar <= 0 || bar >= measures.size() || !sharesDividerDyadAttack(a, b)
                    || i + 2 < notes.size() && sharesDividerDyadAttack(a, notes.get(i + 2))) continue;
            var lower = a.head().centerY() > b.head().centerY() ? a : b;
            var upper = lower == a ? b : a;
            if (lower.event().staffCount() != 1 || lower.event().beamCount() != 2
                    || upper.event().beamCount() != 2 || upper.event().staffStep() - lower.event().staffStep() != 5
                    || lower.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || upper.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || lower.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || lower.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || upper.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ((lower.event().articulations() | upper.event().articulations()) & NoteOrnament.GRACE) != 0)
                continue;
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, lower.head().centerY());
            if (staff == null || StaffHeadAssignment.nearestHeadStaff(staffs, upper.head().centerY()) != staff) continue;
            float gap = staff.gap;
            var region = measures.get(bar);
            var last = measures.get(bar - 1);
            float seam = width * (last.right() + region.left()) * .5f;
            float distance = lower.head().centerX() - seam;
            if (gap < 10 || gap > 24 || Math.abs(last.top() - region.top()) * height > .35f * gap
                    || region.left() - last.right() < 0 || (region.left() - last.right()) * width > 1.35f * gap
                    || distance < 1.85f * gap || distance > 2.32f * gap) continue;
            Component owner = null;
            for (var glyph : glyphs) {
                int inkWidth = glyph.maxX() - glyph.minX() + 1, inkHeight = glyph.maxY() - glyph.minY() + 1;
                if (Math.abs(glyph.minX() - seam) > .28f * gap
                        || lower.head().minX() - glyph.maxX() < 1
                        || lower.head().minX() - glyph.maxX() > .35f * gap
                        || Math.abs(glyph.centerY() - lower.head().centerY()) > .24f * gap
                        || inkWidth < 1.32f * gap || inkWidth > 1.75f * gap
                        || inkHeight < 2.75f * gap || inkHeight > 3.35f * gap
                        || glyph.area() < 1.95f * gap * gap || glyph.area() > 2.90f * gap * gap)
                    continue;
                var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
                if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
                    continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = glyph;
            }
            if (owner != null && dividerSharpPitch(
                    gray, source, width, height, lower.head(), upper.head(), seam, staff))
                recovered.put(lower.head(), owner);
        }
        return recovered;
    }

    private static boolean sharesDividerDyadAttack(DetectedNote a, DetectedNote b) {
        return a.event().measureIndex() == b.event().measureIndex()
                && a.event().staffIndex() == b.event().staffIndex()
                && Math.abs(a.head().centerX() - b.head().centerX()) <= a.staffGap() * .17f;
    }

    private static boolean dividerSharpPitch(
            byte[] gray, byte[] source, int width, int height, Component lower, Component upper,
            float seam, Staff staff) {
        float gap = staff.gap;
        if (!sameAccidentalDyadShaft(gray, width, height, lower, upper, gap)
                || !sameAccidentalDyadShaft(source, width, height, lower, upper, gap)) return false;
        int[] shaft = attachedRawStem(gray, width, height, lower, gap, 2, 170);
        int[] rawShaft = attachedRawStem(source, width, height, lower, gap, 2, 170);
        if (shaft[2] != 1 || rawShaft[2] != 1 || Math.abs(shaft[0] - rawShaft[0]) > 1) return false;
        var track = staff.pitchTrack;
        float[] line = track == null ? new float[]{staff.pitchBottom, staff.pitchGap} : track.at(seam);
        if (line[0] - 4 * line[1] < 0 || line[0] >= height || !Float.isFinite(line[0])
                || !Float.isFinite(line[1]) || line[1] <= 0) return false;
        var frame = new PlayingTechniqueDetector.Staff(line[0] - 4 * line[1], line[0], line[1], 0, 1);
        int divider = PrintedCadenceDurations.boundaryColumn(gray, width, frame, seam, true, false);
        if (divider < 0 || Math.abs(divider - seam) > .16f * gap
                || divider != PrintedCadenceDurations.boundaryColumn(source, width, frame, seam, true, false))
            return false;
        int left = divider + Math.round(gap * .31f);
        int right = Math.min(shaft[0], rawShaft[0]) - Math.round(gap * .18f);
        int top = Math.round(lower.centerY() - gap * 1.78f), bottom = Math.round(lower.centerY() + gap * 1.92f);
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || right - left + 1 < .76f * gap || right - left + 1 > 1.13f * gap) return false;
        float a = rawSharpPitchInBounds(gray, width, height, lower, gap, left, right, top, bottom, false, false);
        float b = rawSharpPitchInBounds(source, width, height, lower, gap, left, right, top, bottom, false, false);
        return Math.abs(a - lower.centerY()) <= .20f * gap && Math.abs(b - lower.centerY()) <= .20f * gap
                && Math.abs(a - b) <= 1
                && !DoubleSharpEvidence.rawSharpInBounds(gray, width, height, upper, gap, left, right, top, bottom, false)
                && !DoubleSharpEvidence.rawSharpInBounds(source, width, height, upper, gap, left, right, top, bottom, false);
    }

    static Map<Component, Component> flatBowlsUnderBeamedSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Map<Component, Component> provedNaturals) {
        Map<Component, Component> recovered = new IdentityHashMap<>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height) return recovered;
        for (int start = 0; start < notes.size(); ) {
            var first = notes.get(start);
            int end = start + 1;
            while (end < notes.size() && sharesAccidentalAttack(first, notes.get(end))) end++;
            if (end == start + 2) {
                var second = notes.get(start + 1);
                var upper = first.head().centerY() < second.head().centerY() ? first : second;
                var lower = upper == first ? second : first;
                float gap = lower.staffGap();
                float distance = lower.head().centerY() - upper.head().centerY();
                int current = lower.event().writtenAccidental();
                if (gap >= 12 && gap <= 24 && lower.event().staffCount() == 1
                        && upper.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && lower.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && (current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                || current == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                        && Math.min(upper.event().beamCount(), lower.event().beamCount()) >= 2
                        && ((upper.event().articulations() | lower.event().articulations()) & NoteOrnament.GRACE) == 0
                        && upper.event().staffStep() - lower.event().staffStep() == 5
                        && distance >= gap * 2.32f && distance <= gap * 2.78f) {
                    var glyph = flatBowlBesideLowerHead(glyphs, members, lower.head(), upper.head(), gray, raw,
                            width, height, gap);
                    if (glyph == null) {
                        glyph = flatBelowJoinedNatural(glyphs, members, gray, raw, width, height,
                                upper.head(), lower.head(), gap);
                        if (glyph != null) {
                            recovered.put(lower.head(), glyph);
                            provedNaturals.put(upper.head(), glyph);
                        }
                    } else {
                        recovered.put(lower.head(), glyph);
                        int prior = upper.event().writtenAccidental();
                        if ((prior == ScoreNoteEvent.ACCIDENTAL_SHARP
                                        || prior == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                                && upperNaturalAboveFlat(
                                        gray, raw, width, height, glyph, upper.head(), lower.head(), gap, members))
                            provedNaturals.put(upper.head(), glyph);
                    }
                }
            }
            start = end;
        }
        return recovered;
    }

    // Optical x order can interleave a simultaneous chord from the other staff.
    // Compact signs need a shared opening attack and no key. Larger interlocked
    // flats can instead prove two distinct, non-header glyphs on one staff, even
    // when a printed rest delays its first attack relative to the other staff.
    static void addOpeningDyadSigns(
            List<DetectedNote> notes, List<Component> signs, ExactComponentMembers.Collector members,
            List<ScoreKeyChange> keys, List<Component> headers, Map<?, WrittenAccidentalChoice> choices,
            byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Map<Component, Component> flats, Map<Component, Component> sharps) {
        if (raw == null || members == null || signs.isEmpty() || notes.isEmpty()
                || raw.length != gray.length || raw.length != labels.length || raw.length != (long) width * height)
            return;
        boolean plain = headers.isEmpty();
        for (var key : keys) if (key.fifths() != 0) plain = false;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var anchor = notes.get(i);
            int bar = anchor.event().measureIndex();
            float gap = anchor.staffGap();
            if (bar <= 0 || (i > 0 && notes.get(i - 1).event().measureIndex() == bar)
                    || anchor.event().staffCount() != 2 || gap < 6 || gap > 24) continue;
            boolean compact = gap <= 12;
            if (compact && !plain) continue;
            int end = i + 1;
            while (end < notes.size() && notes.get(end).event().measureIndex() == bar
                    && (!compact || Math.abs(notes.get(end).head().centerX() - anchor.head().centerX()) <= .28f * gap)) end++;
            if (compact && (end - i < 3 || end - i > 5)) continue;
            for (int staff = 0; staff < 2; staff++) {
                DetectedNote first = null, last = null;
                int count = 0;
                for (int k = i; k < end; k++) {
                    var note = notes.get(k);
                    if (note.event().staffIndex() != staff) continue;
                    if (!compact && first != null
                            && Math.abs(note.head().centerX() - first.head().centerX()) > .28f * gap) break;
                    if (count++ == 0) first = note;
                    last = note;
                }
                if (count != 2 || !sharesAccidentalAttack(first, last)) continue;
                var high = first.head().centerY() < last.head().centerY() ? first : last;
                var low = high == first ? last : first;
                int steps = high.event().staffStep() - low.event().staffStep();
                if ((steps != 3 && steps != 4) || !unmarkedDyadNote(low, choices)) continue;
                float g = (low.head().centerY() - high.head().centerY()) * 2 / steps;
                float x = (low.head().centerX() + high.head().centerX()) * .5f;
                float y = high.head().centerY(), z = low.head().centerY();
                if (g < gap * .90f || g > gap * 1.10f || x < 3 * g || x >= width
                        || y < 2 * g || z >= height - 1.5f * g) continue;
                if ((compact && wideDyadSharps(high, low, g, signs, members, choices, labels, gray, raw, width, height, sharps))
                        || steps != 3 || !unmarkedDyadNote(high, choices)) continue;
                spines: for (int right = Math.round(x - 1.78f * g); right <= Math.round(x - 1.31f * g); right++) {
                    if (!interlockedFlat(labels, gray, width, right, y, g, true)
                            || !interlockedFlat(labels, raw, width, right, y, g, true)) continue;
                    for (int left = right - Math.round(.55f * g); left <= right - Math.max(2, Math.round(.2f * g)); left++) {
                        if (!interlockedFlat(labels, gray, width, left, z, g, false)
                                || !interlockedFlat(labels, raw, width, left, z, g, false)) continue;
                        Component upper = markedSpine(signs, members, width, right, y, g);
                        Component lower = markedSpine(signs, members, width, left, z, g);
                        if (upper != null && lower != null) {
                            if (!compact && (upper == lower || headers.stream().anyMatch(header ->
                                    overlappingAccidentalComponent(header, upper) || overlappingAccidentalComponent(header, lower))))
                                continue;
                            flats.put(high.head(), upper);
                            flats.put(low.head(), lower);
                            break spines;
                        }
                    }
                }
            }
        }
    }

    private static boolean unmarkedDyadNote(DetectedNote note, Map<?, WrittenAccidentalChoice> choices) {
        var event = note.event();
        var prior = choices.get(note.head());
        if (prior != null && (prior.accidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || prior.glyph() != null || prior.ambiguous())) return false;
        return event.kind() == ScoreNoteEvent.Kind.PITCHED && event.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (event.articulations() & NoteOrnament.GRACE) == 0 && event.beamCount() == 0
                && event.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    // The lower sharp sits farther left than the upper one, opposite to a
    // two-sharp signature. Require both actual components and both crossed bars.
    private static boolean wideDyadSharps(DetectedNote high, DetectedNote low, float gap,
            List<Component> signs, ExactComponentMembers.Collector members, Map<?, WrittenAccidentalChoice> choices,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Map<Component, Component> sharps) {
        boolean missingUpper = unmarkedDyadNote(high, choices);
        if (!missingUpper && (high.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || high.event().kind() != ScoreNoteEvent.Kind.PITCHED || high.event().beamCount() != 0
                || high.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                || (high.event().articulations() & NoteOrnament.GRACE) != 0)) return false;
        if (high.head().centerY() < 2 * gap || low.head().centerY() + 2 * gap >= height
                || low.head().centerX() < 5 * gap) return false;
        Component upper = null, lower = null;
        for (var glyph : signs) {
            float w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
            if (w < 1.3f * gap || w > 1.9f * gap || h < 2.65f * gap || h > 3.35f * gap) continue;
            if (Math.abs(high.head().centerX() - glyph.centerX() - 1.7f * gap) <= .25f * gap
                    && Math.abs(high.head().centerY() - glyph.centerY()) <= .24f * gap) {
                if (upper != null) return false;
                upper = glyph;
            }
            if (Math.abs(low.head().centerX() - glyph.centerX() - 3.5f * gap) <= .29f * gap
                    && Math.abs(low.head().centerY() - glyph.centerY()) <= .24f * gap) {
                if (lower != null) return false;
                lower = glyph;
            }
        }
        if (upper == null || lower == null || lower.maxX() >= upper.minX() || upper.maxX() >= high.head().minX()) return false;
        var prior = choices.get(high.head());
        if (prior != null && (prior.ambiguous() || prior.glyph() != null && prior.glyph() != upper
                || prior.accidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && prior.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP)) return false;
        if (!confirmedDyadSharp(upper, high.head().centerY(), gap, members, labels, gray, raw, width)
                || !confirmedDyadSharp(lower, low.head().centerY(), gap, members, labels, gray, raw, width)) return false;
        sharps.put(low.head(), lower);
        if (missingUpper) sharps.put(high.head(), upper);
        return true;
    }

    private static boolean confirmedDyadSharp(Component glyph, float y, float gap,
            ExactComponentMembers.Collector members, byte[] labels, byte[] gray, byte[] raw, int width) {
        var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(4096, 16384));
        if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
            return false;
        int middle = Math.round(glyph.centerX());
        for (int col = middle - 1; col <= middle + 1; col++)
            if (BassClefHeaders.wideSharp(labels, gray, raw, width, col, y, gap)) return true;
        return false;
    }

    private static Component markedSpine(List<Component> signs, ExactComponentMembers.Collector members,
            int width, int x, float y, float gap) {
        int from = Math.round(y - 1.65f * gap), to = Math.round(y + .4f * gap);
        var budget = new ExactComponentMembers.Budget(4096, 16384);
        for (var sign : signs) {
            if (sign.minX() > x || sign.maxX() < x || sign.maxY() < from || sign.minY() > to
                    || sign.maxX() - sign.minX() > gap * 1.6f || sign.maxY() - sign.minY() > gap * 4.3f) continue;
            var part = members.producerFootprint(sign, budget);
            if (part == null || part.originalIdentity() != sign || part.parentIdentity() != null) continue;
            int count = 0;
            for (int pixel : part.pixels()) {
                if (pixel % width == x && pixel / width >= from && pixel / width <= to) count++;
            }
            if (count >= gap) return sign;
        }
        return null;
    }

    static boolean interlockedFlat(byte[] labels, byte[] image, int width, int x, float y,
            float gap, boolean upper) {
        byte mark = OmrMeasurePostProcessor.CLEF_OR_KEY;
        int dark = 0, post = 0, open = 0, foot = 0, wide = 0, counter = 0;
        int first = Math.round(y - 1.65f * gap), last = Math.round(y + .4f * gap);
        for (int row = first; row <= last; row++) {
            int at = row * width + x;
            if ((image[at] & 255) >= 205) continue;
            dark++;
            if (labels[at] == mark) post++;
        }
        if (dark < (last - first + 1) * .85f || post < 1.03f * gap) return false;
        if (upper) {
            for (int row = Math.round(y - gap * 1.5f); row <= Math.round(y - gap * .73f); row++)
                if (flatRow(labels, image, width, x, row, gap, .32f, .85f) && ++open > 1) return false;
        } else {
            for (int row = Math.round(y + .83f * gap); row <= Math.round(y + 1.1f * gap); row++)
                if (flatRow(labels, image, width, x, row, gap, 0, 0)) return false;
        }
        for (int row = Math.round(y - gap * .34f); row <= Math.round(y + gap * .15f); row++) {
            int at = row * width + x;
            if ((image[at] & 255) >= 205) continue;
            boolean white = false;
            for (int i = 1; i <= Math.round(.75f * gap); i++) {
                if ((image[at + i] & 255) >= 205) white = true;
                else if (white && i >= Math.round(.39f * gap) && labels[at + i] == mark) {
                    counter++;
                    break;
                }
            }
        }
        if (counter < 2) return false;
        for (int row = Math.round(y + gap * .28f); row <= Math.round(y + gap * .59f); row++)
            if (flatRow(labels, image, width, x, row, gap, .11f, .31f)) foot++;
        for (int row = Math.round(y + gap * .39f); row <= Math.round(y + gap * .68f); row++)
            if (flatRow(labels, image, width, x, row, gap, .59f, .78f)) wide++;
        return foot > 0 && wide <= 1;
    }

    private static boolean flatRow(byte[] labels, byte[] image, int width, int x, int row,
            float gap, float first, float last) {
        int at = row * width + x;
        for (int i = Math.round(first * gap); i <= Math.round(last * gap); i++)
            if (labels[at + i] == OmrMeasurePostProcessor.CLEF_OR_KEY && (image[at + i] & 255) < 205) return true;
        return false;
    }

    /** A single model component may connect two physically separate flats beside a shared shaft. */
    static Map<Component, Component> joinedFlatBowlsOnBeamedSixths(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height) {
        var recovered = new IdentityHashMap<Component, Component>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height)
            return recovered;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (!sharesDividerDyadAttack(a, b)
                    || i > 0 && sharesDividerDyadAttack(a, notes.get(i - 1))
                    || i + 2 < notes.size() && sharesDividerDyadAttack(a, notes.get(i + 2))) continue;
            var up = a.head().centerY() < b.head().centerY() ? a : b;
            var low = up == a ? b : a;
            float gap = low.staffGap();
            float distance = low.head().centerY() - up.head().centerY();
            if (gap < 12 || gap > 24 || low.event().staffCount() != 1
                    || up.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || low.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || up.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || low.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || up.event().beamCount() != 2 || low.event().beamCount() != 2
                    || up.event().staffStep() - low.event().staffStep() != 5
                    || distance < gap * 2.63f || distance > gap * 2.84f
                    || up.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                            && low.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    || ((up.event().articulations() | low.event().articulations()) & NoteOrnament.GRACE) != 0)
                continue;
            var owner = pairedFlatBody(glyphs, members, gray, raw, width, height, up.head(), low.head(), gap);
            if (owner != null) {
                recovered.put(up.head(), owner);
                recovered.put(low.head(), owner);
            }
        }
        return recovered;
    }

    private static Component pairedFlatBody(
            List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Component upper, Component lower, float gap) {
        Component accepted = null;
        for (var glyph : glyphs) {
            int clear = Math.min(upper.minX(), lower.minX()) - glyph.maxX();
            int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
            if (clear < 1 || clear > .34f * gap || wide < .95f * gap || wide > 1.23f * gap
                    || tall < 4.65f * gap || tall > 5.42f * gap
                    || glyph.area() < 1.90f * gap * gap || glyph.area() > 2.70f * gap * gap
                    || upper.centerY() - glyph.minY() < 1.30f * gap || upper.centerY() - glyph.minY() > 1.84f * gap
                    || glyph.maxY() - lower.centerY() < .58f * gap || glyph.maxY() - lower.centerY() > .99f * gap)
                continue;
            var proof = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
            if (proof == null || proof.originalIdentity() != glyph || proof.parentIdentity() != null
                    || !sameAccidentalDyadShaft(gray, width, height, upper, lower, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, upper, lower, gap)) continue;
            if (!twoFlatShapes(gray, width, height, glyph, proof.pixels(), upper, lower, gap)
                    || !twoFlatShapes(raw, width, height, glyph, proof.pixels(), upper, lower, gap)) continue;
            if (accepted != null) return null;
            accepted = glyph;
        }
        return accepted;
    }

    private static boolean twoFlatShapes(
            byte[] image, int width, int height, Component glyph, int[] pixels,
            Component upper, Component lower, float gap) {
        int topUpper = Math.round(upper.centerY() - 1.80f * gap);
        int bottomUpper = Math.round(upper.centerY() + .85f * gap);
        int topLower = Math.round(lower.centerY() - 1.80f * gap);
        int bottomLower = Math.round(lower.centerY() + .85f * gap);
        if (bottomUpper >= topLower || topUpper < 0 || bottomLower >= height) return false;
        int pad = Math.round(2 * gap);
        int x0 = Math.max(0, glyph.minX() - pad), y0 = Math.max(0, topUpper - pad);
        int w = Math.min(width - 1, glyph.maxX() + pad) - x0 + 1;
        int h = Math.min(height - 1, bottomLower + pad) - y0 + 1;
        var local = new byte[w * h];
        java.util.Arrays.fill(local, (byte) 255);
        for (int index : pixels) {
            int x = index % width - x0, y = index / width - y0;
            if (x < 0 || x >= w || y < 0 || y >= h) return false;
            local[y * w + x] = image[index];
        }
        return PrintedFlatGlyph.matches(local, w, h, Math.round(upper.centerX() - 1.85f * gap) - x0,
                        topUpper - y0, Math.round(upper.centerX() - .72f * gap) - x0, bottomUpper - y0, gap)
                && PrintedFlatGlyph.matches(local, w, h, Math.round(lower.centerX() - 1.85f * gap) - x0,
                        topLower - y0, Math.round(lower.centerX() - .72f * gap) - x0, bottomLower - y0, gap);
    }

    private static boolean upperNaturalAboveFlat(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component upper,
            Component lower, float gap, ExactComponentMembers.Collector members) {
        var proof = new SourceLocalAccidental.AccidentalStrips[1];
        if (coveredStackedAccidental(gray, raw, width, height, glyph, upper, gap, proof, 0)
                != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || proof[0].bottom() >= lower.centerY() - gap * 1.12f) return false;
        var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
        if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
            return false;
        var pixels = new java.util.HashSet<Integer>();
        for (int pixel : footprint.pixels()) pixels.add(pixel);
        return proof[0].represented(pixels, width);
    }

    private static Component flatBowlBesideLowerHead(
            List<Component> glyphs, ExactComponentMembers.Collector members, Component lower, Component upper,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        Component found = null;
        int top = Math.round(lower.centerY() - gap * 1.24f), bottom = Math.round(lower.centerY() + gap * .78f);
        int left = Math.round(lower.centerX() - gap * 1.88f), right = Math.round(lower.centerX() - gap * .70f);
        if (top < 0 || left < 0 || bottom >= height || right >= width) return null;
        int span = right - left + 1;
        for (var glyph : glyphs) {
            if (glyph.minX() > left + gap * .60f || glyph.maxX() < right - gap * .25f
                    || glyph.maxX() >= lower.minX() || glyph.maxY() < bottom - gap * .32f
                    || glyph.minY() > top || glyph.maxX() - glyph.minX() + 1 > gap * 1.28f) continue;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null)
                continue;
            boolean[] own = new boolean[span * (bottom - top + 1)];
            for (int pixel : footprint.pixels()) {
                int x = pixel % width, y = pixel / width;
                if (x >= left && x <= right && y >= top && y <= bottom)
                    own[(y - top) * span + x - left] = true;
            }
            boolean flat = false;
            for (int x = Math.round(lower.centerX() - gap * 1.75f);
                    x <= Math.round(lower.centerX() - gap * 1.35f); x++) {
                int edge = Math.min(Math.round(lower.centerX() - gap * .76f), x + Math.round(gap * .87f));
                if (edge - x < gap * .56f) continue;
                if (flatSpineCounterAndTaper(gray, width, lower.centerY(), gap, x, edge, own, span, left, top)
                        && flatSpineCounterAndTaper(raw, width, lower.centerY(), gap, x, edge, own, span, left, top)) {
                    flat = true;
                    break;
                }
            }
            if (!flat || !sameAccidentalDyadShaft(gray, width, height, lower, upper, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, lower, upper, gap)) continue;
            if (found != null) return null;
            found = glyph;
        }
        return found;
    }

    /** Keep the lower flat independent of the upper natural's descending right spine. */
    private static Component flatBelowJoinedNatural(
            List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Component upper, Component lower, float gap) {
        Component found = null;
        int left = Math.round(lower.centerX() - gap * 2.06f);
        int right = Math.round(lower.centerX() - gap * 1.29f);
        int top = Math.round(lower.centerY() - gap * 1.70f);
        int bottom = Math.round(lower.centerY() + gap * .81f);
        int pad = Math.round(2 * gap);
        if (left - pad < 0 || right + pad >= width || top - pad < 0 || bottom + pad >= height)
            return null;
        int x0 = left - pad, y0 = top - pad;
        int w = right + pad - x0 + 1, h = bottom + pad - y0 + 1;
        for (var glyph : glyphs) {
            int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
            int bodyClearance = Math.min(upper.minX(), lower.minX()) - glyph.maxX();
            if (wide < gap * .96f || wide > gap * 1.24f || tall < gap * 4.56f || tall > gap * 5.10f
                    || glyph.area() < gap * gap * 2.20f || glyph.area() > gap * gap * 2.85f
                    || bodyClearance < 1 || bodyClearance > gap * .30f
                    || glyph.minX() < left || glyph.minX() > left + gap * .30f
                    || glyph.maxX() - right < gap * .30f || glyph.maxX() - right > gap * .55f
                    || upper.centerY() - glyph.minY() < gap * 1.26f || upper.centerY() - glyph.minY() > gap * 1.70f
                    || glyph.maxY() - lower.centerY() < gap * .54f || glyph.maxY() - lower.centerY() > gap * .84f) continue;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(8192, 32768));
            if (footprint == null || footprint.originalIdentity() != glyph || footprint.parentIdentity() != null
                    || !sameAccidentalDyadShaft(gray, width, height, upper, lower, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, upper, lower, gap)
                    || !upperNaturalAboveFlat(gray, raw, width, height, glyph, upper, lower, gap, members))
                continue;
            var normalized = new byte[w * h];
            var original = new byte[w * h];
            java.util.Arrays.fill(normalized, (byte) 255);
            java.util.Arrays.fill(original, (byte) 255);
            for (int pixel : footprint.pixels()) {
                int x = pixel % width, y = pixel / width;
                if (x < left || x > right || y < y0 || y >= y0 + h) continue;
                int at = (y - y0) * w + x - x0;
                normalized[at] = gray[pixel];
                original[at] = raw[pixel];
            }
            if (!PrintedFlatGlyph.matches(normalized, w, h, left - x0, top - y0,
                            right - x0, bottom - y0, gap)
                    || !PrintedFlatGlyph.matches(original, w, h, left - x0, top - y0,
                            right - x0, bottom - y0, gap)) continue;
            if (found != null) return null;
            found = glyph;
        }
        return found;
    }

    /** The lower bowl surrounds paper and then curves back into the left spine. */
    private static boolean flatSpineCounterAndTaper(
            byte[] image, int width, float y, float gap, int spine, int edge,
            boolean[] members, int span, int left, int top) {
        return flatSpineCounterAndTaper(image, width, y, gap, spine, edge, members, span, left, top, edge, 3);
    }

    private static boolean flatSpineCounterAndTaper(
            byte[] image, int width, float y, float gap, int spine, int edge,
            boolean[] members, int span, int left, int top, int clearUntil, int counterMinimum) {
        int stem = 0, counter = 0, taper = 0, innermost = edge;
        int total = 0;
        for (int row = Math.round(y - gap * 1.14f); row <= Math.round(y - gap * .52f); row++) {
            int at = row * width;
            int member = (row - top) * span - left;
            int side = 0, right = 0;
            for (int col = spine; col <= edge; col++) {
                if ((image[at + col] & 255) >= 165) continue;
                if (col <= spine + 2) side++;
                else if (col >= spine + 4 && col <= clearUntil && members[member + col]) right++;
            }
            if (side >= 2 && right == 0) stem++;
        }
        if (stem < 3) return false;
        for (int row = Math.round(y - gap * .27f); row <= Math.round(y + gap * .21f); row++) {
            int at = row * width;
            int member = (row - top) * span - left;
            int side = 0;
            for (int col = spine; col <= spine + 2; col++)
                if ((image[at + col] & 255) < 165) side++;
            if (side < 2) continue;
            for (int col = spine + 5; col < edge - 2; col++) {
                if ((image[at + col] & 255) < 165 || (image[at + col + 1] & 255) < 165
                        || (image[at + col + 2] & 255) < 165) continue;
                int right = 0, last = col;
                for (int x = col + 3; x <= edge; x++) {
                    if (!members[member + x] || (image[at + x] & 255) >= 165) continue;
                    right++;
                    last = x;
                }
                if (right < 2) continue;
                counter++;
                total += last;
                break;
            }
        }
        if (counter < counterMinimum) return false;
        for (int row = Math.round(y + gap * .30f); row <= Math.round(y + gap * .68f); row++) {
            int at = row * width;
            int member = (row - top) * span - left;
            int count = 0, last = spine;
            for (int col = spine - 1; col <= edge; col++) {
                if (!members[member + col] || (image[at + col] & 255) >= 165) continue;
                count++;
                last = col;
            }
            if (count <= 4 || last == edge) continue;
            taper++;
            innermost = Math.min(innermost, last);
        }
        return taper >= 2 && total / (float) counter - innermost >= gap * .19f;
    }

    static void addFlatBowlsOnBeamedThirds(
            List<DetectedNote> notes, List<Component> glyphs, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Map<Component, Component> recovered) {
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height) return;
        for (int start = 0; start < notes.size(); ) {
            var first = notes.get(start);
            int end = start + 1;
            while (end < notes.size() && sharesAccidentalAttack(first, notes.get(end))) end++;
            if (end == start + 2) {
                var second = notes.get(start + 1);
                var upper = first.head().centerY() < second.head().centerY() ? first : second;
                var lower = upper == first ? second : first;
                float gap = lower.staffGap();
                float separation = lower.head().centerY() - upper.head().centerY();
                if (gap >= 12 && gap <= 24 && lower.event().staffCount() == 1
                        && upper.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && lower.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && Math.min(upper.event().beamCount(), lower.event().beamCount()) >= 2
                        && ((upper.event().articulations() | lower.event().articulations()) & NoteOrnament.GRACE) == 0
                        && upper.event().staffStep() - lower.event().staffStep() == 2
                        && separation >= gap * .94f && separation <= gap * 1.22f) {
                    compactDyadFlats(glyphs, members, upper, lower, gray, raw, width, height, gap, recovered);
                }
            }
            start = end;
        }
    }

    private static void compactDyadFlats(
            List<Component> glyphs, ExactComponentMembers.Collector members, DetectedNote upper,
            DetectedNote lower, byte[] gray, byte[] raw, int width, int height, float gap,
            Map<Component, Component> recovered) {
        Component glyph = null;
        boolean lowerFlat = false;
        float x = upper.head().centerX(), y = upper.head().centerY();
        int x0 = Math.round(x - gap * 2.3f), x1 = Math.round(x - gap * .70f);
        int y0 = Math.round(y - gap * 1.24f), y1 = Math.round(lower.head().centerY() + gap * .78f);
        if (x0 < 0 || y0 < 0 || x1 >= width || y1 >= height) return;
        int span = x1 - x0 + 1;
        for (var candidate : glyphs) {
            int w = candidate.maxX() - candidate.minX() + 1, h = candidate.maxY() - candidate.minY() + 1;
            if (w < gap * 1.18f || w > gap * 1.80f || h < gap * 2.9f || h > gap * 4.5f
                    || x - candidate.maxX() < gap * .51f || x - candidate.maxX() > gap * .91f
                    || candidate.minX() > x - gap * 1.72f || candidate.minX() < x0 - 2
                    || Math.abs(candidate.centerY() - (upper.head().centerY() + lower.head().centerY()) * .5f)
                            > gap * .52f) continue;
            var footprint = members.producerFootprint(candidate, new ExactComponentMembers.Budget(8192, 32768));
            if (footprint == null || footprint.originalIdentity() != candidate
                    || footprint.parentIdentity() != null) continue;
            boolean[] owned = new boolean[span * (y1 - y0 + 1)];
            for (int pixel : footprint.pixels()) {
                int xx = pixel % width, yy = pixel / width;
                if (xx >= x0 && xx <= x1 && yy >= y0 && yy <= y1)
                    owned[(yy - y0) * span + xx - x0] = true;
            }
            int upperSpine = compactFlatSpine(gray, raw, width, upper.head(), gap, owned, span, x0, y0,
                    Math.round(x - gap * 1.72f), Math.round(x - gap * 1.26f), false);
            if (upperSpine < 0) continue;
            if (glyph != null) return;
            glyph = candidate;
            lowerFlat = compactFlatSpine(gray, raw, width, lower.head(), gap, owned, span, x0, y0,
                    Math.round(x - gap * 2.18f), upperSpine - Math.round(gap * .48f), true) >= 0;
        }
        if (glyph == null) return;
        if (mayRecoverCompactFlat(upper.event())) recovered.put(upper.head(), glyph);
        if (lowerFlat && mayRecoverCompactFlat(lower.event())) recovered.put(lower.head(), glyph);
    }

    private static boolean mayRecoverCompactFlat(ScoreNoteEvent note) {
        return note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL;
    }

    private static int compactFlatSpine(
            byte[] gray, byte[] raw, int width, Component head, float gap, boolean[] members,
            int span, int left, int top, int first, int last, boolean staggeredLeft) {
        for (int x = first; x <= last; x++) {
            int edge = Math.min(Math.round(head.centerX() - gap * .76f), x + Math.round(gap * .87f));
            if (edge - x < gap * .56f) continue;
            int clearUntil = staggeredLeft ? Math.min(edge, x + Math.round(gap * .36f)) : edge;
            if (flatSpineCounterAndTaper(gray, width, head.centerY(), gap, x, edge, members, span, left, top,
                            clearUntil, 2)
                    && flatSpineCounterAndTaper(raw, width, head.centerY(), gap, x, edge, members, span, left, top,
                            clearUntil, 2)) return x;
        }
        return -1;
    }

    static Map<Component, Component> recoverLowerSignsOnBeamedThirds(
            List<DetectedNote> notes, ExactComponentMembers.Collector members,
            byte[] gray, byte[] raw, int width, int height, Map<Component, Component> flats,
            Map<Component, Component> naturals) {
        Map<Component, Component> sharps = new IdentityHashMap<>();
        if (raw == null || raw.length != gray.length || gray.length != (long) width * height) return sharps;
        for (int start = 0; start < notes.size(); ) {
            var first = notes.get(start);
            int end = start + 1;
            while (end < notes.size() && sharesAccidentalAttack(first, notes.get(end))) end++;
            if (end == start + 2) {
                var second = notes.get(start + 1);
                var upper = first.head().centerY() < second.head().centerY() ? first : second;
                var lower = upper == first ? second : first;
                Component upperFlat = flats.get(upper.head()), upperNatural = naturals.get(upper.head());
                float gap = lower.staffGap();
                float distance = lower.head().centerY() - upper.head().centerY();
                if (gap >= 12 && gap <= 24 && upper.event().staffStep() - lower.event().staffStep() == 2
                        && distance >= gap * .94f && distance <= gap * 1.22f
                        && !flats.containsKey(lower.head()) && !naturals.containsKey(lower.head())) {
                    int current = lower.event().writtenAccidental();
                    if (upperFlat != null && upperNatural == null
                            && (current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                    || current == ScoreNoteEvent.ACCIDENTAL_SHARP)
                            && ownedLeftCrossbars(gray, raw, width, height, members, upperFlat, lower.head(), gap,
                                    ScoreNoteEvent.ACCIDENTAL_NATURAL))
                        naturals.put(lower.head(), upperFlat);
                    if (upperNatural != null && upperFlat == null) {
                        if (current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                && ownedLeftCrossbars(gray, raw, width, height, members, upperNatural, lower.head(),
                                        gap, ScoreNoteEvent.ACCIDENTAL_SHARP)) sharps.put(lower.head(), upperNatural);
                        else if ((current == ScoreNoteEvent.ACCIDENTAL_SHARP
                                        || current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                                && naturalFromOwnedCrossbarsWithoutStaff(gray, raw, width, height, members,
                                        upperNatural, lower.head(), gap)) naturals.put(lower.head(), upperNatural);
                    }
                }
            }
            start = end;
        }
        return sharps;
    }

    /** The surrounding staff rule can run through the short upper-right natural tail. */
    private static boolean naturalFromOwnedCrossbarsWithoutStaff(
            byte[] gray, byte[] raw, int width, int height, ExactComponentMembers.Collector members,
            Component joint, Component lower, float gap) {
        int jointWidth = joint.maxX() - joint.minX() + 1;
        int jointHeight = joint.maxY() - joint.minY() + 1;
        if (jointWidth < gap * 1.25f || jointWidth > gap * 1.64f
                || jointHeight < gap * 3.46f || jointHeight > gap * 4.38f
                || lower.centerX() - joint.minX() < gap * 1.85f
                || lower.centerX() - joint.minX() > gap * 2.32f
                || lower.centerY() - joint.minY() < gap * 2.45f
                || lower.centerY() - joint.minY() > gap * 2.92f) return false;
        var footprint = members.producerFootprint(joint, new ExactComponentMembers.Budget(8192, 32768));
        if (footprint == null || footprint.originalIdentity() != joint || footprint.parentIdentity() != null)
            return false;
        int padX = Math.round(gap * 2.8f), padY = Math.round(gap * 1.8f);
        int x0 = Math.max(0, joint.minX() - padX), y0 = Math.max(0, joint.minY() - padY);
        int w = Math.min(width, joint.maxX() + padX + 1) - x0;
        int h = Math.min(height, joint.maxY() + padY + 1) - y0;
        byte[] shape = new byte[w * h], original = new byte[w * h];
        java.util.Arrays.fill(shape, (byte) 255);
        for (int y = 0; y < h; y++) System.arraycopy(raw, (y0 + y) * width + x0, original, y * w, w);
        for (int pixel : footprint.pixels()) shape[(pixel / width - y0) * w + pixel % width - x0] = gray[pixel];
        var owner = new Component(lower.area(), lower.minX() - x0, lower.maxX() - x0,
                lower.minY() - y0, lower.maxY() - y0, lower.centerX() - x0, lower.centerY() - y0);
        int from = joint.minX() - x0, edge = Math.min(joint.maxX(), joint.minX() + Math.round(gap * .89f)) - x0;
        int minWidth = Math.round(gap * .44f);
        for (int left = from; left <= from + Math.round(gap * .14f); left++) {
            for (int right = left + minWidth; right <= edge; right++) {
                var slice = new Component(joint.area(), left, right, joint.minY() - y0, joint.maxY() - y0,
                        (left + right) * .5f, joint.centerY() - y0);
                if (coveredStackedAccidental(shape, original, w, h, slice, owner, gap, null, 0)
                        == ScoreNoteEvent.ACCIDENTAL_NATURAL) return true;
            }
        }
        return false;
    }

    /** The two bars of the left-hand sign must both belong to the original joint label. */
    private static boolean ownedLeftCrossbars(
            byte[] gray, byte[] raw, int width, int height, ExactComponentMembers.Collector members,
            Component joint, Component lower, float gap, int kind) {
        int jointWidth = joint.maxX() - joint.minX() + 1;
        int jointHeight = joint.maxY() - joint.minY() + 1;
        if (jointWidth < gap * 1.25f || jointWidth > gap * 1.78f
                || jointHeight < gap * 3.3f || jointHeight > gap * 4.36f
                || lower.centerX() - joint.minX() < gap * 1.85f
                || lower.centerX() - joint.minX() > gap * 2.45f
                || lower.centerY() - joint.minY() < gap * 2.22f
                || lower.centerY() - joint.minY() > gap * 2.87f) return false;
        var footprint = members.producerFootprint(joint, new ExactComponentMembers.Budget(8192, 32768));
        if (footprint == null || footprint.originalIdentity() != joint || footprint.parentIdentity() != null)
            return false;
        var pixels = new java.util.HashSet<Integer>();
        for (int at : footprint.pixels()) pixels.add(at);
        int maxX = Math.min(joint.maxX(), joint.minX() + Math.round(gap * .84f));
        int minWidth = Math.round(gap * .44f);
        for (int left = joint.minX(); left <= joint.minX() + Math.round(gap * .14f); left++) {
            for (int right = left + minWidth; right <= maxX; right++) {
                var slice = new Component(joint.area(), left, right, joint.minY(), joint.maxY(),
                        (left + right) * .5f, joint.centerY());
                var strips = new SourceLocalAccidental.AccidentalStrips[1];
                int observed = coveredStackedAccidental(gray, raw, width, height, slice, lower, gap, strips, 0);
                if (observed == kind && strips[0].represented(pixels, width)) return true;
            }
        }
        return false;
    }

    static boolean sharesAccidentalAttack(DetectedNote a, DetectedNote b) {
        return a.event().measureIndex() == b.event().measureIndex()
                && a.event().staffIndex() == b.event().staffIndex()
                && Math.abs(a.head().centerX() - b.head().centerX()) <= a.staffGap() * .08f;
    }

    /** Recover two open spines on the exact glyph members as well as in both source images. */
    private static Component naturalInBeamedThird(
            List<Component> glyphs, ExactComponentMembers.Collector members, Component head, Component peer,
            boolean peerHasNatural, byte[] gray, byte[] raw, int width, int height, float gap) {
        if (gap < 12 || gap > 24) return null;
        Component found = null;
        for (var glyph : glyphs) {
            int glyphWidth = glyph.maxX() - glyph.minX() + 1;
            int glyphHeight = glyph.maxY() - glyph.minY() + 1;
            float clear = head.centerX() - glyph.maxX();
            boolean joined = glyphWidth >= gap * 1.12f && glyphHeight >= gap * 3.15f;
            boolean besideNatural = peerHasNatural && glyphHeight >= gap * 1.9f
                    && glyphHeight <= gap * 2.65f && glyphWidth >= gap * .55f;
            if ((!joined && !besideNatural) || glyphWidth > gap * 1.75f || glyphHeight > gap * 4.5f
                    || clear < gap * .52f || clear > gap * .89f
                    || Math.abs(head.centerY() - glyph.centerY()) > gap * 1.05f) continue;
            var footprint = members.producerFootprint(glyph, new ExactComponentMembers.Budget(16_384, 65_536));
            if (footprint == null || footprint.originalIdentity() != glyph
                    || footprint.parentIdentity() != null) continue;
            int x0 = glyph.minX() - Math.round(gap), x1 = Math.max(glyph.maxX(), head.maxX()) + 1;
            int y0 = Math.round(head.centerY() - gap * 2), y1 = Math.round(head.centerY() + gap * 2) + 1;
            if (x0 < 0 || y0 < 0 || x1 > width || y1 > height) continue;
            int w = x1 - x0, h = y1 - y0;
            byte[] shape = new byte[w * h];
            java.util.Arrays.fill(shape, (byte) 255);
            for (int pixel : footprint.pixels()) {
                int x = pixel % width - x0, y = pixel / width - y0;
                if (x >= 0 && x < w && y >= 0 && y < h) shape[y * w + x] = gray[pixel];
            }
            var localHead = new Component(head.area(), head.minX() - x0, head.maxX() - x0,
                    head.minY() - y0, head.maxY() - y0, head.centerX() - x0, head.centerY() - y0);
            if (!ownedNaturalSpines(gray, raw, width, height, glyph, head, peer, gap, shape,
                    w, h, x0, y0, localHead)) continue;
            if (found != null) return null;
            found = glyph;
        }
        return found;
    }

    /** The lower sign of a cramped third may sit to the left of a separate upper sharp. */
    private static Component lowerNaturalBesideCompactUpperSharp(
            List<Component> glyphs, ExactComponentMembers.Collector members,
            Component lower, Component upper, byte[] gray, byte[] raw,
            int width, int height, float gap) {
        Component found = null;
        for (var cluster : glyphs) {
            int span = cluster.maxX() - cluster.minX() + 1;
            int tall = cluster.maxY() - cluster.minY() + 1;
            float clear = lower.centerX() - cluster.maxX();
            if (span < gap * 1.9f || span > gap * 2.3f
                    || tall < gap * 3.4f || tall > gap * 4.25f
                    || clear < gap * 1.55f || clear > gap * 2.15f
                    || lower.centerY() - cluster.centerY() < gap * .30f
                    || lower.centerY() - cluster.centerY() > gap * .78f) continue;
            var footprint = members.producerFootprint(cluster, new ExactComponentMembers.Budget(16_384, 65_536));
            if (footprint == null || footprint.originalIdentity() != cluster
                    || footprint.parentIdentity() != null
                    || !sameAccidentalDyadShaft(gray, width, height, lower, upper, gap)
                    || !sameAccidentalDyadShaft(raw, width, height, lower, upper, gap)) continue;
            boolean adjacent = glyphs.stream().anyMatch(mark -> mark.minX() > cluster.maxX()
                    && mark.minX() - cluster.maxX() <= gap * .25f && mark.maxX() < upper.minX()
                    && (mark.maxX() - mark.minX() + 1) >= gap * .78f
                    && (mark.maxX() - mark.minX() + 1) <= gap * 1.28f
                    && Math.abs(mark.centerY() - upper.centerY()) <= gap * .28f);
            if (!adjacent) continue;
            int left = cluster.minX(), right = left + Math.round(gap * .88f);
            int top = Math.round(lower.centerY() - gap * 1.94f);
            int bottom = Math.min(cluster.maxY() + 1, Math.round(lower.centerY() + gap * 1.46f));
            if (top < 0 || bottom >= height || top >= bottom) continue;
            var seed = new Component(1, left, right, top, bottom, (left + right) * .5f, (top + bottom) * .5f);
            if (!lowerNaturalInJoinedSigns(gray, width, height, seed, lower, upper, gap)
                    || !lowerNaturalInJoinedSigns(raw, width, height, seed, lower, upper, gap)) continue;
            if (found != null) return null;
            found = cluster;
        }
        return found;
    }

    static boolean lowerNaturalInJoinedSigns(
            byte[] plane, int width, int height, Component seed, Component lower, Component upper, float gap) {
        return NaturalSignEvidence.offsetNaturalBetweenContinuedRules(plane, width, height, seed, lower, gap, 0)
                && rawNaturalAtSeed(plane, width, height, seed, lower, gap, 0, 180)
                && !NaturalSignEvidence.offsetNaturalBetweenContinuedRules(plane, width, height, seed, upper, gap, 0);
    }

    private static boolean ownedNaturalSpines(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component head,
            Component peer, float gap, byte[] shape, int w, int h, int x0, int y0, Component localHead) {
        int minWidth = Math.round(gap * .48f), maxWidth = Math.round(gap * .84f);
        int rightLimit = Math.min(glyph.maxX(), Math.round(Math.min(head.minX(), peer.minX()) - gap * .15f));
        for (int left = glyph.minX(); left + minWidth <= rightLimit; left++) {
            for (int right = left + minWidth; right <= glyph.maxX() && right - left <= maxWidth; right++) {
                float center = (left + right) * .5f;
                var seed = new Component(1, left, right, glyph.minY(), glyph.maxY(), center, head.centerY());
                var local = new Component(1, left - x0, right - x0, glyph.minY() - y0, glyph.maxY() - y0,
                        center - x0, head.centerY() - y0);
                if (rawNaturalAtSeed(shape, w, h, local, localHead, gap, 0, 180)
                        && rawNaturalAtSeed(gray, width, height, seed, head, gap, 0, 180)
                        && rawNaturalAtSeed(raw, width, height, seed, head, gap, 0, 180)
                        && !rawNaturalAtSeed(raw, width, height, seed, peer, gap, 0, 180)) return true;
            }
        }
        return false;
    }

    private static boolean soleStackedAccidentalGlyph(
            List<Component> glyphs, Component selected, float gap) {
        for (var other : glyphs) {
            if (other == selected) continue;
            int w = other.maxX() - other.minX() + 1, h = other.maxY() - other.minY() + 1;
            if (w >= gap * .88f
                    && w <= gap * 1.22f
                    && h >= gap * 4.8f
                    && h <= gap * 6.1f
                    && Math.abs(other.maxX() - selected.maxX()) <= gap * .23f
                    && Math.abs(other.centerY() - selected.centerY()) <= gap * .70f) return false;
        }
        return true;
    }

    private static boolean stackedAccidentalHeadBand(
            float y, float staffTop, float gap, boolean crossesStaff) {
        if (!crossesStaff) return y <= staffTop - gap * .20f;
        float relative = (y - staffTop) / gap;
        return relative >= -1.80f && relative <= -1.25f || relative >= .70f && relative <= 1.30f;
    }
}
