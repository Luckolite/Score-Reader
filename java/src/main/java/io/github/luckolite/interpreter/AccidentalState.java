// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalRailEvidence.rawNaturalAtSeed;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class AccidentalState {
    private AccidentalState() {}

    // A displaced second has two candidate pitch rows but only one sign. Resolve the
    // shared glyph before accidental carry, while the original head centres are available.
    static void resolveSecondSigns(List<DetectedNote> notes,
            IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            IdentityHashMap<Component, Component> proved, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, IdentityHashMap<Component, Component> partners) {
        for (int i = 0; i + 1 < notes.size(); i++) {
            var low = notes.get(i);
            if (low.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            var high = notes.get(i + 1);
            if (high.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || !MergedHeadGroups.opposedSecond(low, high)) continue;
            var a = choices.get(low.head());
            var b = choices.get(high.head());
            if (a == null || b == null || !(a.glyph() instanceof Component glyph)
                    || b.glyph() != glyph || a.naturalPrefix() || b.naturalPrefix()
                    || proved.containsKey(low.head()) || proved.containsKey(high.head())) continue;
            float gap = low.staffGap();
            if (glyph.maxX() >= high.head().minX() || glyph.maxY()-glyph.minY() < 1.9f*gap
                    || glyph.maxY()-glyph.minY() > 3.5f*gap || glyph.maxX()-glyph.minX() > 1.5f*gap
                    || high.head().centerX()-glyph.centerX() > 2.3f*gap) continue;
            float center = (glyph.minY()+glyph.maxY())*.5f;
            if (Math.abs(center-low.head().centerY()) > .17f*gap
                    || center-high.head().centerY() < .32f*gap) continue;
            notes.set(i+1, new DetectedNote(high.event().withWrittenAccidental(
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY), high.head(), high.staffGap()));
            choices.remove(high.head());
            // Exclude the owned sharp from a tie proposed by either of its crossbars.
            partners.put(high.head(),low.head());
            if (i+3 >= notes.size() || gray == raw) continue;
            var next = notes.get(i+2);
            var upper = notes.get(i+3);
            if (!MergedHeadGroups.opposedSecond(next, upper) || low.event().measureIndex() != next.event().measureIndex()
                    || low.event().staffIndex() != next.event().staffIndex()
                    || low.event().diatonicPitchIdentity() != next.event().diatonicPitchIdentity()
                    || next.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || upper.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || Math.abs(next.head().centerY()-low.head().centerY()) > .3f*gap
                    || proved.containsKey(next.head()) || proved.containsKey(upper.head())) continue;
            var natural = CurvedFlagEvidence.cancellingSecond(labels, gray, raw, width, height,
                    low.head().maxX(), upper.head().minX(), next.head().centerY(), gap);
            if (natural == null) continue;
            notes.set(i+2, new DetectedNote(next.event().withWrittenAccidental(
                    ScoreNoteEvent.ACCIDENTAL_NATURAL), next.head(), next.staffGap()));
            choices.put(next.head(), new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                    natural, next.head(), 1, 1, false));
            proved.put(next.head(), natural);
        }
    }

    /** Two diagonal crossbars can survive a scan even when the natural's right stem breaks. */
    static void resolveBrokenNaturals(List<DetectedNote> notes,
            IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            IdentityHashMap<Component, Component> proved,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || labels == null || labels.length != gray.length
                || width <= 0 || height <= 0 || gray.length != (long) width * height) return;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || n.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.event().articulations() & NoteOrnament.GRACE) != 0) continue;
            var pick = choices.get(n.head());
            if (pick == null || pick.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || pick.ambiguous() || pick.naturalPrefix() || !(pick.glyph() instanceof Component g)) continue;
            float gap = n.staffGap(), y = n.head().centerY(), x = g.centerX();
            if (!(gap >= 14 && gap <= 34 && x >= gap && x + gap < width
                    && y >= 2 * gap && y + 2 * gap < height
                    && n.head().centerX() - x < 2.6f * gap)) continue;
            // A long natural on the upper head can look like a flat on the
            // lower one. A single printed sign must not own both notes.
            if (Math.abs(y - g.centerY() - gap) < .28f * gap && g.maxX() < n.head().minX()
                    && g.maxY() - g.minY() >= 2.7f * gap) {
                DetectedNote owner = null;
                for (var peer : notes) {
                    if (!upperNaturalOwner(n.event(), peer.event(), x, g.centerY(), n.head().centerX(),
                            peer.head().centerX(), peer.head().centerY(), gap)) continue;
                    if (owner != null) { owner = null; break; }
                    owner = peer;
                }
                if (owner != null) {
                    var upper = choices.get(owner.head());
                    if (upper != null && !upper.ambiguous() && upper.glyph() == null
                            && !proved.containsKey(owner.head()) && !proved.containsKey(n.head())
                            && StackedNaturalColumn.naturalWithDetachedFoot(labels, raw, gray, width, height,
                                    g.minX(), g.maxX(), owner.head().centerY(), gap)) {
                        notes.set(i, new DetectedNote(n.event().withWrittenAccidental(
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY), n.head(), gap));
                        choices.remove(n.head());
                        choices.put(owner.head(), new WrittenAccidentalChoice(
                                ScoreNoteEvent.ACCIDENTAL_NATURAL, g, owner.head(), 1, 1, false));
                        proved.put(owner.head(), g);
                        continue;
                    }
                }
            }
            boolean full = n.head().minX() - g.maxX() >= .28f * gap
                    && Math.abs(g.centerY() - y) < .26f * gap && g.maxY() - y > .82f * gap
                    && g.maxY() - y < 1.45f * gap && y - g.minY() > 1.12f * gap
                    && y - g.minY() < 1.92f * gap && g.maxX() - g.minX() >= gap * .67f
                    && g.maxX() - g.minX() < gap * 1.32f
                    && brokenNaturalInk(labels, gray, width, x, y, gap)
                    && brokenNaturalInk(labels, raw, width, x, y, gap);
            if (!full && !(g.maxX() < n.head().minX() && g.maxX() - g.minX() >= gap * .40f
                    && g.maxX() - g.minX() <= gap && y - g.minY() >= .8f * gap && y - g.minY() < 2 * gap
                    && Math.abs(g.centerY() - y) < .9f * gap && splitNatural(gray, raw, width, x, y, gap))) continue;
            int sign = !full && secondPostEnds(gray, raw, width, x, y, gap)
                    ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_NATURAL;
            notes.set(i, new DetectedNote(n.event().withWrittenAccidental(sign), n.head(), gap));
            choices.put(n.head(), pick.withAccidental(sign));
        }
    }

    static boolean upperNaturalOwner(ScoreNoteEvent low, ScoreNoteEvent high, float x, float y,
            float lowX, float highX, float highY, float gap) {
        return high.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && high.kind() == ScoreNoteEvent.Kind.PITCHED && high.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && high.measureIndex() == low.measureIndex() && high.staffIndex() == low.staffIndex()
                && high.staffCount() == low.staffCount() && high.staffStep() == low.staffStep() + 2
                && !high.tiedFromPrevious() && !low.tiedFromPrevious()
                && !high.crossStaffBeam() && !low.crossStaffBeam()
                && (high.articulations() & NoteOrnament.GRACE) == 0
                && Math.abs(lowX - highX) < .25f * gap && Math.abs(highY - y) < .25f * gap
                && highX - x >= .85f * gap && highX - x <= 2 * gap;
    }

    // A scan can lose the middle of the right post and leave just the
    // crossbars and a faint tail. A flat bowl ends above that tail.
    static boolean splitNatural(byte[] gray, byte[] raw, int width, float x, float y, float gap) {
        int flank = Math.round(.23f * gap);
        int from = Math.round(y + .78f * gap), to = Math.round(y + 1.46f * gap);
        // The tail must descend directly under the sampled bars. A stem
        // outside their right edge can belong to the next note or sign.
        int last = Math.round(x + .30f * gap);
        for (int col = Math.round(x + .10f * gap); col <= last + Math.round(.06f * gap); col++) {
            int tail = 0;
            for (int row = from; row < to; row++) {
                int at = row * width + col;
                if (naturalTail(gray, at, flank) && naturalTail(raw, at, flank)) tail++;
            }
            if (tail >= .22f * gap) {
                int pairs = 0, first = Math.round(x - .10f * gap);
                for (int c = first; c <= last; c++) {
                    float center = y - .26f * (c - x);
                    if (crossbars(gray, width, c, center, gap) && crossbars(raw, width, c, center, gap)) pairs++;
                }
                return pairs >= .66f * (last - first + 1);
            }
        }
        return false;
    }

    // A sharp can also lose its centre. Unlike a natural, both uprights
    // project beyond both crossbars. Check the opposite two ends as a pair.
    static boolean secondPostEnds(byte[] gray, byte[] raw, int width, float x, float y, float gap) {
        int flank = Math.round(.23f * gap);
        for (int sign = -1; sign <= 1; sign += 2) {
            boolean found = false;
            for (int dx = Math.round(.10f * gap); dx <= .48f * gap && !found; dx++) {
                int col = Math.round(x) + sign * dx;
                int support = 0;
                for (int dy = Math.round(.84f * gap); dy <= 1.45f * gap; dy++) {
                    int p = (Math.round(y) - sign * dy) * width + col;
                    if (naturalTail(gray, p, flank) && naturalTail(raw, p, flank)) support++;
                }
                found = support >= .26f * gap;
            }
            if (!found) return false;
        }
        return true;
    }

    private static boolean naturalTail(byte[] image, int at, int flank) {
        int v = image[at] & 255;
        return v < 215 && (image[at - flank] & 255) >= v + 20 && (image[at + flank] & 255) >= v + 20;
    }

    private static boolean crossbars(byte[] image, int width, int col, float y, float gap) {
        int top = Math.round(y - .46f * gap), bottom = Math.round(y + .41f * gap);
        int radius = Math.round(.16f * gap);
        int upper = 510, lower = 510, paper = 0;
        for (int i = -radius; i <= radius; i++) {
            int a = (top + i) * width + col, b = (bottom + i) * width + col;
            upper = Math.min(upper, (image[a] & 255) + (image[a + width] & 255));
            lower = Math.min(lower, (image[b] & 255) + (image[b + width] & 255));
            paper = Math.max(paper, image[(Math.round(y) + i) * width + col] & 255);
        }
        int faint = Math.max(upper, lower);
        return faint < 310 && 2 * paper >= faint + 80;
    }

    static boolean brokenNaturalInk(byte[] labels, byte[] ink, int width, float x, float y, float gap) {
        // Sample above the staff rules. A flat bowl lacks the high bar and closes at the right.
        int left = Math.round(x - gap * .20f), right = Math.round(x + gap * .40f);
        int radius = Math.max(1, Math.round(gap * .09f));
        int spine = 0, tail = 0, open = 0;
        int top = Math.round(y - gap * 1.20f), base = Math.round(y + gap * .52f);
        for (int row = top; row <= base; row++) {
            for (int col = left - radius; col <= left + radius; col++) {
                int p = row * width + col;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY && (ink[p] & 255) < 170) {
                    spine++;
                    break;
                }
            }
        }
        if (spine < .77f * (base - top + 1)) return false;
        for (int row = Math.round(y + gap * .72f); row <= Math.round(y + gap * 1.02f); row++) {
            for (int col = right - radius; col <= right + radius; col++) {
                int p = row * width + col;
                if ((ink[p] & 255) < 170 && labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    tail++;
                    break;
                }
            }
        }
        if (tail < .18f * gap) return false;
        int first = left + radius + 1, last = right;
        int paired = 0;
        for (int col = first; col <= last; col++) {
            float offset = (col - left) * .24f;
            int high = Math.round(y - gap * .61f - offset);
            int low = Math.round(y + gap * .44f - offset);
            int hits = 0;
            for (int row = -radius; row <= radius; row++)
                if ((ink[(high + row) * width + col] & 255) < 170
                        && (ink[(low + row) * width + col] & 255) < 170) hits++;
            if (hits >= radius) paired++;
            int clear = 0;
            for (int row = Math.round(y - gap * .24f); row <= Math.round(y + gap * .13f); row++)
                if ((ink[row * width + col] & 255) > 190) clear++;
            if (clear > .29f * gap) open++;
        }
        return paired >= .78f * (last - first + 1) && open >= .82f * (last - first + 1);
    }

    static boolean displacedHollowPair(DetectedNote low, DetectedNote high,
            byte[] gray, byte[] raw, int w, int h) {
        var a = low.event();
        var b = high.event();
        float gap = low.staffGap();
        if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                || a.staffCount() != 2 || b.staffCount() != 2 || a.positionInMeasure() != b.positionInMeasure()
                || a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                || a.clefBottomDiatonic() != b.clefBottomDiatonic() || b.staffStep() - a.staffStep() != 1
                || a.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || b.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || a.beamCount() != 0 || b.beamCount() != 0 || a.augmentationDots() != 0
                || b.augmentationDots() != 0 || a.tiedFromPrevious() || b.tiedFromPrevious()
                || gap < 9 || gap > 26) return false;
        float dx = high.head().centerX() - low.head().centerX(), dy = low.head().centerY() - high.head().centerY();
        return dx >= .8f * gap && dx <= 1.4f * gap && dy >= .35f * gap && dy <= .66f * gap
                && hollowPairInk(gray, w, h, low.head(), high.head(), gap)
                && (raw == gray || hollowPairInk(raw, w, h, low.head(), high.head(), gap));
    }

    private static boolean hollowPairInk(byte[] image, int w, int h, Component low, Component high, float gap) {
        return PrintedCadenceDurations.hollowPocket(image, w, h, low.centerX(), low.centerY(), gap)
                && PrintedCadenceDurations.hollowPocket(image, w, h, high.centerX(), high.centerY(), gap);
    }

    // Split hollow heads share one attack. Their nearest horizontal neighbour
    // can be the wrong owner when a flat is printed against the upper head.
    private static boolean upperHalfOwnsFlat(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            DetectedNote low, DetectedNote high, Component glyph) {
        float gap = low.staffGap();
        float tail = glyph.maxY() - high.head().centerY();
        if (high.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || glyph.maxX() >= low.head().minX() || tail < .4f * gap || tail > .85f * gap
                || !displacedHollowPair(low, high, gray, raw, w, h)) return false;
        var seed = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        return AccidentalPitchCenters.isFlatGlyph(labels, w, h, seed, gap)
                && Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, w, seed, gap) - high.head().centerY()) <= .25f * gap
                && (gray == raw || upperFlatInk(gray, w, h, low.head(), high.head(), gap, seed))
                && upperFlatInk(raw, w, h, low.head(), high.head(), gap, seed);
    }

    private static boolean upperFlatInk(byte[] image, int w, int h, Component low, Component high,
            float gap, AccidentalCandidate seed) {
        float y = AccidentalPitchCenters.displacedAccidentalPitch(image, w, h, seed, low, gap, ScoreNoteEvent.ACCIDENTAL_FLAT);
        return Math.abs(y - high.centerY()) <= .25f * gap && low.centerY() - y > .4f * gap;
    }

    /** Resolve displaced half notes before carrying their signs to later attacks. */
    static void resolveSignsOnDisplacedHalves(List<DetectedNote> notes,
            IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            IdentityHashMap<Component, Component> proved, byte[] labels, byte[] gray, byte[] raw,
            int width, int height) {
        if (!sameRaster(gray, raw) || gray.length != (long) width * height
                || labels == null || labels.length != gray.length) return;
        var claimants = new IdentityHashMap<Component, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            var choice = choices.get(note.head());
            if (note.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && choice != null && choice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && choice.glyph() instanceof Component glyph
                    && note.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                    && i + 1 < notes.size()) {
                var upper = notes.get(i + 1);
                var other = choices.get(upper.head());
                if ((other == null || other.glyph() == null)
                        && upperHalfOwnsFlat(labels, gray, raw, width, height, note, upper, glyph)) {
                    notes.set(i, new DetectedNote(note.event().withWrittenAccidental(
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY), note.head(), note.staffGap()));
                    notes.set(i + 1, new DetectedNote(upper.event().withWrittenAccidental(
                            ScoreNoteEvent.ACCIDENTAL_FLAT), upper.head(), upper.staffGap()));
                    choices.remove(note.head());
                    choices.put(upper.head(), new WrittenAccidentalChoice(
                            ScoreNoteEvent.ACCIDENTAL_FLAT, glyph, upper.head(), 1, 1, false));
                }
                continue;
            }
            if (gray == raw) continue;
            if (note.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && choice != null && choice.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && choice.glyph() instanceof Component glyph)
                claimants.computeIfAbsent(glyph, key -> new ArrayList<>(2)).add(i);
        }
        for (var entry : claimants.entrySet()) {
            var pair = entry.getValue();
            if (pair.size() != 2) continue;
            int lower = pair.get(0), upper = pair.get(1);
            var low = notes.get(lower);
            var high = notes.get(upper);
            var owner = displacedHalfNaturalOwner(labels, gray, raw, width, height, low, high, entry.getKey());
            if (owner == null) continue;
            int index = owner == high ? lower : upper;
            var other = notes.get(index);
            notes.set(index, new DetectedNote(other.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY),
                    other.head(), other.staffGap()));
            choices.remove(other.head());
            proved.put(owner.head(), entry.getKey());
        }
    }

    private static DetectedNote displacedHalfNaturalOwner(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, DetectedNote low, DetectedNote high, Component glyph) {
        var a = low.event();
        var b = high.event();
        float gap = high.staffGap();
        if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                || a.staffCount() != 2 || b.staffCount() != 2 || a.staffIndex() != 1
                || a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                || a.clefBottomDiatonic() != b.clefBottomDiatonic() || b.staffStep() - a.staffStep() != 1
                || a.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || b.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || a.beamCount() != 0 || b.beamCount() != 0 || a.augmentationDots() != 0
                || b.augmentationDots() != 0 || gap < 12 || gap > 26) return null;
        float advance = high.head().centerX() - low.head().centerX(), below = low.head().centerY() - high.head().centerY();
        if (advance < gap * .55f || advance > gap * 1.10f || below < gap * .35f || below > gap * .84f
                || glyph.maxX() >= low.head().minX()) return null;
        float center = AccidentalPitchCenters.naturalGlyphPitch(labels, width, height,
                new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY), gap);
        // A staff line crossing the natural can obscure its crossbar labels.
        // Accept the box midpoint only for an intact sign at the nearer, lower head.
        if (!Float.isFinite(center)) {
            float span = glyph.maxY() - glyph.minY();
            if (span < gap * 2.2f || span > gap * 3.5f) return null;
            center = (glyph.minY() + glyph.maxY()) * .5f;
            if (Math.abs(center - low.head().centerY()) > gap * .20f) return null;
        }
        boolean upper = Math.abs(center - high.head().centerY()) <= gap * .29f
                && low.head().centerY() - center >= gap * .43f;
        boolean lower = Math.abs(center - low.head().centerY()) <= gap * .29f
                && center - high.head().centerY() >= gap * .43f;
        if (upper == lower) return null;
        var owner = upper ? high : low;
        var other = upper ? low : high;
        return PrintedCadenceDurations.hollowPocket(gray, width, height, high.head().centerX(), high.head().centerY(), gap)
                && PrintedCadenceDurations.hollowPocket(raw, width, height, high.head().centerX(), high.head().centerY(), gap)
                && PrintedCadenceDurations.hollowPocket(gray, width, height, low.head().centerX(), low.head().centerY(), gap)
                && PrintedCadenceDurations.hollowPocket(raw, width, height, low.head().centerX(), low.head().centerY(), gap)
                && rawNaturalAtSeed(gray, width, height, glyph, owner.head(), gap)
                && rawNaturalAtSeed(raw, width, height, glyph, owner.head(), gap)
                && !rawNaturalAtSeed(gray, width, height, glyph, other.head(), gap)
                && !rawNaturalAtSeed(raw, width, height, glyph, other.head(), gap) ? owner : null;
    }

    /** A displaced second below a ledger-space head can skew the phase by half a gap.
     * Resolve the written position before a sharp propagates to later attacks. */
    static void resolveDisplacedLedgerSharps(List<DetectedNote> notes,
            byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        for (int i = 0; i < notes.size(); i++) {
            var top = notes.get(i);
            var n = top.event();
            if (n.staffCount() != 2 || n.staffIndex() != 0 || n.staffStep() != 12
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.beamCount() < 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            float g = top.staffGap(), x = top.head().centerX(), y = top.head().centerY();
            if (g < 12 || g > 25) continue;
            boolean middle = false, base = false;
            for (int k = Math.max(0, i - 5); k <= Math.min(notes.size() - 1, i + 5); k++) {
                var peer = notes.get(k);
                var p = peer.event();
                if (p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()
                        || p.clefBottomDiatonic() != n.clefBottomDiatonic() || p.beamCount() != n.beamCount()
                        || p.kind() != n.kind() || p.visualSize() != n.visualSize()
                        || Math.abs(p.positionInMeasure() - n.positionInMeasure()) > .015f) continue;
                float dx = (x - peer.head().centerX()) / g, dy = (peer.head().centerY() - y) / g;
                if (p.staffStep() == 9 && Math.abs(dx) < .24f && dy > .85f && dy < 1.32f) middle = true;
                if (p.staffStep() == 8 && dx > .65f && dx < 1.4f && dy > 1.36f && dy < 1.83f) base = true;
            }
            if (middle && base && displacedLedgerSpace(gray, raw, width, height, x, y, g))
                notes.set(i, new DetectedNote(n.withStaffStep(11), top.head(), g));
        }
    }

    static boolean displacedLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float gap) {
        int left = Math.round(x - .6f * gap), right = Math.round(x + .6f * gap);
        var span = new Component(0, left, right, 0, 0, x, y);
        return LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, span, gap, y + .57f * gap, true)
                && !LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, span, gap, y, true);
    }

    /** Printed accidentals carry to the same written pitch until the next barline. */
    private static List<DetectedNote> applyAccidentalState(
            List<DetectedNote> source, java.util.Set<Component> beamedThirdNaturals,
            java.util.Set<Component> sharpFragments, java.util.Set<Component> flatBowls,
            IdentityHashMap<Component, Component> carryOwners) {
        return applyAccidentalState(source, beamedThirdNaturals, sharpFragments, flatBowls, carryOwners, Map.of());
    }

    static List<DetectedNote> applyAccidentalState(
            List<DetectedNote> source, java.util.Set<Component> beamedThirdNaturals,
            java.util.Set<Component> sharpFragments, java.util.Set<Component> flatBowls,
            IdentityHashMap<Component, Component> carryOwners, Map<Component, Component> changingStaffTieSources) {
        Map<AccidentalStateKey, AccidentalOwner> measureState = new HashMap<>();
        Map<PitchKey, Integer> lastResolved = new HashMap<>();
        boolean hasChangingStaffTies = !changingStaffTieSources.isEmpty();
        Map<Component, Integer> resolvedTieSources = hasChangingStaffTies ? new IdentityHashMap<>() : Map.of();
        for (var head : changingStaffTieSources.values())
            resolvedTieSources.put(head, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        List<DetectedNote> result = new ArrayList<>(source.size());
        for (DetectedNote note : source) {
            ScoreNoteEvent event = note.event();

            if (event.kind() != ScoreNoteEvent.Kind.PITCHED) {
                result.add(note);
                continue;
            }
            AccidentalStateKey stateKey =
                    new AccidentalStateKey(
                            event.measureIndex(),
                            event.staffIndex(),
                            event.staffCount(),
                            event.diatonicPitchIdentity());
            PitchKey pitchKey =
                    new PitchKey(
                            event.staffIndex(), event.staffCount(), event.diatonicPitchIdentity());
            int accidental = beamedThirdNaturals.contains(note.head())
                    ? ScoreNoteEvent.ACCIDENTAL_NATURAL : event.writtenAccidental();
            if (sharpFragments.contains(note.head())) accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (flatBowls.contains(note.head())) accidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
            var prior = measureState.get(stateKey);
            if (accidental != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                measureState.put(stateKey, new AccidentalOwner(note.head(), accidental));
            else if (hasChangingStaffTies && event.tiedFromPrevious() && changingStaffTieSources.containsKey(note.head()))
                accidental = resolvedTieSources.get(changingStaffTieSources.get(note.head()));
            else if (prior != null) {
                accidental = prior.accidental;
                carryOwners.put(note.head(), prior.head);
            } else if (event.tiedFromPrevious() && lastResolved.containsKey(pitchKey))
                accidental = lastResolved.get(pitchKey);
            lastResolved.put(pitchKey, accidental);
            if (hasChangingStaffTies && resolvedTieSources.containsKey(note.head()))
                resolvedTieSources.put(note.head(), accidental);
            if (accidental != event.writtenAccidental()) {
                event = event.withWrittenAccidental(accidental);
                note = new DetectedNote(event, note.head(), note.staffGap());
            }
            result.add(note);
        }
        return result;
    }

    static List<DetectedNote> removeSplitDuplicates(List<DetectedNote> source) {
        List<DetectedNote> result = new ArrayList<>();
        for (DetectedNote detected : source) {
            ScoreNoteEvent event = detected.event();
            boolean duplicate = false;
            for (int index = result.size() - 1; index >= 0; index--) {
                ScoreNoteEvent previous = result.get(index).event();
                if (previous.measureIndex() != event.measureIndex()
                        || event.positionInMeasure() - previous.positionInMeasure() > .018f) break;
                if (previous.kind() == event.kind()
                        && previous.staffIndex() == event.staffIndex()
                        && previous.staffStep() == event.staffStep()) {
                    Component priorHead = result.get(index).head();
                    boolean separateUnison =
                            ScoreNoteTiming.hasIndependentSustain(previous)
                                            != ScoreNoteTiming.hasIndependentSustain(event)
                                    && (priorHead.maxX() < detected.head().minX()
                                            || detected.head().maxX() < priorHead.minX())
                                    && Math.abs(priorHead.centerY() - detected.head().centerY())
                                            < detected.staffGap() * .3f;
                    if (!separateUnison) {
                        duplicate = true;
                        break;
                    }
                }
            }
            if (!duplicate) result.add(detected);
        }
        return result;
    }

    static Map<Component, int[]> recoveredThirdFlatInk(
            Map<Component, Component> splitPartners,
            Map<Object, WrittenAccidentalChoice> choices,
            ExactComponentMembers.Collector accidentalMembers) {
        if (splitPartners.isEmpty()) return Map.of();
        var masks = new IdentityHashMap<Component, int[]>();
        var budget = new ExactComponentMembers.Budget(8_192, 64_000);
        for (var pair : splitPartners.entrySet()) {
            var choice = choices.get(pair.getValue());
            if (choice == null || choice.ambiguous() || choice.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    && choice.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP)
                continue;
            var glyph = accidentalMembers.acceptedGlyph(choice.glyph());
            if (glyph == null) continue;
            var pixels = glyph.pixels(budget);
            if (pixels != null && pixels.length != 0) masks.put(pair.getKey(), pixels);
        }
        return masks;
    }

    // A tie can fuse with the upstem head and be split as a smaller
    // second head. Trace its incoming stroke back through both exposures.
    private static boolean tieEndAboveOval(byte[] gray, byte[] raw, int w, int h,
            List<Component> pieces, Staff staff) {
        if (staff == null || staff.count != 1 || gray == raw || !sameRaster(gray,raw)) return false;
        float g = staff.gap;
        var cap = pieces.get(0);
        var body = pieces.get(1);
        if (g < 10 || g > 28 || body.centerY() > staff.top-g || body.centerY() < staff.top-2.2f*g
                || cap.area() > .55f*g*g || body.area() < .9f*g*g || body.area() > 2.3f*g*g
                || cap.maxX() > body.centerX()+.20f*g || cap.centerX() > body.centerX()-.16f*g
                || body.centerY()-cap.centerY() < .74f*g || body.centerY()-cap.centerY() > 1.25f*g
                || !StaffHeadAssignment.bareOutsideTip(gray,raw,w,h,body,g,-1)) return false;
        int x = Math.round(cap.centerX()), y = Math.round(cap.centerY());
        if (x < 2.5f*g || y < 1.3f*g) return false;
        int last = y;
        for (int d = Math.round(.82f*g); d <= 2.3f*g; d++) {
            int lo = h, hi = -1;
            for (int row = y-Math.round(.8f*g); row <= y+.48f*g; row++) {
                int i = row*w+x-d;
                if ((gray[i]&255) < 145 && (raw[i]&255) < 135) {
                    lo = Math.min(lo,row);
                    hi = row;
                }
            }
            if (hi < lo || hi-lo > .58f*g || Math.abs(last-(lo+hi)*.5f) > .30f*g) return false;
            last = (lo+hi)/2;
        }
        return last < y-.10f*g;
    }

    // A broadened shaft can split off a second mask. Check that its narrow
    // body continues through the mask on both planes without widening into an oval.
    private static boolean splitShaftSpot(byte[] gray, byte[] raw, int w, int h,
            List<Component> pieces, Staff staff) {
        if (staff == null || staff.count != 2 || staff.index != 0 || gray == raw || !sameRaster(gray,raw)) return false;
        var body = pieces.get(0);
        var foot = pieces.get(1);
        float g = staff.gap;
        if (body.area() < 1.1f*g*g || foot.area() > .65f*g*g || foot.area() > .4f*body.area()
                || foot.maxX() > body.centerX()+.12f*g || body.centerX()-foot.centerX() < .32f*g
                || body.centerX()-foot.centerX() > .85f*g || foot.centerY()-body.centerY() < .8f*g
                || foot.centerY()-body.centerY() > 1.45f*g) return false;
        int x = Math.round(foot.centerX()), y = Math.round(foot.centerY());
        return continuousShaftSpot(gray,w,h,x,y,g) && continuousShaftSpot(raw,w,h,x,y,g);
    }

    static boolean continuousShaftSpot(byte[] ink, int w, int h, int x, int y, float g) {
        if (g<9 || g>25 || x<2*g || x+2*g>=w || y<g || y+2*g>=h) return false;
        int clear = 0, band = Math.round(.53f*g);
        for (int v=y-Math.round(.24f*g); v<=y+1.15f*g; v++) {
            if (grayInk(ink,w,x-2,x+2,v,v,120)<2) return false;
            if (grayInk(ink,w,x-band,x-band,v,v,120)==0
                    && grayInk(ink,w,x+band,x+band,v,v,120)==0) clear++;
        }
        return clear >= .75f*g;
    }

    // A detached speck centered on a rule below a long ledger stem lacks
    // the shaft connection of a chord and the inclined body of a notehead.
    private static boolean detachedRuleSpot(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component spot, Staff staff, List<Component> heads) {
        if (staff == null || staff.count != 2 || staff.index != 0 || gray == raw || !sameRaster(gray,raw)) return false;
        float g = staff.gap;
        if (g<9 || g>25 || spot.area() > 1.08f*g*g || spot.maxX()-spot.minX()+1 > 1.18f*g
                || spot.centerY() < staff.top+g || spot.centerY() > staff.bottom || spot.centerX()<2*g
                || spot.centerX()+2*g>=w || spot.centerY()<8*g || spot.centerY()+2*g>=h) return false;
        for (var main : heads) {
            if (main.centerY() > staff.top-2*g || main.area() < 1.12f*g*g
                    || main.centerX()-spot.centerX() < .55f*g || main.centerX()-spot.centerX() > 1.08f*g
                    || spot.centerY()-main.centerY() < 5*g || spot.centerY()-main.centerY() > 7*g) continue;
            int x=Math.round(spot.centerX()), y=Math.round(spot.centerY());
            int shaft=0, rule=0;
            for (int v=y-Math.round(3*g);v<y-1.1f*g;v++)
                for (int u=x;u<=x+.55f*g;u++) {
                    int p=v*w+u;
                    if (labels[p]==OmrMeasurePostProcessor.STEM_OR_REST && (gray[p]&255)<125 && (raw[p]&255)<125) {
                        shaft++;
                        break;
                    }
                }
            for (int u=x-Math.round(1.45f*g);u<=x+1.45f*g;u++)
                if (labels[y*w+u] == OmrMeasurePostProcessor.STAFF) rule++;
            if (shaft >= 1.4f*g && rule >= .65f*g
                    && detachedSpotInk(gray,w,x,y,g) && detachedSpotInk(raw,w,x,y,g)) return true;
        }
        return false;
    }

    static boolean detachedSpotInk(byte[] ink, int w, int x, int y, float g) {
        int side=Math.round(.61f*g), half=Math.round(.36f*g);
        int gaps=0;
        for(int v=y-Math.round(.8f*g);v<=y+.85f*g;v++) {
            int dark=grayInk(ink,w,x-side,x+side,v,v,105);
            if (dark==0) gaps|=v<y?1:2;
            if (Math.abs(v-y)>.49f*g && dark > .55f*g) return false;
        }
        return gaps==3 && grayInk(ink,w,x-half,x+half,y,y,105)>=.6f*g;
    }

    static void splitNotationHeads(List<Component> notationHeads,
            Map<Component, List<Component>> physicalSplitCache, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, java.util.Set<Component> displacedStackHeads,
            Map<Component, Component> slashParents, List<Component> headComponents) {
        for (Component component : notationHeads) {
            var parts = physicalSplitCache.get(component);
            if (parts == null)
                parts = StackedHeadSplitting.splitStackedHeads(labels, gray, width, height, List.of(component), staffs);
            if (parts.size() == 2 && splitShaftSpot(gray,raw,width,height,parts,
                    nearestHeadStaff(staffs,component.centerY()))) {
                headComponents.add(parts.get(0));
                continue;
            }
            if (parts.size() == 1 && detachedRuleSpot(labels,gray,raw,width,height,component,
                    nearestHeadStaff(staffs,component.centerY()),notationHeads)) continue;
            if (parts.size() == 2 && tieEndAboveOval(gray,raw,width,height,parts,
                    nearestHeadStaff(staffs,component.centerY()))) {
                headComponents.add(parts.get(1));
                continue;
            }
            if (parts.size() == 3 || parts.size() == 4) {
                var staff = nearestHeadStaff(staffs, component.centerY());
                var first = parts.get(0);
                var last = parts.get(parts.size() - 1);
                float dy = first.centerY() - last.centerY();
                if (staff != null && component.maxX() - component.minX() > 2 * staff.gap
                        && last.centerX() - first.centerX() > .9f * staff.gap
                        && dy > .3f * staff.gap && dy < .8f * staff.gap
                        && parts.stream().allMatch(p -> FilledHeadContours.filledThirdCore(labels, gray, width, p, staff.gap)))
                    displacedStackHeads.add(parts.size() == 3 ? first : last);
            }
            if (parts.size() == 2)
                for (var part : parts) slashParents.put(part, component);
            headComponents.addAll(parts);
        }
    }

    static void applyLedgerOffsets(List<DetectedNote> detected, List<Staff> staffs,
            byte[] labels, byte[] gray, int width, int height) {
        if (staffs.stream().anyMatch(staff -> staff.ledgerStepOffset != 0))
            for (int i = 0; i < detected.size(); i++) {
                var note = detected.get(i);
                if (note.event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                var staff = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, note.head());
                if (staff == null || staff.ledgerStepOffset == 0) continue;
                int step = Math.max(-32, Math.min(32, note.event().staffStep() + staff.ledgerStepOffset));
                detected.set(i, new DetectedNote(note.event().withStaffStep(step), note.head(), note.staffGap()));
            }
    }

    /** When separate flags and an accent touch the rules, the stem's open
     * pocket still separates the flag from a second hook. Read both exposures
     * before assigning one written value to the whole chord. */
    static void isolatedOctaveFlags(List<DetectedNote> notes, byte[] gray, byte[] source,
            int width, int height) {
        if (gray == null || source == null || gray.length != (long) width * height
                || gray.length != source.length) return;
        for (int start = 0, end; start < notes.size(); start = end) {
            int bar = notes.get(start).event().measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).event().measureIndex() == bar) end++;
            if (end - start < 5 || end - start > 6) continue;
            var row = notes.subList(start, end);
            boolean conflict = false;
            for (var d : row) {
                var n = d.event();
                if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                        || n.unbeamedDurationBeats() > 1 || n.beamCount() > 3
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) {
                    conflict = true;
                    break;
                }
            }
            if (conflict) continue;
            int mid = row.size() - 4, tail = mid + 2;
            int first = mid == 1 ? 0 : higherAttack(row, 0);
            int second = higherAttack(row, mid), last = higherAttack(row, tail);
            if (first < 0 || second < 0 || last < 0) continue;
            var a = row.get(first);
            var b = row.get(second);
            var c = row.get(last);
            int step = b.event().staffStep();
            float gap = b.staffGap();
            if (step != a.event().staffStep() || step != c.event().staffStep() || (step & 1) != 0
                    || gap < 8 || gap > 28 || (b.event().beamCount() == 0
                        && a.event().beamCount() == 1 && c.event().beamCount() == 1)
                    || b.head().centerX() - a.head().centerX() < 2.65f * gap
                    || c.head().centerX() - b.head().centerX() < 2.65f * gap) continue;
            if (!isolatedFlagProfile(gray, width, height, a, true)
                    || !isolatedFlagProfile(gray, width, height, b, false)
                    || !isolatedFlagProfile(gray, width, height, c, true)
                    || !isolatedFlagProfile(source, width, height, a, true)
                    || !isolatedFlagProfile(source, width, height, b, false)
                    || !isolatedFlagProfile(source, width, height, c, true)) continue;
            for (int i = 0; i < row.size(); i++) {
                var d = row.get(i);
                boolean plain = i >= mid && i < tail;
                var event = d.event().withBeamAndStem(plain ? 0 : 1, 1, plain ? 1 : 0);
                row.set(i, new DetectedNote(event, d.head(), d.staffGap()));
            }
        }
    }

    private static int higherAttack(List<DetectedNote> row, int base) {
        int upper = row.get(base).head().centerY() < row.get(base + 1).head().centerY() ? base : base + 1;
        var a = row.get(upper);
        var b = row.get(2 * base + 1 - upper);
        return a.event().staffStep() - b.event().staffStep() == 7
                && Math.abs(a.head().centerX() - b.head().centerX()) < .8f * a.staffGap()
                && Math.abs(b.head().centerY() - a.head().centerY() - 3.5f * a.staffGap()) < .55f * a.staffGap()
                ? upper : -1;
    }

    private static boolean isolatedFlagProfile(byte[] gray, int w, int h, DetectedNote n, boolean flag) {
        float x = n.head().centerX(), y = n.head().centerY(), g = n.staffGap();
        if (g < 8 || g > 28 || y < 3.2f*g || y >= h || x < g || x + 3*g >= w) return false;
        float stem = 0, slope = 0;
        int best = Integer.MAX_VALUE;
        for (int drift = -3; drift <= 3; drift++) {
            for (int offset = 5; offset <= 16; offset++) {
                float sx = x + offset * .06f * g;
                int sum = 0;
                for (int i = 4; i <= 29; i++) {
                    float dy = i * .1f * g;
                    sum += gray[Math.round(y-dy)*w + Math.round(sx + drift*.06f*dy)] & 255;
                }
                if (sum < best) {
                    best = sum;
                    stem = sx;
                    slope = drift * .06f;
                }
            }
        }
        int open = 0, curved = 0, attached = 0;
        for (int i = 0; i < 8; i++) {
            float dy = (i < 4 ? 1.28f + .15f*i : 2.28f + .2f*(i-4)) * g;
            int row = Math.round(y-dy)*w;
            float shaft = stem + slope*dy;
            int paper = gray[row + Math.round(shaft+.34f*g)] & 255;
            int ink = 255;
            for (int j = i < 4 ? 8 : 5; j <= (i < 4 ? 19 : 13); j++)
                ink = Math.min(ink, gray[row + Math.round(shaft+j*.06f*g)] & 255);
            if (i < 4) {
                if (paper > best/26 + 40) open++;
                if (paper > ink + 30) curved++;
                if (!flag && ink < best/26 + 28) return false;
            } else if (ink < best/26 + 30) attached++;
        }
        return open >= 3 && (flag ? curved >= 3 && attached >= 2 : curved == 0 && attached <= 1);
    }

    private record AccidentalOwner(Component head, int accidental) {}

    private record AccidentalStateKey(
            int measureIndex, int staffIndex, int staffCount, int staffStep) {}

    private record PitchKey(int staffIndex, int staffCount, int staffStep) {}
}
