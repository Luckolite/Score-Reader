// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.regularDenseBeamHead;
import static io.github.luckolite.interpreter.FlaggedDyadRests.registeredDyadRest;
import static io.github.luckolite.interpreter.PrintedTremoloOwnership.recordBeamRepair;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.plainStemMember;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class FlaggedDyadRails {
    private FlaggedDyadRails() {}

    // On a leaning shaft the low heads can fall outside the top head's
    // beam search. Two independent dots and a broken rail must agree.
    private static void dottedChordHooks(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h, IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes) {
        for (int i = 0; i + 2 < notes.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.stemDirection() != 1) continue;
            float gap = printed.get(i).staffGap();
            var top = printed.get(i).head();
            if (i > 0 && first.measureIndex() == notes.get(i-1).measureIndex()
                    && top.centerX() - printed.get(i-1).head().centerX() < gap * 1.5f) continue;
            int end = i, dots = 0, singles = 0;
            while (end < notes.size() && end - i < 6) {
                var n = notes.get(end);
                var head = printed.get(end).head();
                if (Math.abs(head.centerX() - top.centerX()) > gap * .65f || n.measureIndex() != first.measureIndex()
                        || n.staffCount() != 1 || n.stemDirection() != 1 || n.tiedFromPrevious()
                        || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1 || n.augmentationDots() > 1
                        || end > i && head.centerY() - printed.get(end-1).head().centerY() < gap * .8f
                        || !BassDyadRecovery.ordinaryBeamHead(n)) break;
                dots += n.augmentationDots();
                if (n.beamCount() == 1) singles++;
                end++;
            }
            if (dots < 2 || singles == 0 || end >= notes.size()) continue;
            var next = notes.get(end);
            var bottom = printed.get(end-1).head();
            boolean complete = next.beamCount() == 2 && dots == end - i && singles == dots;
            if (complete && notes.get(end - 1).positionInMeasure() - first.positionInMeasure()
                    <= ScoreNoteTiming.SAME_ONSET_POSITION) continue;
            var right = printed.get(end).head();
            if (next.measureIndex() != first.measureIndex() || next.staffCount() != 1 || next.tiedFromPrevious()
                    || next.stemDirection() != 1 || next.beamCount() > 2 || next.unbeamedDurationBeats() > 1
                    || !regularDenseBeamHead(next) || Math.abs(next.staffStep()-first.staffStep()) > 1
                    || end+1 < notes.size() && next.measureIndex() == notes.get(end+1).measureIndex()
                            && printed.get(end+1).head().centerX() - right.centerX() < gap * 1.5f) continue;
            if (!PrintedTremoloOwnership.upperChordHook(gray, w, h, top.centerX(), top.centerY(), bottom.centerX(), bottom.centerY(), right.centerX(), gap)
                    || !PrintedTremoloOwnership.upperChordHook(raw, w, h, top.centerX(), top.centerY(), bottom.centerX(), bottom.centerY(), right.centerX(), gap)) continue;
            // A slanted shaft can split an otherwise correct written chord in the clock.
            alignChordAttack(notes, i, end);
            if (complete) continue;
            for (int k = i; k <= end; k++) {
                int beams = k == end ? 2 : 1;
                notes.set(k, notes.get(k).withBeamDotsAndStem(beams, k == end ? 0 : 1, 1, 0));
                recordBeamRepair(admissions, routes, printed.get(k).head(), "OWNED_BACKWARD_HOOK_PAIR", beams);
            }
            i = end;
        }
    }

    private static void inclinedHookPairs(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h, IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes) {
        dottedChordHooks(printed, notes, gray, raw, w, h, admissions, routes);
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (a.staffCount() != 1 || b.staffCount() != 1 || a.measureIndex() != b.measureIndex()
                    || (a.beamCount() != 2 && a.beamCount() != 1)
                    || b.beamCount() != 2 && !(a.beamCount() == 1 && b.beamCount() == 1)
                    || a.stemDirection() != -1
                    || b.stemDirection() > 0 || !regularDenseBeamHead(a) || !regularDenseBeamHead(b)
                    || a.tiedFromPrevious() || b.tiedFromPrevious()) continue;
            var left = printed.get(i).head();
            var right = printed.get(i + 1).head();
            float gap = printed.get(i).staffGap();
            float dx = right.centerX() - left.centerX();
            if (dx <= 0 || Math.abs(a.staffStep()-b.staffStep()) > 1
                    || i > 0 && a.measureIndex() == notes.get(i-1).measureIndex()
                            && left.centerX() - printed.get(i-1).head().centerX() < 1.5f * gap
                    || i + 2 < notes.size() && a.measureIndex() == notes.get(i+2).measureIndex()
                            && printed.get(i+2).head().centerX() - right.centerX() < 1.5f * gap) continue;
            float slope = (right.centerY() - left.centerY() - (a.staffStep()-b.staffStep()) * gap * .5f) / dx;
            // A single left beam can already be correct even when the dot
            // in its space joined the rule. Require both descending stems.
            boolean repeated = a.beamCount() == 2 && Math.abs(slope) < .08f;
            if (a.beamCount() == 1 || repeated) {
                if (Math.abs(slope) >= .08f || b.stemDirection() != -1
                        || (a.staffStep() & 1) == 0 || a.staffStep() - b.staffStep() != 1) continue;
                // Two level sixteenths need independent support before shortening
                // the left beam. Look for the same descent from a dotted chord.
                if (repeated && !repeatedChordHook(notes, i)) continue;
            }
            if (!inclinedDownHook(gray, w, h, left.centerX(),
                    left.centerY(), right.centerX(), right.centerY(), gap, slope, repeated)
                    || !inclinedDownHook(raw, w, h, left.centerX(), left.centerY(),
                            right.centerX(), right.centerY(), gap, slope, repeated)) continue;
            if (b.beamCount() == 1) {
                notes.set(i+1, b.withBeamDotsAndStem(2, 0, -1, 0));
                recordBeamRepair(admissions, routes, right, "OWNED_BACKWARD_HOOK_PAIR", 2);
            }
            notes.set(i, a.withBeamDotsAndStem(1, 1, -1, 0));
            recordBeamRepair(admissions, routes, left, "OWNED_BACKWARD_HOOK_PAIR", 1);
        }
    }

    private static boolean repeatedChordHook(List<ScoreNoteEvent> notes, int index) {
        if (index < 3) return false;
        var tail = notes.get(index - 1);
        if (tail.staffStep() != notes.get(index + 1).staffStep() || tail.beamCount() != 2
                || tail.augmentationDots() != 0 || tail.stemDirection() != 1) return false;
        float position = notes.get(index - 2).positionInMeasure();
        for (int j = index - 2; j >= 0 && j >= index - 7; j--) {
            var n = notes.get(j);
            if (n.measureIndex() != notes.get(index).measureIndex() || n.stemDirection() != 1
                    || n.beamCount() != 1 || n.augmentationDots() != 1
                    || position - n.positionInMeasure() > ScoreNoteTiming.SAME_ONSET_POSITION) break;
            if (j < index - 2 && n.staffStep() == notes.get(index).staffStep()) return true;
        }
        return false;
    }

    // A slur can merge the written dot into the upper rule. Verify its
    // separate core below that line, the shared beam, and the right hook.
    static boolean inclinedDownHook(byte[] ink, int w, int h, float ax, float ay,
            float bx, float by, float gap, float slope) {
        return inclinedDownHook(ink, w, h, ax, ay, bx, by, gap, slope, false);
    }

    private static boolean inclinedDownHook(byte[] ink, int w, int h, float ax, float ay,
            float bx, float by, float gap, float slope, boolean repeated) {
        if (gap < 9 || gap > 24 || ax < gap * 2 || bx + gap >= w || ay < gap
                || Math.max(ay, by) + gap * 6 >= h || Math.abs(slope) > .25f || bx - ax < gap * 2.8f
                || bx - ax > gap * 5.4f) return false;
        // Keep the margin test relative to local paper on shaded scans.
        int threshold = Math.abs(slope) < .08f ? BeamInkThreshold.at(ink, w, h,
                Math.round((ax + bx) * .5f), Math.round(ay), Math.round(ay + gap * 4), gap) - 20 : 145;
        int x0 = Math.round(ax + gap * .9f), x1 = Math.round(Math.min(ax + gap * 1.95f, bx - gap));
        int core = Math.round(gap * .1f), side = Math.round(gap * .38f);
        // In a three-pixel core, rounding 78% up requires eight of nine
        // samples. Allow seven only for the independently repeated figure.
        float minimum = repeated && core == 1 ? 7 : (2*core+1)*(2*core+1)*.78f;
        boolean dot = false;
        for (int x = x0; x <= x1 && !dot; x++) {
            int y = Math.round(ay + (x - ax) * slope);
            for (int j = y - Math.round(gap * .35f); j <= y + Math.round(gap * .22f); j++) {
                if (RasterEvidence.grayInk(ink, w, x-core, x+core, j-core, j+core, threshold - 25) < minimum
                        || (ink[j*w+x-side] & 255) < threshold + 15 || (ink[j*w+x+side] & 255) < threshold + 15
                        || (ink[(j+side)*w+x] & 255) < threshold + 15) continue;
                dot = true;
                break;
            }
        }
        if (!dot) return false;
        int l = Math.round(ax - gap * (.55f + 3.4f*slope));
        int r = Math.round(bx - gap * (.55f + 2.9f*slope));
        int pad = Math.round(gap * .3f);
        int primary = 0, hook = 0;
        for (int offset = Math.round(gap * 2.40f); offset <= gap * 4.15f; offset++) {
            int count = 0;
            for (int x = l + pad; x <= r - pad; x++) {
                int y = Math.round(ay + offset + slope * (x - ax));
                if ((ink[y*w+x] & 255) < threshold) count++;
            }
            if (offset >= gap * 3.1f) {
                if (count >= (r-l-2*pad+1)*.88f) primary++;
            } else {
                int y = Math.round(ay + offset + slope * (r - pad - ax));
                if ((ink[y*w+r-pad] & 255) < threshold && count >= gap*.20f && count < gap*.85f) hook++;
            }
        }
        return primary >= gap*.42f && primary <= gap*.78f && hook >= gap*.27f;
    }

    // Compare the centers along the shaft, not the page x-axis. A subdivided
    // neighbor can lend its hook to all the notes of a dotted chord.
    private static void inclinedDottedStacks(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h, IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes) {
        for (int i = 0; i + 3 < notes.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.beamCount() != 2 || first.augmentationDots() != 1
                    || first.measureIndex() != notes.get(i + 3).measureIndex()) continue;
            float gap = printed.get(i).staffGap();
            var low = printed.get(i).head();
            var mid = printed.get(i + 1).head();
            var top = printed.get(i + 2).head();
            var next = printed.get(i + 3).head();
            if (!(gap >= 9 && gap <= 24 && low.centerY() - top.centerY() >= 2 * gap
                    && low.centerY() - top.centerY() <= 6 * gap && next.centerX() - top.centerX() > 3 * gap
                    && next.centerX() - top.centerX() < 6 * gap && mid.centerY() > top.centerY()
                    && mid.centerY() < low.centerY()) || notes.get(i + 1).augmentationDots() != 1
                    || notes.get(i + 3).augmentationDots() != 0
                    || i > 0 && notes.get(i - 1).measureIndex() == first.measureIndex()
                            && low.centerX() - printed.get(i - 1).head().centerX() < 1.5f * gap) continue;
            float slope = (top.centerX() - low.centerX()) / (low.centerY() - top.centerY());
            if (slope < .08f || slope > .23f
                    || Math.abs(mid.centerX() - top.centerX() + slope * (mid.centerY() - top.centerY())) > .18f * gap)
                continue;
            boolean coherent = true;
            for (int j = i; j <= i + 3; j++) {
                var n = notes.get(j);
                var head = printed.get(j).head();
                if (n.staffCount() != 1 || n.stemDirection() != 1 || n.beamCount() != 2
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || (n.articulations() & NoteOrnament.GRACE) != 0 || n.augmentationDots() > 1
                        || Math.abs(head.centerY() - low.centerY() - slope * (head.centerX() - low.centerX())
                                + (n.staffStep() - first.staffStep()) * gap * .5f) > gap * .32f)
                    coherent = false;
            }
            if (!coherent || !PrintedPitchSteps.slopedUpstem(raw, gray, w, h, top.centerX(), top.centerY(),
                    low.centerX(), low.centerY(), gap, slope)) continue;
            int left = Math.round(top.centerX() + gap * .9f), right = Math.round(next.centerX() + gap * .9f);
            float y0 = top.centerY() + gap * .75f, y1 = y0 + (right - left) * slope;
            if (!singleBeamCore(gray, w, h, left, right, y0, y1, gap)
                    || !singleBeamCore(raw, w, h, left, right, y0, y1, gap)) continue;
            alignChordAttack(notes, i, i + 3);
            for (int j = i; j < i + 3; j++) {
                notes.set(j, notes.get(j).withBeamDotsAndStem(1, 1, 1, 0));
                recordBeamRepair(admissions, routes, printed.get(j).head(), "OWNED_INCLINED_STACK", 1);
            }
        }
    }

    // A tilted upstem projects the lower staccato away from its head. Follow
    // the shaft to each detached mark before treating it as an augmentation.
    static boolean advancingStaccatos(byte[] plane, int width, int height,
            float x, float y, float nextX, float nextY, float gap, float slope) {
        int left = Math.round(x - .95f * gap), right = Math.round(nextX + .85f * gap);
        int top = Math.round(nextY + .25f * gap), end = Math.round(y + 2 * gap);
        if (left < 0 || right >= width || top < 0 || end >= height) return false;
        boolean first = false, second = false;
        for (var dot : DetachedDotEvidence.darkDotComponentsInBox(plane, width, left, right, top, end, gap, 95)) {
            if (!FloatingTremoloPairs.floatingSmallDot(dot, gap)) continue;
            float dx = dot.centerX() - x, dy = dot.centerY() - y;
            if (dx > gap * .6f && dx < gap * 1.8f && Math.abs(dy) < gap * .85f) return false;
            if (dy > .8f * gap && dy < 1.55f * gap && Math.abs(dx + slope * dy) < gap * .2f)
                first = true;
            float below = dot.centerY() - nextY;
            if (below > .8f * gap && below < 1.55f * gap
                    && Math.abs(dot.centerX() - nextX + slope * below) < gap * .2f
                    && Math.abs(dy) < .6f * gap) second = true;
        }
        return first && second;
    }

    private static void alignInclinedStaccatos(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h) {
        for (int i = 0; i + 2 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            var c = notes.get(i + 2);
            if (a.staffCount() != 1 || b.staffCount() != 1 || c.staffCount() != 1
                    || c.measureIndex() != a.measureIndex() || a.beamCount() != 2
                    || b.beamCount() != 2 || c.beamCount() != 2 || a.augmentationDots() != 1
                    || a.stemDirection() != 1 || b.stemDirection() != 1 || c.stemDirection() != 1
                    || !regularDenseBeamHead(b) || a.crossStaffBeam() || c.crossStaffBeam()
                    || a.tupletDivisor() != 1 || c.tupletDivisor() != 1
                    || ((a.articulations() | c.articulations()) & NoteOrnament.GRACE) != 0) continue;
            var low = printed.get(i).head();
            var top = printed.get(i + 1).head();
            var next = printed.get(i + 2).head();
            float g = printed.get(i).staffGap();
            float span = low.centerY() - top.centerY();
            float dx = next.centerX() - low.centerX(), rise = low.centerY() - next.centerY();
            if (g < 9 || g > 24 || span < g * 1.35f || span > g * 4 || dx < 1.85f*g || dx > 2.8f*g
                    || rise < .55f*g || rise > 1.35f*g || Math.abs(span - (b.staffStep()-a.staffStep())*.5f*g) > .28f*g)
                continue;
            float lean = (top.centerX() - low.centerX()) / span;
            if (lean < .08f || lean > .24f
                    || dyadShaftTip(gray, raw, w, h, top, low, g, lean) < 0
                    || !advancingStaccatos(gray, w, h, low.centerX(), low.centerY(), next.centerX(), next.centerY(), g, lean)
                    || !advancingStaccatos(raw, w, h, low.centerX(), low.centerY(), next.centerX(), next.centerY(), g, lean))
                continue;
            notes.set(i, a.withBeamDotsAndStem(2, 0, 1, 0).withPositionInMeasure(b.positionInMeasure()));
        }
    }

    /** On a rolled staff both rails can overprint rules and each dyad leans with its shaft. */
    static Map<Component, Integer> restoreInclinedDyadBeams(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, List<MeasureRegion> bars,
            List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h) return Map.of();
        var repaired = new IdentityHashMap<Component, Integer>();
        for (int i = 0; i + 3 < notes.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.measureIndex() != notes.get(i + 3).measureIndex()) continue;
            boolean single = false, paired = false, quarter = false;
            boolean isolated = (i == 0 || notes.get(i - 1).measureIndex() != first.measureIndex())
                    && (i + 4 == notes.size() || notes.get(i + 4).measureIndex() != first.measureIndex());
            for (int j = i; j <= i + 3; j++) {
                var n = notes.get(j);
                if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.stemDirection() < 0
                        || n.beamCount() > 2 || (n.beamCount() == 0 ? n.unbeamedDurationBeats() != 1 : n.unbeamedDurationBeats() != 0)) {
                    paired = false;
                    break;
                }
                quarter |= n.beamCount() == 0;
                single |= n.beamCount() == 1;
                paired |= n.beamCount() == 2;
            }
            if (!paired || !quarter && !single && !isolated) continue;
            int a = first.staffStep() > notes.get(i + 1).staffStep() ? i : i + 1;
            int b = notes.get(i + 2).staffStep() > notes.get(i + 3).staffStep() ? i + 2 : i + 3;
            int c = a == i ? i + 1 : i;
            int d = b == i + 2 ? i + 3 : i + 2;
            int steps = notes.get(a).staffStep() - notes.get(c).staffStep();
            if (steps < 2 || steps > 6 || notes.get(a).staffStep() != notes.get(b).staffStep()
                    || notes.get(c).staffStep() != notes.get(d).staffStep()) continue;
            var u = printed.get(a).head(); var v = printed.get(b).head();
            var l = printed.get(c).head(); var r = printed.get(d).head();
            float gap = (l.centerY() - u.centerY() + r.centerY() - v.centerY()) / steps;
            if (gap < 9 || gap > 24 || gap < printed.get(a).staffGap() * .78f
                    || gap > printed.get(a).staffGap() * 1.25f
                    || i > 0 && u.centerX() - printed.get(i - 1).head().centerX() < gap
                        && first.measureIndex() == notes.get(i - 1).measureIndex()
                    || i + 4 < notes.size() && printed.get(i + 4).head().centerX() - v.centerX() < gap
                        && first.measureIndex() == notes.get(i + 4).measureIndex()
                    || !Float.isFinite(gap)) continue;
            boolean inclined = single && !quarter && steps >= 3 && pairedDyadRails(gray, raw, w, h, u, v, l, r, gap);
            int level = inclined ? 2 : sharedDyadLevel(gray, raw, w, h, u, v, l, r, gap, isolated, 48);
            if (level == 0 || level == 1 && quarter || level == 2 && !single && !quarter) continue;
            for (int j = i; j <= i + 3; j++) {
                notes.set(j, notes.get(j).withBeamAndStem(level, 1, 0));
                repaired.put(printed.get(j).head(), level);
            }
            if (inclined && i + 5 < notes.size() && notes.get(i + 5).measureIndex() == first.measureIndex()
                    && (i + 6 == notes.size() || notes.get(i + 6).measureIndex() != first.measureIndex())) {
                int top = notes.get(i + 4).staffStep() > notes.get(i + 5).staffStep() ? i + 4 : i + 5;
                int bottom = top == i + 4 ? i + 5 : i + 4;
                var high = notes.get(top);
                var low = notes.get(bottom);
                var upper = printed.get(top).head();
                var lower = printed.get(bottom).head();
                float lastGap = (lower.centerY() - upper.centerY()) * 2 / steps;
                if (high.staffStep() == notes.get(a).staffStep() && low.staffStep() == notes.get(c).staffStep()
                        && regularDenseBeamHead(high) && regularDenseBeamHead(low)
                        && high.staffCount() == 1 && low.staffCount() == 1
                        && high.stemDirection() == 1 && low.stemDirection() == 1
                        && high.beamCount() == 2 && low.beamCount() == 2
                        && lastGap >= gap * .90f && lastGap <= gap * 1.12f
                        && upper.centerX() - v.centerX() > 4 * gap
                        && detachedDyadEighth(gray, raw, w, h, upper, lower, lastGap,
                                (v.centerY() - u.centerY()) / (v.centerX() - u.centerX()))) {
                    notes.set(top, high.withBeamAndStem(1, 1));
                    notes.set(bottom, low.withBeamAndStem(1, 1));
                    repaired.put(upper, 1);
                    repaired.put(lower, 1);
                }
            }
            i++;
        }
        alignBeamedDyadPairs(printed, notes, gray, raw, w, h, repaired);
        dyadRestPairs(printed, notes, bars, existing, recovered, labels, gray, raw, w, h, repaired);
        inclinedHookPairs(printed, notes, gray, raw, w, h, admissions, routes);
        inclinedDottedStacks(printed, notes, gray, raw, w, h, admissions, routes);
        restoreOppositeDyadHooks(printed, notes, gray, raw, w, h, repaired);
        alignInclinedStaccatos(printed, notes, gray, raw, w, h);
        return repaired;
    }

    /** A long unbroken outer flag crosses two open spaces on the same shaft. */
    private static boolean detachedDyadEighth(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, float slope) {
        return detachedDyadEighth(gray, raw, w, h, upper, lower, gap, slope, 0);
    }

    private static boolean detachedDyadEighth(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, float slope, float offset) {
        int x = dyadShaftTip(gray, raw, w, h, upper, lower, gap, slope);
        if (x < 2 * gap || x + 2 * gap >= w) return false;
        float lean = (upper.centerX() - lower.centerX()) / (lower.centerY() - upper.centerY());
        // Sample the flag in the open spaces when the stem ends on a line.
        int top = Math.round(upper.centerY() - (3.25f + offset) * gap);
        x += Math.round(lean * offset * gap);
        return singleDyadHook(gray, raw, w, top, x, lean, gap);
    }

    private static boolean singleDyadHook(byte[] gray, byte[] raw, int w, int top, int x,
            float lean, float gap) {
        for (int space = 0; space < 3; space++) {
            int clear = 0;
            int start = Math.round((.61f + space * .94f) * gap);
            int stop = Math.round((.92f + space * .94f) * gap);
            for (int row = start; row <= stop; row++) {
                int at = (top + row) * w + x - Math.round(row * lean);
                int left = at + Math.round(.37f * gap), right = at + Math.round(.47f * gap);
                int mid = (left + right) >>> 1;
                if ((gray[mid] & 255) < 162 || (raw[mid] & 255) < 115
                        || Math.min(gray[left] & 255, gray[right] & 255) < 162
                        || Math.min(raw[left] & 255, raw[right] & 255) < 115) continue;
                if (space == 0) clear++;
                else for (int col = Math.round(.62f * gap); col <= Math.round(1.15f * gap); col++) {
                    if ((gray[at + col] & 255) < 125 && (raw[at + col] & 255) < 125) {
                        clear++;
                        break;
                    }
                }
            }
            if (clear < .60f * (stop - start + 1)) return false;
        }
        int root = 0;
        for (int row = Math.round(.98f * gap); row <= Math.round(1.28f * gap); row++) {
            int at = (top + row) * w + x - Math.round(row * lean) + Math.round(.35f * gap);
            if ((gray[at] & 255) < 95 && (raw[at] & 255) < 95) root++;
        }
        return root >= .23f * gap;
    }

    // A short row can have nearly level beams but substantially leaning stems.
    // Fit each shaft to the pixels independently of the staff slope.
    static int sharedDyadLevel(byte[] gray, byte[] raw, int w, int h,
            Component u, Component v, Component l, Component r, float gap, boolean isolated, int firstFraction) {
        return sharedDyadLevel(gray, raw, w, h, u, v, l, r, gap, isolated, firstFraction, 132);
    }

    static int sharedDyadLevel(byte[] gray, byte[] raw, int w, int h,
            Component u, Component v, Component l, Component r, float gap, boolean isolated, int firstFraction, int threshold) {
        float span = v.centerX() - u.centerX();
        if (span < 1.72f * gap || span > 6.5f * gap || Math.abs(v.centerY() - u.centerY()) > span * .22f
                || Math.abs((v.centerY() - u.centerY()) - (r.centerY() - l.centerY())) > .24f * gap) return 0;
        var a = fittedDyadShaft(gray, raw, w, h, u, l, gap, firstFraction);
        if (a == null) return 0;
        var b = fittedDyadShaft(gray, raw, w, h, v, r, gap, firstFraction);
        if (b == null || Math.abs(a.lean() - b.lean()) > .10f
                || Math.abs(b.x() - a.x() - span) > .32f * gap) return 0;
        int pad = Math.max(2, Math.round(.25f * gap));
        int count = b.x() - a.x() - 2 * pad + 1;
        int single = 0, paired = 0, missing = 0;
        for (int x = a.x() + pad; x <= b.x() - pad; x++) {
            float y = u.centerY() + (v.centerY() - u.centerY()) * (x - a.x()) / (b.x() - a.x());
            if (twoDyadBands(gray, raw, w, x, y, gap, threshold)) {
                paired++;
                missing = 0;
            } else if (isolated && span > 3.6f * gap && singleDyadBand(gray, w, x, y, gap)
                    && singleDyadBand(raw, w, x, y, gap)) {
                single++;
                missing = 0;
            } else if (++missing > gap * .2f) return 0;
        }
        if (paired >= count * .90f) return 2;
        return paired == 0 && single >= count * .95f ? 1 : 0;
    }

    // A rest belongs to the whole chord. It need not prevent the heads
    // on a single continuous shaft from sharing the upper head's beam.
    static void alignBeamedDyadPairs(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h, Map<Component, Integer> repaired) {
        for (int i = 0; i + 3 < notes.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.measureIndex() != notes.get(i+3).measureIndex()
                    || first.beamCount() < 1 || first.beamCount() > 2) continue;
            int a = first.staffStep() > notes.get(i+1).staffStep() ? i : i+1;
            int b = notes.get(i+2).staffStep() > notes.get(i+3).staffStep() ? i+2 : i+3;
            int c = a == i ? i+1 : i, d = b == i+2 ? i+3 : i+2;
            var u = notes.get(a); var v = notes.get(b);
            var l = notes.get(c); var r = notes.get(d);
            if (l.beamCount()==2 && u.beamCount()==1 && v.beamCount()==1 && r.beamCount()==1
                    && u.staffCount()==1 && l.staffCount()==1 && v.staffCount()==1 && r.staffCount()==1
                    && plainStemMember(u) && plainStemMember(l) && plainStemMember(v) && plainStemMember(r)
                    && u.stemDirection()==1 && v.stemDirection()==1
                    && u.leadingRestBeats()==l.leadingRestBeats() && v.followingRestBeats()==r.followingRestBeats()
                    && NoteOrnament.tremoloBeams(l.articulations())==0
                    && sharedSingleStem(printed.get(a).head(), printed.get(c).head(),
                            printed.get(b).head(), printed.get(d).head(), u.staffStep()-l.staffStep(),
                            v.staffStep()-r.staffStep(), gray, raw, w, h)) {
                notes.set(c,l.withBeamAndStem(1,1,0));
                repaired.put(printed.get(c).head(),1);
                continue;
            }
            if (u.staffStep() != v.staffStep() || l.staffStep() != r.staffStep()
                    || u.staffStep() - l.staffStep() < 2 || u.staffStep() - l.staffStep() > 6
                    || v.beamCount() != 2 || r.beamCount() != 1 || l.beamCount() != 1
                    || u.beamCount() != 1 && u.beamCount() != 2
                    || u.leadingRestBeats() != l.leadingRestBeats() || v.followingRestBeats() != r.followingRestBeats()
                    || !unopposedDyadMember(u) || !unopposedDyadMember(v) || !unopposedDyadMember(l) || !unopposedDyadMember(r)
                    || u.followingRestBeats() != 0 || l.followingRestBeats() != 0
                    || v.leadingRestBeats() != 0 || r.leadingRestBeats() != 0) continue;
            var top = printed.get(a).head(); var low = printed.get(c).head();
            var next = printed.get(b).head(); var last = printed.get(d).head();
            float gap = printed.get(a).staffGap();
            if (!(gap >= 9 && gap <= 24) || next.centerX() - top.centerX() < 1.8f * gap
                    || next.centerX() - top.centerX() > 4.5f * gap
                    || i > 0 && first.measureIndex() == notes.get(i-1).measureIndex()
                            && top.centerX() - printed.get(i-1).head().centerX() < gap
                    || i+4 < notes.size() && first.measureIndex() == notes.get(i+4).measureIndex()
                            && printed.get(i+4).head().centerX() - next.centerX() < gap) continue;
            var firstStem = attachedRawStem(raw, w, h, low, gap);
            var lastStem = attachedRawStem(raw, w, h, last, gap);
            if (firstStem != null && firstStem[2] > 0 || lastStem != null && lastStem[2] > 0) continue;
            if (u.beamCount() == 2) {
                if (u.leadingRestBeats() == 0 && v.followingRestBeats() == 0
                        || sharedDyadLevel(gray, raw, w, h, top, next, low, last, gap, false, 32) != 2) continue;
            } else {
                var left = fittedDyadShaft(gray, raw, w, h, top, low, gap, 32);
                var right = fittedDyadShaft(gray, raw, w, h, next, last, gap, 32);
                if (left == null || right == null || Math.abs(left.lean() - right.lean()) > .10f
                        || !backwardDyadBands(gray, raw, w, left.x(), right.x(), top.centerY(), next.centerY(), gap)) continue;
            }
            for (int j = i; j < i + 4; j++) {
                int level = j < i+2 ? u.beamCount() : 2;
                notes.set(j, notes.get(j).withBeamAndStem(level, 1, 0));
                repaired.put(printed.get(j).head(), level);
            }
            i += 3;
        }
    }

    static boolean unopposedDyadMember(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.stemDirection() >= 0 && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && n.unbeamedDurationBeats() == 0
                && NoteOrnament.tremoloBeams(n.articulations()) == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && n.tupletDivisor() == 1 && n.augmentationDots() == 0
                && !ScoreNoteTiming.grace(n);
    }

    private static boolean backwardDyadBands(byte[] gray, byte[] raw, int w, int a, int b,
            float ay, float by, float gap) {
        if (b-a < 1.65f * gap || Math.abs(by-ay) > .22f * (b-a)) return false;
        int pad = Math.round(.25f*gap), hook = 0, single = 0, missing = 0;
        for (int x = a+pad; x <= b-pad; x++) {
            float y = ay + (by-ay)*(x-a)/(b-a);
            if (twoDyadBands(gray, raw, w, x, y, gap, 132)) {
                if (b-x > 1.1f * gap) return false;
                hook++;
            } else if (hook == 0 && singleDyadBand(gray, w, x, y, gap)
                    && singleDyadBand(raw, w, x, y, gap)) single++;
            else if (++missing > .16f*gap) return false;
        }
        return single >= .8f * gap && hook >= .28f * gap;
    }

    private static boolean sharedSingleStem(Component a, Component low, Component b, Component bottom,
            int first, int second, byte[] gray, byte[] raw, int w, int h) {
        if (first<2 || first>6 || second<2 || second>6) return false;
        float g=2*(low.centerY()-a.centerY()+bottom.centerY()-b.centerY())/(first+second);
        if (!(g>=8 && g<=28 && Math.abs(low.centerY()-a.centerY()-first*.5f*g)<=.23f*g
                && b.centerX()-a.centerX()>=2*g && b.centerX()-a.centerX()<=5*g)) return false;
        var left=fittedDyadShaft(gray,raw,w,h,a,low,g,32,2.75f);
        var right=fittedDyadShaft(gray,raw,w,h,b,bottom,g,32,2.75f);
        return left!=null && right!=null && Math.abs(left.lean()-right.lean())<=.10f
                && Math.abs(right.x()-left.x()-(b.centerX()-a.centerX()))<=.32f*g
                && loneDyadRail(gray,w,h,left.x(),right.x(),a.centerY(),b.centerY(),g)
                && loneDyadRail(raw,w,h,left.x(),right.x(),a.centerY(),b.centerY(),g);
    }

    // Count the interior of each column, including both hook zones. An
    // isolated second stroke may be short despite one continuous full beam.
    static boolean loneDyadRail(byte[] pixels, int w, int h, int left, int right,
            float ay, float by, float g) {
        if (!(g>=8 && g<=28 && left>=0 && right<w && right-left>=2*g && right-left<=5*g
                && Math.min(ay,by)>4.5f*g && Math.max(ay,by)<h && Math.abs(ay-by)<=1.5f*g)
                || pixels==null || pixels.length!=(long)w*h) return false;
        int pad=Math.round(.32f*g);
        float limit=148*restPaper(pixels,w,h,left,right,(ay+by)*.5f-2.8f*g,g);
        int missing=0;
        float previous=Float.NaN;
        for (int x=left+pad;x<=right-pad;x++) {
            float y=ay+(by-ay)*(x-left)/(right-left);
            int start=Math.round(y-4.4f*g), bottom=Math.round(y-1.18f*g), ink=0;
            boolean seen=false;
            for (int row=start;row<=bottom+1;row++) {
                if (row<=bottom && (pixels[row*w+x]&255)<limit) { ink++; continue; }
                if (ink>=.4f*g) {
                    float center=row-(ink+1)*.5f;
                    if (seen || row-ink<=start || row>bottom || ink>Math.ceil(.91f*g)
                            || Math.abs(y-center-3.3f*g)>.67f*g
                            || Math.abs(center-previous)>.21f*g) return false;
                    previous=center;
                    seen=true;
                }
                ink=0;
            }
            if (!seen && ++missing>.1f*g) return false;
        }
        return true;
    }

    private static boolean singleDyadBand(byte[] gray, int w, int x, float y, float gap) {
        int top = Math.round(y - 4 * gap), bottom = Math.round(y - 1.35f * gap);
        int start = top, bands = 0;
        for (int row = top; row <= bottom; row++) {
            if ((gray[row * w + x] & 255) < 125) continue;
            if (row - start >= .40f * gap) {
                if (start == top || row - start > .92f * gap
                        || Math.abs(y - .5f * (row + start) - 3.24f * gap) > .5f * gap) return false;
                bands++;
            }
            start = row + 1;
        }
        return bands == 1 && bottom - start < .36f * gap;
    }

    static DyadShaft fittedDyadShaft(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, int firstFraction) {
        return fittedDyadShaft(gray, raw, w, h, upper, lower, gap, firstFraction, 3.25f);
    }

    static DyadShaft fittedDyadShaft(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, int firstFraction, float reach) {
        return fittedDyadShaft(gray, raw, w, h, upper, lower, gap, firstFraction, reach, 135);
    }

    static DyadShaft fittedDyadShaft(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, int firstFraction, float reach, int threshold) {
        if (upper.centerY() < 4.1f * gap || lower.centerY() > h - 1
                || upper.centerX() < 2 * gap || upper.centerX() + 2 * gap >= w
                || lower.centerY() - upper.centerY() < .8f * gap
                || Math.abs(upper.centerX() - lower.centerX()) > .4f * gap) return null;
        int top = Math.round(upper.centerY() - gap * reach), end = Math.round(lower.centerY());
        int rows = end - top + 1;
        int best = 0;
        DyadShaft hit = null;
        for (int step = -7; step <= 7; step++) {
            float lean = step * .025f;
            if (Math.abs(lower.centerX() - upper.centerX() + lean * (lower.centerY() - upper.centerY())) > .29f * gap)
                continue;
            for (int fraction = firstFraction; fraction <= 64; fraction += 8) {
                int x = Math.round(upper.centerX() + gap * (fraction * .01f + lean * reach));
                int total = 0, missing = 0;
                for (int y = top; y <= end; y++) {
                    int at = y * w + x - Math.round(lean * (y - top));
                    int value = Math.max(gray[at] & 255, raw[at] & 255);
                    if (value < threshold) {
                        total++;
                        missing = 0;
                    } else if (++missing > .22f * gap) break;
                }
                if (total > best && total >= .88f * rows) {
                    hit = new DyadShaft(x, lean);
                    best = total;
                }
            }
        }
        return hit;
    }

    private static void restoreOppositeDyadHooks(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h, Map<Component, Integer> repaired) {
        outer: for (int i = 0; i+5 < notes.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.beamCount() != 2
                    || notes.get(i+5).measureIndex() != first.measureIndex()) continue;
            float gap = printed.get(i).staffGap();
            if (!(gap >= 8 && gap <= 22)) continue;
            for (int j = i; j < i+6; j++) {
                var n = notes.get(j);
                if (n.staffCount() != 1 || n.stemDirection() != 1 || n.beamCount() != (j < i+2 ? 2 : 1)
                        || !regularDenseBeamHead(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue outer;
                if ((j-i)%2 == 1 && (Math.abs(printed.get(j).head().centerX() - printed.get(j-1).head().centerX()) > .35f*gap
                        || Math.abs(n.staffStep() - notes.get(j-1).staffStep()) < 1)) continue outer;
            }
            int[][] shafts = new int[3][];
            for (int j = 0; j < 3; j++) {
                var a = attachedRawStem(raw, w, h, printed.get(i+2*j).head(), gap);
                var b = attachedRawStem(raw, w, h, printed.get(i+2*j+1).head(), gap);
                if (a == null || b == null || a[2] != b[2] || Math.abs(a[0]-b[0]) > .2f*gap
                        || Math.abs(a[1]-b[1]) > .18f*gap) continue outer;
                shafts[j] = a[0] >= b[0] ? a : b;
            }
            if (!StemOwnedBeamlet.oppositeHooks(gray,w,h,shafts[0],shafts[1],shafts[2],gap)
                    || !StemOwnedBeamlet.oppositeHooks(raw,w,h,shafts[0],shafts[1],shafts[2],gap)) continue;
            for (int j = i+4; j < i+6; j++) {
                notes.set(j, notes.get(j).withBeamCount(2));
                repaired.put(printed.get(j).head(), 2);
            }
            i += 5;
        }
    }

    static boolean pairedDyadRails(byte[] gray, byte[] raw, int w, int h,
            Component u, Component v, Component l, Component r, float gap) {
        float advance = v.centerX() - u.centerX();
        if (advance < 2.5f * gap || advance > 5f * gap) return false;
        float slope = (v.centerY() - u.centerY()) / advance;
        if (Math.abs(slope) < .10f || Math.abs(slope) > .36f
                || Math.abs(r.centerY() - l.centerY() - slope * advance) > .24f * gap) return false;
        int x1 = dyadShaftTip(gray, raw, w, h, u, l, gap, slope);
        int x2 = dyadShaftTip(gray, raw, w, h, v, r, gap, slope);
        if (x1 < 0 || x2 < 0 || Math.abs(x2 - x1 - advance) > .38f * gap) return false;
        int inset = Math.round(gap * .28f);
        int outside = Math.round(.65f * gap);
        if (x1 < outside || x2 + outside >= w) return false;
        int supported = 0, missing = 0;
        for (int x = x1 + inset; x <= x2 - inset; x++) {
            float y = u.centerY() + (v.centerY() - u.centerY()) * (x - x1) / (x2 - x1);
            if (inclinedDyadBands(gray, raw, w, x, y, gap)) {
                supported++;
                missing = 0;
            } else if (++missing > gap * .18f) return false;
        }
        return supported >= (x2 - x1 - 2 * inset + 1) * .88f
                && !inclinedDyadBands(gray, raw, w, x1 - outside, u.centerY(), gap)
                && !inclinedDyadBands(gray, raw, w, x2 + outside, v.centerY(), gap);
    }

    // A faded seam can remain lighter than both beam cores even where it
    // never reaches the paper threshold. Sample the same row on both planes.
    private static boolean inclinedDyadBands(byte[] gray, byte[] raw, int w, int x, float y, float gap) {
        if (twoDyadBands(gray, raw, w, x, y, gap)) return true;
        int inner = Math.round(.28f * gap), outer = Math.round(.47f * gap);
        for (int row = Math.round(y - 2.88f * gap); row <= Math.round(y - 2.52f * gap); row++) {
            int at = row * w + x;
            int a = gray[at] & 255, b = raw[at] & 255;
            if (a < 90 || b < 70) continue;
            boolean pair = true;
            for (int k = inner; k <= outer; k++) {
                int d = k * w;
                if (Math.max(gray[at - d] & 255, gray[at + d] & 255) > Math.min(90, a - 54)
                        || Math.max(raw[at - d] & 255, raw[at + d] & 255) > Math.min(90, b - 40)) {
                    pair = false;
                    break;
                }
            }
            if (pair) return true;
        }
        return false;
    }

    private static boolean twoDyadBands(byte[] gray, byte[] raw, int w, int x, float y, float gap) {
        return twoDyadBands(gray, raw, w, x, y, gap, 132);
    }

    private static boolean twoDyadBands(byte[] gray, byte[] raw, int w, int x, float y, float gap, int threshold) {
        return twoDyadBands(gray, raw, w, x, y, gap, threshold, 1.5f);
    }

    static boolean twoDyadBands(byte[] gray, byte[] raw, int w, int x, float y, float gap, int threshold, float clearance) {
        int top = Math.round(y - 4 * gap), bottom = Math.round(y - clearance * gap);
        int start = top, end = -1, bands = 0;
        boolean seam = false;
        for (int row = top; row <= bottom; row++) {
            int at = row * w + x;
            int a = gray[at] & 255, b = raw[at] & 255;
            if (a < threshold && b < threshold) continue;
            int thickness = row - start;
            if (thickness >= .42f * gap) {
                if (thickness > .88f * gap || start == top
                        || end >= 0 && (!seam || start - end < .11f * gap || start - end > .58f * gap))
                    return false;
                end = row;
                bands++;
            }
            if (bands == 1 && a >= threshold && b >= threshold) seam = true;
            start = row + 1;
        }
        return bands == 2;
    }

    private static int dyadShaftTip(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap, float slope) {
        float rise = lower.centerY() - upper.centerY();
        if (rise < 1.25f * gap || upper.centerY() < 4.1f * gap || lower.centerY() >= h - 1) return -1;
        float lean = (upper.centerX() - lower.centerX()) / rise;
        if (Math.abs(lean) > .26f || slope * lean <= 0) return -1;
        int x = Math.round(upper.centerX() + gap * .55f + lean * 3.25f * gap);
        int top = Math.round(upper.centerY() - 3.25f * gap), bottom = Math.round(lower.centerY());
        int pad = Math.round(gap * .17f);
        int rows = 0, missing = 0;
        for (int y = top; y <= bottom; y++) {
            int axis = x - Math.round(lean * (y - top));
            if (axis - pad < 0 || axis + pad >= w) return -1;
            int at = y * w + axis - pad;
            boolean ink = false;
            for (int j = 0; j <= pad * 2; j++, at++)
                if ((gray[at] & 255) < 140 && (raw[at] & 255) < 140) { ink = true; break; }
            if (ink) { rows++; missing = 0; }
            else if (++missing > .22f * gap) return -1;
        }
        return rows >= .94f * (bottom - top + 1) ? x : -1;
    }

    // Both eighth rests must be printed, even if every beam was read correctly.
    // The first beat's sounded half can be one eighth or two sixteenths.
    // An eighth chord followed by a quarter chord can have a silent slot
    // between attacks. Count columns, not the number of tones in each stack.
    static boolean singleDyadCut(byte[] a, byte[] b, int w, int h, int sx, float lean, int top, float g) {
        if (!(g>=8 && g<=28 && Math.abs(lean)<=.18f)
                || a==b || !sameRaster(a,b) || a.length!=(long)w*h
                || sx<2*g || sx+2*g>=w || top<0 || top+4*g>=h) return false;
        int wing=Math.round(.4f*g), radius=Math.max(1,Math.round(.1f*g));
        // A true flag or second slash also fills a shoulder above or below.
        for (int offset:new int[]{6,22}) {
            int open=0;
            for (int y=top+Math.round((offset-3)*.1f*g);y<=top+(offset+3)*.1f*g;y++) {
                int p=y*w+sx-Math.round((y-top)*lean);
                if ((a[p-wing]&255)>155 && (a[p+wing]&255)>155
                        && (b[p-wing]&255)>110 && (b[p+wing]&255)>110) open++;
            }
            if (open<.16f*g) return false;
        }
        for(int y=top+Math.round(.9f*g);y<=top+1.8f*g;y++){
            int axis=sx-Math.round((y-top)*lean);
            for(int x=axis-1;x<=axis+1;x++)
                for(int slope=4;slope<=8;slope++)
                    if(StemSlashEvidence.finiteCut(a,b,w,x,y,g,wing,radius,slope)
                            && StemSlashEvidence.cutCorner(a,b,w,x,y,wing,1) && StemSlashEvidence.cutCorner(a,b,w,x,y,wing,-1)) return true;
        }
        return false;
    }

    // Accept a detached subdivision only on a continuous bare shaft.
    // A second beam after the intervening rest cannot belong to this chord.
    private static boolean cutBeforeDyadRails(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            int start, MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h, Map<Component,Integer> repaired) {
        var a=notes.get(start);
        var b=notes.get(start+1);
        if (a.staffCount()!=1 || a.beamCount()!=1 || b.beamCount()!=1) return false;
        int high=Math.max(a.staffStep(),b.staffStep()), low=Math.min(a.staffStep(),b.staffStep());
        if (high-low<3 || high-low>6) return false;
        var u=new Component[3];
        var l=new Component[3];
        int[] order=new int[3];
        float span=0;
        for (int k=0;k<3;k++) {
            int i=start+2*k, j=i+1;
            if (notes.get(j).staffStep()==high) {i++;j--;}
            if (notes.get(i).staffStep()!=high || notes.get(j).staffStep()!=low) return false;
            for (int n=start+2*k;n<=start+2*k+1;n++) {
                var e=notes.get(n);
                if (!plainStemMember(e) || e.staffCount()!=1 || e.tiedFromPrevious()
                        || e.beamCount()<1 || e.beamCount()>2) return false;
            }
            order[k]=i;
            u[k]=printed.get(i).head();
            l[k]=printed.get(j).head();
            span+=l[k].centerY()-u[k].centerY();
        }
        float g=2*span/(3*(high-low));
        if (!(g>=8 && g<=28 && u[1].centerX()-u[0].centerX()>=3.6f*g
                && u[1].centerX()-u[0].centerX()<=7*g)) return false;
        for (int k=0;k<3;k++)
            if (Math.abs(l[k].centerY()-u[k].centerY()-span/3)>.22f*g) return false;
        var shaft=fittedDyadShaft(gray,raw,w,h,u[0],l[0],g,32);
        int top=Math.round(u[0].centerY()-3.25f*g);
        if (shaft==null || !singleDyadCut(gray,raw,w,h,shaft.x(),shaft.lean(),top,g)
                || StemSlashEvidence.obliqueDyadCuts(gray,raw,w,h,shaft.x(),shaft.lean(),top,g)) return false;
        boolean rails=sharedDyadLevel(gray,raw,w,h,u[1],u[2],l[1],l[2],g,false,32)==2
                || sharedDyadLevel(gray,raw,w,h,u[1],u[2],l[1],l[2],g,false,32,100)==2;
        if (!rails) for (int i=start+2;i<start+6;i++)
            if (notes.get(i).beamCount()!=2 || NoteOrnament.tremoloBeams(notes.get(i).articulations())!=0)
                return false;
        boolean found=false;
        for (var rest:existing) {
            if (rest.measureIndex()!=a.measureIndex()) continue;
            if (found || rest.durationBeats()!=.5 || rest.kind()!=ScoreRestEvent.Kind.LITERAL
                    || rest.positionInMeasure()<=b.positionInMeasure()
                    || rest.positionInMeasure()>=notes.get(start+2).positionInMeasure()) return false;
            found=true;
        }
        if (!found) {
            float slope=(u[1].centerY()-u[0].centerY())/(u[1].centerX()-u[0].centerX());
            var rest=registeredDyadRest(gray,raw,w,h,g,u[0].centerX()+.85f*g,u[1].centerX(),
                    u[0].centerX(),u[0].centerY()+(high*.5f-2)*g,slope,a.measureIndex(),bar);
            if (rest==null) return false;
            recovered.add(rest);
        }
        for (int k=0;k<(rails?3:1);k++) {
            float pos=notes.get(order[k]).positionInMeasure();
            for (int i=start+2*k;i<=start+2*k+1;i++) {
                var n=notes.get(i);
                var value=n.withBeamAndStem(k==0?0:2,1,k==0?1:0).withPositionInMeasure(pos)
                        .withArticulations(NoteOrnament.withTremolo(n.articulations(),k==0?1:0));
                notes.set(i,value);
                if (k!=0) repaired.put(printed.get(i).head(),2);
            }
        }
        return true;
    }

    private static boolean alternatingChordRests(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            int start, int end, MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h, Map<Component, Integer> repaired) {
        if (end - start < 4 || end - start > 8 || gray == raw || !sameRaster(gray, raw)) return false;
        float gap = printed.get(start).staffGap();
        if (!(gap >= 9 && gap <= 24)) return false;
        int m = notes.get(start).measureIndex();
        float x0 = printed.get(start).head().centerX();
        int split = start + 1;
        while (split < end && printed.get(split).head().centerX() - x0 <= .4f * gap) split++;
        if (split - start < 2 || split - start > 4 || end - split < 2 || end - split > 4) return false;
        float x1 = printed.get(split).head().centerX();
        if (x1 - x0 < 3 * gap || x1 - x0 > 9 * gap) return false;
        // Compare heads on the same staff step. A different first head in the
        // second chord would turn a ledger-line pitch error into a false slope.
        int anchor = -1, common = 0, dissent = -1;
        boolean middleAttached = false, endAttached = false;
        float rise = 0;
        for (int i = start; i < end; i++) {
            var n = notes.get(i);
            var p = printed.get(i);
            if (n.followingRestBeats() == .5) {
                if (i < split) middleAttached = true;
                else endAttached = true;
                n = n.withFollowingRest(0);
            }
            if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.stemDirection() != 1
                    || Math.abs(p.head().centerX() - (i < split ? x0 : x1)) > .4f * gap
                    || Math.abs(p.staffGap() - gap) > gap * .12f) return false;
            if (n.beamCount() != 1 || n.unbeamedDurationBeats() != 0) {
                if (i < split || end - split < 3 || dissent >= 0
                        || !(n.beamCount() == 2 && n.unbeamedDurationBeats() == 0
                                || n.beamCount() == 0 && n.unbeamedDurationBeats() == 1)) return false;
                dissent = i;
            }
            for (int j = start; j < i; j++) {
                if (notes.get(j).staffStep() != n.staffStep()) continue;
                if (i < split || j >= split) return false;
                rise += p.head().centerY() - printed.get(j).head().centerY();
                common++;
                if (anchor < 0 || Math.abs(n.staffStep() - 4) < Math.abs(notes.get(anchor).staffStep() - 4))
                    anchor = j;
            }
        }
        if (common < 2 || middleAttached && endAttached) return false;
        float slope = rise / (common * (x1 - x0));
        float y0 = printed.get(anchor).head().centerY() + (notes.get(anchor).staffStep() * .5f - 2) * gap;
        if (Math.abs(slope) > .20f) return false;
        for (int i = start; i < end; i++) {
            var head = printed.get(i).head();
            float y = head.centerY() + (notes.get(i).staffStep() * .5f - 2) * gap;
            if (Math.abs(y - y0 - (head.centerX() - x0) * slope) > .4f * gap) return false;
        }
        var inner = registeredDyadRest(gray, raw, w, h, gap, x0 + .85f * gap, x1, x0, y0, slope, m, bar);
        if (inner == null) return false;
        var tail = registeredDyadRest(gray, raw, w, h, gap, x1 + .85f * gap,
                Math.min(bar.right() * w, x1 + 6 * gap), x0, y0, slope, m, bar);
        if (tail == null) return false;
        float width = (bar.right() - bar.left()) * w;
        if (Math.abs((tail.positionInMeasure() - inner.positionInMeasure()) * width - (x1 - x0)) > gap)
            return false;
        boolean middleSeen = false, endSeen = false;
        for (var rest : existing) {
            if (rest.measureIndex() != m) continue;
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5)
                return false;
            float x = rest.positionInMeasure();
            if (!middleSeen && Math.abs(x - inner.positionInMeasure()) * width < .5f * gap) middleSeen = true;
            else if (!endSeen && Math.abs(x - tail.positionInMeasure()) * width < .5f * gap) endSeen = true;
            else return false;
        }
        if (middleSeen && endSeen || middleAttached && !middleSeen || endAttached && !endSeen) return false;
        if (dissent >= 0) {
            Component upper = printed.get(split).head(), lower = upper;
            for (int i = split + 1; i < end; i++) {
                var c = printed.get(i).head();
                if (c.centerY() < upper.centerY()) upper = c;
                if (c.centerY() > lower.centerY()) lower = c;
            }
            if (!singleStackFlag(gray, raw, w, h, upper, lower, gap)) return false;
            notes.set(dissent, notes.get(dissent).withBeamAndStem(1, 1, 0));
            repaired.put(printed.get(dissent).head(), 1);
        }
        if (!middleSeen) recovered.add(inner);
        if (!endSeen) recovered.add(tail);
        alignChordAttack(notes, start, split);
        alignChordAttack(notes, split, end);
        for (int i = start; i < end; i++) notes.set(i, notes.get(i).withFollowingRest(.5f));
        return true;
    }

    private static boolean singleStackFlag(byte[] gray, byte[] raw, int w, int h,
            Component upper, Component lower, float gap) {
        var shaft = fittedDyadShaft(gray, raw, w, h, upper, lower, gap, 32, 2.5f);
        if (shaft == null) return false;
        // On a small staff a single pixel can move a sample onto a rule.
        // Check the adjacent integer scale on the same fitted stem.
        int x = shaft.x() + Math.round(gap * shaft.lean());
        return singleDyadHook(gray, raw, w, Math.round(upper.centerY() - 3.5f * gap), x, shaft.lean(), gap)
                || singleDyadHook(gray, raw, w, Math.round(upper.centerY() - 3.6f * (int) gap),
                        x, shaft.lean(), (int) gap);
    }

    private static boolean chordGapRest(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            int start, int end, MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (end - start < 4 || end - start > 8 || notes.get(start).beamCount() != 1
                || notes.get(end - 1).beamCount() != 0) return false;
        int split = start;
        while (split < end && notes.get(split).beamCount() == 1) split++;
        if (split - start < 2 || split - start > 4 || end - split < 2 || end - split > 4) return false;
        int m = notes.get(start).measureIndex();
        for (var rest : existing) if (rest.measureIndex() == m) return false;
        float gap = printed.get(start).staffGap();
        if (!(gap >= 7 && gap <= 24)) return false;
        float x0 = printed.get(start).head().centerX(), x1 = printed.get(split).head().centerX();
        if (x1 - x0 < 4 * gap || x1 - x0 > 10 * gap) return false;
        float y0 = 0, y1 = 0;
        for (int i = start; i < end; i++) {
            var n = notes.get(i);
            var p = printed.get(i);
            boolean first = i < split;
            if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.stemDirection() != (first ? 1 : -1) || n.beamCount() != (first ? 1 : 0)
                    || n.unbeamedDurationBeats() != (first ? 0 : 1)
                    || Math.abs(p.head().centerX() - (first ? x0 : x1)) > gap * .34f
                    || Math.abs(p.staffGap() - gap) > gap * .12f) return false;
            float middle = p.head().centerY() + (n.staffStep() * .5f - 2) * gap;
            if (i == start) y0 = middle;
            if (i == split) y1 = middle;
            if (Math.abs(middle - (first ? y0 : y1)) > gap * .40f) return false;
        }
        float slope = (y1 - y0) / (x1 - x0);
        if (Math.abs(slope) > .25f) return false;
        var rest = registeredDyadRest(gray, raw, w, h, gap, x0 + .85f * gap, x1, x0, y0, slope, m, bar);
        if (rest == null) return false;
        var support = FlaggedDyadRests.dyadRest(labels, gray, raw, w, h, gap, x0 + .85f * gap, x1, x0, y0, slope, m, bar, true);
        if (support == null || Math.abs(support.positionInMeasure() - rest.positionInMeasure())
                * (bar.right() - bar.left()) * w > gap * .45f) return false;
        // In narrow bars a few pixels of shaft lean can exceed the normalized
        // onset window. Align only the two proved stacks that cross this limit.
        alignChordAttack(notes, start, split);
        alignChordAttack(notes, split, end);
        recovered.add(rest);
        for (int i = start; i < split; i++) notes.set(i, notes.get(i).withFollowingRest(.5f));
        return true;
    }

    static void alignChordAttack(List<ScoreNoteEvent> notes, int start, int end) {
        float left = notes.get(start).positionInMeasure();
        float right = notes.get(end - 1).positionInMeasure();
        if (right - left <= ScoreNoteTiming.SAME_ONSET_POSITION) return;
        float axis = (left + right) * .5f;
        for (int i = start; i < end; i++) notes.set(i, notes.get(i).withPositionInMeasure(axis));
    }

    private static void dyadRestPairs(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, Map<Component, Integer> repaired) {
        if (labels == null || labels.length != gray.length) return;
        for (int start = 0, end; start < notes.size(); start = end) {
            int m = notes.get(start).measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end-start==6 && m>=0 && m<bars.size() && cutBeforeDyadRails(printed, notes, start,
                    bars.get(m), existing, recovered, gray, raw, w, h, repaired)) continue;
            if (m >= 0 && m < bars.size() && alternatingChordRests(printed, notes, start, end, bars.get(m),
                    existing, recovered, gray, raw, w, h, repaired)) continue;
            if (m >= 0 && m < bars.size() && chordGapRest(printed, notes, start, end, bars.get(m),
                    existing, recovered, labels, gray, raw, w, h)) continue;
            if (end - start >= 7 && end - start <= 10 && m >= 0 && m < bars.size()
                    && notes.get(start).staffCount() == 1) {
                chordAfterSplitDyads(printed.subList(start, end), notes.subList(start, end),
                        bars.get(m), existing, recovered, gray, raw, w, h, repaired);
                continue;
            }
            if (end - start == 2 && m >= 0 && m < bars.size())
                bracketedQuarterDyad(printed, notes, start, bars.get(m), existing, recovered, labels, gray, raw, w, h);
            if (m < 0 || m >= bars.size() || end - start != 4 && end - start != 6
                    || notes.get(start).staffCount() != 1) continue;
            int previous = recovered.size();
            FlaggedDyadRests.dyadRestPair(printed, notes, start, end, bars.get(m), existing, recovered, labels, gray, raw, w, h);
            if (end - start == 6) {
                if (previous != recovered.size()) continue;
                splitDyadSlots(printed.subList(start, end), notes.subList(start, end), bars.get(m),
                        existing, recovered, gray, raw, w, h, repaired);
                continue;
            }
            var pair = printed.subList(start, end);
            var attacks = notes.subList(start, end);
            boolean eighths = attacks.get(0).beamCount() == 1 && attacks.get(1).beamCount() == 1
                    && attacks.get(2).beamCount() == 1 && attacks.get(3).beamCount() == 1;
            // Freshly recovered slots already own both rests. Verify the common
            // shafts here too, without reattaching or duplicating the glyphs.
            if (previous != recovered.size()) {
                if (eighths && singleDyadRail(pair, attacks, gray, raw, w, h, true))
                    alignDyadColumns(attacks);
                continue;
            }
            int slots = dyadRestSlots(attacks, existing);
            boolean anchored = slots == 2;
            if (eighths && slots == 0) continue;
            if (!singleDyadRail(pair, attacks, gray, raw, w, h, anchored)
                    && !(slots == 0 && loneLowerFlag(attacks)
                        && existing.stream().noneMatch(rest -> rest.measureIndex() == m)
                        && verifyDyadRail(pair, attacks, gray, raw, w, h, false, true))) continue;
            // Correct apparent extra flags only after verifying both rest slots.
            var candidate = new ArrayList<ScoreNoteEvent>(4);
            for (var attack : attacks) candidate.add(attack.withBeamAndStem(1, 1, 0));
            if (anchored) {
                for (int j = 0; j < 2; j++)
                    candidate.set(j, candidate.get(j).withLeadingRest(.5f).withFollowingRest(.5f));
            } else {
                // A split onset attaches the intervening glyph to only the later head.
                // Share its ownership provisionally until the opening glyph is proved.
                if (eighths) {
                    for (int j = 0; j < 2; j++)
                        candidate.set(j, candidate.get(j).withFollowingRest(.5f));
                }
                FlaggedDyadRests.dyadRestPair(pair, candidate, 0, 4, bars.get(m), existing, recovered, labels, gray, raw, w, h);
                if (previous == recovered.size()) continue;
            }
            alignDyadColumns(candidate);
            for (int j = 0; j < 4; j++) {
                if (attacks.get(j).beamCount() != 1) repaired.put(pair.get(j).head(), 1);
                attacks.set(j, candidate.get(j));
            }
        }
    }

    // A broad hollow seed over a rest can borrow the upstem of a beamed
    // chord to its left. Only release the stem when both rasters trace
    // it through that chord and its endpoint belongs to the lower head.
    static boolean restHasIndependentStem(DetectedNote d, List<DetectedNote> notes,
            byte[] gray, byte[] raw, int w, int h) {
        float gap = d.staffGap();
        var stem = attachedRawStem(raw, w, h, d.head(), gap);
        if (stem == null) return false;
        if (gray == raw || !sameRaster(gray, raw)
                || d.event().staffCount() != 1 || d.event().unbeamedDurationBeats() != 4
                || d.event().stemDirection() != 0 || stem[2] != 1 || stem[0] >= d.head().minX()
                || d.head().centerX() - stem[0] < .9f * gap || stem[1] - d.head().centerY() < 2 * gap)
            return true;
        Component upper = null, lower = null;
        for (var candidate : notes) {
            var n = candidate.event();
            var head = candidate.head();
            if (n.measureIndex() != d.event().measureIndex()) continue;
            if (n.staffCount() != 1 || n.stemDirection() < 0 || n.beamCount() == 0
                    || stem[0] - head.centerX() < .3f * gap || stem[0] - head.centerX() > .8f * gap)
                continue;
            if (Math.abs(stem[1] - head.centerY()) <= .35f * gap) lower = head;
            else if (head.centerY() < stem[1] - .7f * gap
                    && (upper == null || upper.centerY() > head.centerY())) upper = head;
        }
        if (upper == null || lower == null) return true;
        var shaft = fittedDyadShaft(gray, raw, w, h, upper, lower, gap, 32);
        int top = Math.round(upper.centerY() - 3.25f * gap);
        return shaft == null || top > d.head().centerY()
                || Math.abs(shaft.x() - shaft.lean() * (stem[1] - top) - stem[0]) > .2f * gap;
    }

    // A change of voicing after a rest does not change the two preceding
    // sixteenths. Prove both rest slots, the shared rails and the final shaft.
    private static void chordAfterSplitDyads(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h, Map<Component, Integer> repaired) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        int m = notes.get(0).measureIndex();
        int high = Math.max(notes.get(0).staffStep(), notes.get(1).staffStep());
        int low = Math.min(notes.get(0).staffStep(), notes.get(1).staffStep());
        if (high - low < 2 || high - low > 6) return;
        Component top = printed.get(4).head(), bottom = top;
        float gap = printed.get(0).staffGap();
        if (!(gap >= 9 && gap <= 24)) return;
        int doubleRail = 0, doubledTail = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 1 || n.stemDirection() != 1 || n.beamCount() < 1
                    || n.beamCount() > 2 || n.unbeamedDurationBeats() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.leadingRestBeats() != 0 && (i >= 2 || n.leadingRestBeats() != .5)
                    || n.followingRestBeats() != 0 && (i < 2 || i >= 4 || n.followingRestBeats() != .5)
                    || !regularDenseBeamHead(n.withLeadingRest(0).withFollowingRest(0))) return;
            if (i < 4) {
                if (n.staffStep() != high && n.staffStep() != low
                        || n.staffStep() == notes.get(i ^ 1).staffStep()) return;
                if (n.beamCount() == 2) doubleRail++;
            } else {
                if (n.beamCount() == 2) doubledTail++;
                var head = printed.get(i).head();
                if (Math.abs(head.centerX() - printed.get(4).head().centerX()) > .32f * gap) return;
                if (head.centerY() < top.centerY()) top = head;
                if (head.centerY() > bottom.centerY()) bottom = head;
            }
        }
        if (doubleRail < 2 || doubledTail == notes.size() - 4) return;
        var shaft = fittedDyadShaft(gray, raw, w, h, top, bottom, gap, 32, 2.5f);
        if (shaft == null) return;
        // A tall chord can have a short exposed stem. When tones disagree,
        // register the hook on the continuous shaft through the chord.
        if (doubledTail > 0 && !singleDyadHook(gray, raw, w, Math.round(top.centerY() - 3.1f * gap),
                shaft.x() + Math.round(.6f * gap * shaft.lean()), shaft.lean(), gap)) return;
        int a = notes.get(0).staffStep() == high ? 0 : 1;
        int b = notes.get(2).staffStep() == high ? 2 : 3;
        var u = printed.get(a).head();
        var v = printed.get(b).head();
        var l = printed.get(a ^ 1).head();
        var r = printed.get(b ^ 1).head();
        if (top.centerX() - v.centerX() < gap * 3
                || sharedDyadLevel(gray, raw, w, h, u, v, l, r, gap, false, 32) != 2
                    && sharedDyadLevel(gray, raw, w, h, u, v, l, r, gap, false, 32, 100) != 2) return;
        boolean lead = false, inner = false;
        for (var rest : existing) {
            if (rest.measureIndex() != m) continue;
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || rest.durationBeats() != .5) return;
            float pos = rest.positionInMeasure();
            if (!lead && pos < notes.get(0).positionInMeasure()) lead = true;
            else if (!inner && pos > notes.get(3).positionInMeasure()
                    && pos < notes.get(4).positionInMeasure()) inner = true;
            else return;
        }
        float middle = u.centerY() + (high * .5f - 2) * gap;
        float slope = (v.centerY() - u.centerY()) / (v.centerX() - u.centerX());
        var opening = lead ? null : registeredDyadRest(gray, raw, w, h, gap, bar.left() * w,
                u.centerX(), u.centerX(), middle, slope, m, bar);
        if (!lead && opening == null) return;
        var between = inner ? null : registeredDyadRest(gray, raw, w, h, gap, v.centerX() + .85f * gap,
                top.centerX(), u.centerX(), middle, slope, m, bar);
        if (!inner && between == null && notes.subList(4, notes.size()).stream()
                .anyMatch(n -> n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY))
            between = FlaggedDyadRests.registeredDyadRest(gray, raw, w, h, gap, v.centerX() + .85f * gap,
                    top.centerX(), u.centerX(), middle, slope, m, bar, 1, true, true);
        if (!inner && between == null) return;
        if (opening != null) recovered.add(opening);
        if (between != null) recovered.add(between);
        for (int i = 0; i < 4; i++) {
            var n = notes.get(i);
            if (n.beamCount() != 2) {
                repaired.put(printed.get(i).head(), 2);
                n = n.withBeamAndStem(2, 1, 0);
            }
            notes.set(i, i < 2 ? n.withLeadingRest(.5f) : n.withFollowingRest(.5f));
        }
        alignDyadColumns(notes.subList(0, 4));
        for (int i = 4; i < notes.size(); i++) {
            if (notes.get(i).beamCount() == 1) continue;
            repaired.put(printed.get(i).head(), 1);
            notes.set(i, notes.get(i).withBeamAndStem(1, 1, 0));
        }
        alignChordAttack(notes, 4, notes.size());
    }

    // When two rest slots separate repeated dyads, an incomplete assignment
    // can hide a whole rail on one tone. Verify the opening pair directly at
    // the scale implied by the intervals, then check the detached eighth.
    private static void splitDyadSlots(List<DetectedNote> pair, List<ScoreNoteEvent> notes, MeasureRegion bar,
            List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered, byte[] gray, byte[] raw,
            int w, int h, Map<Component, Integer> repaired) {
        int m = notes.get(0).measureIndex();
        int high = Math.max(notes.get(0).staffStep(), notes.get(1).staffStep());
        int low = Math.min(notes.get(0).staffStep(), notes.get(1).staffStep());
        if (high - low < 2 || high - low > 6) return;
        int mismatch = 0;
        for (int j = 0; j < 6; j++) {
            var n = notes.get(j);
            if (n.staffCount() != 1 || n.stemDirection() < 0 || n.stemDirection() == 0 && notes.get(j ^ 1).stemDirection() != 1 || n.augmentationDots() != 0
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE) != 0 || n.beamCount() > (j < 4 ? 2 : 3)
                    || n.unbeamedDurationBeats() != (n.beamCount() == 0 ? 1 : 0)
                    || n.leadingRestBeats() != 0 && (j > 1 || n.leadingRestBeats() != .5)
                    || n.followingRestBeats() != 0 && (j / 2 != 1 || n.followingRestBeats() != .5)) return;
            if (j < 4 && n.beamCount() != 2) mismatch++;
        }
        if (mismatch > 1 || notes.get(4).beamCount() != 1 && notes.get(5).beamCount() != 1) return;
        boolean lead = false, inner = false;
        for (var rest : existing) {
            if (rest.measureIndex() != m) continue;
            if (rest.staffCount() != 1 || rest.durationBeats() != .5) return;
            float x = rest.positionInMeasure();
            if (x < notes.get(0).positionInMeasure() && !lead) lead = true;
            else if (x > notes.get(3).positionInMeasure() && x < notes.get(4).positionInMeasure() && !inner) inner = true;
            else return;
        }
        if (!inner && (lead || mismatch != 1)) return;
        var u = new Component[3];
        var l = new Component[3];
        for (int k = 0; k < 3; k++) {
            int a = 2 * k;
            int b = a + 1;
            if (notes.get(b).staffStep() == high) { a++; b--; }
            if (notes.get(a).staffStep() != high || notes.get(b).staffStep() != low) return;
            u[k] = pair.get(a).head();
            l[k] = pair.get(b).head();
        }
        float gap = (l[0].centerY() - u[0].centerY() + l[1].centerY() - u[1].centerY()) / (high - low);
        float last = (l[2].centerY() - u[2].centerY()) * 2 / (high - low);
        if (!(gap >= 9 && gap <= 24 && last >= gap * .90f && last <= gap * 1.12f)
                || u[2].centerX() - u[1].centerX() < 3 * gap || Math.abs(u[2].centerX() - l[2].centerX()) > .4f * gap
                || fittedDyadShaft(gray, raw, w, h, u[2], l[2], gap, 32) == null) return;
        // Shading can fill the seam at the ordinary threshold. Require two
        // continuous dark cores with a visible gap and both printed rests.
        if (sharedDyadLevel(gray, raw, w, h, u[0], u[1], l[0], l[1], gap, false, 32) != 2
                && sharedDyadLevel(gray, raw, w, h, u[0], u[1], l[0], l[1], gap, false, 32, 100) != 2
                // A fine oblique shaft may fall between the coarse samples.
                && sharedDyadLevel(gray, raw, w, h, u[0], u[1], l[0], l[1], gap, false, 36) != 2)
            return;
        float slope = (u[1].centerY() - u[0].centerY()) / (u[1].centerX() - u[0].centerX());
        if (notes.get(4).beamCount() != notes.get(5).beamCount()
                && !detachedDyadEighth(gray, raw, w, h, u[2], l[2], gap, slope, .5f)) return;
        if (!lead) {
            var rest = registeredDyadRest(gray, raw, w, h, gap, bar.left() * w, u[0].centerX(), u[0].centerX(),
                    u[0].centerY() + (high * .5f - 2) * gap, slope, m, bar);
            if (rest == null) return;
            if (!inner) {
                var between = registeredDyadRest(gray, raw, w, h, gap, u[1].centerX() + .85f * gap,
                        u[2].centerX(), u[0].centerX(), u[0].centerY() + (high * .5f - 2) * gap, slope, m, bar);
                if (between == null) return;
                recovered.add(between);
            }
            recovered.add(rest);
        }
        for (int j = 0; j < 6; j++) {
            var n = notes.get(j);
            int level = j < 4 ? 2 : 1;
            if (n.beamCount() != level) repaired.put(pair.get(j).head(), level);
            n = n.withBeamAndStem(level, 1, 0);
            if (j < 2) n = n.withLeadingRest(.5f);
            else if (j < 4) n = n.withFollowingRest(.5f);
            notes.set(j, n);
        }
        alignDyadColumns(notes);
    }

    // A proved shared shaft must also stay inside the timing engine's chord window.
    private static void alignDyadColumns(List<ScoreNoteEvent> notes) {
        for (int j = 0; j < notes.size(); j += 2) {
            float x = notes.get(j).positionInMeasure();
            float y = notes.get(j + 1).positionInMeasure();
            if (Math.abs(y - x) <= ScoreNoteTiming.SAME_ONSET_POSITION) continue;
            float axis = (x + y) * .5f;
            notes.set(j, notes.get(j).withPositionInMeasure(axis));
            notes.set(j + 1, notes.get(j + 1).withPositionInMeasure(axis));
        }
    }

    // Count only literal eighths bracketing the first attack, with no competing rest.
    private static int dyadRestSlots(List<ScoreNoteEvent> attacks, List<ScoreRestEvent> existing) {
        int measure = attacks.get(0).measureIndex();
        float first = attacks.get(0).positionInMeasure();
        float end = attacks.get(1).positionInMeasure();
        float next = attacks.get(2).positionInMeasure();
        boolean before = false, between = false;
        for (var rest : existing) {
            if (rest.measureIndex() != measure) continue;
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5) return 0;
            float x = rest.positionInMeasure();
            if (x < first && !before) before = true;
            else if (x > end && x < next && !between) between = true;
            else return 0;
        }
        if (!between) return 0;
        for (int i = 0; i < 4; i++) {
            var a = attacks.get(i);
            if (a.staffCount() != 1 || a.crossStaffBeam() || a.tupletDivisor() != 1
                    || a.leadingRestBeats() != 0 && (!before || i > 1 || a.leadingRestBeats() != .5)
                    || a.followingRestBeats() != 0 && (i > 1 || a.followingRestBeats() != .5)) return 0;
        }
        return before ? 2 : 1;
    }

    // A lower head can inherit extra stripes from the ledger. It may only be
    // reconsidered under a matching upstem, two verified shafts and both rests.
    static boolean loneLowerFlag(List<ScoreNoteEvent> attacks) {
        int extra = -1;
        for (int i = 0; i < 4; i++) {
            var n = attacks.get(i);
            if (n.stemDirection() < 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.unbeamedDurationBeats() != 0 || n.augmentationDots() != 0
                    || !regularDenseBeamHead(n)) return false;
            if (n.beamCount() == 1) continue;
            if (extra >= 0 || n.beamCount() < 2 || n.beamCount() > 3
                    || n.staffStep() >= attacks.get(i ^ 1).staffStep()
                    || attacks.get(i ^ 1).stemDirection() != 1) return false;
            extra = i;
        }
        return extra >= 0;
    }

    private static boolean singleDyadRail(List<DetectedNote> printed, List<ScoreNoteEvent> attacks,
            byte[] gray, byte[] raw, int w, int h, boolean anchored) {
        return verifyDyadRail(printed, attacks, gray, raw, w, h, anchored, false);
    }

    private static boolean verifyDyadRail(List<DetectedNote> printed, List<ScoreNoteEvent> attacks,
            byte[] gray, byte[] raw, int w, int h, boolean anchored, boolean provisional) {
        boolean extra = provisional;
        if (!provisional) for (var attack : attacks) {
            if (attack.beamCount() < 1 || attack.beamCount() > (anchored ? 3 : 2) || attack.stemDirection() != 1
                    || attack.unbeamedDurationBeats() != 0 || attack.augmentationDots() != 0) return false;
            extra |= attack.beamCount() > 1;
        }
        if (!extra && attacks.get(1).positionInMeasure() - attacks.get(0).positionInMeasure()
                        <= ScoreNoteTiming.SAME_ONSET_POSITION
                && attacks.get(3).positionInMeasure() - attacks.get(2).positionInMeasure()
                        <= ScoreNoteTiming.SAME_ONSET_POSITION) return false;
        int a = attacks.get(0).staffStep() > attacks.get(1).staffStep() ? 0 : 1;
        int b = attacks.get(2).staffStep() > attacks.get(3).staffStep() ? 2 : 3;
        int steps = attacks.get(a).staffStep() - attacks.get(1 - a).staffStep();
        int shift = attacks.get(b).staffStep() - attacks.get(a).staffStep();
        if (steps < 2 || steps > 6 || steps + shift < 2 || steps + shift > 6
                || shift != 0 && (extra && !anchored || Math.abs(shift) != 1)
                || attacks.get(1 - a).staffStep() != attacks.get(5 - b).staffStep()) return false;
        var u = printed.get(a).head();
        var v = printed.get(b).head();
        var l = printed.get(1 - a).head();
        var r = printed.get(5 - b).head();
        float gap = (l.centerY() - u.centerY()) / steps + (r.centerY() - v.centerY()) / (steps + shift);
        float staff = printed.get(a).staffGap();
        float span = v.centerX() - u.centerX();
        if (!(gap >= 9 && gap <= 24 && span >= 3 * gap && span <= 7 * gap)) return false;
        float slope = (v.centerY() - u.centerY()) / span;
        if (Math.abs(slope) > .22f) return false;
        // A coarse frame can follow a neighboring rule. Require local line
        // spacing to corroborate the head separation before overriding it.
        if (!(staff >= .80f * gap && staff <= 1.25f * gap)) {
            staff = dyadRuleGap(gray, raw, w, h, u.centerX(), u.centerY(), v.centerX(), gap, slope,
                    attacks.get(a).staffStep());
            if (!(staff >= 9 && staff <= 24 && Math.abs(staff - gap) < .12f * gap)) return false;
        }
        if (!extra || provisional) {
            // A moving upper tone changes stem length, not staff slope. Follow
            // the stationary lower pair and verify the single beam on both planes.
            if (Math.abs(v.centerY() - u.centerY() - (r.centerY() - l.centerY()) + shift * .5f * gap) > .24f * gap)
                return false;
            var first = fittedDyadShaft(gray, raw, w, h, u, l, gap, 32, 2.25f);
            var last = fittedDyadShaft(gray, raw, w, h, v, r, gap, 32, 2.25f);
            if (first == null || last == null || Math.abs(first.lean() - last.lean()) > .10f
                    || Math.abs(last.x() - first.x() - span) > .32f * gap) return false;
            float end = u.centerY() + r.centerY() - l.centerY();
            return singleBeamCore(gray, w, h, first.x(), last.x(), u.centerY(), end, gap, 2.8f)
                    && singleBeamCore(raw, w, h, first.x(), last.x(), u.centerY(), end, gap, 2.8f);
        }
        int level = sharedDyadLevel(gray, raw, w, h, u, v, l, r, gap, true, 32);
        if (level == 0 && staff != gap)
            level = sharedDyadLevel(gray, raw, w, h, u, v, l, r, staff, true, 32);
        if (level != 0) return level == 1;
        if (staff < 9 || staff > 24 || span < 3.6f * staff || span > 6.5f * staff
                || Math.abs(v.centerY() - u.centerY() - (r.centerY() - l.centerY()) + shift * .5f * staff) > .24f * staff) return false;
        // Close-set beams can terminate a space below the conventional stem tip.
        // Require two complete stems and a single thick band on both rasters.
        // The caller must still verify both intervening rest slots.
        if (!anchored && shift == 0 && steps >= 4) {
            var aTip = fittedDyadShaft(gray, raw, w, h, u, l, gap, 32, 2.25f);
            var bTip = fittedDyadShaft(gray, raw, w, h, v, r, gap, 32, 2.25f);
            if (aTip != null && bTip != null && Math.abs(aTip.lean() - bTip.lean()) <= .10f
                    && Math.abs(bTip.x() - aTip.x() - span) <= .32f * gap) {
                float y0 = u.centerY() + slope * (aTip.x() - u.centerX());
                float y1 = v.centerY() + slope * (bTip.x() - v.centerX());
                if (singleBeamCore(gray, w, h, aTip.x(), bTip.x(), y0, y1, gap, 2.25f)
                        && singleBeamCore(raw, w, h, aTip.x(), bTip.x(), y0, y1, gap, 2.25f)) return true;
            }
        }
        var left = fittedDyadShaft(gray, raw, w, h, u, l, staff, 32);
        var right = fittedDyadShaft(gray, raw, w, h, v, r, staff, 32);
        // A thin shaft can split between adjacent pixels on a reduced scan.
        // Only reconsider it between two literal eighth rests, with the other
        // stem and the single shared beam still independently visible.
        if (anchored && steps == 2 && shift == 0 && (left == null) != (right == null)) {
            float y = (u.centerY() + v.centerY()) * .5f - 2 * staff;
            float paper = Math.min(restPaper(gray,w,h,u.centerX(),v.centerX(),y,staff),
                    restPaper(raw,w,h,u.centerX(),v.centerX(),y,staff));
            int limit = Math.min(184, Math.round(190 * paper));
            if (limit > 135) {
                if (left == null) left = fittedDyadShaft(gray,raw,w,h,u,l,staff,32,2.9f,limit);
                else right = fittedDyadShaft(gray,raw,w,h,v,r,staff,32,2.9f,limit);
            }
        }
        if (left == null || right == null || Math.abs(left.lean() - right.lean()) > .10f
                || Math.abs(right.x() - left.x() - span) > .32f * staff) return false;
        // Project the sloping staff to the two measured stem tips.
        float y0 = anchored ? u.centerY() + slope * (left.x() - u.centerX()) : u.centerY();
        float y1 = anchored ? v.centerY() + slope * (right.x() - v.centerX()) : v.centerY();
        return singleBeamCore(gray, w, h, left.x(), right.x(), y0, y1, staff)
                && singleBeamCore(raw, w, h, left.x(), right.x(), y0, y1, staff);
    }

    // In a shaded photograph a thin staff line can merge into the beam at
    // a fixed threshold. Count continuous dark bands relative to local paper.
    static boolean singleBeamCore(byte[] plane, int w, int h, int left, int right,
            float y0, float y1, float gap) {
        return singleBeamCore(plane, w, h, left, right, y0, y1, gap, 3.2f);
    }

    static boolean singleBeamCore(byte[] plane, int w, int h, int left, int right,
            float y0, float y1, float gap, float reach) {
        int inset = Math.round(.35f * gap);
        int count = right - left - 2 * inset + 1;
        if (count < 2 * gap || left < 0 || right >= w || Math.min(y0, y1) < 4.5f * gap
                || Math.max(y0, y1) >= h) return false;
        float threshold = 132 * restPaper(plane, w, h, left, right, (y0 + y1) * .5f - 2.5f * gap, gap);
        int first = Math.round(-4.4f * gap), last = Math.round(-1.15f * gap);
        int start = first, bands = 0;
        float slope = (y1 - y0) / (right - left);
        for (int row = first; row <= last; row++) {
            int ink = 0;
            for (int x = left + inset; x <= right - inset; x++) {
                int y = Math.round(y0 + slope * (x - left)) + row;
                if ((plane[y * w + x] & 255) < threshold) ink++;
            }
            if (ink >= .85f * count) continue;
            int extent = row - start;
            if (extent >= .30f * gap) {
                // Count whole pixel rows at the outer antialiased edge.
                if (start == first || extent < .40f * gap || extent > Math.ceil(.8f * gap)
                        || Math.abs((start + row) * .5f + reach * gap) > .48f * gap || ++bands > 1)
                    return false;
            }
            start = row + 1;
        }
        return bands == 1 && last - start < .30f * gap;
    }

    private static void bracketedQuarterDyad(List<DetectedNote> printed, List<ScoreNoteEvent> notes, int start,
            MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        int top = notes.get(start).staffStep() > notes.get(start + 1).staffStep() ? start : start + 1;
        int bottom = top == start ? start + 1 : start;
        var a = notes.get(top);
        var b = notes.get(bottom);
        for (int j = start; j <= start + 1; j++) {
            var n = notes.get(j);
            if (n.staffCount() != 1 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    || n.followingRestBeats() != 0 && n.followingRestBeats() != .5f
                    || !regularDenseBeamHead(n.withFollowingRest(0))
                    || n.stemDirection() != 1 || n.positionInMeasure() < .32f || n.positionInMeasure() > .63f) return;
        }
        int steps = a.staffStep() - b.staffStep();
        if (steps < 2 || steps > 6) return;
        int m = a.measureIndex();
        var upper = printed.get(top).head();
        var lower = printed.get(bottom).head();
        float gap = 2 * (lower.centerY() - upper.centerY()) / steps;
        if (!(gap >= 8 && gap <= 24) || Math.abs(upper.centerX() - lower.centerX()) > .42f * gap
                || upper.centerX() - bar.left() * w > 6 * gap) return;
        float middle = upper.centerY() + (a.staffStep() * .5f - 2) * gap;
        boolean trailing = false;
        for (var rest : existing) {
            if (rest.measureIndex() != m) continue;
            if (trailing || rest.staffCount() != 1 || rest.durationBeats() != .5
                    || rest.positionInMeasure() < .66f || Math.abs(rest.pageY() * h - middle) > .7f * gap) return;
            trailing = true;
        }
        if (trailing != (a.followingRestBeats() == .5f) || a.followingRestBeats() != b.followingRestBeats()) return;
        // A single slanted stem may move the two centers outside the onset tolerance.
        if (Math.abs(a.positionInMeasure() - b.positionInMeasure()) > ScoreNoteTiming.SAME_ONSET_POSITION) {
            if (!StemAttachmentEvidence.sharedSlopingStem(raw, gray, w, h, upper.centerX(), upper.centerY(),
                    lower.centerX(), lower.centerY(), gap)) return;
            b = b.withPositionInMeasure(a.positionInMeasure());
        }
        if (trailing) {
            var leading = FlaggedDyadRests.dyadRest(labels, gray, raw, w, h, gap, bar.left() * w, upper.centerX(),
                    upper.centerX(), middle, 0, m, bar, true);
            if (leading != null) {
                recovered.add(leading);
                notes.set(top, a.withLeadingRest(.5f));
                notes.set(bottom, b.withLeadingRest(.5f));
                return;
            }
        }
        var pair = registeredQuarterFlanks(gray, raw, w, h, gap, upper.centerX(), upper.centerY(), a.staffStep(), m, bar);
        if (pair.isEmpty()) return;
        recovered.add(pair.get(0));
        if (!trailing) recovered.add(pair.get(1));
        notes.set(top, a.withLeadingRest(.5f).withFollowingRest(.5f));
        notes.set(bottom, b.withLeadingRest(.5f).withFollowingRest(.5f));
    }

    // A ledger head can overstate staff spacing. Register the rules across the
    // entire bar and require both hooks on the same slope before assigning time.
    static List<ScoreRestEvent> registeredQuarterFlanks(byte[] gray, byte[] raw, int w, int h, float gap,
            float x, float y, int step, int measure, MeasureRegion bar) {
        float left = bar.left() * w, right = bar.right() * w;
        if (step < 0 || step > 2 || x - left < 2 * gap || right - x < 2 * gap
                || y < 6 * gap || y + 6 * gap >= h) return List.of();
        for (float slope : new float[] {0, .05f, -.05f, .10f, -.10f, .15f, -.15f}) {
            float local = dyadRuleGap(gray, raw, w, h, left, y + (left - x) * slope, right, gap, slope, step);
            if (local < 8 || local > 24) continue;
            float middle = y + (step * .5f - 2) * local;
            var before = registeredDyadRest(gray, raw, w, h, local, left, x, x, middle, slope, measure, bar);
            if (before == null || before.positionInMeasure() > .3f) continue;
            // The normal inset protects a following head. A barline needs only
            // half a space, still keeping the optical center inside this measure.
            var after = registeredDyadRest(gray, raw, w, h, local, x + .6f * local,
                    right + .55f * local, x, middle, slope, measure, bar);
            if (after != null && after.positionInMeasure() >= .66f) return List.of(before, after);
        }
        return List.of();
    }

    // The bar-level gap can follow a neighbouring staff or a compressed part
    // of the page. Register the bottom three rules across the whole figure.
    // Avoid the top two, which may be merged with a beam or text.
    static float dyadRuleGap(byte[] gray, byte[] raw, int w, int h,
            float x0, float y0, float x1, float gap, float slope, int step) {
        int left = Math.round(x0), right = Math.round(x1);
        if (step < 0 || step > 2 || left < 0 || right >= w || right - left < 3 * gap
                || right - left > 16 * gap) return 0;
        int first = Math.round((step * .5f - 2.65f) * gap);
        int last = Math.round((step * .5f + .5f) * gap);
        float paper = restPaper(raw, w, h, x0, x1, y0 + (step * .5f - 1) * gap, gap);
        int start = first;
        float bottom = Float.NaN, previous = Float.NaN, result = 0;
        for (int dy = first; dy <= last; dy++) {
            int ink = 0;
            for (int x = left; x <= right; x++) {
                int y = Math.round(y0 + (x - x0) * slope) + dy;
                if (y < 0 || y >= h) return 0;
                int at = y * w + x;
                if ((gray[at] & 255) < 165 && (raw[at] & 255) < 220 * paper) ink++;
            }
            if (ink >= .85f * (right - left + 1)) continue;
            if (dy > start && dy - start < .5f * gap) {
                float center = (dy + start - 1) * .5f;
                float local = (center - previous) * .5f;
                if (local >= .78f * gap && local <= 1.20f * gap
                        && Math.abs(center - step * .5f * local) < .25f * local
                        && Math.abs(center - bottom - local) < .18f * local) {
                    if (result > 0) return 0;
                    result = local;
                }
                previous = bottom;
                bottom = center;
            }
            start = dy + 1;
        }
        return result;
    }

    static float restPaper(byte[] raw, int w, int h, float left, float right, float y, float gap) {
        int x0 = Math.max(0, Math.round(left - gap)), x1 = Math.min(w, Math.round(right + gap));
        int y0 = Math.max(0, Math.round(y - 2 * gap)), y1 = Math.min(h, Math.round(y + 2 * gap));
        int[] levels = new int[256];
        for (int row = y0; row < y1; row++)
            for (int x = x0; x < x1; x++) levels[raw[row * w + x] & 255]++;
        int bright = 0;
        for (int level = 255; level >= 128; level--) {
            bright += levels[level];
            if (bright >= .10f * (x1 - x0) * (y1 - y0)) return level / 255f;
        }
        return 1;
    }
}
