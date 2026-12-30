// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Source geometry for an optional detail read when a complete printed staff is absent. */
final class StaffRosterReview {
    private StaffRosterReview() {}

    record Rail(int top, int bottom, float gap) {
        boolean contains(float y) {
            return y >= top - 3 * gap && y <= bottom + 3 * gap;
        }

        float center() {
            return (top + bottom) * .5f;
        }
    }

    record Evidence(Rail upper, Rail lower, int left, int right) {
        int owner(float y) {
            int index = Math.abs(y - upper.center()) <= Math.abs(y - lower.center()) ? 0 : 1;
            return (index == 0 ? upper : lower).contains(y) ? index : -1;
        }
    }

    static Evidence plan(ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height) {
        for (var note : score.notes()) {
            if (note.staffCount() > 1 || note.staffIndex() != 0) return null;
        }
        var evidence = find(labels, gray, width, height);
        if (evidence == null) return null;
        int occupied = 0;
        for (var note : score.notes()) {
            int owner = evidence.owner(note.pageY() * height);
            if (owner < 0) return null;
            occupied |= 1 << owner;
        }
        return occupied == 3 ? null : evidence;
    }

    static Evidence find(byte[] labels, byte[] gray, int width, int height) {
        if ((long) width * height != labels.length || labels.length != gray.length) return null;
        return findBand(labels, gray, width, 0, height);
    }

    /** Return local geometry while reading the source band without copying either plane. */
    static Evidence findBand(byte[] labels, byte[] gray, int width, int start, int after) {
        int height = after - start;
        if (width < 1024 || height < 32 || start < 0 || after <= start || (long) width * after > labels.length
                || labels.length != gray.length) return null;
        int offset = start * width;
        byte[] columnRules = new byte[width];
        // Both percentiles discard at most ceil(width / 100) columns. Once the
        // surviving columns alone must span 80% of the page, no detail crop is possible.
        int trim = (int) ((width + 99L) / 100);
        int supported = 0;
        for (int row = offset; row < after * width; row += width) {
            int x = 0;
            for (; x <= width - Long.BYTES; x += Long.BYTES) {
                long bits = OmrMeasurePostProcessor.staffLabelBits(labels, row + x);
                for (; bits != 0; bits &= bits - 1) {
                    int col = x + Long.numberOfTrailingZeros(bits) / Byte.SIZE;
                    if (columnRules[col] < 3 && (gray[row + col] & 255) < 215
                            && ++columnRules[col] == 3) supported++;
                }
            }
            for (; x < width; x++) {
                if (labels[row + x] == OmrMeasurePostProcessor.STAFF
                        && columnRules[x] < 3 && (gray[row + x] & 255) < 215
                        && ++columnRules[x] == 3) supported++;
            }
            if (supported - 1 - 2 * trim >= .8 * width) return null;
        }
        if (supported < 96) return null;
        int[] support = new int[supported];
        int count = 0;
        for (int x = 0; x < width; x++) if (columnRules[x] >= 3) support[count++] = x;
        int left = support[(int) Math.round(.01 * (count - 1))];
        int right = support[(int) Math.round(.99 * (count - 1))];
        if (right - left >= .8 * width) return null;

        int split = (left + right) / 2;
        List<Rail> first = rails(gray, offset, width, height, left, split);
        List<Rail> second = rails(gray, offset, width, height, split, right);
        var registered = new ArrayList<Rail>();
        for (var rail : first) {
            for (var other : second) {
                float tolerance = Math.max(2, .25f * rail.gap());
                if (Math.abs(rail.top() - other.top()) <= tolerance
                        && Math.abs(rail.bottom() - other.bottom()) <= tolerance
                        && hasHeads(labels, gray, offset, width, height, left, right, rail)) {
                    registered.add(rail);
                    break;
                }
            }
        }

        Rail upper = null, lower = null;
        for (int i = 0; i < registered.size(); i++) {
            var a = registered.get(i);
            for (int j = i + 1; j < registered.size(); j++) {
                var b = registered.get(j);
                int separation = b.top() - a.bottom();
                if (separation < 1.8f * a.gap() || separation > 12 * a.gap()
                        || Math.abs(a.gap() - b.gap()) > .2f * a.gap()
                        || !headerConnector(gray, offset, width, left, a, b)) continue;
                if (upper != null) return null;
                upper = a;
                lower = b;
            }
        }
        if (upper == null || count < 16 * Math.max(upper.gap(), lower.gap())) return null;
        int margin = Math.round(.025f * width);
        return new Evidence(upper, lower,
                Math.max(0, support[(int) (.002 * (count - 1))] - margin),
                Math.min(width, support[(int) (.998 * (count - 1))] + margin));
    }

    private static List<Rail> rails(byte[] gray, int offset, int width, int height, int from, int to) {
        int span = to - from;
        float[] ink = new float[height];
        for (int y = 0; y < height; y++) {
            int dark = 0;
            for (int x = from; x < to; x++) if ((gray[offset + y * width + x] & 255) < 198) dark++;
            ink[y] = dark / (float) span;
        }
        var peaks = new ArrayList<Integer>();
        for (int y = 1; y + 1 < height;) {
            float value = ink[y];
            int end = y;
            while (end + 1 < height && ink[end + 1] == value) end++;
            if (end + 1 < height && value >= .27f && value > ink[y - 1] && value > ink[end + 1]) {
                float before = ink[y - 1], after = ink[end + 1];
                for (int row = y - 2; row >= Math.max(0, y - 8) && ink[row] <= value; row--)
                    before = Math.min(before, ink[row]);
                for (int row = end + 2; row <= Math.min(height - 1, end + 8) && ink[row] <= value; row++)
                    after = Math.min(after, ink[row]);
                if (value - Math.max(before, after) >= .15f) peaks.add((y + end) / 2);
            }
            y = end + 1;
        }
        var rails = new ArrayList<Rail>();
        for (int i = 0; i + 4 < peaks.size(); i++) {
            int top = peaks.get(i), bottom = peaks.get(i + 4);
            float gap = (bottom - top) * .25f;
            if (gap < 4 || gap > 36) continue;
            float tolerance = Math.max(1.05f, .15f * gap);
            boolean regular = true;
            for (int j = i + 1; j <= i + 4; j++) {
                if (Math.abs(peaks.get(j) - peaks.get(j - 1) - gap) > tolerance) regular = false;
            }
            if (regular) rails.add(new Rail(top, bottom, gap));
        }
        return rails;
    }

    private static boolean hasHeads(byte[] labels, byte[] raw, int offset, int width, int height,
            int left, int right, Rail rail) {
        int top = Math.max(0, Math.round(rail.top() - 1.8f * rail.gap()));
        int bottom = Math.min(height, Math.round(rail.bottom() + 1.8f * rail.gap()));
        int previous = -1, distinct = 0;
        for (int x = left; x < right; x++) {
            int matches = 0;
            for (int y = top; y < bottom && matches < 2; y++) {
                int at = offset + y * width + x;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (raw[at] & 255) < 160) matches++;
            }
            if (matches < 2) continue;
            // Ordered x coordinates visit each quantized head column consecutively.
            int column = (int) ((x - left) / (1.8f * rail.gap()));
            if (column != previous && ++distinct == 5) return true;
            previous = column;
        }
        return false;
    }

    private static boolean headerConnector(byte[] raw, int offset, int width, int left, Rail upper, Rail lower) {
        int start = upper.bottom() + 1, end = lower.top();
        int from = Math.max(1, Math.round(left - 2.5f * upper.gap()));
        int to = Math.min(width - 2, Math.round(left + 2.5f * upper.gap()));
        for (int x = from; x <= to; x++) {
            int dark = 0;
            for (int y = start; y < end; y++) {
                int at = offset + y * width + x;
                if ((raw[at - 1] & 255) < 150 || (raw[at] & 255) < 150 || (raw[at + 1] & 255) < 150)
                    dark++;
            }
            if (dark >= .9f * (end - start)) return true;
        }
        return false;
    }


    private static final int MAX_DETAIL_PIXELS = 20_000_000;

    record Crop(int left, int right, int width, int height, int top, int bottom) {
        Crop(int left, int right, int width, int height) {
            this(left, right, width, height, 0, -1);
        }

        static Crop layout(int left, int right, int target, int sourceHeight) {
            return new Crop(left, right, target, scaledHeight(left, right, target, sourceHeight));
        }

        static Crop system(int right, int target, int top, int bottom) {
            return new Crop(0, right, target, scaledHeight(0, right, target, bottom - top), top, bottom);
        }

        private static int scaledHeight(int left, int right, int target, int sourceHeight) {
            return (int) Math.round((double) sourceHeight * target / (right - left));
        }

        long pixels() {
            return (long) width * height;
        }

        List<Integer> message() {
            return bottom < 0 ? List.of(left, right, width, height)
                    : List.of(left, right, width, height, top, bottom);
        }

        float sourceX(float x) {
            return left + x * (right - left);
        }

        float sourceY(float y, int sourceHeight) {
            return bottom < 0 ? y * sourceHeight : top + y * (bottom - top);
        }

        CameraPerspective perspective(int sourceWidth, int sourceHeight) {
            double x0 = left / (double) sourceWidth, x1 = right / (double) sourceWidth;
            double y0 = sourceY(0, sourceHeight) / sourceHeight, y1 = sourceY(1, sourceHeight) / sourceHeight;
            return CameraPerspective.layoutTransform(new CameraPerspective.Point(x0, y0),
                    new CameraPerspective.Point(x1, y0), new CameraPerspective.Point(x1, y1),
                    new CameraPerspective.Point(x0, y1));
        }
    }

    static List<Crop> crops(Evidence evidence, boolean empty, int width, int height) {
        var first = Crop.layout(evidence.left(), evidence.right(), 1664, height);
        if (first.height() < 1 || first.pixels() > MAX_DETAIL_PIXELS) return List.of();
        if (!empty) return List.of(first);
        int left = Math.max(0, evidence.left() - Math.round(.012f * width));
        int right = Math.min(width, evidence.right() + Math.round(.027f * width));
        var second = Crop.layout(left, right, 1792, height);
        if (second.height() < 1 || first.pixels() + second.pixels() > MAX_DETAIL_PIXELS) return List.of();
        return List.of(first, second);
    }

    static boolean corroboratesEmpty(ScorePageInterpretation a, Crop first, ScorePageInterpretation b, Crop second,
            Evidence source, byte[] labels, byte[] gray, int width, int height) {
        return corroboratesComplete(a, first, b, second, source, labels, gray, width, height, 2, null);
    }

    static boolean corroboratesComplete(ScorePageInterpretation a, Crop first, ScorePageInterpretation b, Crop second,
            Evidence source, byte[] labels, byte[] gray, int width, int height, int minimumBars, int[] continuedClefs) {
        int count = a.measures().size();
        if (count < minimumBars || count != b.measures().size() || a.notes().isEmpty() || a.notes().size() != b.notes().size()
                || a.firstMeasureNumber() != b.firstMeasureNumber()
                || !a.keyChanges().equals(b.keyChanges()) || !a.meterChanges().equals(b.meterChanges())
                || a.openingPickup() != b.openingPickup()
                || !a.rests().isEmpty() || !b.rests().isEmpty()
                || !a.slurSource().spans().isEmpty() || !b.slurSource().spans().isEmpty()
                || !a.slurSource().candidates().isEmpty() || !b.slurSource().candidates().isEmpty()
                || !a.beamSource().groups().isEmpty() || !b.beamSource().groups().isEmpty()
                || !a.tremoloSource().pairs().isEmpty() || !b.tremoloSource().pairs().isEmpty()
                || !a.playbackDirections().isEmpty() || !b.playbackDirections().isEmpty()
                || !a.techniqueChanges().isEmpty() || !b.techniqueChanges().isEmpty()
                || !a.expressiveEvents().isEmpty() || !b.expressiveEvents().isEmpty()
                || !a.dynamicChanges().isEmpty() || !b.dynamicChanges().isEmpty()
                || !a.tempoChanges().isEmpty() || !b.tempoChanges().isEmpty()
                || !a.multiRestGroups().isEmpty() || !b.multiRestGroups().isEmpty()) return false;
        float gap = Math.min(source.upper().gap(), source.lower().gap());
        int priorBarline = -1;
        for (int bar = 0; bar < count; bar++) {
            var left = a.measures().get(bar);
            var right = b.measures().get(bar);
            float x1 = first.sourceX(left.right()), x2 = second.sourceX(right.right());
            if (left.cadenceQuarterBeats() != right.cadenceQuarterBeats()
                    // The first left edge includes a variable amount of the header.
                    || bar > 0 && Math.abs(first.sourceX(left.left()) - second.sourceX(right.left())) > gap
                    || Math.abs(x1 - x2) > gap) return false;
            int line = supportedBarline(gray, width, source, Math.round((x1 + x2) * .5f), Math.round(.75f * gap));
            if (line < 0 || priorBarline >= 0 && line - priorBarline < 4 * gap) return false;
            priorBarline = line;
        }
        int heard = 0;
        var matches = new BitSet();
        var candidates = new HashMap<ScoreNoteEvent, List<Integer>>();
        for (int i = 0; i < b.notes().size(); i++) {
            var note = b.notes().get(i);
            if (!eligibleHead(note)) return false;
            var identity = rehome(note, note.staffIndex(), 0, 0);
            if (continuedClefs != null) {
                int clef = continuedClefs[note.staffIndex()];
                if (note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN && note.clefBottomDiatonic() != clef)
                    return false;
                identity = identity.withClef(clef);
            }
            candidates.computeIfAbsent(identity, k -> new ArrayList<>()).add(i);
        }
        for (var one : a.notes()) {
            if (!eligibleHead(one)) return false;
            var bar = a.measures().get(one.measureIndex());
            float x = first.sourceX(bar.left() + (bar.right() - bar.left()) * one.positionInMeasure());
            float y = first.sourceY(one.pageY(), height);
            int owner = source.owner(y);
            if (owner != one.staffIndex()) return false;
            Rail rail = owner == 0 ? source.upper() : source.lower();
            if (!noteInk(labels, gray, width, height, Math.round(x), Math.round(y), rail)) return false;
            int match = -1;
            if (continuedClefs != null && one.clefBottomDiatonic() != continuedClefs[owner]) return false;
            var identity = rehome(one, owner, 0, 0);
            for (int i : candidates.getOrDefault(identity, List.of())) {
                if (matches.get(i)) continue;
                var two = b.notes().get(i);
                var otherBar = b.measures().get(two.measureIndex());
                float rx = second.sourceX(otherBar.left() + (otherBar.right() - otherBar.left()) * two.positionInMeasure());
                if (Math.abs(rx - x) > .75f * gap || Math.abs(second.sourceY(two.pageY(), height) - y) > .5f * gap) continue;
                if (match >= 0) return false;
                match = i;
            }
            if (match < 0) return false;
            matches.set(match);
            heard |= (1 << owner);
        }
        return heard == 3;
    }

    static boolean eligibleHead(ScoreNoteEvent note) {
        return note.staffCount() == 2 && note.staffIndex() >= 0 && note.staffIndex() <= 1
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.openStringTouch() == null && !note.crossStaffBeam() && note.beamCount() == 0;
    }

    static int supportedBarline(byte[] gray, int width, Evidence source, int x, int radius) {
        for (int col = Math.max(1, x - radius); col <= Math.min(width - 2, x + radius); col++) {
            if (supportsBarline(gray, width, col, source.upper())
                    && supportsBarline(gray, width, col, source.lower())) return col;
        }
        return -1;
    }

    private static boolean supportsBarline(byte[] gray, int width, int col, Rail rail) {
        int dark = 0;
        for (int row = rail.top(); row <= rail.bottom(); row++) {
            int at = row * width + col;
            if ((gray[at - 1] & 255) < 150 || (gray[at] & 255) < 150 || (gray[at + 1] & 255) < 150)
                dark++;
        }
        return dark >= .8f * (rail.bottom() - rail.top() + 1);
    }

    static ScorePageInterpretation recover(ScorePageInterpretation primary, ScorePageInterpretation detail,
            Evidence evidence, byte[] labels, byte[] gray, int width, int height, int initialKey,
            ScoreMeterChange initialMeter) {
        int bars = primary.measures().size();
        if (bars == 0 || detail.measures().size() != bars || primary.notes().isEmpty()
                || primary.openingPickup() != detail.openingPickup()
                || !primary.clockContextSource().voiceGroups().isEmpty()
                || !primary.rests().isEmpty() || !detail.rests().isEmpty()
                || !detail.slurSource().spans().isEmpty() || !detail.slurSource().candidates().isEmpty()
                || !detail.tremoloSource().pairs().isEmpty() || !detail.beamSource().groups().isEmpty()
                || !detail.multiRestGroups().isEmpty()
                || !detail.beamSource().detachedColumns().isEmpty()) return primary;
        if (!Arrays.equals(keys(bars, initialKey, primary.keyChanges()),
                keys(bars, initialKey, detail.keyChanges()))) return primary;
        if (!Arrays.equals(metres(bars, initialMeter, primary.meterChanges()),
                metres(bars, initialMeter, detail.meterChanges()))) return primary;

        int first = evidence.owner(primary.notes().get(0).pageY() * height);
        if (first < 0) return primary;
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (var note : primary.notes()) {
            if (note.crossStaffBeam() || evidence.owner(note.pageY() * height) != first) return primary;
            owners.add(notes.size());
            notes.add(rehome(note, first, note.positionInMeasure()));
        }

        float cropWidth = evidence.right() - evidence.left();
        float left = evidence.left() / (float) width;
        float scale = cropWidth / width;
        float tolerance = Math.max(evidence.upper().gap(), evidence.lower().gap()) / width;
        var measures = new ArrayList<MeasureRegion>();
        for (int bar = 0; bar < bars; bar++) {
            var base = primary.measures().get(bar);
            var retry = detail.measures().get(bar);
            if (base.cadenceQuarterBeats() != retry.cadenceQuarterBeats()
                    || Math.abs(base.left() - (left + scale * retry.left())) > tolerance
                    || Math.abs(base.right() - (left + scale * retry.right())) > tolerance) return primary;
            measures.add(new MeasureRegion(base.left(), base.right(), Math.min(base.top(), retry.top()),
                    Math.max(base.bottom(), retry.bottom()), base.cadenceQuarterBeats()));
        }

        int missing = 1 - first;
        for (var note : detail.notes()) {
            if (note.staffIndex() == first) continue;
            if (!eligibleHead(note) || note.staffIndex() != missing
                    || evidence.owner(note.pageY() * height) != missing) return primary;
            var base = primary.measures().get(note.measureIndex());
            var retry = detail.measures().get(note.measureIndex());
            float x = left + scale * (retry.left() + (retry.right() - retry.left()) * note.positionInMeasure());
            float position = (x - base.left()) / (base.right() - base.left());
            Rail rail = missing == 0 ? evidence.upper() : evidence.lower();
            if (position < 0 || position > 1 || !noteInk(labels, gray, width, height,
                    Math.round(x * width), Math.round(note.pageY() * height), rail)) return primary;
            notes.add(rehome(note, missing, position));
            owners.add(-1);
        }
        if (notes.size() == primary.notes().size()) return primary;
        var edited = primary.withNotes(List.copyOf(notes), owners);
        return new ScorePageInterpretation(List.copyOf(measures), edited.notes(), edited.firstMeasureNumber(),
                edited.keyChanges(), edited.tempoChanges(), edited.meterChanges(), edited.rests(),
                edited.techniqueChanges(), edited.dynamicChanges(), edited.playbackDirections(),
                edited.expressiveEvents(), edited.slurSource(), edited.openingPickup(), edited.tremoloSource(),
                edited.multiRestGroups(), edited.beamSource(), primary.clockContextSource().afterNoteInsertions(owners));
    }

    static int[] keys(int count, int active, List<ScoreKeyChange> changes) {
        int[] keys = new int[count];
        int next = 0;
        for (int bar = 0; bar < count; bar++) {
            while (next < changes.size() && changes.get(next).measureIndex() <= bar)
                active = changes.get(next++).fifths();
            keys[bar] = active;
        }
        return keys;
    }

    static int[] metres(int count, ScoreMeterChange initial, List<ScoreMeterChange> changes) {
        int[] meters = new int[count];
        int active = initial.numerator() * 1024 + initial.denominator();
        int next = 0;
        for (int bar = 0; bar < count; bar++) {
            while (next < changes.size() && changes.get(next).measureIndex() <= bar) {
                var update = changes.get(next++);
                active = update.numerator() * 1024 + update.denominator();
            }
            meters[bar] = active;
        }
        return meters;
    }

    private static ScoreNoteEvent rehome(ScoreNoteEvent n, int staff, float position) {
        return rehome(n, staff, position, n.pageY());
    }

    private static ScoreNoteEvent rehome(ScoreNoteEvent n, int staff, float position, float pageY) {
        return rehome(n, n.measureIndex(), staff, position, pageY);
    }

    static ScoreNoteEvent rehome(ScoreNoteEvent note, int bar, int staff, float position, float pageY) {
        return new ScoreNoteEvent(bar, position, note.staffStep(), staff, 2, pageY, note.tiedFromPrevious(),
                note.augmentationDots(), note.beamCount(), note.writtenAccidental(), note.unbeamedDurationBeats(),
                note.tupletDivisor(), note.followingRestBeats(), note.articulations(), note.clefBottomDiatonic(),
                note.crossStaffBeam(), note.leadingRestBeats(), note.compactOpening(), note.octaveShift(),
                note.boundaryTies(), note.tupletNormalNotes(), note.stemDirection(), note.kind(),
                note.visualSize(), note.harmonicSemitones(), note.openStringTouch());
    }

    static boolean noteInk(byte[] labels, byte[] raw, int width, int height, int x, int y, Rail rail) {
        int dx = Math.round(.65f * rail.gap()), dy = Math.round(.55f * rail.gap());
        int matches = 0;
        for (int row = Math.max(0, y - dy); row <= Math.min(height - 1, y + dy); row++) {
            for (int col = Math.max(0, x - dx); col <= Math.min(width - 1, x + dx); col++) {
                int at = row * width + col;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (raw[at] & 255) < 160 && ++matches >= 5)
                    return true;
            }
        }
        return false;
    }

}
