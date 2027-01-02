// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Adjudicate a divider by the independent printed vertical axis in both staves.
 * A note-owned stem can masquerade as a narrow bar, while nearby symbols can
 * hide an otherwise continuous grand-staff divider from segmentation. */
final class GrandStaffBoundaryEvidence {
    private GrandStaffBoundaryEvidence() {}

    private record Grand(PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower, float gap) {}
    private record Run(int first, int last) {
        int length() { return last - first + 1; }
    }

    static List<MeasureRegion> reconcile(List<MeasureRegion> measures, byte[] labels, byte[] prepared,
                                         byte[] raw, int width, int height) {
        if (measures.size() < 2 || width <= 0 || height <= 0 || labels == null || prepared == null || raw == null
                || labels.length != (long) width * height || prepared.length != labels.length
                || raw.length != labels.length) return measures;
        var joined = MeasureRegion.joinAdjacentPairs(measures, (left, right) ->
                stemDivider(left, right, labels, prepared, raw, width, height));
        List<MeasureRegion> corrected = null;
        for (int i = 0; i < joined.size(); i++) {
            var m = joined.get(i);
            var split = split(m, labels, prepared, raw, width, height);
            if (split != null) {
                if (corrected == null) corrected = new ArrayList<>(joined.subList(0, i));
                corrected.addAll(split);
            } else if (corrected != null) corrected.add(m);
        }
        return corrected == null ? joined : List.copyOf(corrected);
    }

    private static Grand grand(MeasureRegion region, byte[] labels, byte[] prepared, int width, int height) {
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, prepared, width, height, List.of(region));
        if (staffs.size() != 2) return null;
        var a = staffs.get(0);
        var b = staffs.get(1);
        if (a.top() > b.top()) { var t = a; a = b; b = t; }
        float gap = (a.gap() + b.gap()) / 2;
        if (a.count() != 2 || b.count() != 2 || a.index() != 0 || b.index() != 1
                || gap < 7 || gap > 35 || Math.abs(a.gap() - b.gap()) > gap * .15f
                || b.top() - a.bottom() < gap * 1.5f || b.top() - a.bottom() > gap * 15
                || a.top() < gap || b.bottom() + gap >= height) return null;
        return new Grand(a, b, gap);
    }

    private static boolean stemDivider(MeasureRegion left, MeasureRegion right, byte[] labels,
                                       byte[] prepared, byte[] raw, int width, int height) {
        if (left.cadenceQuarterBeats() != 0 || right.cadenceQuarterBeats() != 0
                || right.left() <= left.right() || right.left() - left.right() > .055
                || Math.abs(left.top() - right.top()) * height > 20
                || Math.abs(left.bottom() - right.bottom()) * height > 20) return false;
        double a = (left.right() - left.left()) * width, b = (right.right() - right.left()) * width;
        boolean narrow = Math.min(a, b) <= 155 && Math.max(a, b) >= Math.min(a, b) * 2.4;
        double span = (right.left() - left.right()) * width;
        boolean aligned = span >= 8 && Math.min(a, b) <= span * 6;
        if (!narrow && !aligned) return false;
        var grand = grand(new MeasureRegion(left.left(), right.right(), Math.min(left.top(), right.top()),
                Math.max(left.bottom(), right.bottom())), labels, prepared, width, height);
        if (grand == null) return false;
        float gap = grand.gap();
        if (span < gap * .3 || span > gap * 1.8) return false;
        int seam = Math.round((left.right() + right.left()) * width * .5f);
        if (seam < 4 * gap || seam + 4 * gap >= width) return false;
        if (aligned && pairedHollowStems(seam, grand, prepared, raw, width, height)) return true;
        if (!narrow || Math.min(a, b) > gap * 4.5 || Math.max(a, b) < gap * 8) return false;
        for (int x = Math.round(seam - .75f * gap); x <= seam + .75f * gap; x++) {
            if (staffAxis(prepared, raw, width, x, grand.upper()) >= .65
                    && staffAxis(prepared, raw, width, x, grand.lower()) >= .65) return false;
        }
        for (int x = Math.round(seam - .7f * gap); x <= seam + .7f * gap; x++) {
            if (staffAxis(prepared, raw, width, x, grand.upper()) < .45
                    && stemOwned(x, grand.lower(), grand, labels, prepared, raw, width, height)) return true;
            if (staffAxis(prepared, raw, width, x, grand.lower()) < .45
                    && stemOwned(x, grand.upper(), grand, labels, prepared, raw, width, height)) return true;
        }
        return false;
    }

    // Two aligned stems can occupy almost a whole staff, with no connector in between.
    // A complete pair of displaced half-note bowls must independently own each shaft.
    private static boolean pairedHollowStems(int seam, Grand grand, byte[] gray, byte[] raw, int width, int height) {
        float gap = grand.gap();
        int first = Math.round(grand.upper().bottom() + .45f * gap);
        int last = Math.round(grand.lower().top() - .45f * gap);
        if (gap < 12 || last - first < gap) return false;
        double upper = 0, lower = 0;
        for (int x = Math.round(seam - .55f * gap); x <= seam + .55f * gap; x++) {
            int ink = 0;
            for (int y = first; y <= last; y++)
                if (axisInk(gray, raw, width, x, y) && ++ink > (last - first + 1) * .2f) return false;
            upper = Math.max(upper, staffAxis(gray, raw, width, x, grand.upper()));
            lower = Math.max(lower, staffAxis(gray, raw, width, x, grand.lower()));
        }
        double shorter = Math.min(upper, lower);
        return shorter >= .45 && shorter < .86 && Math.max(upper, lower) >= .9
                && HollowChordRecovery.openSecondOnAxis(gray, raw, width, height, seam, grand.upper())
                && HollowChordRecovery.openSecondOnAxis(gray, raw, width, height, seam, grand.lower());
    }

    private static double staffAxis(byte[] prepared, byte[] raw, int width, int x, PlayingTechniqueDetector.Staff staff) {
        int top = Math.round(staff.top()), bottom = Math.round(staff.bottom()), hits = 0;
        for (int y = top; y <= bottom; y++) if (axisInk(prepared, raw, width, x, y)) hits++;
        return hits / (double) (bottom - top + 1);
    }

    private static boolean axisInk(byte[] prepared, byte[] raw, int width, int x, int y) {
        for (int xx = x - 1; xx <= x + 1; xx++) {
            int i = y * width + xx;
            if ((prepared[i] & 255) < 170 && (raw[i] & 255) < 170) return true;
        }
        return false;
    }

    private static boolean stemOwned(int x, PlayingTechniqueDetector.Staff staff, Grand grand, byte[] labels,
                                     byte[] prepared, byte[] raw, int width, int height) {
        float gap = grand.gap();
        int first = Math.max(2, Math.round(staff.top() - 5 * gap));
        int last = Math.min(height - 3, Math.round(staff.bottom() + 5 * gap));
        Run longest = null;
        int start = -1;
        for (int y = first; y <= last + 1; y++) {
            if (y <= last && axisInk(prepared, raw, width, x, y)) {
                if (start < 0) start = y;
            } else if (start >= 0) {
                var run = new Run(start, y - 1);
                if (longest == null || run.length() > longest.length()) longest = run;
                start = -1;
            }
        }
        if (longest == null || longest.length() < 3 * gap || longest.length() > 12 * gap) return false;
        return headAt(x, longest.first(), gap, labels, prepared, raw, width, height)
                && beamAt(x, longest.last(), gap, labels, prepared, raw, width, height)
                || headAt(x, longest.last(), gap, labels, prepared, raw, width, height)
                && beamAt(x, longest.first(), gap, labels, prepared, raw, width, height);
    }

    private static boolean headAt(int x, int y, float gap, byte[] labels, byte[] prepared, byte[] raw,
                                  int width, int height) {
        int left = Math.max(0, Math.round(x - 1.1f * gap));
        int right = Math.min(width - 1, Math.round(x + 1.1f * gap));
        int top = Math.max(0, Math.round(y - .8f * gap)), bottom = Math.min(height - 1, Math.round(y + .8f * gap));
        int count = 0;
        for (int row = top; row <= bottom; row++) for (int col = left; col <= right; col++) {
            int i = row * width + col;
            if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD && (prepared[i] & 255) < 170 && (raw[i] & 255) < 170) count++;
        }
        return count >= gap * gap * .15;
    }

    private static boolean beamAt(int x, int y, float gap, byte[] labels, byte[] prepared, byte[] raw,
                                  int width, int height) {
        int reach = Math.round(2.0f * gap), inset = Math.round(.45f * gap);
        for (int side : new int[]{-1, 1}) {
            int supported = 0;
            for (int offset = inset; offset <= reach; offset += Math.max(1, Math.round(gap * .15f))) {
                int col = x + side * offset;
                if (col < 1 || col >= width - 1) break;
                int thick = 0, best = 0;
                for (int row = Math.max(1, Math.round(y - 1.25f * gap));
                     row <= Math.min(height - 2, Math.round(y + 1.25f * gap)); row++) {
                    int i = row * width + col;
                    if (labels[i] != OmrMeasurePostProcessor.STAFF
                            && (prepared[i] & 255) < 170 && (raw[i] & 255) < 170) best = Math.max(best, ++thick);
                    else thick = 0;
                }
                if (best >= Math.max(3, gap * .22f)) supported++;
            }
            if (supported >= 7) return true;
        }
        return false;
    }

    private static List<MeasureRegion> split(MeasureRegion m, byte[] labels, byte[] prepared, byte[] raw,
                                             int width, int height) {
        if (m.cadenceQuarterBeats() != 0 || (m.right() - m.left()) * width < 200) return null;
        // Only invoke staff geometry when an interior column actually has a continuous central stroke.
        int top = Math.round((m.top() + .34f * (m.bottom() - m.top())) * height);
        int bottom = Math.round((m.bottom() - .34f * (m.bottom() - m.top())) * height);
        if (top < 1 || bottom >= height || bottom - top < 15) return null;
        var candidates = new ArrayList<Integer>();
        for (int x = Math.max(2, Math.round(m.left() * width + 35));
                x <= Math.min(width - 3, Math.round(m.right() * width - 35)); x++) {
            int dark = 0;
            for (int y = top; y <= bottom; y++) if (axisInk(prepared, raw, width, x, y)) dark++;
            if (dark >= .92 * (bottom - top + 1)) candidates.add(x);
        }
        if (candidates.isEmpty()) return null;
        Grand staves = grand(m, labels, prepared, width, height);
        if (staves == null) return null;
        float gap = staves.gap();
        if ((m.right() - m.left()) * width < 14 * gap) return null;
        int start = Math.round(m.left() * width + 4.5f * gap);
        int stop = Math.round(m.right() * width - 4.5f * gap);
        var axes = new ArrayList<Integer>();
        for (int x : candidates) {
            if (x < start || x > stop) continue;
            if (staffAxis(prepared, raw, width, x, staves.upper()) < .94
                    || staffAxis(prepared, raw, width, x, staves.lower()) < .94) continue;
            int a = Math.round(staves.upper().bottom()), b = Math.round(staves.lower().top());
            int dark = 0;
            for (int y = a; y <= b; y++) if (axisInk(prepared, raw, width, x, y)) dark++;
            if (dark < .96 * (b - a + 1)) continue;
            if (nearHead(labels, prepared, raw, width, x, staves)) continue;
            if (!axes.isEmpty() && x - axes.get(axes.size() - 1) <= gap * .7f) continue;
            axes.add(x);
        }
        if (axes.isEmpty()) return null;
        var pieces = new ArrayList<MeasureRegion>();
        float left = m.left();
        for (int x : axes) {
            if (!hasStraightAxis(prepared, raw, width, x, staves)) continue;
            float before = (x - .55f * gap) / width, after = (x + .55f * gap) / width;
            if ((before - left) * width < 4 * gap || (m.right() - after) * width < 4 * gap
                    || !containsHead(labels, prepared, raw, width, left, before, staves)
                    || !containsHead(labels, prepared, raw, width, after, m.right(), staves)) continue;
            pieces.add(new MeasureRegion(left, before, m.top(), m.bottom()));
            left = after;
        }
        if (pieces.isEmpty()) return null;
        pieces.add(new MeasureRegion(left, m.right(), m.top(), m.bottom()));
        return pieces;
    }

    private static boolean fixedColumnInk(byte[] prepared, byte[] raw, int width, int x, int y) {
        int i = y * width + x;
        return (prepared[i] & 255) < 170 && (raw[i] & 255) < 170;
    }

    // A wavy arpeggio can fill a narrow vertical neighborhood without a single printed axis.
    private static boolean hasStraightAxis(byte[] prepared, byte[] raw, int width, int x, Grand grand) {
        int top = Math.round(grand.upper().bottom()), bottom = Math.round(grand.lower().top());
        for (int col = x - 1; col <= x + 1; col++) {
            if (strictAxis(prepared, raw, width, col, grand.upper()) < .94
                    || strictAxis(prepared, raw, width, col, grand.lower()) < .94) continue;
            int dark = 0;
            for (int y = top; y <= bottom; y++) if (fixedColumnInk(prepared, raw, width, col, y)) dark++;
            if (dark >= .96 * (bottom - top + 1)) return true;
        }
        return false;
    }
    private static double strictAxis(byte[] prepared, byte[] raw, int width, int x, PlayingTechniqueDetector.Staff staff) {
        int hits = 0, top = Math.round(staff.top()), bottom = Math.round(staff.bottom());
        for (int y = top; y <= bottom; y++) if (fixedColumnInk(prepared, raw, width, x, y)) hits++;
        return hits / (double) (bottom - top + 1);
    }
    private static boolean nearHead(byte[] labels, byte[] prepared, byte[] raw, int width, int x, Grand grand) {
        int half = Math.round(grand.gap() * .52f), count = 0;
        for (int y = Math.round(grand.upper().top()); y <= grand.lower().bottom(); y++)
            for (int col = x - half; col <= x + half; col++) {
                int i = y * width + col;
                if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD && (prepared[i] & 255) < 170
                        && (raw[i] & 255) < 170) count++;
            }
        return count >= .10 * grand.gap() * grand.gap();
    }

    private static boolean containsHead(byte[] labels, byte[] prepared, byte[] raw, int width,
                                        float left, float right, Grand grand) {
        int a = Math.max(0, (int) (left * width)), b = Math.min(width - 1, (int) (right * width));
        int needed = Math.round(grand.gap() * grand.gap() * .14f), count = 0;
        for (int y = Math.round(grand.upper().top() - grand.gap()); y <= grand.lower().bottom() + grand.gap(); y++)
            for (int x = a; x <= b; x++) {
                int i = y * width + x;
                if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD && (prepared[i] & 255) < 170
                        && (raw[i] & 255) < 170 && ++count >= needed) return true;
            }
        return false;
    }
}
