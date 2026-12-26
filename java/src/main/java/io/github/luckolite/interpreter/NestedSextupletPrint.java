// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;

/** Original numeral, beam and bracket witnesses for a triplet containing a sextuplet. */
final class NestedSextupletPrint {
    private NestedSextupletPrint() {}

    interface Hooks {
        boolean connected(float endpoint, int nearGlyph, int top, int bottom);
    }

    record Proof(int outerCenter, int innerCenter) {}

    private record Window(int left, int top, int right, int bottom, int endpoint) {
        java.util.List<RawNumeralComponents.Component> capture(byte[] gray, int w, int h, int cutoff) {
            return RawNumeralComponents.captureLongWindow(gray, w, h, left, top, right, bottom, cutoff).components();
        }
    }

    private static Window window(byte[] gray, int w, int h, float[] x, float[] y,
            float rest, float gap, boolean requireRails) {
        if (gray == null || gray.length != (long) w * h || gap < 6 || gap > 40
                || x.length != 6 || y.length != 6 || x[0] - rest < gap || x[0] - rest > 4 * gap) return null;
        int[][] tips = tips(gray, w, h, x, y, gap, 1);
        if (tips == null || (requireRails && !rails(gray, w, h, tips, gap))) return null;
        int left = Math.max(0, Math.round((rest + x[0]) / 2));
        int right = Math.min(w - 1, Math.round(x[5] + gap));
        int top = Math.max(0, Math.round(tips[5][1] - gap * 3.7f));
        int bottom = Math.min(h - 1, Math.round((tips[2][1] + tips[3][1]) / 2f - gap * .1f));
        if (left >= right || top >= bottom) return null;
        return new Window(left, top, right, bottom, tips[5][0]);
    }

    static Proof prove(byte[] gray, int w, int h, float[] x, float[] y, float rest, float gap, Hooks hooks) {
        var window = window(gray, w, h, x, y, rest, gap, true);
        if (window == null) return null;
        float middle = (x[0] + x[5]) / 2, outerMiddle = (rest + x[5]) / 2;
        Proof dark = null;
        for (int cutoff : new int[] {155, 165, 125, 140}) {
            var components = window.capture(gray, w, h, cutoff);
            for (var six : components) {
                if (!digit(six, gap) || Math.abs(middle - center(six)) > gap * .85f || !normalizedSix(six, w)
                        || competingFive(gray, w, six)) continue;
                for (var three : components) {
                    if (!digit(three, gap) || three.bottom >= six.top - gap * .15f
                            || six.top - three.top > gap * 2.25f
                            || Math.abs(center(three) - outerMiddle) > gap * 1.05f
                            || !TripletRhythmDetector.isIsolatedThree(three, w)) continue;
                    // Both ratio numerals must own their row. A separate competing figure
                    // under the same bracket makes the combined duration ambiguous.
                    for (var other : components) {
                        if (other == three || other == six || !digit(other, gap)) continue;
                        int mid = (other.top + other.bottom) / 2;
                        if (mid >= three.top && mid <= six.bottom
                                && center(other) >= x[0] && center(other) <= x[5]) return null;
                    }
                    if (hooks.connected(rest, three.left - 2, three.top, three.bottom)
                            && hooks.connected(window.endpoint(), three.right + 2, three.top, three.bottom)) {
                        var proof = new Proof(center(three), center(six));
                        if (cutoff >= 155) return proof;
                        // A blurred counter can close at the usual threshold. Require a second
                        // dark-ink pass supporting both figures and hooks.
                        if (cutoff == 125) dark = proof;
                        else if (dark != null && Math.abs(dark.innerCenter() - proof.innerCenter()) <= 1
                                && Math.abs(dark.outerCenter() - proof.outerCenter()) <= 1) return proof;
                    }
                }
            }
        }
        return null;
    }

    // A numeral printed between the arms over the rest and the complete run
    // cannot also license a triplet wholly inside it. Keep a distinct inner three.
    static boolean borrowedThree(byte[] gray, int w, int h, float[] x, float[] y, float rest, float gap) {
        var window = window(gray, w, h, x, y, rest, gap, false);
        if (window == null) return false;
        boolean bracket = false;
        for (int cutoff : new int[] {155, 165}) {
            var components = window.capture(gray, w, h, cutoff);
            for (var three : components) {
                if (!digit(three, gap)) continue;
                if (!TripletRhythmDetector.isIsolatedThree(three, w)) {
                    // An unread figure in the candidate trio may itself justify its ratio.
                    if (center(three) >= x[1] && center(three) <= x[4] && !normalizedSix(three, w)
                            && !competingFive(gray, w, three)) return false;
                    continue;
                }
                int l = Math.round(rest), r = window.endpoint();
                if (Math.abs(center(three) - (rest + x[5]) / 2) > gap * 1.05f
                        || !TupletBracketEvidence.bracketArm(gray, w, h, l, three.left - 2, three.top, three.bottom, gap * .25f)
                        || !TupletBracketEvidence.bracketArm(gray, w, h, three.right + 2, r, three.top, three.bottom, gap * .25f)
                        || !(TupletBracketEvidence.connectedBracketHook(gray, w, h, rest, three.left - 2, three.top, three.bottom, gap)
                        || TupletBracketEvidence.connectedBracketHook(gray, w, h, r, three.right + 2, three.top, three.bottom, gap)))
                    return false;
                bracket = true;
            }
        }
        return bracket;
    }

    // A warning has no authority to change a clock. Require both numeral shapes
    // above two continuous rails, both bracket arms and at least one printed end.
    private static boolean uncertainStack(byte[] gray, int w, int h, float[] x, float[] y, float rest, float gap) {
        var window = window(gray, w, h, x, y, rest, gap, true);
        if (window == null) return false;
        for (int cutoff : new int[] {155, 165}) {
            var components = window.capture(gray, w, h, cutoff);
            boolean found = false;
            for (var six : components) {
                if (!digit(six, gap) || Math.abs((x[0] + x[5]) / 2 - center(six)) > gap * .85f
                        || !normalizedSix(six, w)
                        || OctaveClefDigit.holes(gray, w, six.left, six.top,
                                six.right - six.left + 1, six.bottom - six.top + 1) != 1) continue;
                for (var three : components) {
                    if (!digit(three, gap) || three.bottom >= six.top - gap * .15f
                            || six.top - three.top > gap * 2.25f
                            || Math.abs(center(three) - (rest + x[5]) / 2) > gap * 1.05f
                            || !TripletRhythmDetector.isIsolatedThree(three, w)) continue;
                    int a = three.left - 2, b = three.right + 2, t = three.top, end = three.bottom;
                    if (TupletBracketEvidence.bracketArm(gray, w, h, Math.round(rest), a, t, end, gap * .25f)
                            && TupletBracketEvidence.bracketArm(gray, w, h, b, window.endpoint(), t, end, gap * .25f)
                            && (TupletBracketEvidence.connectedBracketHook(gray, w, h, rest, a, t, end, gap)
                            || TupletBracketEvidence.connectedBracketHook(gray, w, h, window.endpoint(), b, t, end, gap))) {
                        found = true;
                        break;
                    }
                }
                if (found) break;
            }
            if (!found) return false;
        }
        return true;
    }

    /** Transient source evidence. Rejected raster attempts have distinct measure instances. */
    static final class Review {
        private final java.util.Set<MeasureRegion> bars =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

        void observe(ScorePageInterpretation page, byte[] gray, int width, int height) {
            if (page.rests().isEmpty() || page.rests().size() > 128
                    || page.notes().size() < 6 || page.notes().size() > 2048
                    || gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height) return;
            int inspected = 0;
            for (var rest : page.rests()) {
                int index = rest.measureIndex();
                if (rest.durationBeats() != .5 || rest.staffCount() != 1 || rest.staffIndex() != 0
                        || index < 0 || index >= page.measures().size()
                        || !(rest.positionInMeasure() >= 0 && rest.positionInMeasure() < 1)) continue;
                if (++inspected > 32) break;
                var bar = page.measures().get(index);
                if (bars.contains(bar) || page.rests().stream().anyMatch(r -> r != rest && r.measureIndex() == index))
                    continue;
                var run = new java.util.ArrayList<ScoreNoteEvent>(6);
                for (var n : page.notes()) {
                    if (n.measureIndex() != index || n.positionInMeasure() <= rest.positionInMeasure()) continue;
                    if (run.size() == 6 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1
                            || n.staffIndex() != 0 || n.crossStaffBeam() || n.stemDirection() != 1 || n.beamCount() != 2
                            || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                            || !(n.positionInMeasure() <= 1 && n.pageY() >= 0 && n.pageY() < 1)) {
                        run.clear();
                        break;
                    }
                    run.add(n);
                }
                if (run.size() != 6) continue;
                run.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
                float start = bar.left() * width, span = (bar.right() - bar.left()) * width;
                float gap = (bar.bottom() - bar.top()) * height / 8;
                if (!(start >= 0 && span > 0 && bar.right() <= 1 && gap >= 6 && gap <= 40)) continue;
                float[] xs = new float[6], ys = new float[6];
                for (int i = 0; i < 6; i++) {
                    xs[i] = start + span * run.get(i).positionInMeasure();
                    ys[i] = run.get(i).pageY() * height;
                }
                if (uncertainStack(gray, width, height, xs, ys, start + span * rest.positionInMeasure(), gap))
                    bars.add(bar);
            }
        }

        java.util.List<Integer> selected(ScorePageInterpretation page) {
            if (bars.isEmpty()) return java.util.List.of();
            var out = new java.util.ArrayList<Integer>();
            for (int i = 0; i < page.measures().size() && out.size() < 8; i++)
                if (bars.contains(page.measures().get(i))) out.add(i);
            return java.util.List.copyOf(out);
        }
    }

    /** Isolated six-attack group with a compact italic numeral beside the outer beam. */
    static TripletRhythmDetector.Glyph outsideBeam(byte[] gray, int width, int height,
            float[] xs, float[] ys, float gap, int direction, int limit) {
        if (gray == null || gray.length != (long) width * height || gap < 6 || gap > 40
                || xs.length != 6 || ys.length != 6 || (direction != 1 && direction != -1)) return null;
        var tips = tips(gray, width, height, xs, ys, gap, direction);
        if (tips == null || !rails(gray, width, height, tips, gap * direction)) return null;
        float center = (tips[2][0] + tips[3][0]) * .5f;
        float beam = (tips[2][1] + tips[3][1]) * .5f;
        int left = Math.max(0, Math.round(xs[0] - (direction < 0 ? gap : 0)));
        int right = Math.min(width - 1, Math.round(xs[5] + (direction > 0 ? gap : 0)));
        int top = Math.max(0, Math.round(beam + gap * (direction > 0 ? -3.7f : .1f)));
        int bottom = Math.min(height - 1, Math.round(beam + gap * (direction > 0 ? -.1f : 3.7f)));
        if (direction > 0) top = Math.max(top, limit);
        else bottom = Math.min(bottom, limit);
        if (left >= right || top >= bottom || bottom >= height) return null;
        var band = new Window(left, top, right, bottom, tips[5][0]);
        TripletRhythmDetector.Glyph prior = null;
        for (int cutoff : new int[] {155, 165, 125}) {
            TripletRhythmDetector.Glyph match = null;
            boolean figure = false;
            for (var c : band.capture(gray, width, height, cutoff)) {
                int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
                if (h < gap * .85f || h > gap * 1.7f || w < gap * .3f || w > gap * 1.45f) continue;
                // Identical bounds share the same raw-ink checks across thresholds.
                boolean checked = prior != null && prior.left() == c.left && prior.top() == c.top
                        && prior.right() == c.right && prior.bottom() == c.bottom;
                if (figure || !digit(c, gap) || c.top <= top || c.bottom >= bottom
                        || Math.abs(center(c) - center) > gap * .45f
                        || (direction > 0 ? beam - c.bottom : c.top - beam) > gap * 1.55f
                        || (!checked && TupletSixGlyph.competingFive(gray, width, c.left, c.top, w, h))
                        || (!checked && TupletNumeralNeighbors.joinedText(gray, width, height, c.left, c.top, c.right, c.bottom)))
                    return null;
                figure = true;
                if (normalizedSix(c, width) && (checked || OctaveClefDigit.holes(gray, width, c.left, c.top, w, h) == 1))
                    match = new TripletRhythmDetector.Glyph(c.left, c.top, c.right, c.bottom);
            }
            if (match == null) continue;
            if (prior != null && Math.abs(prior.left() - match.left()) <= 1
                    && Math.abs(prior.right() - match.right()) <= 1
                    && Math.abs(prior.top() - match.top()) <= 1
                    && Math.abs(prior.bottom() - match.bottom()) <= 1) return match;
            prior = match;
        }
        return null;
    }

    private static boolean digit(RawNumeralComponents.Component c, float gap) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        return w >= gap * .65f && w <= gap * 1.45f && h >= gap * .85f && h <= gap * 1.7f;
    }

    private static int center(RawNumeralComponents.Component c) {
        return (c.left + c.right) / 2;
    }

    private static boolean competingFive(byte[] gray, int stride, RawNumeralComponents.Component c) {
        return TupletSixGlyph.competingFive(gray, stride, c.left, c.top, c.right - c.left + 1, c.bottom - c.top + 1);
    }

    private static boolean normalizedSix(RawNumeralComponents.Component c, int stride) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        byte[] glyph = new byte[w * h];
        Arrays.fill(glyph, (byte) 255);
        for (int j = 0; j < c.size(); j++) {
            int pixel = c.pixel(j);
            glyph[(pixel / stride - c.top) * w + pixel % stride - c.left] = 0;
        }
        return TupletSixGlyph.matches(glyph, w, 0, 0, w, h)
                || TupletSixGlyph.crossedItalicSix(glyph, w, 0, 0, w, h);
    }

    static int[][] doubleRail(byte[] gray, int w, int h, float[] x, float[] y, float gap, int dir) {
        int[][] t = tips(gray, w, h, x, y, gap, dir);
        return t != null && rails(gray, w, h, t, gap * dir) ? t : null;
    }

    private static int[][] tips(byte[] gray, int w, int h, float[] xs, float[] ys, float gap, int direction) {
        int[][] out = new int[xs.length][2];
        for (int i = 0; i < xs.length; i++) {
            if (i > 0 && (xs[i] - xs[i - 1] < gap * 1.15f || xs[i] - xs[i - 1] > gap * 3.2f))
                return null;
            int start = Math.round(ys[i] - direction * gap * .53f), best = 0;
            int lo = Math.max(0, Math.round(xs[i] + gap * (direction > 0 ? .43f : -.83f)));
            int hi = Math.min(w - 1, Math.round(xs[i] + gap * (direction > 0 ? .83f : -.43f)));
            if (start < 0 || start >= h) return null;
            for (int x = lo; x <= hi; x++) {
                int blank = 0;
                for (int d = 1; d <= gap * 6; d++) {
                    int row = start - direction * d;
                    if (row < 0 || row >= h) break;
                    if ((gray[row * w + x] & 255) < 165) {
                        blank = 0;
                        if (d > best) {
                            best = d;
                            out[i][0] = x;
                            out[i][1] = row;
                        }
                    } else if (++blank > Math.round(gap * .14f)) break;
                }
            }
            if (best < gap * 1.8f) return null;
        }
        return out;
    }

    private static boolean rails(byte[] gray, int w, int h, int[][] tips, float signedGap) {
        var first = tips[0];
        var last = tips[tips.length - 1];
        float slope = (last[1] - first[1]) / (float) (last[0] - first[0]);
        if (Math.abs(slope) > .38f) return false;
        for (int i = 1; i < tips.length; i++) {
            if (Math.abs(tips[i][1] - (first[1] + slope * (tips[i][0] - first[0]))) > Math.abs(signedGap) * .25f) return false;
            int proved = 0;
            for (int fraction : new int[] {3, 5, 7}) {
                int x = tips[i - 1][0] + (tips[i][0] - tips[i - 1][0]) * fraction / 10;
                float cap = first[1] + slope * (x - first[0]);
                int upper = band(gray, w, h, x, cap + signedGap * .16f, cap + signedGap * .46f, false);
                int lower = band(gray, w, h, x, cap + signedGap * .82f, cap + signedGap * 1.18f, false);
                int channel = band(gray, w, h, x, cap + signedGap * .49f, cap + signedGap * .77f, true);
                if (upper < 110 && lower < 110 && channel >= Math.max(upper, lower) + 55) proved++;
            }
            if (proved < 2) return false;
        }
        return true;
    }

    private static int band(byte[] gray, int w, int h, int x, float first, float last, boolean light) {
        int value = light ? 0 : 255;
        for (int y = Math.max(0, Math.round(Math.min(first, last))); y <= Math.min(h - 1, Math.round(Math.max(first, last))); y++) {
            int ink = gray[y * w + x] & 255;
            value = light ? Math.max(value, ink) : Math.min(value, ink);
        }
        return value;
    }
}
