// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Historic curled triplet figures above two independently engraved monophonic staves. */
final class PairedPrintedTriplets {
    private record Pair(int upper, int lower, int written) {}
    private record Figure(int start, int count) {}
    private record Bounds(int left, int top, int right, int bottom) {}

    private PairedPrintedTriplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] prepared, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length || score.measures().isEmpty()) return score;
        var old = score.notes();
        List<ScoreNoteEvent> changed = null;
        var meter = inherited;
        int next = 0;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= bar)
                meter = score.meterChanges().get(next++);
            if (meter == null || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6
                    || bar == 0 && score.openingPickup() || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            var row = paired(score, bar);
            if (row.size() < 2 || row.size() > 18) continue;
            int total = row.stream().mapToInt(Pair::written).sum();
            int span = meter.numerator() * 6;
            if (total <= span || (total - span) % 3 != 0) continue;
            var region = score.measures().get(bar);
            var gs = new float[2];
            for (int hand = 0; hand < 2; hand++) {
                int index = hand == 0 ? row.get(0).upper() : row.get(0).lower();
                final int staff = hand;
                var selected = staffs.stream().filter(s -> s.count() == 2 && s.index() == staff
                        && (s.top() + s.bottom()) * .5f / height > region.top()
                        && (s.top() + s.bottom()) * .5f / height < region.bottom())
                        .min(Comparator.comparingDouble(s -> Math.abs(s.top() - old.get(index).pageY() * height))).orElse(null);
                if (selected != null) gs[hand] = selected.gap();
            }
            if (gs[0] < 8 || gs[0] > 30 || gs[1] < 8 || gs[1] > 30) continue;
            var figures = new ArrayList<Figure>();
            for (int i = 0; i < row.size(); i++) {
                int count = 0;
                if (i + 1 < row.size() && row.get(i).written() + row.get(i + 1).written() == 9) count = 2;
                else if (i + 2 < row.size() && row.get(i).written() == 3
                        && row.get(i + 1).written() == 3 && row.get(i + 2).written() == 3
                        && literalTriple(score, row, i)) count = 3;
                if (count == 0 || !pairedFigure(row, i, count, old, region, gs, prepared, source, width, height)) continue;
                figures.add(new Figure(i, count));
            }
            if (figures.isEmpty() || total - figures.size() * 3 != span) continue;
            var claimed = new boolean[row.size()];
            boolean consistent = true;
            for (var figure : figures) for (int i = figure.start(); i < figure.start() + figure.count(); i++) {
                if (claimed[i]) consistent = false;
                claimed[i] = true;
            }
            for (int i = 0; i < row.size(); i++) {
                var pair = row.get(i);
                if (!claimed[i] && (old.get(pair.upper()).tupletDivisor() != 1
                        || old.get(pair.lower()).tupletDivisor() != 1)) consistent = false;
            }
            if (!consistent) continue;
            if (changed == null) changed = new ArrayList<>(old);
            for (int i = 0; i < row.size(); i++) if (claimed[i]) {
                var pair = row.get(i);
                changed.set(pair.upper(), old.get(pair.upper()).withTupletRatio(3, 2));
                changed.set(pair.lower(), old.get(pair.lower()).withTupletRatio(3, 2));
            }
        }
        return changed == null ? score : score.withNotes(changed,
                IntStream.range(0, old.size()).boxed().toList()).withClockContextSource(score.clockContextSource());
    }

    private static List<Pair> paired(ScorePageInterpretation score, int bar) {
        if (score.rests().stream().anyMatch(r -> r.measureIndex() == bar)) return List.of();
        var notes = score.notes();
        var upper = new ArrayList<Integer>();
        var lower = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || written(n) == 0) return List.of();
            (n.staffIndex() == 0 ? upper : lower).add(i);
        }
        if (upper.size() != lower.size()) return List.of();
        var order = Comparator.comparingDouble((Integer i) -> notes.get(i).positionInMeasure());
        upper.sort(order); lower.sort(order);
        var pairs = new ArrayList<Pair>();
        float last = -.1f;
        for (int i = 0; i < upper.size(); i++) {
            var a = notes.get(upper.get(i)); var b = notes.get(lower.get(i));
            if (written(a) != written(b) || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .025f
                    || a.positionInMeasure() - last < .045f) return List.of();
            last = a.positionInMeasure();
            pairs.add(new Pair(upper.get(i), lower.get(i), written(a)));
        }
        return pairs;
    }

    private static int written(ScoreNoteEvent n) {
        if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.stemDirection() == 0 || n.crossStaffBeam() || n.augmentationDots() != 0
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                || n.tupletDivisor() != 1 && (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2)) return 0;
        if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) return 6;
        return n.beamCount() == 1 && n.unbeamedDurationBeats() == 0 ? 3 : 0;
    }

    private static boolean literalTriple(ScorePageInterpretation score, List<Pair> pairs, int start) {
        var source = score.beamSource();
        if (source.noteOrigins().size() != score.notes().size()) return false;
        for (int staff = 0; staff < 2; staff++) {
            var anchors = new ArrayList<ScoreBeamSource.Anchor>();
            for (int i = start; i < start + 3; i++) {
                var origin = source.noteOrigins().get(staff == 0 ? pairs.get(i).upper() : pairs.get(i).lower());
                if (origin.isEmpty()) return false;
                anchors.add(origin.get());
            }
            if (source.groups().stream().noneMatch(g -> g.bridges().equals(List.of(1, 1)) && g.hooks().isEmpty()
                    && g.columns().stream().map(ScoreBeamSource.Column::members).toList()
                            .equals(anchors.stream().map(List::of).toList()))) return false;
        }
        return true;
    }

    private static boolean pairedFigure(List<Pair> row, int start, int count, List<ScoreNoteEvent> notes,
            MeasureRegion bar, float[] gaps, byte[] prepared, byte[] source, int width, int height) {
        Bounds upper = null;
        for (int staff = 0; staff < 2; staff++) {
            var a = notes.get(staff == 0 ? row.get(start).upper() : row.get(start).lower());
            var z = notes.get(staff == 0 ? row.get(start + count - 1).upper() : row.get(start + count - 1).lower());
            float gap = gaps[staff], left = x(bar, a, width), right = x(bar, z, width);
            if (right - left < gap * 1.5f || right - left > gap * (count == 2 ? 6 : 9)) return false;
            float mid = count == 2 ? (left + right) * .5f
                    : x(bar, notes.get(staff == 0 ? row.get(start + 1).upper() : row.get(start + 1).lower()), width);
            float head = Math.min(a.pageY(), z.pageY()) * height;
            if (count == 3) head = Math.min(head, notes.get(staff == 0 ? row.get(start + 1).upper()
                    : row.get(start + 1).lower()).pageY() * height);
            var original = numeral(source, width, height, mid, head, gap, count == 2);
            var other = numeral(prepared, width, height, mid, head, gap, count == 2);
            if (original == null || other == null || Math.abs(center(original) - center(other)) > gap * .25f
                    || Math.abs(original.top() - other.top()) > gap * .25f) return false;
            if (upper != null && Math.abs(center(upper) - center(original)) > gap * .45f) return false;
            upper = original;
        }
        return true;
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent n, int width) {
        return (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
    }

    private static float center(Bounds b) { return (b.left() + b.right()) * .5f; }

    private static Bounds numeral(byte[] gray, int width, int height, float mid, float head, float gap, boolean arc) {
        int left = Math.max(0, Math.round(mid - gap * 1.5f));
        int right = Math.min(width - 1, Math.round(mid + gap * 1.5f));
        int top = Math.max(0, Math.round(head - gap * 3.5f));
        int bottom = Math.min(height - 1, Math.round(head - gap * .3f));
        if (right <= left || bottom <= top) return null;
        for (int cutoff : new int[]{165, 185, 145, 128}) {
            Bounds found = null;
            for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, cutoff).components()) {
                int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
                if (w < gap * .55f || w > gap * 1.45f || h < gap * .70f || h > gap * 1.6f
                        || c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                        || Math.abs((c.left + c.right) * .5f - mid) > gap * .75f) continue;
                if (!TripletRhythmDetector.isIsolatedThree(c, width) && !historicalThree(c, width)) continue;
                if (arc && !curvedCap(gray, width, height, gap, c)) continue;
                if (found != null) return null;
                found = new Bounds(c.left, c.top, c.right, c.bottom);
            }
            if (found != null) return found;
        }
        return null;
    }

    // Thick, italic metal-type threes have ball terminals inside the two left
    // pockets. Their bowls retain open rows, unlike a closed eight or six.
    static boolean historicalThree(RawNumeralComponents.Component c, int width) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        if (w < 6 || h < 7 || w < h * .62f || w > h * 1.25f) return false;
        var pixels = new boolean[w * h];
        for (int i = 0; i < c.size(); i++) { int p = c.pixel(i); pixels[(p / width - c.top) * w + p % width - c.left] = true; }
        int upperOpen = 0, lowerOpen = 0, upperPocket = 0, lowerPocket = 0, waist = w;
        int upperRight = 0, lowerRight = 0;
        for (int y = 0; y < h; y++) {
            int first = w, last = -1, pocket = 0, previous = -1;
            for (int x = 0; x < w; x++) if (pixels[y * w + x]) {
                if (previous >= 0) pocket = Math.max(pocket, x - previous - 1);
                previous = x; first = Math.min(first, x); last = x;
            }
            if (last < 0) continue;
            boolean open = first >= w * .37f && last >= w * .65f;
            boolean curled = pocket >= w * .12f && last >= w * .65f;
            float at = y / (float) h;
            if (at >= .14f && at < .44f) { if (open) upperOpen++; if (curled) upperPocket++; upperRight = Math.max(upperRight, last); }
            if (at >= .48f && at < .88f) { if (open) lowerOpen++; if (curled) lowerPocket++; lowerRight = Math.max(lowerRight, last); }
            if (at >= .37f && at < .63f) waist = Math.min(waist, last);
        }
        return upperOpen >= Math.max(1, (int)Math.ceil(h * .07f)) && lowerOpen >= 1
                && upperPocket >= 1 && lowerPocket >= Math.max(2, (int)Math.ceil(h * .13f))
                && upperRight >= w * .80f && lowerRight >= w * .68f && waist >= w * .55f;
    }

    private static boolean curvedCap(byte[] gray, int width, int height, float gap, RawNumeralComponents.Component digit) {
        float mid = (digit.left + digit.right) * .5f;
        int left = Math.max(0, Math.round(mid - gap * 1.7f)), right = Math.min(width - 1, Math.round(mid + gap * 1.7f));
        int top = Math.max(0, Math.round(digit.top - gap * 1.5f)), bottom = digit.top - Math.max(1, Math.round(gap * .05f));
        if (right <= left || bottom <= top || bottom >= height) return false;
        for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, 165).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (w < gap * 1.25f || w > gap * 3.0f || h < gap * .12f || h > gap * .85f
                    || Math.abs((c.left + c.right) * .5f - mid) > gap * .35f) continue;
            int l = Integer.MAX_VALUE, r = Integer.MAX_VALUE, middle = Integer.MAX_VALUE;
            for (int i = 0; i < c.size(); i++) {
                int pix = c.pixel(i), x = pix % width, y = pix / width;
                if (x < c.left + w * .18f) l = Math.min(l, y);
                if (x > c.right - w * .18f) r = Math.min(r, y);
                if (Math.abs(x - mid) < w * .18f) middle = Math.min(middle, y);
            }
            if (l != Integer.MAX_VALUE && r != Integer.MAX_VALUE && middle != Integer.MAX_VALUE
                    && l - middle >= gap * .08f && r - middle >= gap * .08f) return true;
        }
        return false;
    }
}
