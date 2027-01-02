// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.EnsembleKeySignatures.chordBodies;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.StackedAccidentalEvidence.interlockedFlat;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class InlineSharpEvidence {
    private InlineSharpEvidence() {}

    // Interlocked flat bowls can form the two hooks of a rest. Require two
    // explicit chord owners and keep any separate rest before the flat column.
    static boolean chordFlatsOwnRest(ScoreRestEvent rest, List<MeasureRegion> measures,
            List<DetectedNote> notes, Map<Object, WrittenAccidentalChoice> choices,
            byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25
                || rest.staffCount() != 2 || rest.measureIndex() < 0 || rest.measureIndex() >= measures.size()
                || labels == null || labels.length != gray.length) return false;
        var bar = measures.get(rest.measureIndex());
        float x = width * (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left()));
        float y = rest.pageY() * height;
        Component first = null, firstFlat = null;
        DetectedNote one = null, two = null;
        int neighbors = 0;
        for (var n : notes) {
            var e = n.event();
            if (e.measureIndex() != rest.measureIndex() || e.staffIndex() != rest.staffIndex()
                    || e.staffCount() != 2 || e.kind() != ScoreNoteEvent.Kind.PITCHED
                    || e.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            float gap = n.staffGap();
            var head = n.head();
            if (!(gap >= 7 && gap <= 40) || head.minX() <= x || head.centerX() - x > 2 * gap
                    || rest.pageHeight() * height < 2.5f * gap || rest.pageHeight() * height > 3.3f * gap) continue;
            if (head.centerX() - x >= gap * 1.2f && head.centerX() - x <= gap * 1.65f) {
                if (neighbors++ == 0) one = n;
                else two = n;
            }
            if (e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
            var choice = choices.get(head);
            if (choice == null || choice.ambiguous() || choice.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || !(choice.glyph() instanceof Component flat) || flat.minX() > x || flat.maxX() < x
                    || flat.maxX() >= head.minX()) continue;
            var shape = new AccidentalCandidate(flat, OmrMeasurePostProcessor.CLEF_OR_KEY);
            if (!EnsembleKeySignatures.chordAccidentalInk(labels, gray, source, width, shape, gap, false)
                    || Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, shape, gap) - head.centerY()) > gap * .34f) continue;
            if (first == null) {
                first = head;
                firstFlat = flat;
                continue;
            }
            float interval = Math.abs(first.centerY() - head.centerY()) / gap;
            if (firstFlat == flat || Math.abs(first.centerX() - head.centerX()) > .14f * gap
                    || interval < 1.4f || interval > 2.1f
                    || Math.abs(y - (first.centerY() + head.centerY()) * .5f) > gap
                    || Math.abs(firstFlat.centerX() - flat.centerX()) >= .65f * gap
                    || (first.centerY() - head.centerY()) * (firstFlat.centerX() - flat.centerX()) >= 0) continue;
            return chordBodies(gray, width, first, head, gap)
                    && (gray == source || chordBodies(source, width, first, head, gap));
        }
        return neighbors == 2 && StackedAccidentalEvidence.sharesAccidentalAttack(one, two)
                && interlockedRestInk(one, two, notes, x, y, labels, gray, source, width, height);
    }

    // A clipped classification may leave only one written owner. Two
    // interlocked flat spines and their bowls must physically cross the
    // proposed rest. This does not assign either pitch or accidental.
    private static boolean interlockedRestInk(DetectedNote a, DetectedNote b, List<DetectedNote> notes,
            float x, float y,
            byte[] labels, byte[] gray, byte[] source, int width, int height) {
        var high = a.head().centerY() < b.head().centerY() ? a : b;
        var low = high == a ? b : a;
        float gap = high.staffGap(), top = high.head().centerY(), bottom = low.head().centerY();
        if (high.event().staffStep() - low.event().staffStep() != 3
                || Math.abs(bottom - top - 1.5f * gap) > .14f * gap
                || Math.abs(y - (top + bottom) * .5f) > .35f * gap
                || x < 2 * gap || x >= width - 2 * gap || top < 2 * gap || bottom >= height - 1.5f * gap
                || !RasterEvidence.sameRaster(gray, source) || gray.length != (long) width * height
                || !chordBodies(gray, width, high.head(), low.head(), gap)
                || gray != source && !chordBodies(source, width, high.head(), low.head(), gap)) return false;
        for (int r = Math.round(x - .35f * gap); r <= Math.round(x); r++) {
            if (!interlockedFlat(labels, gray, width, r, top, gap, true)
                    || gray != source && !interlockedFlat(labels, source, width, r, top, gap, true)
                    || !pairedFlatAtAttack(high, notes, labels, gray, source, width, height, r)) continue;
            for (int l = Math.round(x - .65f * gap); l <= r - Math.max(2, Math.round(.2f * gap)); l++)
                if (interlockedFlat(labels, gray, width, l, bottom, gap, false)
                        && (gray == source || interlockedFlat(labels, source, width, l, bottom, gap, false))) return true;
        }
        return false;
    }

    // Keep a disputed owner unresolved unless an aligned attack on the
    // other staff independently confirms a printed flat in this column.
    private static boolean pairedFlatAtAttack(DetectedNote high, List<DetectedNote> notes,
            byte[] labels, byte[] gray, byte[] source, int width, int height, int spine) {
        for (var other : notes) {
            var e = other.event();
            float gap = other.staffGap(), y = other.head().centerY();
            if (e.measureIndex() != high.event().measureIndex() || e.staffIndex() == high.event().staffIndex()
                    || e.staffCount() != 2 || e.kind() != ScoreNoteEvent.Kind.PITCHED
                    || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || !(Math.abs(gap - high.staffGap()) <= high.staffGap() * .1f)
                    || Math.abs(other.head().centerX() - high.head().centerX()) > gap * .15f
                    || y < 2 * gap || y >= height - 1.5f * gap
                    || !EnsembleKeySignatures.chordBody(gray, width, other.head(), gap)
                    || gray != source && !EnsembleKeySignatures.chordBody(source, width, other.head(), gap)) continue;
            if (interlockedFlat(labels, gray, width, spine, y, gap, true)
                    && (gray == source || interlockedFlat(labels, source, width, spine, y, gap, true))) return true;
        }
        return false;
    }

    /** A complete inline sharp can seed a false sixteenth-rest proposal on the same ink. */
    static boolean printedSharpOwnsSixteenthRest(ScoreRestEvent rest,
            List<MeasureRegion> measures, List<DetectedNote> notes, byte[] labels,
            byte[] gray, byte[] original, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25
                || rest.staffCount() != 2 || rest.staffIndex() < 0 || rest.staffIndex() > 1
                || rest.measureIndex() < 0 || rest.measureIndex() >= measures.size()
                || !RasterEvidence.sameRaster(gray, original) || labels == null || labels.length != gray.length) return false;
        var measure = measures.get(rest.measureIndex());
        float rx = width * (measure.left() + rest.positionInMeasure() * (measure.right() - measure.left()));
        float ry = rest.pageY() * height, halfHeight = rest.pageHeight() * height * .5f;
        DetectedNote owner = null;
        for (var n : notes) {
            var event = n.event();
            if (event.measureIndex() != rest.measureIndex() || event.staffIndex() != rest.staffIndex()
                    || event.staffCount() != rest.staffCount() || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            float gap = n.staffGap(), lead = n.head().centerX() - rx;
            if (gap < 10 || gap > 27 || lead < gap * .95f || lead > gap * 3f
                    || Math.abs(n.head().centerY() - ry) > gap * .32f
                    || halfHeight < gap * 1.12f || halfHeight > gap * 1.55f) continue;
            if (lead > gap * 1.7f) {
                if (!displacedSharpOwner(n, notes, rx, gray, original, width, height)) continue;
            } else if (gap < 12 || gray == original) continue;
            if (owner != null) return false;
            owner = n;
        }
        if (owner == null) return false;
        float gap = owner.staffGap();
        // Exclude the following head and both neighboring marks. The proposed rest box spans the sharp.
        int left = Math.round(rx - gap * .72f), right = Math.round(rx + gap * .58f);
        int top = Math.round(ry - halfHeight - gap * .12f);
        int bottom = Math.round(ry + halfHeight + gap * .18f);
        if (left < 0 || right >= owner.head().minX() || right >= width || top < 0 || bottom >= height)
            return false;
        int sharpPixels = 0, restPixels = 0;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) sharpPixels++;
                else if (label == OmrMeasurePostProcessor.STEM_OR_REST) restPixels++;
            }
        }
        if (sharpPixels < gap * gap * .65f || restPixels > gap * gap * .04f) return false;
        return DoubleSharpEvidence.rawSharpInBounds(gray, width, height, owner.head(), gap, left, right, top, bottom, true, true)
                && DoubleSharpEvidence.rawSharpInBounds(original, width, height, owner.head(), gap, left, right, top, bottom, true, true);
    }

    // The nearer head of a displaced second can push an upper sharp one
    // head-width farther from its owner. Require both hollow heads at one attack.
    private static boolean displacedSharpOwner(DetectedNote upper, List<DetectedNote> notes,
            float restX, byte[] gray, byte[] raw, int w, int h) {
        if (upper.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF) return false;
        float g = upper.staffGap();
        for (var lower : notes) {
            if (lower.head().minX() > restX + .58f * g && lower.head().centerX() <= restX + 1.7f * g
                    && lower.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && AccidentalState.displacedHollowPair(lower, upper, gray, raw, w, h)) return true;
        }
        return false;
    }

    /** A recognized key-signature glyph can resemble a rest in the playable rectangle. */
    static boolean headerAccidentalOwnsRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<Component> header, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.measureIndex() < 0
                || rest.measureIndex() >= measures.size()) return false;
        var measure = measures.get(rest.measureIndex());
        float x = (measure.left() + rest.positionInMeasure() * (measure.right() - measure.left())) * width;
        float y = rest.pageY() * height;
        float halfHeight = rest.pageHeight() * height * .5f;
        if (halfHeight <= 0) return false;
        for (var accidental : header) {
            if (x < accidental.minX() || x > accidental.maxX()
                    || accidental.centerY() < measure.top() * height
                    || accidental.centerY() > measure.bottom() * height) continue;
            float overlap = Math.min(y + halfHeight, accidental.maxY())
                    - Math.max(y - halfHeight, accidental.minY());
            if (overlap >= halfHeight * .65f) return true;
        }
        return false;
    }

    /** The repeated bass clef can be split into a rest-shaped body and two dots. */
    static boolean bassHeaderOwnsShortRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<Staff> staffs,
            List<Component> clefs, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] source, int width, int height) {
        int bar = rest.measureIndex();
        if (bar < 0 || bar >= measures.size() || rest.staffIndex() != 0 || rest.staffCount() != 1
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .375
                || source == gray || rest.positionInMeasure() > .48f) return false;
        var measure = measures.get(bar);
        if (bar > 0 && measure.top() <= measures.get(bar - 1).bottom()) return false;
        float y = rest.pageY() * height;
        var staff = StaffHeadAssignment.nearestHeadStaff(staffs, y);
        if (staff == null || staff.count != 1 || staff.gap < 10 || staff.gap > 26) return false;
        float gap = staff.gap, half = rest.pageHeight() * height * .5f;
        if (half < gap * 1.05f || half > gap * 1.8f) return false;
        var first = notes.stream().filter(note -> note.measureIndex() == bar && note.staffIndex() == 0
                        && note.kind() == ScoreNoteEvent.Kind.PITCHED)
                .min(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).orElse(null);
        if (first == null || first.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS) return false;
        float left = measure.left() * width, span = (measure.right() - measure.left()) * width;
        float x = left + span * rest.positionInMeasure(), firstX = left + span * first.positionInMeasure();
        if (firstX - x < gap * 3.0f || firstX - x > gap * 11f) return false;
        float hint = first.pageY() * height + first.staffStep() * gap * .5f;
        float probe = firstX - gap;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, probe, hint, gap);
        var original = PrintedDirectionStaff.printedRules(source, width, height, probe, hint, gap);
        if (prepared == null || original == null || Math.abs(prepared[0] - original[0]) > gap * .16f
                || Math.abs(prepared[1] - original[1]) > gap * .12f) return false;
        var preparedStaff = new Staff(prepared[0] - 4 * prepared[1], prepared[0], prepared[1]);
        var originalStaff = new Staff(original[0] - 4 * original[1], original[0], original[1]);
        for (var clef : clefs) {
            if (x < clef.minX() || x > clef.maxX() || y - half < clef.minY() - gap * .25f
                    || y + half > clef.maxY() + gap * .25f
                    || clef.maxY() - clef.minY() < 2.5f * gap) continue;
            if (BassClefHeaders.rawBassClef(clef, gray, width, height, preparedStaff, true, 130)
                    && BassClefHeaders.rawBassClef(clef, source, width, height, originalStaff, true, 130)) return true;
        }
        return false;
    }

    static boolean flatHeaderOwnsRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<ScoreKeyChange> keys,
            List<ScoreNoteEvent> notes, byte[] gray, byte[] source, int width, int height) {
        if (rest.durationBeats() != 1) return flatHeaderOwnsSixteenthRest(
                rest, measures, keys, notes, gray, source, width, height);
        int bar = rest.measureIndex();
        if (bar < 1 || bar >= measures.size() || rest.staffCount() < 2
                || rest.staffIndex()+1 != rest.staffCount() || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.positionInMeasure() > .025f) return false;
        var measure = measures.get(bar);
        if (measure.top() <= measures.get(bar-1).bottom()) return false;
        var active = keys.stream().filter(key -> key.measureIndex() <= bar)
                .max(Comparator.comparingInt(ScoreKeyChange::measureIndex)).orElse(null);
        if (active == null || active.fifths() >= 0) return false;
        // A repeated bass key flat can acquire a quarter-rest label where its
        // bowl crosses the second rule. Verify the coincident attacks across
        // the system and the printed spine and bowl before dropping silence.
        float gap = rest.pageHeight()*height / 3.1f;
        float span = (measure.right() - measure.left()) * width;
        float first = 1, other = 1;
        for (var n : notes) {
            if (n.measureIndex() != bar || n.staffCount() != rest.staffCount()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (n.staffIndex() == rest.staffIndex()) first = Math.min(first, n.positionInMeasure());
            else other = Math.min(other, n.positionInMeasure());
        }
        float separation = (first - rest.positionInMeasure()) * span;
        if (first >= 1 || other >= 1 || Math.abs(first-other)*span > 1.4f*gap
                || separation < 2.8f*gap || separation > 6*gap) return false;
        return shadedHeaderFlat(gray, source, width, height,
                measure.left()*width + rest.positionInMeasure()*span, rest.pageY()*height, gap);
    }

    static boolean shadedHeaderFlat(byte[] prepared, byte[] source, int width, int height,
            float x, float y, float gap) {
        if (prepared == source || prepared == null || source == null
                || source.length != (long) width * height || source.length != prepared.length
                || !(gap >= 9 && gap <= 26 && x > gap && x + gap < width
                    && y > 2*gap && y + gap < height)) return false;
        int pole = Math.round(x - .4f*gap), bowl = Math.round(x + .32f*gap);
        int outer = Math.round(x + .88f*gap);
        int spineRows = 0, bowlRows = 0;
        for (int row = Math.round(y - 1.45f*gap); row <= y - .5f*gap; row++) {
            int at = row*width;
            if ((source[at+pole]&255) + 28 < (source[at+bowl]&255)) spineRows++;
        }
        for (int row = Math.round(y - .14f*gap); row <= y + .52f*gap; row++) {
            int at = row*width;
            if ((source[at+bowl]&255) + 28 < (source[at+outer]&255)) bowlRows++;
        }
        if (spineRows < .51f*gap || bowlRows < .25f*gap) return false;
        return PrintedFlatGlyph.matchesPaleInlineFlat(prepared, width, height,
                Math.round(x - .66f*gap), Math.round(y - 1.8f*gap),
                Math.round(x + .29f*gap), Math.round(y + .65f*gap), gap);
    }

    /** A dense repeated flat signature can be split into a false sixteenth rest. */
    private static boolean flatHeaderOwnsSixteenthRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<ScoreKeyChange> keys,
            List<ScoreNoteEvent> notes, byte[] gray, byte[] source, int width, int height) {
        int bar = rest.measureIndex();
        if (bar < 1 || bar >= measures.size() || rest.staffIndex() != 0 || rest.staffCount() != 1
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25
                || rest.positionInMeasure() > .055f) return false;
        var measure = measures.get(bar);
        float gap = (measure.bottom() - measure.top()) * height / 8.2f;
        if (gap < 10 || gap > 25 || measure.top() <= measures.get(bar - 1).bottom() + 2 * gap / height)
            return false;
        int fifths = keys.stream().filter(key -> key.measureIndex() <= bar)
                .max(Comparator.comparingInt(ScoreKeyChange::measureIndex))
                .map(ScoreKeyChange::fifths).orElse(0);
        if (fifths > -5 || fifths < -7 || rest.pageHeight() * height < 2.2f * gap
                || rest.pageHeight() * height > 2.9f * gap) return false;

        float left = measure.left() * width, span = (measure.right() - measure.left()) * width;
        float rx = left + span * rest.positionInMeasure(), ry = rest.pageY() * height;
        var first = notes.stream().filter(n -> n.measureIndex() == bar && n.staffCount() == 1
                        && n.staffIndex() == 0 && n.kind() == ScoreNoteEvent.Kind.PITCHED)
                .min(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).orElse(null);
        if (first == null || first.clefBottomDiatonic() != 30) return false;
        float firstX = left + span * first.positionInMeasure();
        if (firstX - rx < 3.6f * gap || firstX - rx > 5.2f * gap) return false;
        float hint = first.pageY() * height + first.staffStep() * gap * .5f;
        float sample = (firstX + rx) * .5f;
        var rules = PrintedDirectionStaff.printedRules(source, width, height, sample, hint, gap);
        var corrected = PrintedDirectionStaff.printedRules(gray, width, height, sample, hint, gap);
        if (rules == null || corrected == null || Math.abs(rules[0] - corrected[0]) > gap * .13f
                || Math.abs(rules[1] - corrected[1]) > gap * .06f) return false;

        int[] flatOrder = {4, 7, 3, 6, 2, 5, 1};
        int last = -1;
        for (int slot = -fifths - 1; slot >= 0; slot--) {
            float y = rules[0] - flatOrder[slot] * rules[1] * .5f;
            boolean leadingRestOwner = last < 0;
            if (leadingRestOwner && Math.abs(ry - y - .9f * gap) > .36f * gap) return false;
            int start = Math.round(leadingRestOwner ? rx - .33f * gap : last - 1.26f * gap);
            int end = Math.round(leadingRestOwner ? rx + .13f * gap : last - .78f * gap);
            int top = Math.round(y - 1.65f * rules[1]), bottom = Math.round(y + .86f * rules[1]);
            int flatWidth = Math.round(rules[1] * .93f);
            int firstMatch = -1, lastMatch = -1;
            for (int x = start; x <= end; x++) {
                if (PrintedFlatGlyph.matches(gray, width, height, x, top, x + flatWidth, bottom, rules[1])
                        && PrintedFlatGlyph.matches(source, width, height, x, top, x + flatWidth, bottom, rules[1])) {
                    if (firstMatch < 0) firstMatch = x;
                    else if (x - lastMatch > 1) return false;
                    lastMatch = x;
                }
            }
            if (firstMatch < 0) return false;
            last = (firstMatch + lastMatch) / 2;
        }
        return true;
    }

    /** The matching staff can prove a fragmented leading sharp, never a missing whole run. */
    static int pairedInlineSharpFifths(byte[] labels, byte[] gray, byte[] source, int width,
            int height, List<InlineSharpVote> paired, List<AccidentalCandidate> candidates,
            List<Component> headerAccidentals) {
        if (gray == null || source == null || gray.length != source.length || paired.size() != 2)
            return 0;
        var a = paired.get(0);
        var b = paired.get(1);
        if (a.staff().index == b.staff().index || Math.abs(a.boundary() - b.boundary()) > 1) return 0;
        var complete = a.run().size() >= b.run().size() ? a : b;
        var partial = complete == a ? b : a;
        int count = complete.run().size();
        float gap = complete.staff().gap;
        if (count < 4 || count > 7 || partial.run().size() != count - 1
                || Math.abs(partial.staff().gap - gap) > gap * .12f
                || !EnsembleKeySignatures.orderedSignaturePitches(labels, width, height, complete.run(), complete.owners(), complete.staff())
                || !EnsembleKeySignatures.orderedSignaturePitches(labels, width, height, partial.run(), partial.owners(), partial.staff()))
            return 0;
        float firstX = complete.run().get(0).x();
        if (firstX < complete.boundary() - gap * .18f || firstX > complete.boundary() + gap * .85f
                || complete.firstHead() - complete.run().get(count - 1).x() < gap * 1.45f
                || partial.firstHead() - partial.run().get(count - 2).x() < gap * 1.45f) return 0;
        int upper = Math.round(Math.min(a.staff().top, b.staff().top) + gap * .4f);
        int lower = Math.round(Math.max(a.staff().bottom, b.staff().bottom) - gap * .1f);
        boolean crossedBoth = false;
        for (int x = Math.round(complete.boundary() - gap * 1.1f);
                x <= Math.round(complete.boundary() - gap * .2f); x++) {
            if (x > 1 && x < width - 2 && upper >= 0 && lower < height
                    && OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, upper, lower, gap)
                    && (source == gray || OmrMeasurePostProcessor.verticalRuleAt(source, width, x, upper, lower, gap))) {
                crossedBoth = true;
                break;
            }
        }
        if (!crossedBoth) return 0;
        int shift = Integer.MIN_VALUE;
        float offset = 0;
        for (int i = 1; i < count; i++) {
            var x = complete.run().get(i);
            var y = partial.run().get(i - 1);
            if (Math.abs(x.x() - y.x()) > gap * .24f) return 0;
            int from = inlineSharpStep(labels, width, height, complete, x.x());
            int to = inlineSharpStep(labels, width, height, partial, y.x());
            if (from == Integer.MIN_VALUE || to == Integer.MIN_VALUE) return 0;
            int stepShift = to - from;
            if (i > 1 && shift != stepShift) return 0;
            shift = stepShift;
            offset += y.x() - x.x();
        }
        int from = inlineSharpStep(labels, width, height, complete, firstX);
        if (from == Integer.MIN_VALUE) return 0;
        float projectedX = firstX + offset / (count - 1);
        int to = from + shift;
        if (!copiedInlineSharpCore(gray, width, height, complete.staff(), firstX, from, partial.staff(), projectedX, to)
                || source != gray && !copiedInlineSharpCore(source, width, height, complete.staff(),
                        firstX, from, partial.staff(), projectedX, to)) return 0;
        if (headerAccidentals != null) {
            for (var vote : paired)
                for (var entry : vote.owners().entrySet())
                    if (vote.run().stream().anyMatch(glyph -> Math.abs(glyph.x() - entry.getValue()) < gap * .1f))
                        headerAccidentals.add(entry.getKey().component());
            var frame = headerPrintedFrame(partial.staff(), projectedX);
            float projectedY = frame.bottom - to * frame.gap * .5f;
            for (var owner : candidates) {
                var g = owner.component();
                if (owner.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && Math.abs(g.centerX() - projectedX) <= gap * .33f
                        && g.minX() >= projectedX - gap * .8f && g.maxX() <= projectedX + gap * .72f
                        && g.minY() >= projectedY - gap * 1.75f && g.maxY() <= projectedY + gap * 1.75f)
                    headerAccidentals.add(g);
            }
        }
        return count;
    }

    private static int inlineSharpStep(byte[] labels, int width, int height, InlineSharpVote vote, float x) {
        for (var entry : vote.owners().entrySet()) {
            if (Math.abs(entry.getValue() - x) >= vote.staff().gap * .1f) continue;
            var frame = headerPrintedFrame(vote.staff(), x);
            float y = AccidentalPitchCenters.sharpPitchCenter(labels, width, height, entry.getKey(), frame.gap);
            return Float.isFinite(y) ? Math.round((frame.bottom - y) * 2 / frame.gap) : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean copiedInlineSharpCore(byte[] gray, int width, int height,
            Staff complete, float firstX, int from, Staff partial, float projectedX, int to) {
        var reference = sharpCopyProfile(gray, width, height, firstX, complete, 4 - from * .5f);
        if (reference == null) return false;
        for (float dx : new float[]{-.14f, -.07f, 0, .07f, .14f})
            for (float dy : new float[]{-.22f, -.11f, 0, .11f, .22f}) {
                var copy = sharpCopyProfile(gray, width, height, projectedX + dx * partial.gap,
                        partial, 4 - to * .5f + dy);
                if (copy != null && sharpCoreSimilarity(reference, copy) >= .86f) return true;
            }
        return false;
    }

    // Omit the outer profile columns, where the adjacent shared bar can dominate both copies.
    static double sharpCoreSimilarity(float[] reference, float[] copy) {
        double dot = 0, a = 0, b = 0;
        for (int row = 0; row < 28; row++)
            for (int col = 3; col <= 13; col++) {
                int at = row * 17 + col;
                dot += reference[at] * copy[at];
                a += reference[at] * reference[at];
                b += copy[at] * copy[at];
            }
        return a == 0 || b == 0 ? 0 : dot / Math.sqrt(a * b);
    }

    /** A validated next-system sharp can identify two matching, blurred inline copies. */
    static List<Component> recoverRepeatedInlineSharp(
            List<ScoreKeyChange> keys, List<RepeatedSharp> repeats, List<MeasureRegion> measures,
            List<Staff> staffs, List<AccidentalCandidate> candidates, List<Component> heads,
            byte[] labels, byte[] gray, int width, int height) {
        if (gray == null || repeats.isEmpty()) return List.of();
        var owned = new ArrayList<Component>();
        for (int i = 1; i < keys.size(); i++) {
            var change = keys.get(i);
            int printed = change.measureIndex();
            if (change.fifths() != 1 || keys.get(i - 1).fifths() >= 0
                    || printed < 2 || printed >= measures.size()) continue;
            var priorRow = measures.get(printed - 1);
            if (priorRow.bottom() >= measures.get(printed).top()) continue;
            var pair = staffs.stream().filter(staff -> staff.count == 2
                    && (staff.top + staff.bottom) * .5f >= priorRow.top() * height
                    && (staff.top + staff.bottom) * .5f <= priorRow.bottom() * height).toList();
            if (pair.size() != 2 || pair.get(0).index == pair.get(1).index) continue;
            int first = printed - 1;
            while (first > 0 && measures.get(first - 1).bottom() > priorRow.top()) first--;
            float rowLeft = measures.get(first).left() * width;
            if (pair.stream().anyMatch(staff -> candidates.stream().noneMatch(candidate ->
                    candidate.component().maxX() < rowLeft + staff.gap
                            && candidate.component().maxX() >= rowLeft - staff.gap * 12
                            && EnsembleKeySignatures.completeHeaderTreble(candidate.component(), staff)))) continue;
            var templates = new ArrayList<float[]>();
            for (var repeat : repeats)
                if (repeat.measure() == printed)
                    for (float dx : new float[] {-.12f, 0, .12f})
                        for (float dy : new float[] {-.11f, 0, .11f}) {
                            var profile = sharpCopyProfile(gray, width, height,
                                    repeat.x() + dx * repeat.staff().gap, repeat.staff(), dy);
                            if (profile != null) templates.add(profile);
                        }
            if (templates.isEmpty()) continue;
            int recovered = -1;
            float upperX = Float.NaN, lowerX = Float.NaN;
            for (int bar = Math.max(first + 1, keys.get(i - 1).measureIndex() + 1); bar < printed; bar++) {
                var region = measures.get(bar);
                float boundary = region.left() * width;
                if (!SignatureCancellationInk.hasDoubleBar(labels, gray, width, height, boundary, pair.get(0))
                        || !SignatureCancellationInk.hasDoubleBar(labels, gray, width, height, boundary, pair.get(1))) continue;
                float upper = copiedInlineSharp(templates, heads, region, pair.get(0), staffs,
                        gray, width, height);
                float lower = copiedInlineSharp(templates, heads, region, pair.get(1), staffs,
                        gray, width, height);
                if (!Float.isFinite(upper) || !Float.isFinite(lower)
                        || Math.abs(upper - lower) > pair.get(0).gap * .48f) continue;
                if (recovered >= 0) {
                    recovered = -1;
                    break;
                }
                recovered = bar;
                upperX = upper;
                lowerX = lower;
            }
            if (recovered >= 0) {
                keys.set(i, new ScoreKeyChange(recovered, 1));
                for (var head : heads) {
                    var staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
                    if (staff == pair.get(0) && inlineSharpContains(head, staff, upperX)
                            || staff == pair.get(1) && inlineSharpContains(head, staff, lowerX))
                        owned.add(head);
                }
            }
        }
        return owned;
    }

    static boolean inlineSharpContains(Component head, Staff staff, float x) {
        Staff frame = headerPrintedFrame(staff, x);
        float gap = frame.gap;
        return head.minX() >= x - gap && head.maxX() <= x + gap
                && head.minY() >= frame.top - gap * 1.55f
                && head.maxY() <= frame.top + gap * 1.65f;
    }

    private static float copiedInlineSharp(
            List<float[]> templates, List<Component> heads, MeasureRegion region,
            Staff staff, List<Staff> staffs, byte[] gray, int width, int height) {
        float gap = staff.gap, left = region.left() * width;
        float limit = Math.min(left + gap * 2.5f, region.right() * width - gap * 3);
        float best = .89f, result = Float.NaN;
        float[] verticalOffsets = {-.17f, -.07f, .04f, .15f};
        for (float x = left + gap * .62f; x <= limit; x += Math.max(1, gap * .1f)) {
            Staff frame = headerPrintedFrame(staff, x);
            boolean following = false, premature = false;
            for (var head : heads) {
                if (head.centerX() < left - gap * .15f || head.centerX() > x + gap * 5.1f
                        || StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY()) != staff) continue;
                // Islands inside the matched sharp footprint cannot be the first attack.
                if (head.centerX() >= x + gap * 1.65f) following = true;
                else if (Math.abs(head.centerX() - x) > gap * .85f
                        || Math.abs(head.centerY() - frame.top) > gap * 1.65f) premature = true;
            }
            if (premature || !following) continue;
            for (float offset : verticalOffsets) {
                float[] profile = sharpCopyProfile(gray, width, height, x, staff, offset);
                if (profile == null) continue;
                for (var reference : templates) {
                    float similarity = 0;
                    for (int n = 0; n < reference.length; n++) similarity += reference[n] * profile[n];
                    if (similarity > best) {
                        best = similarity;
                        result = x;
                    }
                }
            }
        }
        return result;
    }

    private static float[] sharpCopyProfile(
            byte[] gray, int width, int height, float x, Staff staff, float verticalOffset) {
        Staff frame = headerPrintedFrame(staff, x);
        float gap = frame.gap, y = frame.top + verticalOffset * gap;
        if (gap < 6 || x - gap * 1.25f < 0 || x + gap * 1.25f >= width
                || y - gap * 1.6f < 0 || y + gap * 1.7f >= height) return null;
        float[] profile = new float[28 * 17];
        float energy = 0;
        int position = 0;
        for (int dy = -13; dy <= 14; dy++) {
            int row = Math.round(y + dy * gap / 9) * width;
            int farLeft = gray[row + Math.round(x - gap * 1.18f)] & 255;
            int nearLeft = gray[row + Math.round(x - gap * 1.07f)] & 255;
            int nearRight = gray[row + Math.round(x + gap * 1.07f)] & 255;
            int farRight = gray[row + Math.round(x + gap * 1.18f)] & 255;
            int paper = Math.max(Math.min(Math.max(farLeft, nearLeft), Math.max(farRight, nearRight)),
                    Math.max(Math.min(farLeft, nearLeft), Math.min(farRight, nearRight)));
            for (int dx = -8; dx <= 8; dx++) {
                float ink = Math.max(0, paper - (gray[row + Math.round(x + dx * gap / 10)] & 255) - 10);
                profile[position++] = ink;
                energy += ink * ink;
            }
        }
        if (energy < 640000) return null;
        float scale = 1 / (float) Math.sqrt(energy);
        for (int i = 0; i < profile.length; i++) profile[i] *= scale;
        return profile;
    }
}
