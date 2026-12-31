// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Captures raw printed bows into explicit physical-page source identities. */
final class PrintedSlurPageCapture {
    private record AdjacentOwners(PrintedSlurOwners.Location first, PrintedSlurOwners.Location last) {}

    // A steep short arc may touch several staff rules. Use the continuous symbol mask
    // only where both ink planes agree. Never interpolate across a missing column.
    static Map<PrintedSlurContours.Bow, AdjacentOwners> adjacentArcs(
            Frame<?> frame, List<ScoreNoteEvent> notes, byte[] gray, byte[] original,
            byte[] labels, int width, int height, long[] budget) {
        if (labels == null || labels.length != gray.length || original == null || gray == original || original.length != gray.length
                || frame.heads().size() < 2 || frame.heads().size() > 128
                || frame.heads().stream().anyMatch(h -> h.staffCount() != 1)) return Map.of();
        var heads = new ArrayList<>(frame.heads());
        heads.sort(Comparator.comparingDouble(PrintedSlurOwners.Location::x));
        var arcs = new LinkedHashMap<PrintedSlurContours.Bow, AdjacentOwners>();
        for (int i = 1; i < heads.size(); i++) {
            var a = heads.get(i - 1);
            var b = heads.get(i);
            var first = notes.get(a.owner());
            var last = notes.get(b.owner());
            if (a.grace() || b.grace() || a.owner() >= b.owner() || first.measureIndex() != last.measureIndex()
                    || first.kind() != ScoreNoteEvent.Kind.PITCHED || last.kind() != ScoreNoteEvent.Kind.PITCHED
                    || first.positionInMeasure() >= last.positionInMeasure() || last.tiedFromPrevious()
                    || Math.abs(first.staffStep() - last.staffStep()) < 3) continue;
            float gap = frame.track().at((a.x() + b.x()) / 2)[1];
            float rise = Math.abs(b.y() - a.y());
            if (gap < 10 || gap > 28 || b.x() - a.x() < 1.9f * gap || b.x() - a.x() > 4.5f * gap
                    || rise < 1.6f * gap || rise > 4.5f * gap
                    || i >= 2 && a.x() - heads.get(i - 2).x() < .75f * gap
                    || i + 1 < heads.size() && heads.get(i + 1).x() - b.x() < .75f * gap) continue;
            int x0 = Math.max(frame.left(), Math.round(a.x() - gap));
            int x1 = Math.min(frame.right(), Math.round(b.x() + gap));
            int y0 = Math.max(frame.top(), Math.round(Math.min(a.y(), b.y()) - 2.5f * gap));
            int y1 = Math.min(frame.bottom(), Math.round(Math.max(a.y(), b.y()) + 2.5f * gap));
            int w = x1 - x0 + 1, h = y1 - y0 + 1;
            if (w < 1 || h < 1 || (long) w * h > budget[0]) break;
            budget[0] -= w * h;
            PrintedSlurContours.Bow found = null;
            for (var c : commonSymbols(gray, original, labels, width, x0, y0, w, h).components()) {
                if (Math.abs(c.left + x0 - a.x()) > .48f * gap || Math.abs(c.right + x0 - b.x()) > .48f * gap
                        || c.top == 0 || c.bottom == h - 1 || c.bottom - c.top < gap
                        || c.size() > .65f * gap * Math.hypot(c.right - c.left, c.bottom - c.top)) continue;
                var bow = maskedBow(frame, c, x0, y0, w, gap);
                if (bow == null) continue;
                int side = bow.above() ? -1 : 1;
                float left = side * (bow.start().y() - a.y()) / gap;
                float right = side * (bow.end().y() - b.y()) / gap;
                if (Math.min(left, right) < .72f || Math.min(left, right) > 1.65f
                        || Math.max(left, right) > 3.2f) continue;
                if (found != null) {
                    found = null;
                    break;
                }
                found = bow;
            }
            if (found != null) arcs.put(found, new AdjacentOwners(a, b));
        }
        return arcs;
    }


    private static RawNumeralComponents commonSymbols(byte[] gray, byte[] original, byte[] labels,
            int width, int x0, int y0, int w, int h) {
        var mask = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int row = (y + y0) * width + x0;
            for (int x = 0; x < w; x++) {
                int p = row + x;
                if (labels[p] != OmrMeasurePostProcessor.SYMBOL
                        || (gray[p] & 255) >= 185 || (original[p] & 255) >= 205)
                    mask[y * w + x] = -1;
            }
        }
        return RawNumeralComponents.captureWindow(mask, w, h, 0, 0, w - 1, h - 1, 128);
    }

    // Simultaneous heads share an x coordinate. Follow the outside of the
    // beamed chord row instead of giving the tip to whichever head came first.
    static List<PrintedSlurOwners.Binding> chordBows(int page, Frame<?> frame,
            List<? extends PrintedSlurOwners.Location> lane, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, byte[] labels, int width, int height, long[] budget) {
        int size = lane.size();
        if (size < 6 || size > 64 || raw == gray || labels == null || labels.length != gray.length
                || raw == null || raw.length != gray.length) return List.of();
        float gap = frame.track().at(lane.get(0).x())[1];
        if (!(gap >= 9 && gap <= 30)) return List.of();
        var result = new ArrayList<PrintedSlurOwners.Binding>();
        for (int sign : new int[]{-1, 1}) {
            var row = new ArrayList<PrintedSlurOwners.Location>();
            var chords = new BitSet();
            for (var head : lane) {
                var note = notes.get(head.owner());
                if (head.staffCount() != 1) return List.of();
                if (head.grace() || note.stemDirection() != sign || note.beamCount() < 1
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                int i = row.size() - 1;
                if (i < 0 || head.x() - row.get(i).x() > .35f * gap) row.add(head);
                else if (Math.abs(head.y() - row.get(i).y()) >= .75f * gap) {
                    chords.set(i);
                    if (sign * (head.y() - row.get(i).y()) > 0) row.set(i, head);
                }
            }
            if (chords.cardinality() < 3 || row.size() < 4) continue;
            float top = height, bottom = 0;
            for (var head : row) {
                top = Math.min(top, head.y());
                bottom = Math.max(bottom, head.y());
            }
            int x0 = Math.max(frame.left(), Math.round(row.get(0).x() - 1.6f * gap));
            int x1 = Math.min(frame.right(), Math.round(row.get(row.size() - 1).x() + 1.6f * gap));
            int y0 = Math.max(frame.top(), Math.round(top - 3 * gap));
            int y1 = Math.min(frame.bottom(), Math.round(bottom + 3 * gap));
            int w = x1 - x0 + 1, h = y1 - y0 + 1;
            if (w <= 0 || h <= 0 || (long) w * h > Math.min(200_000L, budget[0])) continue;
            budget[0] -= w * h;
            for (var c : commonSymbols(gray, raw, labels, width, x0, y0, w, h).components()) {
                int span = c.right - c.left;
                if (span < 5 * gap || span > 32 * gap || c.top == 0 || c.bottom == h - 1
                        || c.left == 0 || c.right == w - 1 || c.bottom - c.top < .8f * gap
                        || c.size() > span * .55f * gap) continue;
                int first = 0, last = row.size() - 1;
                while (first <= last && row.get(first).x() < c.left + x0 - .4f * gap) first++;
                while (last >= first && row.get(last).x() > c.right + x0 + .4f * gap) last--;
                if (last - first < 3 || last - first > 12 || chords.get(first, last + 1).cardinality() < 3) continue;
                var a = row.get(first);
                var b = row.get(last);
                float overlap = sign == 1 ? 1.2f * gap : .45f * gap;
                if (a.x() - c.left - x0 > overlap || c.right + x0 - b.x() > overlap
                        || notes.get(b.owner()).tiedFromPrevious()
                        || notes.get(a.owner()).staffStep() == notes.get(b.owner()).staffStep()) continue;
                var bow = maskedBow(frame, c, x0, y0, w, gap, Math.round(a.x()), Math.round(b.x()));
                if (bow == null || bow.above() != (sign < 0) || bow.bendInGaps() < .68f) continue;
                boolean clear = true;
                for (int i = first; i <= last; i++) {
                    var head = row.get(i);
                    int col = Math.max(0, Math.min(bow.points().size() - 1, Math.round(head.x()) - bow.start().x()));
                    float distance = sign * (bow.points().get(col).y() - head.y()) / gap;
                    if (distance < .6f || distance > (i == first || i == last ? 2.1f : 8f)
                            || i > first && head.x() - row.get(i - 1).x() < gap) clear = false;
                }
                if (clear) result.add(PrintedSlurOwners.geometryBinding("printed-page-" + page
                        + "-chord-arc-" + a.owner() + "-" + b.owner(), page, bow, a, b, width, height));
            }
        }
        return result;
    }

    private static PrintedSlurContours.Bow maskedBow(Frame<?> frame, RawNumeralComponents.Component c,
            int x0, int y0, int w, float gap) {
        return maskedBow(frame, c, x0, y0, w, gap, x0 + c.left, x0 + c.right);
    }

    private static PrintedSlurContours.Bow maskedBow(Frame<?> frame, RawNumeralComponents.Component c,
            int x0, int y0, int w, float gap, int first, int last) {
        int n = c.right - c.left + 1;
        int[] lo = new int[n], hi = new int[n];
        Arrays.fill(lo, Integer.MAX_VALUE);
        for (int j = 0; j < c.size(); j++) {
            int x = c.pixel(j) % w - c.left, y = c.pixel(j) / w;
            lo[x] = Math.min(lo[x], y);
            hi[x] = Math.max(hi[x], y);
        }
        var bands = new ArrayList<PrintedSlurContours.ForeignRun>(n);
        int cells = 0;
        for (int x = 0; x < n; x++) {
            int thick = hi[x] - lo[x] + 1;
            if (thick < 1 || thick > 1.8f * gap) break;
            cells += thick;
            bands.add(new PrintedSlurContours.ForeignRun(c.left + x0 + x,
                    List.of(new PrintedSlurContours.RawBand(lo[x] + y0, hi[x] + y0))));
        }
        if (bands.size() != n || cells - c.size() > .3f * n) return null;
        int start = Math.max(0, first - (x0 + c.left));
        int end = Math.min(n, last - (x0 + c.left) + 1);
        if (start >= end) return null;
        var bow = PrintedSlurContours.fitPixelCells(bands.subList(start, end), frame.track());
        if (bow == null || bow.bendInGaps() < .42f || bow.rmsInGaps() > .115f) return null;
        return bow;
    }

    // The end of a longer slur may stop at an accidental before the final
    // notehead. Require one complete symbol above or below every attack, and
    // unambiguous horizontal clearance from the preceding attack.
    static Map<PrintedSlurContours.Bow, AdjacentOwners> accidentalArcs(
            Frame<?> frame, List<ScoreNoteEvent> notes, byte[] gray, byte[] original,
            byte[] labels, int width, long[] budget) {
        if (labels == null || labels.length != gray.length || original == null || gray == original
                || original.length != gray.length || frame.heads().size() < 3 || frame.heads().size() > 128
                || frame.heads().stream().anyMatch(h -> h.staffCount() != 1)) return Map.of();
        var heads = new ArrayList<>(frame.heads());
        heads.sort(Comparator.comparingDouble(PrintedSlurOwners.Location::x));
        boolean eligible = false;
        float top = frame.bottom(), bottom = frame.top();
        for (var head : heads) {
            var note = notes.get(head.owner());
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() < 1) continue;
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) eligible = true;
            top = Math.min(top, head.y());
            bottom = Math.max(bottom, head.y());
        }
        if (!eligible) return Map.of();
        float gap = frame.track().at((frame.left() + frame.right()) * .5f)[1];
        if (!(gap >= 10 && gap <= 28)) return Map.of();
        int x0 = Math.max(frame.left(), Math.round(heads.get(0).x() - gap));
        int x1 = Math.min(frame.right(), Math.round(heads.get(heads.size() - 1).x() + gap));
        int y0 = Math.max(frame.top(), Math.round(top - 2.5f * gap));
        int y1 = Math.min(frame.bottom(), Math.round(bottom + 2.5f * gap));
        int w = x1 - x0 + 1, h = y1 - y0 + 1;
        if (w < 1 || h < 1 || (long) w * h > Math.min(650_000, budget[0])) return Map.of();
        budget[0] -= w * h;
        var arcs = new LinkedHashMap<PrintedSlurContours.Bow, AdjacentOwners>();
        for (var c : commonSymbols(gray, original, labels, width, x0, y0, w, h).components()) {
            int span = c.right - c.left;
            if (span < 2.8f * gap || span > 32 * gap || c.bottom - c.top < gap
                    || c.left == 0 || c.right == w - 1 || c.top == 0 || c.bottom == h - 1
                    || c.size() > .55f * span * gap) continue;
            int start = -1, end = -1;
            for (int i = 0; i < heads.size(); i++) {
                var head = heads.get(i);
                if (Math.abs(head.x() - x0 - c.left) <= .4f * gap) {
                    if (start >= 0) {
                        start = -1;
                        break;
                    }
                    start = i;
                }
                float offset = head.x() - x0 - c.right;
                if (offset >= -.35f * gap && offset <= 1.7f * gap
                        && notes.get(head.owner()).writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    if (end >= 0) {
                        end = -1;
                        break;
                    }
                    end = i;
                }
            }
            if (start < 0 || end < start + 2 || end - start > 15
                    || x0 + c.right - heads.get(end - 1).x() < 1.1f * gap
                    || end + 1 < heads.size() && heads.get(end + 1).x() - heads.get(end).x() < .9f * gap)
                continue;
            var first = heads.get(start);
            var last = heads.get(end);
            var a = notes.get(first.owner());
            if (a.staffStep() == notes.get(last.owner()).staffStep()) continue;
            var bow = maskedBow(frame, c, x0, y0, w, gap);
            if (bow == null || bow.rmsInGaps() > .09f || bow.bendInGaps() < .45f) continue;
            // Secondary rails can still be pending at this stage.
            boolean clear = true;
            for (int i = start; i <= end; i++) {
                var head = heads.get(i);
                var note = notes.get(head.owner());
                int col = Math.max(0, Math.min(span, Math.round(head.x()) - bow.start().x()));
                float distance = (bow.points().get(col).y() - head.y()) * (bow.above() ? -1 : 1);
                if (head.owner() != first.owner() + i - start || head.grace()
                        || note.measureIndex() != a.measureIndex() || note.beamCount() < 1
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.tiedFromPrevious()
                        || i > start && head.x() - heads.get(i - 1).x() < gap
                        || distance < .54f * gap || (i == start || i == end) && distance > 2 * gap) {
                    clear = false;
                    break;
                }
            }
            if (clear) arcs.put(bow, new AdjacentOwners(first, last));
        }
        return arcs;
    }


    // A soft edge can merge an otherwise detached bow with a stem, rail or
    // articulation at the normal ink cutoff. Inspect the complete darker
    // component, without erasing staff pixels or joining broken fragments.
    private static List<PrintedSlurContours.Bow> detachedCores(Frame<?> frame, byte[] gray, byte[] original,
            byte[] labels, int width, int height, long[] allowance) {
        if (original == null || original == gray || original.length != gray.length
                || labels == null || frame.heads().size() < 6 || frame.heads().size() > 128)
            return List.of();
        float minX = width, maxX = 0, minY = height, maxY = 0;
        for (var head : frame.heads()) {
            if (head.staffCount() != 1) return List.of();
            minX = Math.min(minX, head.x());
            maxX = Math.max(maxX, head.x());
            minY = Math.min(minY, head.y());
            maxY = Math.max(maxY, head.y());
        }
        float gap = frame.track().at((minX + maxX) * .5f)[1];
        if (gap < 10 || gap > 28) return List.of();
        int left = Math.max(frame.left(), Math.round(minX - 2 * gap));
        int right = Math.min(frame.right(), Math.round(maxX + 2 * gap));
        int top = Math.max(frame.top(), Math.round(minY - 4 * gap));
        int bottom = Math.min(frame.bottom(), Math.round(maxY + 4 * gap));
        long area = (long) (right - left + 1) * (bottom - top + 1);
        if (left >= right || top >= bottom || area > 650_000 || area > allowance[0]) return List.of();
        allowance[0] -= area;
        var result = new ArrayList<PrintedSlurContours.Bow>();
        for (var c : RawNumeralComponents.captureLongWindow(
                gray, width, height, left, top, right, bottom, 170).components()) {
            int count = c.right - c.left + 1;
            if (c.left == left || c.right == right || c.top == top || c.bottom == bottom
                    || count < 2.3f * gap || count > 48 * gap || count > 1024
                    || c.bottom - c.top < .6f * gap || c.size() > count * gap * .55f) continue;
            int[] upper = new int[count], lower = new int[count];
            Arrays.fill(upper, height);
            int symbols = 0, supported = 0;
            for (int i = 0; i < c.size(); i++) {
                int pixel = c.pixel(i), x = pixel % width - c.left, y = pixel / width;
                if (labels[pixel] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                if ((original[pixel] & 255) < 205) supported++;
                upper[x] = Math.min(upper[x], y);
                lower[x] = Math.max(lower[x], y);
            }
            if (symbols < .9f * c.size() || supported < .95f * c.size()) continue;
            var bands = new ArrayList<PrintedSlurContours.ForeignRun>(count);
            int pixels = 0;
            for (int i = 0; i < count; i++) {
                int thick = lower[i] - upper[i] + 1;
                if (thick < 1 || thick > .8f * gap) break;
                pixels += thick;
                bands.add(new PrintedSlurContours.ForeignRun(c.left + i,
                        List.of(new PrintedSlurContours.RawBand(upper[i], lower[i]))));
            }
            if (bands.size() != count || pixels - c.size() > count * .08f) continue;
            var bow = PrintedSlurContours.fitPixelCells(bands, frame.track());
            if (bow == null || bow.bendInGaps() < .48f || bow.rmsInGaps() > .09f) continue;
            if (result.size() == 64) return List.of();
            result.add(bow);
        }
        return result;
    }


    private static final int MAX_FRAMES = 512;
    private static final long MAX_SCAN_PIXELS = 128L * 1024 * 1024;

    record Frame<T extends PrintedSlurOwners.Location>(
            int left, int top, int right, int bottom, StaffPitchTrack track, List<T> heads) {
        Frame {
            Objects.requireNonNull(track);
            heads = List.copyOf(heads);
            if (left < 0 || top < 0 || right <= left || bottom <= top || !track.verified())
                throw new IllegalArgumentException(
                        "Printed arc needs a verified bounded staff frame");
        }
    }

    record Declined(
            String id,
            Frame<? extends PrintedSlurOwners.Location> frame,
            PrintedSlurContours.Bow bow,
            PrintedSlurOwners.Status status) {}

    record Result(
            ScoreSlurSource source,
            Map<PrintedSlurOwners.Status, Integer> statuses,
            boolean limitReached,
            List<Declined> declined,
            List<ScoreExpressiveEvent> pageEdges) {
        Result(
                ScoreSlurSource source,
                Map<PrintedSlurOwners.Status, Integer> statuses,
                boolean limitReached) {
            this(source, statuses, limitReached, List.of());
        }

        Result(ScoreSlurSource source, Map<PrintedSlurOwners.Status, Integer> statuses,
                boolean limitReached, List<Declined> declined) {
            this(source, statuses, limitReached, declined, List.of());
        }
        Result {
            Objects.requireNonNull(source);
            statuses = Map.copyOf(statuses);
            declined = List.copyOf(declined);
            pageEdges = List.copyOf(pageEdges);
        }
    }

    private PrintedSlurPageCapture() {}

    /** A steep straight body can pick up a small bend from adjacent ledger or head ink. */
    private static boolean straightSlideBody(PrintedSlurContours.Bow bow, float gap) {
        var start = bow.start();
        var end = bow.end();
        int width = end.x() - start.x();
        if (width < gap * 2.7f || Math.abs(end.y() - start.y()) < gap * 1.3f) return false;
        double xSum = 0, ySum = 0, xxSum = 0, xySum = 0;
        int count = 0;
        for (var point : bow.points()) {
            int x = point.x() - start.x();
            if (x < width * .2f || x > width * .8f) continue;
            float y = point.y() - start.y();
            xSum += x;
            ySum += y;
            xxSum += (double) x * x;
            xySum += x * y;
            count++;
        }
        double variance = count * xxSum - xSum * xSum;
        if (variance <= 0) return false;
        double slope = (count * xySum - xSum * ySum) / variance;
        if (Math.abs(slope) < .35) return false;
        double intercept = (ySum - slope * xSum) / count;
        float tolerance = Math.max(1f, gap * .075f);
        int linear = 0;
        for (var point : bow.points()) {
            double y = start.y() + intercept + slope * (point.x() - start.x());
            if (Math.abs(point.y() - y) <= tolerance) linear++;
        }
        return linear >= (width + 1) * .8f;
    }

    static Result capture(
            int physicalPage,
            int noteCount,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            Set<PrintedSlurOwners.Tie> retainedTies) {
        return captureInternal(
                physicalPage,
                noteCount,
                gray,
                labels,
                width,
                height,
                frames,
                retainedTies,
                false,
                null, List.of(), null);
    }

    static Result captureGeometry(
            int physicalPage,
            int noteCount,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames) {
        return captureInternal(
                physicalPage, noteCount, gray, labels, width, height, frames, Set.of(), true, null, List.of(), null);
    }

    static Result capture(
            int physicalPage,
            int noteCount,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            Set<PrintedSlurOwners.Tie> retainedTies,
            List<ScoreNoteEvent> sourceNotes) {
        return captureInternal(
                physicalPage,
                noteCount,
                gray,
                labels,
                width,
                height,
                frames,
                retainedTies,
                false,
                sourceNotes, List.of(), null);
    }

    static Result captureGeometry(
            int physicalPage,
            int noteCount,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            List<ScoreNoteEvent> sourceNotes) {
        return captureInternal(
                physicalPage,
                noteCount,
                gray,
                labels,
                width,
                height,
                frames,
                Set.of(),
                true,
                sourceNotes, List.of(), null);
    }

    static Result capture(
            int page, int count, byte[] gray, byte[] labels, int width, int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            Set<PrintedSlurOwners.Tie> ties, List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures) {
        return captureInternal(page, count, gray, labels, width, height, frames,
                ties, false, notes, measures, null);
    }

    static Result captureGeometry(
            int page, int count, byte[] gray, byte[] labels, int width, int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures) {
        return captureGeometry(page, count, gray, labels, width, height, frames, notes, measures, null);
    }

    static Result captureGeometry(
            int page, int count, byte[] gray, byte[] labels, int width, int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures, byte[] originalInk) {
        return captureInternal(page, count, gray, labels, width, height, frames,
                Set.of(), true, notes, measures, originalInk);
    }
    static Result capture(
            int page, int count, byte[] gray, byte[] labels, int width, int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            Set<PrintedSlurOwners.Tie> ties, List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures, byte[] originalInk) {
        return captureInternal(page, count, gray, labels, width, height, frames,
                ties, false, notes, measures, originalInk);
    }

    private static PrintedSlurOwners.Binding detachedUpstemStart(
            String id, int page, PrintedSlurContours.Bow bow,
            Frame<? extends PrintedSlurOwners.Location> frame,
            byte[] gray, int width, int height, List<ScoreNoteEvent> notes) {
        var missing = new PrintedSlurOwners.Binding(
                PrintedSlurOwners.Status.NO_START_OWNER, Optional.empty());
        var start = bow.start();
        var end = bow.end();
        float gap = frame.track().at(start.x())[1];
        float span = end.x() - start.x();
        boolean compact = span >= gap * 2.2f && span < gap * 5f
                && bow.bendInGaps() <= 1f && bow.rmsInGaps() <= .05f
                && bow.points().size() >= span * .93f;
        if (!bow.above() || bow.asymmetric() || gap < 8 || gap > 32
                || bow.bendInGaps() < .6f || bow.bendInGaps() > 3
                || bow.rmsInGaps() > .09f || (!compact && span < gap * 5) || span > gap * 20)
            return missing;
        var heads = frame.heads();
        var tail = PrintedSlurOwners.rawCapEvidence(
                end, true, false, heads, gray, width, height, frame.track()).owner().orElse(null);
        if (tail == null || tail.grace() || notes.get(tail.owner()).stemDirection() != -1
                || Math.abs(tail.x() - end.x()) > gap * .5f
                || tail.y() - end.y() < gap * .6f || tail.y() - end.y() > gap * 2
                || !PrintedSlurOwners.headBody(gray, width, height, tail, gap))
            return missing;
        var last = notes.get(tail.owner());
        PrintedSlurOwners.Location opening = null;
        for (var head : heads) {
            float dx = start.x() - head.x(), dy = head.y() - start.y();
            if (head.grace() || dx < gap * .8f || dx > gap * 1.5f || dy < gap * 2.7f
                    || dy > gap * 4.5f || head.y() - tail.y() < gap * (compact ? .35f : 1.35f)
                    || head.staffIndex() != tail.staffIndex() || head.staffCount() != tail.staffCount())
                continue;
            var first = notes.get(head.owner());
            if (first.measureIndex() != last.measureIndex() || first.stemDirection() != 1
                    || first.staffStep() + (compact ? 1 : 3) > last.staffStep()
                    || !PrintedSlurOwners.headBody(gray, width, height, head, gap))
                continue;
            var stem = PairedTremoloInk.stem(gray, width, height, head.x(), head.y(), gap, 1, 130);
            if (stem == null || start.x() - stem.x() < gap * .27f
                    || start.x() - stem.x() > gap * .85f
                    || Math.abs(start.y() - stem.endY()) > gap * .88f)
                continue;
            if (compact && (!PrintedSlurOwners.hasSharedUpperChordShaft(head, heads, gray, width, height, gap)
                    || !PrintedSlurOwners.hasSharedUpperChordShaft(tail, heads, gray, width, height, gap)))
                continue;
            if (opening != null) return missing;
            opening = head;
        }
        if (opening == null || PrintedSlurOwners.followsParallelBeam(bow, gray, width, height, gap))
            return missing;
        return PrintedSlurOwners.geometryBinding(id, page, bow, opening, tail, width, height);
    }



    private static PrintedSlurOwners.Binding fitBelowOpposedChordPair(
            PrintedSlurOwners.Binding previous, String id, int page, PrintedSlurContours.Bow bow,
            Collection<DetachedLedgerSlurComponents.Owners> upperArcs,
            Frame<? extends PrintedSlurOwners.Location> frame, List<ScoreNoteEvent> notes,
            byte[] gray, int width, int height) {
        var span = previous.span().orElseThrow();
        for (var upper : upperArcs) {
            if (!upper.opposingShafts() || span.end().noteIndex() != upper.second().owner()) continue;
            float gap = frame.track().at(upper.first().x())[1];
            var start = lowerChordHead(upper.first(), bow.start(), frame.heads(), notes, gray, width, height, gap);
            var end = lowerChordHead(upper.second(), bow.end(), frame.heads(), notes, gray, width, height, gap);
            if (start != null && end != null && span.start().noteIndex() == start.owner())
                return PrintedSlurOwners.geometryBinding(id, page, bow, start, end, width, height);
        }
        return previous;
    }

    private static PrintedSlurOwners.Location lowerChordHead(PrintedSlurOwners.Location upper,
            PrintedSlurContours.Point cap, List<? extends PrintedSlurOwners.Location> heads,
            List<ScoreNoteEvent> notes, byte[] gray, int width, int height, float gap) {
        PrintedSlurOwners.Location result = null;
        var high = notes.get(upper.owner());
        for (var head : heads) {
            if (head.grace() || Math.abs(head.x() - upper.x()) > gap * .18f
                    || head.y() - upper.y() < gap * 2 || head.y() - upper.y() > gap * 4.2f
                    || head.staffIndex() != upper.staffIndex() || head.staffCount() != upper.staffCount()
                    || Math.abs(head.x() - cap.x()) > gap * 1.05f
                    || cap.y() - head.y() < gap * .55f || cap.y() - head.y() > gap * 1.55f) continue;
            var low = notes.get(head.owner());
            if (low.measureIndex() != high.measureIndex() || low.stemDirection() != high.stemDirection()
                    || !PrintedSlurOwners.headBody(gray, width, height, head, gap)) continue;
            if (result != null) return null;
            result = head;
        }
        return result;
    }

    private static Result captureInternal(
            int physicalPage,
            int noteCount,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            Set<PrintedSlurOwners.Tie> retainedTies,
            boolean geometryOnly,
            List<ScoreNoteEvent> sourceNotes, List<MeasureRegion> measures, byte[] originalInk) {
        if (physicalPage < 0
                || noteCount < 0
                || noteCount > ScoreSlurSource.MAX_NOTES
                || width <= 0
                || height <= 0
                || gray == null
                || gray.length != (long) width * height
                || labels != null && labels.length != gray.length)
            throw new IllegalArgumentException("Invalid printed page source");
        Objects.requireNonNull(frames);
        Objects.requireNonNull(retainedTies);
        var seen = new HashSet<Integer>();
        long pixels = 0;
        // Validate all ownership before doing any scanning or publishing a partial source.
        for (var frame : frames) {
            if (frame.right() >= width || frame.bottom() >= height)
                throw new IllegalArgumentException("Staff frame lies outside source image");
            pixels =
                    Math.addExact(
                            pixels,
                            (long) (frame.right() - frame.left() + 1)
                                    * (frame.bottom() - frame.top() + 1));
            for (var head : frame.heads()) {
                if (!geometryOnly && !(head instanceof PrintedSlurOwners.Head))
                    throw new IllegalArgumentException(
                            "Musical classification requires explicit timed heads");
                if (head.owner() >= noteCount
                        || head.x() >= width
                        || head.y() >= height
                        || !seen.add(head.owner()))
                    throw new IllegalArgumentException(
                            "Printed head lacks unique page-local ownership");
            }
        }
        for (var tie : retainedTies)
            if (tie.startOwner() >= noteCount || tie.endOwner() >= noteCount)
                throw new IllegalArgumentException("Retained tie lies outside source page");
        if (frames.size() > MAX_FRAMES || pixels > MAX_SCAN_PIXELS)
            return new Result(ScoreSlurSource.empty(noteCount), Map.of(), true);

        if (sourceNotes != null && sourceNotes.size() != noteCount)
            throw new IllegalArgumentException("Beam ownership source count disagrees");
        var beam =
                sourceNotes == null ? null : new ObservedStemBeam(sourceNotes, gray, width, height);
        var marks =
                sourceNotes == null
                        ? null
                        : new PrintedCurveMarkRoles(sourceNotes, gray, width, height);
        var joints =
                sourceNotes == null
                        ? null
                        : new PrintedCurveJointRoles(sourceNotes, gray, width, height);
        var spans = new ArrayList<ScoreSlurPages.Span>();
        var candidates = new ArrayList<ScoreSlurPages.Span>();
        var statuses =
                new EnumMap<PrintedSlurOwners.Status, Integer>(PrintedSlurOwners.Status.class);
        int ordinal = 0;
        int coreOrdinal = 0;
        int literalOrdinal = 0;
        int markOrdinal = 0;
        int shortRailOrdinal = 0;
        int jointOrdinal = 0;
        int asymmetricOrdinal = 0;
        var pieces = new ArrayList<PrintedSystemSlurJoins.Observed>();
        var declined = new ArrayList<Declined>();
        boolean retainDeclined = sourceNotes != null;
        boolean admitJoins = sourceNotes != null;
        long[] localWindowPixels = {2_000_000};
        long[] corePixels = {4_000_000}, adjacentPixels = {1_000_000};
        long[] accidentalArcPixels = {3_000_000};
        long[] railAndTipPixels = {600_000};
        long[] accidentalSlurPixels = {800_000};
        long[] junctionSlurPixels = {250_000};
        for (var frame : frames) {
            var tieInk = new HashMap<PrintedSlurOwners.Tie, Optional<DenseTieArcProof.LongBowProfile>>();
            Map<Integer, PrintedSlurOwners.Location> retainedHeads = new HashMap<>();
            if (!retainedTies.isEmpty() && originalInk != null && originalInk.length == gray.length
                    && labels != null)
                for (var head : frame.heads()) retainedHeads.put(head.owner(), head);
            var hints =
                    PrintedSlurOwners.headEvidence(
                            frame.heads(), gray, width, height, frame.track());
            if (marks != null) hints = marks.wrap(hints, frame.heads(), frame.track());
            if (joints != null) hints = joints.wrap(hints, frame.heads(), frame.track());
            var raw =
                    PrintedSlurContours.find(
                            gray,
                            labels,
                            width,
                            height,
                            frame.left(),
                            frame.top(),
                            frame.right(),
                            frame.bottom(),
                            frame.track(),
                            null,
                            hints);
            if (raw.requiredLimitReached())
                return new Result(ScoreSlurSource.empty(noteCount), statuses, true);
            var frameBows = new ArrayList<>(raw.bows());
            if (sourceNotes != null && labels != null && !raw.optionalLimitReached())
                frameBows.addAll(locallyReframedRuleSlurs(
                        gray, labels, width, height, frame, sourceNotes, frameBows, localWindowPixels));
            if (sourceNotes != null)
                frameBows.addAll(octaveSlursInLocalWindows(
                        gray, labels, width, height, frame, sourceNotes, hints, raw.bows(),
                        raw.optionalLimitReached() ? null : localWindowPixels));
            if (labels != null && sourceNotes != null && !raw.optionalLimitReached())
                frameBows.addAll(terminalLedgerSlurs(
                        gray, labels, width, height, frame, sourceNotes, hints, frameBows,
                        localWindowPixels));
            if (sourceNotes != null && !raw.optionalLimitReached())
                frameBows.addAll(DetachedLedgerSlurComponents.capture(
                        gray, width, height, frame, sourceNotes, frameBows, localWindowPixels));
            var below = sourceNotes != null && !raw.optionalLimitReached()
                    ? DetachedLedgerSlurComponents.belowStaff(
                            gray, labels, width, height, frame, sourceNotes, measures, frameBows, localWindowPixels)
                    : Map.<PrintedSlurContours.Bow, DetachedLedgerSlurComponents.Owners>of();
            frameBows.addAll(below.keySet());
            var above = sourceNotes != null && !raw.optionalLimitReached()
                    ? DetachedLedgerSlurComponents.aboveStaff(
                            gray, width, height, frame, sourceNotes, frameBows, localWindowPixels,
                            railAndTipPixels, accidentalSlurPixels, junctionSlurPixels)
                    : Map.<PrintedSlurContours.Bow, DetachedLedgerSlurComponents.Owners>of();
            frameBows.addAll(above.keySet());
            var complete = sourceNotes != null
                    ? PrintedLiteralOctaveSlurs.capture(
                            gray, labels, width, height, frame, sourceNotes, hints, frameBows)
                    : List.<PrintedSlurContours.Bow>of();
            frameBows.addAll(complete);
            int ordinaryCount = frameBows.size();
            if (sourceNotes != null && !raw.optionalLimitReached())
                frameBows.addAll(detachedCores(frame, gray, originalInk, labels, width, height, corePixels));
            var adjacent = sourceNotes != null && !raw.optionalLimitReached()
                    ? adjacentArcs(frame, sourceNotes, gray, originalInk, labels, width, height, adjacentPixels)
                    : Map.<PrintedSlurContours.Bow, AdjacentOwners>of();
            frameBows.addAll(adjacent.keySet());
            var accidental = sourceNotes != null && !raw.optionalLimitReached()
                    ? accidentalArcs(frame, sourceNotes, gray, originalInk, labels, width, accidentalArcPixels)
                    : Map.<PrintedSlurContours.Bow, AdjacentOwners>of();
            frameBows.addAll(accidental.keySet());
            for (int arcIndex = 0; arcIndex < frameBows.size(); arcIndex++) {
                var bow = frameBows.get(arcIndex);
                boolean detached = arcIndex >= ordinaryCount;
                if (PrintedSlurContours.isStaffRailFragment(bow, gray, width, height, frame.track()))
                    continue;
                boolean literal = complete.contains(bow);
                String id =
                        detached ? "printed-page-" + physicalPage + "-core-arc-" + coreOrdinal++
                                : literal
                                ? "printed-page-" + physicalPage + "-literal-octave-arc-" + literalOrdinal++
                                : raw.jointBows().contains(bow)
                                ? "printed-page-" + physicalPage + "-joint-arc-" + jointOrdinal++
                                : raw.shortRailBows().contains(bow)
                                        ? "printed-page-"
                                                + physicalPage
                                                + "-short-rail-arc-"
                                                + shortRailOrdinal++
                                        : marks != null && marks.ownsRivalCurve(bow)
                                                ? "printed-page-"
                                                        + physicalPage
                                                        + "-mark-arc-"
                                                        + markOrdinal++
                                                : bow.asymmetric()
                                                        ? "printed-page-"
                                                                + physicalPage
                                                                + "-asymmetric-arc-"
                                                                + asymmetricOrdinal++
                                                        : "printed-page-"
                                                                + physicalPage
                                                                + "-arc-"
                                                                + ordinal++;
                if (bow.bendInGaps() <= .55f && raw.bows().contains(bow)
                        && straightSlideBody(bow, frame.track().at(bow.start().x())[1]))
                    continue;
                var bound = literal
                        ? PrintedSlurOwners.literalOctaveBinding(
                                id, physicalPage, bow, frame.heads(), gray, width, height, frame.track())
                        : PrintedSlurOwners.bind(
                                id,
                                physicalPage,
                                bow,
                                frame.heads(),
                                gray,
                                width,
                                height,
                                frame.track());
                var endpoints = adjacent.get(bow);
                if (endpoints == null) endpoints = accidental.get(bow);
                if (detached && endpoints != null)
                    bound = PrintedSlurOwners.geometryBinding(id, physicalPage, bow,
                            endpoints.first(), endpoints.last(), width, height);
                if (detached) {
                    var candidate = bound.span().orElse(null);
                    if (candidate == null) continue;
                    var a = sourceNotes.get(candidate.start().noteIndex());
                    var b = sourceNotes.get(candidate.end().noteIndex());
                    if (a.measureIndex() != b.measureIndex() || a.staffStep() == b.staffStep()
                            || b.tiedFromPrevious() || a.positionInMeasure() >= b.positionInMeasure()
                            || java.util.stream.Stream.concat(spans.stream(), candidates.stream()).anyMatch(
                                    other -> other.start().equals(candidate.start()) || other.end().equals(candidate.end())))
                        continue;
                }
                // The first tip can open to the right of a printed upstem. Bind it to the shaft
                // before treating the arc as unowned, while keeping the end's own head proof.
                if (sourceNotes != null && bound.status() == PrintedSlurOwners.Status.NO_START_OWNER) {
                    var shaft = detachedUpstemStart(id, physicalPage, bow, frame,
                            gray, width, height, sourceNotes);
                    if (shaft.span().isPresent()) bound = shaft;
                }
                var provedOwners = bow.above() ? above.get(bow) : below.get(bow);
                if (provedOwners != null && bound.span().isEmpty())
                    bound = PrintedSlurOwners.geometryBinding(
                            id, physicalPage, bow, provedOwners.first(), provedOwners.second(), width, height);
                if (sourceNotes != null && bound.status() == PrintedSlurOwners.Status.NO_END_OWNER) {
                    var continuation = longLowerPhraseEnd(id, physicalPage, bow, frame, gray,
                            width, height, sourceNotes, measures);
                    if (continuation.span().isPresent()) bound = continuation;
                }
                if (sourceNotes != null && bound.status() == PrintedSlurOwners.Status.NO_END_OWNER) {
                    var cell = wideBeamedDyadPixelCells(id, physicalPage, bow, frame,
                            gray, width, height, sourceNotes);
                    if (cell.span().isPresent()) bound = cell;
                }
                if (sourceNotes != null && !bow.above() && !above.isEmpty() && bound.span().isPresent())
                    bound = fitBelowOpposedChordPair(bound, id, physicalPage, bow, above.values(),
                            frame, sourceNotes, gray, width, height);
                if (!retainedHeads.isEmpty() && bound.span().isPresent()
                        && bowIsPartOfRetainedTie(bow, bound.span().orElseThrow(), retainedTies, retainedHeads,
                                tieInk, frame.track(), labels, gray, originalInk, width, height)) continue;
                if (beam != null
                        && bound.span().isPresent()
                        && (beam.ownsLedger(bow, bound.span().orElseThrow(), frame.heads(), frame.track())
                                || beam.ownsRailUnderGrace(
                                        bow, bound.span().orElseThrow(), frame.heads(), frame.track(), originalInk)))
                    continue;
                if (admitJoins && !literal) {
                    if (pieces.size() == 4096) {
                        pieces.clear();
                        admitJoins = false;
                    } else pieces.add(new PrintedSystemSlurJoins.Observed(frame, bow));
                }
                if (geometryOnly) {
                    if (beam != null
                            && bound.span().isPresent()
                            && beam.owns(
                                    bow, bound.span().orElseThrow(), frame.heads(), frame.track()))
                        continue;
                    statuses.merge(bound.status(), 1, Integer::sum);
                    if (retainDeclined
                            && (bound.status() == PrintedSlurOwners.Status.AMBIGUOUS_START
                                    || bound.status() == PrintedSlurOwners.Status.NO_START_OWNER
                                    || bound.status() == PrintedSlurOwners.Status.NO_END_OWNER)) {
                        if (declined.size() == 4096) {
                            declined.clear();
                            retainDeclined = false;
                        } else declined.add(new Declined(id, frame, bow, bound.status()));
                    }
                    bound.span().ifPresent(candidates::add);
                    continue;
                }
                var owned =
                        PrintedSlurOwners.resolveBinding(
                                bound,
                                frame.heads().stream()
                                        .map(h -> (PrintedSlurOwners.Head) h)
                                        .toList(),
                                retainedTies);
                if (beam != null
                        && owned.span().isPresent()
                        && beam.owns(bow, owned.span().orElseThrow(), frame.heads(), frame.track()))
                    continue;
                statuses.merge(owned.status(), 1, Integer::sum);
                if (retainDeclined
                        && (owned.status() == PrintedSlurOwners.Status.AMBIGUOUS_START
                                || owned.status() == PrintedSlurOwners.Status.NO_START_OWNER
                                || owned.status() == PrintedSlurOwners.Status.NO_END_OWNER)) {
                    if (declined.size() == 4096) {
                        declined.clear();
                        retainDeclined = false;
                    } else declined.add(new Declined(id, frame, bow, owned.status()));
                }
                owned.span().ifPresent(spans::add);
                if (owned.status() == PrintedSlurOwners.Status.UNPITCHED_UNRESOLVED
                        || owned.status() == PrintedSlurOwners.Status.SAME_PITCH_UNRESOLVED
                        || owned.status() == PrintedSlurOwners.Status.TIE_PITCH_CONFLICT
                        || owned.status() == PrintedSlurOwners.Status.REVERSED_CLOCK) {
                    bound.span()
                            .filter(
                                    span ->
                                            beam == null
                                                    || !beam.owns(
                                                            bow,
                                                            span,
                                                            frame.heads(),
                                                            frame.track()))
                            .ifPresent(candidates::add);
                }
            }
        }
        var pageEdges = new ArrayList<ScoreExpressiveEvent>();
        if (admitJoins) {
            var joined =
                    PrintedSystemSlurJoins.join(
                            physicalPage, pieces, frames, sourceNotes, gray, width, height,
                            8_000_000L, pageEdges, measures);
            candidates.addAll(joined);
            if (!joined.isEmpty())
                statuses.merge(
                        PrintedSlurOwners.Status.GEOMETRY_OWNED, joined.size(), Integer::sum);
        }
        if (sourceNotes != null) {
            appendRepeatedSharpPhrases(
                    physicalPage, frames, sourceNotes, gray, width, height, spans, candidates, statuses);
            var graceRoles = new CalibratedGraceSlurs(sourceNotes, gray, width, height);
            for (var observed : graceRoles.discover(frames)) {
                var frame = observed.frame();
                var bow = observed.bow();
                String id =
                        "printed-page-"
                                + physicalPage
                                + "-grace-cell-"
                                + observed.graceOwner()
                                + ":"
                                + observed.principalOwner();
                boolean duplicate = false;
                for (var old : spans)
                    if (old.start().noteIndex() == observed.graceOwner()
                            && old.end().noteIndex() == observed.principalOwner()
                            && old.placement()
                                    == (bow.above()
                                            ? ScoreSlurSpan.Placement.ABOVE
                                            : ScoreSlurSpan.Placement.BELOW)) duplicate = true;
                for (var old : candidates)
                    if (old.start().noteIndex() == observed.graceOwner()
                            && old.end().noteIndex() == observed.principalOwner()
                            && old.placement()
                                    == (bow.above()
                                            ? ScoreSlurSpan.Placement.ABOVE
                                            : ScoreSlurSpan.Placement.BELOW)) duplicate = true;
                if (duplicate) continue;
                if (geometryOnly) {
                    var bound =
                            PrintedSlurOwners.bindPixelCells(
                                    id,
                                    physicalPage,
                                    bow,
                                    frame.heads(),
                                    gray,
                                    width,
                                    height,
                                    frame.track());
                    if (beam != null
                            && bound.span().isPresent()
                            && beam.owns(
                                    bow, bound.span().orElseThrow(), frame.heads(), frame.track()))
                        continue;
                    statuses.merge(bound.status(), 1, Integer::sum);
                    bound.span().ifPresent(candidates::add);
                } else {
                    var owned =
                            PrintedSlurOwners.resolvePixelCells(
                                    id,
                                    physicalPage,
                                    bow,
                                    frame.heads().stream()
                                            .map(h -> (PrintedSlurOwners.Head) h)
                                            .toList(),
                                    retainedTies,
                                    gray,
                                    width,
                                    height,
                                    frame.track());
                    if (beam != null
                            && owned.span().isPresent()
                            && beam.owns(
                                    bow, owned.span().orElseThrow(), frame.heads(), frame.track()))
                        continue;
                    statuses.merge(owned.status(), 1, Integer::sum);
                    owned.span().ifPresent(spans::add);
                    if (owned.status() == PrintedSlurOwners.Status.UNPITCHED_UNRESOLVED
                            || owned.status() == PrintedSlurOwners.Status.SAME_PITCH_UNRESOLVED
                            || owned.status() == PrintedSlurOwners.Status.TIE_PITCH_CONFLICT
                            || owned.status() == PrintedSlurOwners.Status.REVERSED_CLOCK)
                        PrintedSlurOwners.bindPixelCells(
                                        id,
                                        physicalPage,
                                        bow,
                                        frame.heads(),
                                        gray,
                                        width,
                                        height,
                                        frame.track())
                                .span()
                                .ifPresent(candidates::add);
                }
            }
        }
        if (sourceNotes != null)
            addCompactStemBows(physicalPage, frames, sourceNotes, gray, width, height,
                    retainedTies, geometryOnly, spans, candidates);
        return new Result(
                ScoreSlurSource.capture(
                        spans,
                        candidates,
                        List.of(new ScoreSlurPages.Page(physicalPage, noteCount))),
                statuses,
                false,
                declined, pageEdges);
    }

    /** Recover complete bows whose middle head carries a repeated printed sharp. */
    private static void appendRepeatedSharpPhrases(
            int page, List<? extends Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] gray, int width, int height, List<ScoreSlurPages.Span> spans,
            List<ScoreSlurPages.Span> candidates, Map<PrintedSlurOwners.Status, Integer> statuses) {
        for (var frame : frames) {
            var ordered = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            for (int i = 1; i + 1 < ordered.size(); i++) {
                var first = ordered.get(i - 1);
                var middle = ordered.get(i);
                var last = ordered.get(i + 1);
                if (first.grace() || middle.grace() || last.grace()
                        || first.owner() + 1 != middle.owner() || middle.owner() + 1 != last.owner()
                        || first.staffIndex() != middle.staffIndex() || middle.staffIndex() != last.staffIndex()
                        || first.staffCount() != middle.staffCount() || middle.staffCount() != last.staffCount())
                    continue;
                var a = notes.get(first.owner());
                var b = notes.get(middle.owner());
                var c = notes.get(last.owner());
                if (a.measureIndex() != b.measureIndex() || b.measureIndex() != c.measureIndex()
                        || a.beamCount() == 0 || b.beamCount() == 0 || c.beamCount() == 0
                        || a.stemDirection() != -1 || b.stemDirection() != -1 || c.stemDirection() != -1)
                    continue;
                if (!repeatedSharp(a, b, c) && !repeatedSharp(b, c, a)) continue;
                if (spans.stream().anyMatch(s -> ownsPhrase(s, first, last))
                        || candidates.stream().anyMatch(s -> ownsPhrase(s, first, last))) continue;
                float gap = frame.track().at(middle.x())[1];
                if (!PrintedSlurOwners.headBody(gray, width, height, middle, gap)) continue;
                var bow = DetachedPrintedBow.above(gray, width, height, frame.track(),
                        first.x(), first.y(), last.x(), last.y(), gap);
                if (bow == null) continue;
                var binding = PrintedSlurOwners.bindPixelCells(
                        "printed-page-" + page + "-repeated-sharp-phrase-" + first.owner(),
                        page, bow, frame.heads(), gray, width, height, frame.track());
                if (binding.span().isEmpty()) continue;
                var span = binding.span().orElseThrow();
                if (!ownsPhrase(span, first, last)) continue;
                candidates.add(span);
                statuses.merge(binding.status(), 1, Integer::sum);
            }
        }
    }

    private static boolean repeatedSharp(ScoreNoteEvent first, ScoreNoteEvent second, ScoreNoteEvent neighbor) {
        return first.kind() == ScoreNoteEvent.Kind.PITCHED && second.kind() == ScoreNoteEvent.Kind.PITCHED
                && neighbor.kind() == ScoreNoteEvent.Kind.PITCHED
                && first.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && second.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && !second.tiedFromPrevious()
                && first.diatonicPitchIdentity() == second.diatonicPitchIdentity()
                && neighbor.diatonicPitchIdentity() != second.diatonicPitchIdentity();
    }

    private static boolean ownsPhrase(ScoreSlurPages.Span span, PrintedSlurOwners.Location start,
            PrintedSlurOwners.Location end) {
        return span.placement() == ScoreSlurSpan.Placement.ABOVE
                && span.start().noteIndex() == start.owner() && span.end().noteIndex() == end.owner();
    }

    /** Recover isolated octave slurs hidden by connected ink in the whole-frame scan. */
    /**
     * Retest short, detached arcs above the noteheads proved locally beyond the sampled
     * staff domain. Excluding the lower ledger band prevents it from branching the curve.
     */
    private static List<PrintedSlurContours.Bow> terminalLedgerSlurs(
            byte[] gray, byte[] labels, int width, int height,
            Frame<? extends PrintedSlurOwners.Location> frame, List<ScoreNoteEvent> notes,
            PrintedSlurContours.HeadEvidence hints, List<PrintedSlurContours.Bow> retained,
            long[] pagePixels) {
        if (frame.heads().size() > 512) return List.of();
        var heads = frame.heads().stream()
                .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
        var rescued = new ArrayList<PrintedSlurContours.Bow>();
        for (int i = 1; i < heads.size(); i++) {
            var a = heads.get(i - 1);
            var b = heads.get(i);
            if (frame.track().verifiedAt(a.x()) || frame.track().verifiedAt(b.x())) continue;
            var leftNote = notes.get(a.owner());
            var rightNote = notes.get(b.owner());
            if (a.grace() || b.grace() || leftNote.measureIndex() != rightNote.measureIndex()
                    || leftNote.staffStep() < 13 || rightNote.staffStep() < 13
                    || leftNote.stemDirection() != -1 || rightNote.stemDirection() != -1) continue;
            float gap = frame.track().at((a.x() + b.x()) * .5f)[1];
            if (b.x() - a.x() < gap * 1.7f || b.x() - a.x() > gap * 3.35f
                    || Math.abs(a.y() - b.y()) > gap * 1.1f
                    || retained.stream().anyMatch(bow -> bow.above()
                            && Math.abs(bow.start().x() - a.x()) <= gap * .65f
                            && Math.abs(bow.end().x() - b.x()) <= gap * .65f)) continue;
            int left = Math.max(frame.left(), Math.round(a.x() - gap * .45f));
            int right = Math.min(frame.right(), Math.round(b.x() + gap * .38f));
            int top = Math.max(frame.top(), Math.round(Math.min(a.y(), b.y()) - gap * 1.85f));
            int bottom = Math.min(frame.bottom(), Math.round(Math.max(a.y(), b.y()) - gap * .75f));
            if (left >= right || top >= bottom
                    || !inkAboveMidpoint(gray, width, a, b, gap, top, bottom)) continue;
            pagePixels[0] -= (long) (right - left + 1) * (bottom - top + 1);
            if (pagePixels[0] < 0) return List.copyOf(rescued);
            var local = PrintedSlurContours.find(
                    gray, labels, width, height, left, top, right, bottom, frame.track(), null, hints);
            if (local.limitReached() || local.bows().size() != 1) continue;
            var bow = local.bows().get(0);
            if (!bow.above() || bow.asymmetric() || bow.rmsInGaps() > .065f
                    || bow.bendInGaps() < .3f || local.shortRailBows().contains(bow)
                    || local.jointBows().contains(bow) || bow.start().x() <= left + 1
                    || bow.end().x() >= right - 1
                    || Math.abs(bow.start().x() - a.x()) > gap * .45f
                    || Math.abs(bow.end().x() - b.x()) > gap * .45f
                    || bow.points().size() != bow.end().x() - bow.start().x() + 1
                    || bow.points().stream().anyMatch(point -> point.y() <= top + 1
                            || point.y() >= bottom - 1
                            || (gray[Math.round(point.y()) * width + point.x()] & 255) > 205))
                continue;
            var binding = PrintedSlurOwners.bind(
                    "terminal-ledger-slur", 0, bow, frame.heads(), gray, width, height, frame.track());
            if (binding.span().isPresent()
                    && binding.span().orElseThrow().start().noteIndex() == a.owner()
                    && binding.span().orElseThrow().end().noteIndex() == b.owner())
                rescued.add(bow);
        }
        return rescued;
    }

    private static List<PrintedSlurContours.Bow> octaveSlursInLocalWindows(
            byte[] gray, byte[] labels, int width, int height,
            Frame<? extends PrintedSlurOwners.Location> frame, List<ScoreNoteEvent> notes,
            PrintedSlurContours.HeadEvidence hints, List<PrintedSlurContours.Bow> retained,
            long[] pagePixels) {
        if (frame.heads().size() > 512 || pagePixels != null && pagePixels[0] <= 0) return List.of();
        var upperHeads = upperOctaveHeads(frame, notes);
        var rescued = new ArrayList<PrintedSlurContours.Bow>();
        long remainingPixels = 640_000;
        for (int i = 1; i < upperHeads.size(); i++) {
            var a = upperHeads.get(i - 1);
            var b = upperHeads.get(i);
            if (notes.get(a.owner()).measureIndex() != notes.get(b.owner()).measureIndex()) continue;
            float gap = frame.track().at((a.x() + b.x()) * .5f)[1];
            if (b.x() - a.x() < gap * 1.55f || b.x() - a.x() > gap * 3.35f
                    || Math.abs(b.y() - a.y()) > gap * 1.65f
                    || retained.stream().anyMatch(bow -> bow.above()
                            && bow.start().x() <= a.x() + gap * .75f
                            && bow.end().x() >= b.x() - gap * .75f
                            && Math.abs(bow.start().y() - a.y()) <= gap * 2f)) continue;
            int left = Math.max(frame.left(), Math.round(a.x() - gap * 1.6f));
            int right = Math.min(frame.right(), Math.round(b.x() + gap * 1.6f));
            int top = Math.max(frame.top(), Math.round(Math.min(a.y(), b.y()) - gap * 4.15f));
            int bottom = Math.min(frame.bottom(), Math.round(Math.max(a.y(), b.y()) + gap * 1.45f));
            if (left >= right || top >= bottom
                    || !inkAboveMidpoint(gray, width, a, b, gap, top, bottom)) continue;
            long pixels = (long) (right - left + 1) * (bottom - top + 1);
            remainingPixels -= pixels;
            if (remainingPixels < 0) return List.of();
            if (pagePixels != null && (pagePixels[0] -= pixels) < 0) return List.copyOf(rescued);
            var local = PrintedSlurContours.find(
                    gray, labels, width, height, left, top, right, bottom, frame.track(), null, hints);
            if (local.limitReached()) return List.of();
            var candidates = local.bows().stream()
                    .filter(bow -> bow.above() && !bow.asymmetric()
                            && Math.abs(bow.start().x() - a.x()) <= gap * .77f
                            && Math.abs(bow.end().x() - b.x()) <= gap * .77f
                            && a.y() - bow.start().y() >= gap * .32f
                            && a.y() - bow.start().y() <= gap * 1.4f
                            && b.y() - bow.end().y() >= gap * .32f
                            && b.y() - bow.end().y() <= gap * 1.4f)
                    .toList();
            if (candidates.size() != 1) continue;
            var bow = candidates.get(0);
            if (local.shortRailBows().contains(bow) || local.jointBows().contains(bow)) continue;
            var binding = PrintedSlurOwners.bind(
                    "local-octave-slur", 0, bow, frame.heads(), gray, width, height, frame.track());
            if (binding.span().isPresent()
                    && binding.span().orElseThrow().start().noteIndex() == a.owner()
                    && binding.span().orElseThrow().end().noteIndex() == b.owner())
                rescued.add(bow);
        }
        return rescued;
    }

    /** Restore direct cap evidence when the distant staff fit misses a short curved segment. */
    private static List<PrintedSlurContours.Bow> locallyReframedRuleSlurs(
            byte[] gray, byte[] labels, int width, int height,
            Frame<? extends PrintedSlurOwners.Location> frame, List<ScoreNoteEvent> notes,
            List<PrintedSlurContours.Bow> retained, long[] pagePixels) {
        if (frame.heads().size() < 3 || frame.heads().size() > 512) return List.of();
        var heads = frame.heads().stream()
                .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
        var rescued = new ArrayList<PrintedSlurContours.Bow>();
        for (int i = 2; i < heads.size(); i++) {
            var a = heads.get(i - 2);
            var middle = heads.get(i - 1);
            var b = heads.get(i);
            var first = notes.get(a.owner());
            var center = notes.get(middle.owner());
            var last = notes.get(b.owner());
            if (a.grace() || middle.grace() || b.grace() || a.staffCount() != 1
                    || first.measureIndex() != last.measureIndex()
                    || center.measureIndex() != first.measureIndex()
                    || first.staffStep() < 7 || first.staffStep() > 9
                    || first.staffStep() <= center.staffStep()
                    || center.staffStep() <= last.staffStep()
                    || last.staffStep() < 4 || !unbeamedDownstem(first)
                    || !unbeamedDownstem(center) || !unbeamedDownstem(last)) continue;
            float gap = frame.track().at(middle.x())[1];
            if (b.x() - a.x() < gap * 4 || b.x() - a.x() > gap * 10
                    || middle.x() - a.x() < gap * 1.35f || b.x() - middle.x() < gap * 1.35f
                    || b.y() - a.y() < gap * 1.2f
                    || retained.stream().anyMatch(old -> old.above()
                            && Math.abs(old.start().x() - a.x()) <= gap * .6f
                            && Math.abs(old.end().x() - b.x()) <= gap * .6f)) continue;
            int left = Math.max(frame.left(), Math.round(a.x() - gap * .8f));
            int right = Math.min(frame.right(), Math.round(b.x() + gap * .8f));
            int top = Math.max(frame.top(), Math.round(a.y() - gap * 2.8f));
            int bottom = Math.min(frame.bottom(), Math.round(b.y() - gap * .3f));
            if (left >= right || top >= bottom
                    || !inkAboveMidpoint(gray, width, a, b, gap, top, bottom)) continue;
            // Charge the seven independent rule windows and the local contour scan.
            pagePixels[0] -= (long) (right - left + 1) * (bottom - top + 1)
                    + 7L * Math.round(49 * gap * gap);
            if (pagePixels[0] < 0) break;
            var samples = new ArrayList<float[]>();

            for (int j = 0; j <= 6; j++) {
                int x = left + (right - left) * j / 6;
                float[] nominal = frame.track().at(x);
                var local = PrintedDirectionStaff.printedRules(
                        gray, width, height, x, nominal[0], nominal[1]);
                if (local == null || Math.abs(local[0] - nominal[0]) > gap * .68f
                        || Math.abs(local[1] - gap) > gap * .095f) continue;

                samples.add(new float[] {x, local[0], local[1]});
            }
            if (samples.size() < 6) continue;
            var track = StaffPitchTrack.fromVerifiedSamples(samples);
            var hints = PrintedSlurOwners.headEvidence(frame.heads(), gray, width, height, track);
            var local = PrintedSlurContours.findOuterRuleCrossing(
                    gray, labels, width, height, left, top, right, bottom, track, hints);
            if (local.limitReached()) continue;
            PrintedSlurContours.Bow accepted = null;
            for (var bow : local.bows()) {
                if (!bow.above() || bow.rmsInGaps() > .075f || bow.bendInGaps() < .6f
                        || Math.abs(bow.start().x() - a.x()) > gap * .45f
                        || Math.abs(bow.end().x() - b.x()) > gap * .45f
                        || ruleOffset(bow.start(), track) > -gap * .35f
                        || ruleOffset(bow.end(), track) < gap * .25f) continue;
                var binding = PrintedSlurOwners.bind(
                        "local-outer-rule-slur", 0, bow, frame.heads(), gray, width, height, track);
                var span = binding.span().orElse(null);
                if (span == null || span.start().noteIndex() != a.owner()
                        || span.end().noteIndex() != b.owner()) continue;
                if (accepted != null) {
                    accepted = null;
                    break;
                }
                accepted = bow;
            }
            if (accepted != null) rescued.add(accepted);
        }
        return rescued;
    }

    private static boolean unbeamedDownstem(ScoreNoteEvent note) {
        return note.stemDirection() == -1 && note.beamCount() == 0;
    }

    private static float ruleOffset(PrintedSlurContours.Point point, StaffPitchTrack track) {
        float[] frame = track.at(point.x());
        return point.y() - (frame[0] - 4 * frame[1]);
    }

    /** A detached fragment of the same physically proved held tie cannot decorate nearby heads. */
    private static boolean bowIsPartOfRetainedTie(PrintedSlurContours.Bow bow,
            ScoreSlurPages.Span candidate, Set<PrintedSlurOwners.Tie> ties,
            Map<Integer, PrintedSlurOwners.Location> heads,
            Map<PrintedSlurOwners.Tie, Optional<DenseTieArcProof.LongBowProfile>> cache,
            StaffPitchTrack track, byte[] labels, byte[] gray, byte[] original, int width, int height) {
        for (var tie : ties) {
            var a = heads.get(tie.startOwner());
            var b = heads.get(tie.endOwner());
            if (a == null || b == null || a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()
                    || tie.startOwner() == candidate.start().noteIndex()
                            && tie.endOwner() == candidate.end().noteIndex()) continue;
            float gap = track.at(a.x())[1];
            float length = b.x() - a.x();
            if (gap < 9 || gap > 29 || length < 8 * gap || length > 32 * gap
                    || Math.abs(a.y() - b.y()) > gap * .35f
                    || bow.start().x() < a.x() - gap * .5f || bow.end().x() > b.x() + gap * .2f
                    || bow.start().x() - a.x() > gap * 2.55f) continue;
            var proof = cache.computeIfAbsent(tie, t -> Optional.ofNullable(
                    DenseTieArcProof.findLongReturningBow(labels, gray, original, width, height,
                            a.x(), a.y(), b.x(), b.y(), gap))).orElse(null);
            if (proof == null || bow.above() != (proof.bend() < 0)) continue;
            int matched = 0;
            for (var point : bow.points()) {
                if (point.x() >= proof.left() && point.x() <= proof.right()
                        && Math.abs(point.y() - proof.row(point.x())) <= gap * .20f) matched++;
            }
            if (matched >= bow.points().size() * .80f) return true;
        }
        return false;
    }

    /** One long lower phrase may close just after a divider, before its next held head. */
    private static PrintedSlurOwners.Binding longLowerPhraseEnd(
            String id, int page, PrintedSlurContours.Bow bow,
            Frame<? extends PrintedSlurOwners.Location> frame, byte[] gray, int width, int height,
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures) {
        var missing = new PrintedSlurOwners.Binding(PrintedSlurOwners.Status.NO_END_OWNER, Optional.empty());
        var from = bow.start();
        var to = bow.end();
        float gap = frame.track().at(to.x())[1];
        float span = to.x() - from.x();
        if (bow.above() || bow.asymmetric() || gap < 8 || gap > 29 || span < 19 * gap
                || bow.bendInGaps() < 1.5f || bow.bendInGaps() > 4f
                || bow.rmsInGaps() > .065f || bow.points().size() < span * .90f) return missing;
        var possible = PrintedSlurOwners.rawCapEvidence(from, false, true,
                frame.heads(), gray, width, height, frame.track()).possibleOwners();
        if (possible.isEmpty() || possible.size() > 2) return missing;
        var start = frame.heads().stream().filter(h -> possible.contains(h.owner()))
                .max(Comparator.comparingDouble(PrintedSlurOwners.Location::y)).orElse(null);
        if (start == null || start.grace() || start.staffCount() != 1) return missing;
        int before = notes.get(start.owner()).measureIndex();
        if (before < 0 || before + 1 >= measures.size()) return missing;
        var current = measures.get(before);
        var next = measures.get(before + 1);
        float previousEdge = current.right() * width, edge = next.left() * width;
        if (edge < previousEdge || edge - previousEdge > gap * 2
                || Math.abs(current.top() - next.top()) * height > gap * .4f
                || to.x() - edge < gap * .35f || to.x() - edge > gap * 2.35f) return missing;
        var rails = frame.track().at(edge);
        int top = Math.round(rails[0] - 4 * rails[1]), bottom = Math.round(rails[0]);
        if (top < 0 || bottom >= height) return missing;
        boolean divider = false;
        for (int x = Math.max(0, Math.round(previousEdge - .25f * gap));
                x <= Math.min(width - 1, Math.round(edge + .25f * gap)) && !divider; x++)
            divider = OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top, bottom, gap);
        if (!divider) return missing;
        PrintedSlurOwners.Location end = null;
        for (var head : frame.heads()) {
            var note = notes.get(head.owner());
            float dx = head.x() - to.x(), dy = to.y() - head.y();
            if (head.grace() || note.measureIndex() != before + 1 || note.beamCount() != 0
                    || note.unbeamedDurationBeats() < 1f || note.stemDirection() != -1
                    || head.staffIndex() != start.staffIndex() || head.staffCount() != start.staffCount()
                    || dx < gap * .84f || dx > gap * 1.08f || dy < gap * .45f || dy > gap * 1.75f
                    || !PrintedSlurOwners.headBody(gray, width, height, head, gap))
                continue;
            if (end != null) return missing;
            end = head;
        }
        if (end == null || PrintedSlurOwners.followsParallelBeam(bow, gray, width, height, gap)) return missing;
        return PrintedSlurOwners.bindBarlinePhrase(id, page, bow, frame.heads(), gray, width,
                height, frame.track(), start.owner(), end.owner());
    }

    /** A detached bow cap occupies the full ink pixel beyond an adjacent written dyad. */
    private static PrintedSlurOwners.Binding wideBeamedDyadPixelCells(
            String id, int page, PrintedSlurContours.Bow bow,
            Frame<? extends PrintedSlurOwners.Location> frame,
            byte[] gray, int width, int height, List<ScoreNoteEvent> notes) {
        var declined = new PrintedSlurOwners.Binding(
                PrintedSlurOwners.Status.NO_END_OWNER, Optional.empty());
        float gap = frame.track().at(bow.start().x())[1];
        float length = bow.end().x() - bow.start().x();
        if (gap < 8 || gap > 28 || !bow.above() || bow.asymmetric()
                || bow.bendInGaps() < .6f || bow.bendInGaps() > 1.1f || bow.rmsInGaps() > .055f
                || length < gap * 3.3f || length > gap * 4.25f
                || bow.points().size() < length * .90f) return declined;
        var cell = PrintedSlurOwners.bindPixelCells(id, page, bow, frame.heads(),
                gray, width, height, frame.track());
        if (cell.span().isEmpty()) return declined;
        var span = cell.span().orElseThrow();
        var old = notes.get(span.start().noteIndex());
        var next = notes.get(span.end().noteIndex());
        if (old.measureIndex() != next.measureIndex() || old.staffStep() < 12
                || Math.abs(old.staffStep() - next.staffStep()) != 1
                || !wideBeamedDyadEnd(old) || !wideBeamedDyadEnd(next)) return declined;
        PrintedSlurOwners.Location a = null, b = null;
        for (var head : frame.heads()) {
            if (head.owner() == span.start().noteIndex()) a = head;
            if (head.owner() == span.end().noteIndex()) b = head;
        }
        if (a == null || b == null || b.x() - a.x() < gap * 2.5f
                || b.x() - a.x() > gap * 4f
                || !hasWideBeamedDyadBelow(a, frame.heads(), notes, gap)
                || !hasWideBeamedDyadBelow(b, frame.heads(), notes, gap)) return declined;
        var shafts = new PrintedBeamShafts.Budget(60_000);
        var s = PrintedBeamShafts.at(gray, width, height, a.x(), a.y(), gap, shafts);
        var t = PrintedBeamShafts.at(gray, width, height, b.x(), b.y(), gap, shafts);
        return s.size() == 1 && t.size() == 1 && s.get(0).direction() == 1
                        && t.get(0).direction() == 1
                        && SystemQuarterCadence.directHarmonicRail(
                                gray, width, height, s.get(0), t.get(0), gap)
                ? cell : declined;
    }

    private static boolean wideBeamedDyadEnd(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.beamCount() == 2
                && note.stemDirection() == -1 && !note.crossStaffBeam()
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.harmonicSemitones() == 0
                && note.tupletDivisor() == 1 && note.augmentationDots() == 0 && !note.tiedFromPrevious();
    }

    private static boolean hasWideBeamedDyadBelow(
            PrintedSlurOwners.Location upper, List<? extends PrintedSlurOwners.Location> heads,
            List<ScoreNoteEvent> notes, float gap) {
        int members = 0;
        var top = notes.get(upper.owner());
        for (var head : heads) {
            if (head.owner() == upper.owner() || Math.abs(head.x() - upper.x()) > gap * .23f)
                continue;
            var note = notes.get(head.owner());
            if (note.measureIndex() != top.measureIndex() || note.staffIndex() != top.staffIndex()
                    || note.staffCount() != top.staffCount()) continue;
            int steps = top.staffStep() - note.staffStep();
            if (!wideBeamedDyadEnd(note) || steps < 7 || steps > 10 || ++members != 1)
                return false;
        }
        return members == 1;
    }

    static List<PrintedSlurOwners.Location> upperOctaveHeads(
            Frame<? extends PrintedSlurOwners.Location> frame, List<ScoreNoteEvent> notes) {
        if (frame.heads().size() > 512) return List.of();
        var upperHeads = new ArrayList<PrintedSlurOwners.Location>();
        for (var high : frame.heads()) {
            var upper = notes.get(high.owner());
            if (!ordinaryOctaveSlurHead(upper) || high.grace()) continue;
            float gap = frame.track().at(high.x())[1];
            int peers = 0;
            for (var low : frame.heads()) {
                var lower = notes.get(low.owner());
                if (!low.grace() && ordinaryOctaveSlurHead(lower)
                        && lower.measureIndex() == upper.measureIndex()
                        && lower.staffStep() == upper.staffStep() - 7
                        && Math.abs(high.x() - low.x()) <= gap * .18f
                        && low.y() - high.y() >= gap * 3.15f
                        && low.y() - high.y() <= gap * 3.85f) peers++;
            }
            if (peers == 1) upperHeads.add(high);
        }
        upperHeads.sort(Comparator.comparingDouble(PrintedSlurOwners.Location::x));
        return upperHeads;
    }

    private static boolean ordinaryOctaveSlurHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.staffCount() == 1
                && note.stemDirection() == -1 && note.beamCount() == 2 && !note.crossStaffBeam();
    }

    private static boolean inkAboveMidpoint(
            byte[] gray, int width, PrintedSlurOwners.Location a, PrintedSlurOwners.Location b,
            float gap, int top, int bottom) {
        int x = Math.round((a.x() + b.x()) * .5f);
        float middle = (a.y() + b.y()) * .5f;
        int low = Math.max(top, Math.round(middle - gap * 2.8f));
        int high = Math.min(bottom, Math.round(middle - gap * .48f));
        for (int y = low; y <= high; y++)
            if ((gray[y * width + x] & 255) < 154) return true;
        return false;
    }

    private static void addCompactStemBows(
            int page, List<? extends Frame<? extends PrintedSlurOwners.Location>> frames,
            List<ScoreNoteEvent> notes, byte[] gray, int width, int height,
            Set<PrintedSlurOwners.Tie> retainedTies, boolean geometryOnly,
            List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates) {
        var detector = new ObservedStemBeam(notes, gray, width, height);
        var recovered = new ArrayList<ScoreSlurPages.Span>();
        for (var frame : frames) {
            var heads = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            for (int i = 0; i + 1 < heads.size(); i++) {
                var a = heads.get(i);
                var b = heads.get(i + 1);
                float gap = frame.track().at(a.x())[1];
                if (i > 0 && a.x() - heads.get(i - 1).x() < gap * .5f) continue;
                if (i + 2 < heads.size() && heads.get(i + 2).x() - b.x() < gap * .5f) {
                    var lower = heads.get(i + 2);
                    if (!a.grace() || b.grace() || lower.grace() || lower.owner() != b.owner() + 1
                            || b.staffIndex() != lower.staffIndex() || b.staffCount() != lower.staffCount()
                            || lower.y() - b.y() < gap || lower.x() - b.x() > gap * .22f
                            || notes.get(lower.owner()).measureIndex() != notes.get(b.owner()).measureIndex()
                            || notes.get(lower.owner()).stemDirection() != -1
                            || i + 3 < heads.size() && heads.get(i + 3).x() - b.x() < gap * .5f)
                        continue;
                }
                boolean exists = java.util.stream.Stream.concat(spans.stream(), candidates.stream())
                        .anyMatch(s -> s.start().noteIndex() == a.owner()
                                && s.end().noteIndex() == b.owner());
                if (exists) continue;
                var found = detector.compactBowAbove(a, b, frame.track());
                if (detector.refused()) return;
                if (found.isEmpty()) continue;
                var bow = found.get();
                var span = new ScoreSlurPages.Span(
                        "printed-page-" + page + "-stem-bow-" + a.owner() + ":" + b.owner(),
                        new ScoreSlurPages.Anchor(page, a.owner()),
                        new ScoreSlurPages.Anchor(page, b.owner()),
                        ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID,
                        List.of(new ScoreSlurSpan.ArcEvidence(page, bow.start().x() / (float) width,
                                bow.start().y() / height, bow.end().x() / (float) width,
                                bow.end().y() / height)));
                if (geometryOnly) recovered.add(span);
                else {
                    var binding = new PrintedSlurOwners.Binding(
                            PrintedSlurOwners.Status.GEOMETRY_OWNED, Optional.of(span));
                    PrintedSlurOwners.resolveBinding(binding,
                            List.of((PrintedSlurOwners.Head) a, (PrintedSlurOwners.Head) b),
                            retainedTies).span().ifPresent(recovered::add);
                }
            }
        }
        (geometryOnly ? candidates : spans).addAll(recovered);
    }
}
