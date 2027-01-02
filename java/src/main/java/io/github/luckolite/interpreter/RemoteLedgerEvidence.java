// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.printedLedgerBottom;
import static io.github.luckolite.interpreter.CrossedChordRecovery.hasHeadLedgerSupport;
import static io.github.luckolite.interpreter.LedgerHeadRecovery.competingPrintedCore;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.PrintedPitchSteps.printedPitchStep;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.localStaffPitch;
import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerEvidence.downShaft;
import static io.github.luckolite.interpreter.UpperLedgerEvidence.sameDownwardLedgerShaft;
import static io.github.luckolite.interpreter.UpperLedgerEvidence.shortUpperSpaceLedger;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class RemoteLedgerEvidence {
    private RemoteLedgerEvidence() {}

    /** Two consecutive inter-shaft sections establish four rails at each of their three heads. */
    static List<Component> recoverDenseFourRailValues(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw)) return List.of();
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (note.staffIndex() == 0 && note.staffCount() == 2 && note.staffStep() >= 8
                    && note.staffStep() <= 16 && note.beamCount() <= 4 && note.stemDirection() <= 0
                    && BassDyadRecovery.regularDenseBeamHead(note))
                lanes.computeIfAbsent(note.measureIndex(), ignore -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var lane : lanes.values()) {
            if (lane.size() < 3) continue;
            lane.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            for (int j = 1; j + 1 < lane.size(); j++) {
                int i = lane.get(j - 1), k = lane.get(j), l = lane.get(j + 1);
                var a = printed.get(i).head();
                var b = printed.get(k).head();
                var c = printed.get(l).head();
                var staff = staffForHead(labels, gray, width, height, staffs, b);
                if (staff == null || staff.index != 0 || staff.count != 2) continue;
                float gap = staff.pitchGap, bottom = staff.pitchBottom;
                if (gap < 12 || gap > 28 || b.centerX() - a.centerX() < gap * .77f
                        || c.centerX() - b.centerX() < gap * .77f
                        || b.centerX() - a.centerX() > gap * 2f || c.centerX() - b.centerX() > gap * 2f
                        || Math.abs(b.centerY() - a.centerY()) > gap * 1.3f
                        || Math.abs(c.centerY() - b.centerY()) > gap * 1.3f) continue;
                int left = denseRunShaft(labels, gray, raw, width, height, a, bottom, gap);
                int mid = denseRunShaft(labels, gray, raw, width, height, b, bottom, gap);
                int right = denseRunShaft(labels, gray, raw, width, height, c, bottom, gap);
                if (left < 0 || mid < 0 || right < 0
                        || !denseRunFourRails(gray, raw, width, height, left, mid, bottom, gap)
                        || !denseRunFourRails(gray, raw, width, height, mid, right, bottom, gap)) continue;
                for (int owner : new int[]{i, k, l}) {
                    var note = voiced.get(owner);
                    if (note.beamCount() == 4) continue;
                    voiced.set(owner, note.withBeamAndStem(4, -1, 0));
                    repaired.add(printed.get(owner).head());
                }
            }
        }
        recoverDescendingFourRailChains(printed, voiced, staffs, labels, gray, raw,
                width, height, repaired);
        return repaired;
    }

    private record FourRailSection(float center, float spacing) {
        boolean continues(FourRailSection next, float gap) {
            return next != null && Math.abs(center - next.center) <= gap * .31f
                    && Math.abs(spacing - next.spacing) <= gap * .14f;
        }
    }

    /** Trace the recurring rail profiles beneath successive adjacent downstems. */
    private static void recoverDescendingFourRailChains(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Component> repaired) {
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (note.staffCount() == 2 && note.staffIndex() == 0)
                lanes.computeIfAbsent(note.measureIndex(), unused -> new ArrayList<>()).add(i);
        }
        for (var lane : lanes.values()) {
            if (lane.size() < 12) continue;
            lane.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            var staff = staffForHead(labels, gray, width, height, staffs, printed.get(lane.get(lane.size() / 2)).head());
            if (staff == null || staff.index != 0 || staff.count != 2 || staff.pitchGap < 12 || staff.pitchGap > 28)
                continue;
            float gap = staff.pitchGap;
            var sections = new FourRailSection[lane.size() - 1];
            for (int i = 0; i < sections.length; i++) {
                int left = lane.get(i), right = lane.get(i + 1);
                if (!fourRailChainHead(voiced.get(left)) || !fourRailChainHead(voiced.get(right))) continue;
                var a = printed.get(left).head();
                var b = printed.get(right).head();
                if (b.centerX() - a.centerX() < gap * .71f || b.centerX() - a.centerX() > gap * 2.08f
                        || Math.abs(b.centerY() - a.centerY()) > gap * 1.83f) continue;
                sections[i] = fourRailSection(gray, raw, width, height, a, b, staff.pitchBottom, gap, null);
            }
            // A compressed valley may wash out on one plane over a single span. Two
            // independently fitted neighboring sections can bound another local search.
            var strict = sections.clone();
            for (int i = 1; i + 1 < strict.length; i++) {
                var left = strict[i - 1];
                var right = strict[i + 1];
                if (left == null || !left.continues(right, gap)
                        || left.continues(strict[i], gap) && strict[i].continues(right, gap)) continue;
                int a = lane.get(i), b = lane.get(i + 1);
                if (!fourRailChainHead(voiced.get(a)) || !fourRailChainHead(voiced.get(b))) continue;
                var one = printed.get(a).head();
                var two = printed.get(b).head();
                if (two.centerX() - one.centerX() < gap * .71f || two.centerX() - one.centerX() > gap * 2.08f
                        || Math.abs(two.centerY() - one.centerY()) > gap * 1.83f) continue;
                var expected = new FourRailSection((left.center + right.center) * .5f,
                        (left.spacing + right.spacing) * .5f);
                var fitted = fourRailSection(gray, raw, width, height, one, two, staff.pitchBottom, gap, expected);
                if (left.continues(fitted, gap) && fitted.continues(right, gap)) sections[i] = fitted;
            }
            int start = 0;
            while (start < sections.length) {
                if (sections[start] == null) {
                    start++;
                    continue;
                }
                int end = start + 1;
                while (end < sections.length && sections[end - 1].continues(sections[end], gap)) end++;
                if (end - start >= 4) {
                    for (int i = start; i <= end; i++) {
                        int owner = lane.get(i);
                        var note = voiced.get(owner);
                        if (note.beamCount() == 4 && note.stemDirection() == -1) continue;
                        var head = printed.get(owner).head();
                        float rail = i == start ? sections[start].center : i == end ? sections[end - 1].center
                                : (sections[i - 1].center + sections[i].center) * .5f;
                        boolean entersTwoSections = i > start && i < end;
                        if (!fourRailChainShaft(labels, gray, raw, width, height, head, rail, gap)
                                && !(entersTwoSections && faintFourRailChainShaft(
                                        gray, raw, width, height, head, rail, gap))) continue;
                        voiced.set(owner, note.withBeamAndStem(4, -1, 0));
                        repaired.add(head);
                    }
                }
                start = end;
            }
        }
    }

    private static boolean fourRailChainHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.tupletDivisor() == 1 && note.beamCount() <= 4
                && note.unbeamedDurationBeats() <= 1
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static FourRailSection fourRailSection(byte[] gray, byte[] raw, int width, int height,
            Component a, Component b, float bottom, float gap, FourRailSection expected) {
        int left = Math.round(a.centerX() - gap * .14f), right = Math.round(b.centerX() - gap * .46f);
        int top = Math.round(Math.max(bottom - gap * 1.40f, Math.max(a.centerY(), b.centerY()) + gap * 1.06f));
        int stop = Math.round(bottom + gap * 2.68f), rim = Math.round(gap * .89f);
        if (expected != null) {
            top = Math.max(top, Math.round(expected.center - gap * .17f));
            stop = Math.min(stop, Math.round(expected.center + gap * .17f));
        }
        int first = top - rim, last = stop + rim * 4;
        if (left < 0 || right >= width || right - left < gap * .29f || top > stop
                || first < 0 || last >= height) return null;
        float[][] profiles = {fourRailProfile(gray, width, left, right, first, last),
                fourRailProfile(raw, width, left, right, first, last)};
        FourRailSection best = null;
        float strength = Float.NEGATIVE_INFINITY;
        int core = Math.max(1, Math.round(gap * .09f));
        int valley = Math.max(1, Math.round(gap * .05f));
        for (float step = gap * .61f; step <= gap * .88f; step += .5f) {
            if (expected != null && Math.abs(step - expected.spacing) > gap * .10f) continue;
            for (int y = top; y <= stop; y++) {
                var ready = fourRailEvidence(profiles[0], y - first, step, core, valley, expected != null);
                if (ready == null) continue;
                var source = fourRailEvidence(profiles[1], y - first, step, core, valley, expected != null);
                if (source == null || (ready.weak & source.weak) != 0) continue;
                float evidence = ready.strength + source.strength;
                if (evidence > strength) {
                    strength = evidence;
                    best = new FourRailSection(y, step);
                }
            }
        }
        return best;
    }

    private static float[] fourRailProfile(byte[] plane, int width, int left, int right, int first, int last) {
        float[] sum = new float[last - first + 2];
        for (int y = first; y <= last; y++) {
            int darkness = 0;
            for (int i = 0; i < 7; i++)
                darkness += plane[y * width + Math.round(left + (right - left) * (i / 6f))] & 255;
            int t = y - first;
            sum[t + 1] = sum[t] + darkness / 7f;
        }
        return sum;
    }

    private record FourRailEvidence(float strength, int weak) {}

    private static FourRailEvidence fourRailEvidence(
            float[] profile, int y, float step, int core, int valley, boolean allowOneWeakValley) {
        float prior = fourRailMean(profile, y, core);
        float edge = fourRailMean(profile, y - Math.round(step * .56f), valley);
        if (prior > 155 || edge - prior < 10) return null;
        float strength = 0;
        int weak = 0;
        for (int rail = 1; rail < 4; rail++) {
            float next = fourRailMean(profile, y + Math.round(rail * step), core);
            float between = fourRailMean(profile, y + Math.round((rail - .5f) * step), valley);
            float separation = between - Math.max(prior, next);
            if (next > 155) return null;
            if (separation < 10) {
                if (!allowOneWeakValley || separation < 1 || weak != 0) return null;
                weak = 1 << rail;
            }
            strength += between * 2 - prior - next;
            prior = next;
        }
        edge = fourRailMean(profile, y + Math.round(step * 3.57f), valley);
        return edge - prior < 10 ? null : new FourRailEvidence(strength, weak);
    }

    private static float fourRailMean(float[] prefix, int center, int radius) {
        return (prefix[center + radius + 1] - prefix[center - radius]) / (radius * 2 + 1);
    }

    private static boolean fourRailChainShaft(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float rail, float gap) {
        int top = Math.round(head.centerY() + gap * .38f), bottom = Math.round(rail - gap * .28f);
        int span = bottom - top + 1, flank = Math.round(gap * .19f);
        int first = Math.round(head.centerX() - gap * .47f), last = Math.round(head.centerX() - gap * .14f);
        if (top < 0 || bottom >= height || span < gap * .47f || first - flank < 0 || last + flank >= width)
            return false;
        for (int x = first; x <= last; x++) {
            int optical = 0, semantic = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (fourRailShaftContrast(gray, at, flank) >= 4 && fourRailShaftContrast(raw, at, flank) >= 4)
                    optical++;
                if (labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
            }
            if (optical >= span * .54f && semantic >= span * .54f) return true;
        }
        return false;
    }

    /** A washed-out stem may disappear from the semantic mask, but must join the same rail
     * from its head side in both gray planes. Check each third independently. */
    private static boolean faintFourRailChainShaft(byte[] gray, byte[] raw, int width, int height,
            Component head, float rail, float gap) {
        int top = Math.round(head.centerY() + gap * .38f), bottom = Math.round(rail - gap * .28f);
        int first = Math.round(head.centerX() - gap * .47f), last = Math.round(head.centerX() - gap * .18f);
        int inner = Math.max(2, Math.round(gap * .17f)), outer = Math.max(inner, Math.round(gap * .28f));
        int shear = Math.round(gap * .18f);
        if (bottom - top + 1 < gap * 1.30f || top < 0 || bottom >= height
                || first - outer - shear < 0 || last + outer + shear >= width) return false;
        for (int x = first; x <= last; x++)
            if (faintFourRailPath(gray, raw, width, x, top, bottom, 0, inner, outer)) return true;

        // A faint shaft can lean a few pixels. Stay above the fitted rail's
        // upper shoulder so its adjoining dark band cannot steer the shaft fit.
        int shoulder = Math.round(rail - gap * .48f);
        if (shoulder - top + 1 < gap * 1.30f) return false;
        for (int x = first; x <= last; x++) {
            for (int drift = -shear; drift <= shear; drift++) {
                if (drift == 0 || Math.abs(drift) > (shoulder - top) * .14f) continue;
                if (faintFourRailPath(gray, raw, width, x, top, shoulder, drift, inner, outer)) return true;
            }
        }
        return false;
    }

    private static boolean faintFourRailPath(byte[] gray, byte[] raw, int width, int x,
            int top, int bottom, int drift, int inner, int outer) {
        int rows = bottom - top + 1;
        for (int third = 0; third < 3; third++) {
            int from = top + third * rows / 3, to = top + (third + 1) * rows / 3;
            int supported = 0, preparedContrast = 0, rawContrast = 0;
            for (int y = from; y < to; y++) {
                int at = y * width + x + Math.round(drift * ((y - top) / (float) (rows - 1)));
                int ready = faintFourRailContrast(gray, at, inner, outer);
                int source = faintFourRailContrast(raw, at, inner, outer);
                if (ready >= 2 && source >= 2) supported++;
                preparedContrast += ready;
                rawContrast += source;
            }
            int span = to - from;
            if (supported < span * .48f || preparedContrast < span * 5 || rawContrast < span * 2.5f)
                return false;
        }
        return true;
    }

    private static int faintFourRailContrast(byte[] plane, int at, int inner, int outer) {
        int left = 0, right = 0;
        for (int dx = inner; dx <= outer; dx++) {
            left += plane[at - dx] & 255;
            right += plane[at + dx] & 255;
        }
        int axis = Math.min(plane[at] & 255, Math.min(plane[at - 1] & 255, plane[at + 1] & 255));
        return Math.min(left, right) / (outer - inner + 1) - axis;
    }

    static int fourRailShaftContrast(byte[] plane, int at, int flank) {
        return Math.min(plane[at - flank] & 255, plane[at + flank] & 255) - (plane[at] & 255);
    }

    static boolean denseRunLedgerWing(
            byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y);
        int inner = Math.round(gap * .51f), outer = Math.round(gap * .79f);
        int radius = Math.round(gap * .20f), reach = Math.round(gap * .28f);
        if (cx - outer < 0 || cx + outer >= width
                || cy - radius - reach < 0 || cy + radius + reach >= height) return false;
        for (int side : new int[]{-1, 1}) {
            int rows = 0;
            for (int row = cy - radius; row <= cy + radius; row++) {
                int votes = 0;
                for (int dx = inner; dx <= outer; dx++) {
                    int at = row * width + cx + side * dx, shift = reach * width;
                    if (beamVerticalContrast(gray, at, shift) >= 30
                            && beamVerticalContrast(raw, at, shift) >= 15) votes++;
                }
                rows = votes >= (outer - inner + 1) * .55f ? rows + 1 : 0;
                if (rows >= 2) return true;
            }
        }
        return false;
    }

    static int denseRunShaft(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        int first = Math.round(head.centerY() + gap * .60f), last = Math.round(bottom - gap * .75f);
        int radius = Math.round(gap * .17f), flank = Math.round(gap * .24f);
        int span = last - first + 1;
        if (first < 0 || last >= height || span < gap * 3
                || head.minX() - radius - flank <= 0 || head.minX() + radius + flank + 1 >= width) return -1;
        int axis = -1, strongest = 0;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int rows = 0, semantic = 0, blank = 0;
            for (int y = first; y <= last; y++) {
                int at = y * width + x;
                if (shaftPaperContrast(gray, at, flank) >= 25 && shaftPaperContrast(raw, at, flank) >= 14) {
                    rows++;
                    blank = 0;
                } else if (++blank > gap * .43f) break;
                if (labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
            }
            if (blank <= gap * .26f && rows >= span * .86f
                    && semantic >= span * .72f && rows + semantic > strongest) {
                strongest = rows + semantic;
                axis = x;
            }
        }
        return axis;
    }

    static boolean denseRunFourRails(
            byte[] gray, byte[] raw, int width, int height, int a, int b, float bottom, float gap) {
        int inset = Math.round(gap * .23f);
        int left = a + inset, right = b - inset;
        int first = Math.round(bottom - gap * 1.3f), last = Math.round(bottom + gap * 2.5f);
        int reach = Math.round(gap * .51f);
        if (left < 0 || right >= width || right - left < gap * .25f
                || first - reach < 0 || last + reach >= height) return false;
        int rails = 0, start = -1;
        float previous = 0;
        for (int y = first; y <= last + 1; y++) {
            int votes = 0;
            if (y <= last)
                for (int i = 0; i < 7; i++) {
                    int x = Math.round(left + (right - left) * i / 6f), at = y * width + x;
                    if ((gray[at] & 255) <= 115 && (raw[at] & 255) <= 146
                            && denseBeamRailContrast(gray, at, width, reach) >= 34
                            && denseBeamRailContrast(raw, at, width, reach) >= 20) votes++;
                }
            if (votes >= 5) {
                if (start < 0) start = y;
            } else if (start >= 0) {
                int thickness = y - start;
                float center = (start + y - 1) * .5f;
                start = -1;
                if (thickness < gap * .25f) continue;
                if (thickness > gap * .75f || rails == 0 && center > bottom + gap * .10f
                        || rails > 0 && (center - previous < gap * .56f || center - previous > gap * .98f))
                    return false;
                rails++;
                previous = center;
            }
        }
        return rails == 4;
    }

    private static int denseBeamRailContrast(byte[] plane, int at, int width, int reach) {
        int max = 0;
        for (int dy = Math.max(1, reach / 2); dy <= reach; dy += Math.max(1, reach / 3))
            max = Math.max(max, Math.max(plane[at - dy * width] & 255, plane[at + dy * width] & 255));
        return max - (plane[at] & 255);
    }

    private static int beamVerticalContrast(byte[] plane, int at, int reach) {
        return Math.max(plane[at - reach] & 255, plane[at + reach] & 255) - (plane[at] & 255);
    }

    /** Pair the printed ledger phase with a thin shaft independently observed down into the staff. */
    static boolean fixedPhaseUpperLedgerShaft(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff physical, Staff owner) {
        boolean solo = owner.count == 1;
        if (solo && extendedChord(labels, gray, raw, width, height, head, owner)) return true;
        if (solo && soloLedgerProof(labels, gray, raw, width, height, head, physical, owner, false))
            return true;
        if (gray == null || raw == null || raw.length != gray.length
                || (solo ? gray == raw : owner.count != 2)
                || owner.index != 0 || head.centerY() >= physical.top) return false;
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        int step = Math.round(position);
        if (gap < 12 || gap > 26 || step < 12 || step > 16 || solo && step != 14 || Math.abs(step - position) > .28f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        int found = 0, outer = step & ~1;
        for (int line = 10; line <= outer; line += 2) {
            float row = physical.pitchBottom - line * gap * .5f;
            float prepared = solo ? printedLedgerLine(gray, width, height, head, row, gap, true)
                    : ledgerLineWithSingleWing(gray, width, height, head, row, gap);
            float source = solo ? printedLedgerLine(raw, width, height, head, row, gap, true)
                    : ledgerLineWithSingleWing(raw, width, height, head, row, gap);
            boolean confirmed = Float.isFinite(prepared) && Float.isFinite(source)
                    && Math.abs(prepared - source) <= gap * .10f;
            if ((solo || line == outer) && !confirmed) return false;
            if (confirmed) found++;
        }
        if (found < Math.max(2, (outer - 10) / 2)) return false;
        int first = Math.round(head.centerY() + gap * .15f);
        int last = Math.round(physical.top + gap * 1.8f);
        int radius = Math.max(2, Math.round(gap * .16f));
        int flank = Math.max(4, Math.round(gap * .29f));
        if (first < 0 || last >= height || head.minX() < radius + flank + 1
                || head.minX() + radius + flank + 1 >= width) return false;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int ink = 0, semantic = 0, missing = 0;
            for (int y = first; y <= last; y++) {
                int pixel = y * width + x;
                if (shaftPaperContrast(gray, pixel, flank) >= 25
                        && shaftPaperContrast(raw, pixel, flank) >= 15) {
                    missing = 0;
                    ink++;
                    if (labels[pixel - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                            || labels[pixel] == OmrMeasurePostProcessor.STEM_OR_REST
                            || labels[pixel + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
                } else if (++missing > gap * .43f) break;
            }
            int span = last - first + 1;
            if (ink >= span * .89f && semantic >= span * .24f) return true;
        }
        return false;
    }

    static boolean soloLedgerProof(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, boolean requireBareTail) {
        if (physical == null) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float top = PrintedStaffDiscovery.staffRuleAt(owner, 0, x, width);
        boolean aligned = Math.abs(physical.top - top) < .6f * owner.pitchGap;
        float gap = aligned ? physical.pitchGap : (PrintedStaffDiscovery.staffRuleAt(owner, 4, x, width) - top) / 4;
        if (head.area() < .65f * gap * gap || head.area() > 1.85f * gap * gap) return false;
        if (aligned) top = physical.top;
        int shaft = soloLedgerShaft(labels, gray, raw, width, height, x, y, gap, top);
        return shaft >= 0 && (!requireBareTail || bareSoloTail(gray, raw, width, height, shaft, top, gap));
    }

    // A descending shaft may join the head to its ledger, swallowing the
    // little white gaps used by the ordinary two-wing rule reader.
    static int soloLedgerShaft(byte[] labels, byte[] prepared, byte[] raw, int width, int height,
            int x, int y, float gap, float top) {
        if (!(gap >= 10 && gap <= 24) || !sameRaster(labels, prepared) || !sameRaster(prepared, raw)
                || prepared == raw || (long)width*height != prepared.length
                || x < gap || x+gap >= width || y < gap || y + 5*gap >= height) return -1;
        float phase = 2*(top-y)/gap;
        int step = Math.round(phase);
        if ((step != 5 && step != 6) || Math.abs(phase-step) > .47f
                || labels[y*width+x] != OmrMeasurePostProcessor.NOTEHEAD) return -1;
        return descendingLedgerShaft(labels, prepared, raw, width, x, y, gap, top, step);
    }

    private static boolean extendedChord(byte[] labels, byte[] ink, byte[] raw,
            int w, int h, Component head, Staff staff) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float gap = staff.pitchGap;
        if (head.area() < .67f*gap*gap || head.area() > 1.91f*gap*gap || head.centerY() > staff.top-2*gap)
            return false;
        return bareThroughChord(labels, ink, raw, w, h, x, y, PrintedStaffDiscovery.staffRuleAt(staff, 0, x, w), gap);
    }

    // Several ledgers can touch a single long downstroke. Follow it to
    // the opposite chord member and check the actual tail for a beam.
    static boolean bareThroughChord(byte[] labels, byte[] ink, byte[] raw,
            int w, int h, int x, int y, float top, float gap) {
        if (!(gap >= 9 && gap <= 26) || !sameRaster(labels, ink) || !sameRaster(ink, raw)
                || ink == raw || ink.length != (long) w*h || x < 3*gap || x+3*gap >= w
                || y < gap || top+11*gap >= h) return false;
        float distance = (top-y)/gap;
        int lines = Math.round(distance);
        if (lines < 3 || lines > 6 || Math.abs(lines-distance) > .27f
                || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD) return false;
        int reach = Math.round(gap*.97f);
        for (int line = 1; line <= lines; line++) {
            int axis = Math.round(top-line*gap), peak = 0;
            for (int row = axis-Math.round(.22f*gap); row <= axis+.22f*gap; row++) {
                int dark = 0;
                for (int i = row*w+x-reach; i <= row*w+x+reach; i++)
                    if ((ink[i]&255)<171 && (raw[i]&255)<171) dark++;
                peak = Math.max(peak,dark);
            }
            if (peak < gap*1.44f) return false;
        }
        int last = -1, radius = Math.round(.34f*gap);
        for (int row = Math.round(top+4.2f*gap); row <= top+7.5f*gap; row++) {
            int dark = 0;
            for (int i = row*w+x-radius; i <= row*w+x+radius; i++)
                if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD && (ink[i]&255)<170 && (raw[i]&255)<170)
                    dark++;
            if (dark > .48f*gap) last = row;
        }
        if (last < top+4.7f*gap) return false;
        for (int col = x-Math.round(.86f*gap); col <= x-.37f*gap; col++) {
            int end = y;
            while (end <= last+2.8f*gap && (ink[end*w+col]&255)<170 && (raw[end*w+col]&255)<170) end++;
            if (end-last < .7f*gap || end-last > 2.5f*gap) continue;
            boolean clear = true;
            for (int row = last+Math.round(.30f*gap); row < end+.4f*gap && clear; row++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    if (row < end+.20f*gap && Math.abs(dx) < .32f*gap) continue;
                    int i = row*w+col+dx;
                    if ((ink[i]&255)<160 || (raw[i]&255)<120) { clear = false; break; }
                }
            }
            if (clear) return true;
        }
        return false;
    }

    static boolean bareBassQuarter(byte[] labels, byte[] gray, byte[] raw,
            int w, int h, Component head, Staff staff, HighBassLedger highBass,
            boolean unpitched, int step, int beams) {
        return highBass != null && highBass.isolatedQuarter()
                || !unpitched && staff.count == 1 && beams > 0 && step >= 14
                && extendedChord(labels, gray, raw, w, h, head, staff)
                || !unpitched && (beams == 1 || beams == 2) && staff.count == 2 && staff.index == 1
                && (step == 11 || step == 12) && lowerLedgerPhase(labels, gray, raw, w, h,
                        Math.round(head.centerX()), Math.round(head.centerY()), staff.gap) == step;
    }

    static HighBassLedger slopedBassLedger(byte[] labels, byte[] gray, byte[] raw,
            int w, int h, Component head, Staff staff) {
        if (staff.index != 1 || staff.count != 2 || head.centerY() >= staff.top
                || head.area() < .68f * staff.gap * staff.gap || head.area() > 2.15f * staff.gap * staff.gap)
            return null;
        int step = lowerLedgerPhase(labels, gray, raw, w, h,
                Math.round(head.centerX()), Math.round(head.centerY()), staff.gap);
        return step == 0 ? null : new HighBassLedger(staff, step, -1);
    }

    // Fit both sides independently. A sloping rule under the head can be
    // displaced by a space from the global frame at the start of a line.
    static int lowerLedgerPhase(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float nominal) {
        if (!(nominal >= 10 && nominal <= 23) || !sameRaster(labels, gray) || !sameRaster(gray, raw)
                || gray == raw || (long) w * h != gray.length || x < 2*nominal || x+2*nominal >= w
                || y < nominal || y+7*nominal >= h || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD) return 0;
        int offset = Math.round(1.44f * nominal);
        var a = parallelStaffRows(gray, raw, w, x-offset, y, nominal);
        if (a == null) return 0;
        var b = parallelStaffRows(gray, raw, w, x+offset, y, nominal);
        if (b == null || Math.abs(a.top()-b.top()) > .61f*nominal || Math.abs(a.gap()-b.gap()) > .16f*nominal)
            return 0;
        float top = (a.top()+b.top())*.5f, gap = (a.gap()+b.gap())*.5f;
        float depth = (top-y)/gap;
        if (depth < 1.18f || depth > 2.49f) return 0;
        for (int step = 4; step >= 3; step--) {
            if (Math.abs(depth - .5f*step) > .38f) continue;
            int shaft = descendingLedgerShaft(labels, gray, raw, w, x, y, gap, top, step);
            if (shaft >= 0 && bareLowerTail(gray, raw, w, h, shaft, x, top, gap,
                    (b.top() - a.top()) / (2*offset))) return step + 8;
        }
        return 0;
    }

    // Read the tail between the fitted rules. A long single downstroke
    // must end in clear paper without any independent flag or beam.
    static boolean bareLowerTail(byte[] a, byte[] b, int w, int h, int shaft,
            int center, float top, float gap, float slope) {
        int reach = Math.round(.98f * gap), near = Math.round(.41f * gap);
        if (shaft-reach < 0 || shaft+reach >= w || top+3.1f*gap >= h) return false;
        int bare = 0, clear = 0;
        for (int y = Math.round(top-.47f*gap); y <= top+2.8f*gap; y++) {
            int left = 0, right = 0, core = 0;
            for (int dx = -reach; dx <= reach; dx++) {
                float phase = (y - top - (shaft+dx-center)*slope)/gap;
                if (Math.abs(phase-Math.round(phase)) < .245f) continue;
                int p = y*w + shaft+dx, u = a[p]&255, v = b[p]&255;
                if (Math.min(u,v) >= 110 && Math.max(u,v) >= 175) continue;
                if (dx <= -near) left++;
                else if (dx >= near) right++;
                else if (Math.max(u,v)<175) core++;
            }
            if (Math.max(left,right) > .31f * gap) return false;
            float phase = (y - top - (shaft-center)*slope)/gap;
            if (Math.abs(phase-Math.round(phase)) < .31f) continue;
            if (core > 0) {
                if (phase >= .30f) bare++;
                clear = 0;
            } else if (phase > 1.25f) clear++;
        }
        return bare >= .24f*gap && clear >= .18f*gap;
    }

    private static ParallelRows parallelStaffRows(byte[] a, byte[] b, int w, int x, int y, float gap) {
        return parallelStaffRows(a, b, w, x, y, gap, 4);
    }

    static ParallelRows parallelStaffRows(byte[] a, byte[] b, int w, int x, int y, float gap,
            int required) {
        int count = 0, start = -1;
        float first = 0, last = 0;
        for (int row = y + Math.round(.87f*gap); row < y + 6.4f*gap; row++) {
            int i = row*w+x;
            if ((a[i]&255)<170 && (b[i]&255)<170) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                float center = (start + row-1)*.5f;
                if (row-start > .46f*gap) return null;
                if (count == 0) first = center;
                else if (Math.abs(center-last-gap) > .25f*gap) return null;
                if (++count == required) return new ParallelRows(first, (center-first)/(required-1));
                start = -1;
                last = center;
            }
        }
        return null;
    }

    private static int descendingLedgerShaft(byte[] labels, byte[] prepared, byte[] raw, int width,
            int x, int y, float gap, float top, int step) {

        int reach = Math.round(.80f*gap), spread = Math.round(.20f*gap);
        for (int line = 2; line <= step; line += 2) {
            int axis = Math.round(y + (step-line)*.5f*gap);
            boolean found = false;
            for (int row = axis-spread; row <= axis+spread; row++) {
                int ink = 0;
                for (int p = row*width+x-reach; p <= row*width+x+reach; p++)
                    if ((prepared[p]&255)<170 && (raw[p]&255)<170) ink++;
                if (ink >= 1.28f*gap) {
                    found = true;
                    break;
                }
            }
            if (!found) return -1;
        }
        int start = y + Math.round(.24f*gap), end = Math.round(top + .76f*gap);
        int span = end-start+1;
        for (int col = x-Math.round(.80f*gap); col <= x-Math.round(.32f*gap); col++) {
            int marked = 0, filled = 0;
            for (int row = start; row <= end; row++) {
                int center = row*width+col;
                boolean dark = false;
                for (int p = center-1; p <= center+1; p++) {
                    if ((prepared[p]&255) >= 175 || (raw[p]&255) >= 175) continue;
                    dark = true;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        marked++;
                        break;
                    }
                }
                if (dark) filled++;
            }
            if (filled >= span*.95f && marked >= span*.46f) return col;
        }
        return -1;
    }

    // A bare stem can cross two printed rules. Check for *both* sides of
    // those rules at the registered phase and veto any independent hook.
    static boolean bareSoloTail(byte[] prepared, byte[] raw, int width, int height, int x, float top, float gap) {
        int near = Math.round(.40f*gap), far = Math.round(1.03f*gap);
        int start = Math.round(top-.50f*gap), end = Math.round(top+1.83f*gap);
        if (x-far < 0 || x+far >= width || start < 0 || end >= height) return false;
        int rules = 0;
        boolean clear = false;
        for (int row = start; row <= end; row++) {
            int left = 0, right = 0, either = 0;
            int center = row*width+x;
            for (int dx = near; dx <= far; dx++) {
                boolean l = (prepared[center-dx]&255)<165, r = (prepared[center+dx]&255)<165;
                boolean a = (raw[center-dx]&255)<165, b = (raw[center+dx]&255)<165;
                if (l && a) left++;
                if (r && b) right++;
                if (l || r || a || b) either++;
            }
            float phase = (row-top)/gap;
            int rule = Math.round(phase);
            if (Math.abs(phase-rule) <= .26f) {
                if (Math.min(left,right) >= .82f*(far-near+1)) rules |= 1 << rule;
            } else if (either > .34f*gap) return false;
            if (phase > 1.52f && phase < 1.80f) {
                int ink = 0;
                for (int p = center-near; p <= center+near; p++)
                    if ((prepared[p]&255)<165 || (raw[p]&255)<165) ink++;
                if (ink == 0) clear = true;
            }
        }
        return clear && (rules & 3) == 3;
    }

    static int shaftPaperContrast(byte[] plane, int pixel, int flank) {
        int left = Math.max(Math.max(plane[pixel - flank - 1] & 255, plane[pixel - flank] & 255),
                plane[pixel - flank + 1] & 255);
        int right = Math.max(Math.max(plane[pixel + flank - 1] & 255, plane[pixel + flank] & 255),
                plane[pixel + flank + 1] & 255);
        int ink = Math.min(Math.min(plane[pixel - 1] & 255, plane[pixel] & 255), plane[pixel + 1] & 255);
        return Math.max(left, right) - ink;
    }

    static float ledgerLineWithSingleWing(
            byte[] gray, int width, int height, Component head, float expected, float gap) {
        float paired = printedLedgerLine(gray, width, height, head, expected, gap, true);
        if (Float.isFinite(paired)) return paired;
        int center = Math.round(head.centerX()), radius = Math.round(gap * .23f);
        int widthOutside = Math.max(2, Math.round(gap * .15f));
        int clear = Math.round(gap * .37f), reach = Math.round(gap * .83f);
        if (center - reach < 0 || center + reach >= width
                || Math.round(expected) - radius - clear < 0
                || Math.round(expected) + radius + clear >= height) return Float.NaN;
        for (int offset = 0; offset <= radius; offset++) {
            for (int y : new int[] {Math.round(expected) + offset, Math.round(expected) - offset}) {
                if (!UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)) continue;
                for (int side : new int[] {-1, 1}) {
                    int from = side < 0 ? center - head.minX() + 1 : head.maxX() - center + 1;
                    int wing = 0;
                    for (int distance = from; distance <= reach; distance++) {
                        int x = center + side * distance;
                        int tone = gray[y * width + x] & 255;
                        if (tone < 170 && (gray[(y - clear) * width + x] & 255) > tone + 28
                                && (gray[(y + clear) * width + x] & 255) > tone + 28) wing++;
                    }
                    if (wing >= widthOutside) return y;
                }
            }
        }
        return Float.NaN;
    }

    static Staff followingInclinedLedgerStaff(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Staff> staffs) {
        Staff lower = null;
        for (var lane : staffs)
            if (lane.top > head.centerY() && (lower == null || lane.top < lower.top)) lower = lane;
        if (lower == null || lower.count != 1 || lower.top - head.centerY() < lower.gap * 2.2f
                || lower.top - head.centerY() > lower.gap * 5.2f) return null;
        return inclinedThirdLedgerHead(gray, raw, width, height, head, lower, lower) == 14 ? lower : null;
    }

    /** Three matching ledger lines and a paired inclined downstem own a high filled head. */
    private static int inclinedThirdLedgerHead(
            byte[] gray, byte[] raw, int width, int height, Component head, Staff physical, Staff owner) {
        float gap = physical.pitchGap;
        if (owner.count != 1 || gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 24
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return 0;
        var prepared = PrintedDirectionStaff.printedRules(
                gray, width, height, head.centerX(), head.centerY() + 7 * gap, gap);
        var original = PrintedDirectionStaff.printedRules(
                raw, width, height, head.centerX(), head.centerY() + 7 * gap, gap);
        if (prepared == null || original == null || Math.abs(prepared[0] - original[0]) > gap * .14f
                || Math.abs(prepared[1] - original[1]) > gap * .07f
                || Math.abs((prepared[0] - head.centerY()) * 2 / prepared[1] - 14) > .35f
                || Math.abs((original[0] - head.centerY()) * 2 / original[1] - 14) > .35f) return 0;
        var preparedRows = LedgerLineEvidence.upperLedgerLadder(
                gray, width, height, head, prepared[0] - 4 * prepared[1], prepared[1]).rows();
        var originalRows = LedgerLineEvidence.upperLedgerLadder(
                raw, width, height, head, original[0] - 4 * original[1], original[1]).rows();
        if (preparedRows.size() != 3 || originalRows.size() != 3
                || Math.abs(preparedRows.get(2) - head.centerY()) > gap * .20f
                || Math.abs(originalRows.get(2) - head.centerY()) > gap * .20f) return 0;
        for (int i = 0; i < 3; i++)
            if (Math.abs(preparedRows.get(i) - originalRows.get(i)) > gap * .15f) return 0;
        int start = Math.round(head.centerY() + gap * .5f);
        int end = Math.round(prepared[0] - prepared[1] * 3.25f);
        if (start < 0 || end >= height || end - start < gap * 2.8f) return 0;
        for (int x0 = head.minX() - 2; x0 <= head.minX() + 2; x0++) {
            for (int tilt = -6; tilt <= 6; tilt++) {
                if (Math.abs(tilt) < 3) continue;
                int paired = 0, narrow = 0;
                for (int y = start; y <= end; y++) {
                    int x = x0 + Math.round((y - head.centerY()) * tilt * .025f);
                    if (x < 3 || x + 3 >= width) break;
                    int row = y * width;
                    int core = 0;
                    for (int dx = -1; dx <= 1; dx++)
                        if ((gray[row + x + dx] & 255) < 140 && (raw[row + x + dx] & 255) < 140)
                            core++;
                    if (core == 0) continue;
                    paired++;
                    if ((gray[row + x - 3] & 255) >= 145 && (gray[row + x + 3] & 255) >= 145
                            && (raw[row + x - 3] & 255) >= 145 && (raw[row + x + 3] & 255) >= 145)
                        narrow++;
                }
                int rows = end - start + 1;
                if (paired >= rows * .92f && narrow >= rows * .58f) return 14;
            }
        }
        return 0;
    }

    /** A clipped opening ledger head needs matching beam ownership on both image planes. */
    static int clippedOpeningSecondLedgerStep(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff staff, List<Component> heads,
            List<MeasureRegion> measures) {
        float gap = staff.pitchGap;
        if (raw == null || gray == null || raw.length != gray.length || staff.count != 1
                || gap < 10 || gap > 28 || Math.abs((staff.pitchBottom - head.centerY()) * 2 / gap - 13) > 2)
            return 0;
        int bar = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, staff, height);
        if (bar < 0) return 0;
        var measure = measures.get(bar);
        if (head.centerX() - measure.left() * width > gap * .85f
                || bar > 0 && Math.abs(measure.top() - measures.get(bar - 1).top()) * height <= gap * 1.5f)
            return 0;
        float[] nominal = localStaffPitch(labels, gray, width, height, staff, head);
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float[] prepared = PrintedDirectionStaff.printedRules(gray, width, height, x, nominal[0], nominal[1]);
        float[] original = PrintedDirectionStaff.printedRules(raw, width, height, x, nominal[0], nominal[1]);
        if (prepared == null || original == null || Math.abs(prepared[0] - original[0]) > gap * .2f
                || Math.abs(prepared[1] - original[1]) > gap * .1f) return 0;
        for (var peer : heads) {
            float dx = peer.minX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (dx < gap * 3 || dx > gap * 6.8f || dy < gap * 2.4f || dy > gap * 4.6f) continue;
            if (OmrMeasurePostProcessor.openingLedgerBeam(
                            labels, gray, width, height, x, y, peer.minX(), prepared)
                    && OmrMeasurePostProcessor.openingLedgerBeam(
                            labels, raw, width, height, x, y, peer.minX(), original)) return 13;
        }
        return 0;
    }

    /** Five short ledgers plus the first double beam can establish the opening staff and pitch. */
    static int openingFifthLedgerStep(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff owner, List<Component> heads, List<MeasureRegion> measures) {
        if (gray == null || raw == null || raw.length != gray.length || owner.count != 1
                || owner.pitchGap < 12 || owner.pitchGap > 24
                || Math.abs((owner.pitchBottom - head.centerY()) * 2 / owner.pitchGap - 19) > 1.25f)
            return 0;
        int bar = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (bar < 0) return 0;
        MeasureRegion measure = measures.get(bar);
        if (head.centerX() - measure.left() * width > owner.pitchGap * 8
                || bar > 0 && Math.abs(measure.top() - measures.get(bar - 1).top()) * height
                        <= owner.pitchGap * 1.5f) return 0;
        float[] pitch = localStaffPitch(labels, gray, width, height, owner, head);
        float bottom = pitch[0], gap = pitch[1];
        float phase = (bottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 24 || phase < 18.3f || phase > 19.9f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)) return 0;
        var budget = new PrintedBeamShafts.Budget(120_000);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        var original = downShaft(raw, width, height, head, gap, budget);
        if (shaft == null || original == null || !UpperLedgerEvidence.sameOctaveDownshaft(shaft, original)
                || Math.abs(shaft.left() - head.minX()) > gap * .22f
                || shaft.endY() < bottom - gap * 2.4f) return 0;
        for (int rule = 1; rule <= 4; rule++) {
            float y = bottom - (4 + rule) * gap;
            if (!shortUpperSpaceLedger(gray, width, height, head, shaft.left(), y, gap, false)
                    || !shortUpperSpaceLedger(raw, width, height, head, original.left(), y, gap, false))
                return 0;
        }
        float upper = bottom - 9 * gap;
        if (!shortUpperSpaceLedger(gray, width, height, head, shaft.left(), upper, gap, true)
                || !shortUpperSpaceLedger(raw, width, height, head, original.left(), upper, gap, true))
            return 0;
        int grayRule = upperLedgerFlanks(gray, width, height, head, upper, gap);
        int originalRule = upperLedgerFlanks(raw, width, height, head, upper, gap);
        if (grayRule < 0 || originalRule < 0 || Math.abs(grayRule - originalRule) > 1) return 0;
        float spacing = (grayRule - head.centerY()) / gap;
        int step;
        if (Math.abs(spacing) <= .20f) step = 18;
        else if (spacing >= .46f && spacing <= .76f) step = 19;
        else return 0;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < gap * 1.55f || Math.abs(dx) > gap * 2.55f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.32f
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)) continue;
            var adjacent = downShaft(gray, width, height, peer, gap, budget);
            var originalAdjacent = downShaft(raw, width, height, peer, gap, budget);
            if (adjacent != null && originalAdjacent != null
                    && UpperLedgerEvidence.sameOctaveDownshaft(adjacent, originalAdjacent) && !budget.refused()
                    && FingeringAnnotationFilter.pairedBeamRails(gray, width, height,
                            dx < 0 ? adjacent : shaft, dx < 0 ? shaft : adjacent, gap)
                    && FingeringAnnotationFilter.pairedBeamRails(raw, width, height,
                            dx < 0 ? originalAdjacent : original, dx < 0 ? original : originalAdjacent, gap))
                return step;
        }
        return 0;
    }

    private static int upperLedgerFlanks(byte[] ink, int width, int height,
            Component head, float expected, float gap) {
        int reach = Math.max(2, Math.round(gap * .14f));
        int first = Math.round(expected - gap * .44f), last = Math.round(expected + gap * .25f);
        if (head.minX() - reach < 0 || head.maxX() + reach >= width || first < 0 || last >= height)
            return -1;
        int top = -1, bottom = -1;
        for (int y = first; y <= last; y++) {
            boolean ledges = true;
            for (int dx = 1; dx <= reach; dx++) {
                if ((ink[y * width + head.minX() - dx] & 255) >= 165
                        || (ink[y * width + head.maxX() + dx] & 255) >= 165) {
                    ledges = false;
                    break;
                }
            }
            if (!ledges) continue;
            if (top == -1) top = y;
            else if (y != bottom + 1) return -1;
            bottom = y;
        }
        if (top == -1 || bottom - top + 1 < 2 || bottom - top + 1 > gap * .35f) return -1;
        return Math.round((top + bottom) * .5f);
    }

    /** Short ledgers below a filled opening head can disambiguate its upper space. */
    static boolean upperSpaceAtDoubleBeamEdge(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff physical, Staff owner,
            List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        boolean terminal = position >= 17 && position <= 17.42f;
        if (gray == null || raw == null || raw.length != gray.length || owner.count != 1
                || gap < 12 || gap > 26 || (!terminal && (position <= 17.5f || position > 17.78f))
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return false;
        Component left = null, right = null, earlier = null, lower = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (terminal && Math.abs(dx) <= .20f * gap && dy >= 1.02f * gap && dy <= 1.29f * gap
                    && staffForHead(labels, gray, width, height, staffs, peer) == owner
                    && hasHeadLedgerSupport(labels, gray, width, height, peer, physical, false, staffs)) {
                if (lower != null) return false;
                lower = peer;
                continue;
            }
            boolean prior = terminal && dx >= -gap * 4.65f && dx <= -gap * 3.7f
                    && dy >= gap * .4f && dy <= gap * .95f;
            float minimumSeparation = terminal && dx > 0 ? .58f : .85f;
            if ((!prior && (Math.abs(dx) < gap * 1.62f || Math.abs(dx) > gap * 2.56f
                            || dy < gap * minimumSeparation || dy > gap * 1.39f))
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !hasHeadLedgerSupport(labels, gray, width, height, peer, physical, false, staffs))
                continue;
            if (prior) {
                if (earlier != null) return false;
                earlier = peer;
            } else if (dx < 0) {
                if (left != null) return false;
                left = peer;
            } else {
                if (right != null) return false;
                right = peer;
            }
        }
        return left != null && right != null && (!terminal || earlier != null)
                && upperSpaceLedgerBoundaryInk(gray, width, height, earlier, left, head, right, lower, physical)
                && upperSpaceLedgerBoundaryInk(raw, width, height, earlier, left, head, right, lower, physical);
    }

    private static boolean upperSpaceLedgerBoundaryInk(byte[] gray, int width, int height,
            Component earlier, Component left, Component head, Component right, Component lower, Staff staff) {
        float gap = staff.pitchGap;
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap))
            return false;
        var budget = new PrintedBeamShafts.Budget(lower == null ? 32_000 : 64_000);
        var before = downShaft(gray, width, height, left, gap, budget);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        if (shaft == null && earlier != null && lower != null) {
            var shared = PrintedBeamShafts.at(gray, width, height, lower.centerX(), lower.centerY(),
                    gap, budget).stream().filter(s -> s.direction() == 1).toList();
            var upper = PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY() + .12f * gap,
                    gap, budget).stream().filter(s -> s.direction() == 1).toList();
            if (shared.size() == 1 && upper.size() == 1 && Math.abs(shared.get(0).left() - upper.get(0).left()) <= 2
                    && Math.abs(shared.get(0).endY() - upper.get(0).endY()) <= 2) shaft = upper.get(0);
        }
        var after = downShaft(gray, width, height, right, gap, budget);
        if (before == null || shaft == null || after == null
                || Math.abs(shaft.left() - head.minX()) > gap * .24f
                || shaft.endY() < staff.top + gap * 1.8f) return false;
        boolean leftLink = FingeringAnnotationFilter.pairedBeamRails(gray, width, height, before, shaft, gap);
        boolean rightLink = FingeringAnnotationFilter.pairedBeamRails(gray, width, height, shaft, after, gap);
        if (earlier != null) {
            var start = downShaft(gray, width, height, earlier, gap, budget);
            if (!leftLink || rightLink || start == null
                    || !FingeringAnnotationFilter.pairedBeamRails(gray, width, height, start, before, gap))
                return false;
        } else if (leftLink || !rightLink) {
            return false;
        }
        if (Float.isFinite(printedLedgerLine(
                gray, width, height, head, staff.top - 5 * gap, gap, false))) return false;
        for (int rule = 1; rule <= 4; rule++) {
            float row = staff.top - rule * gap;
            if (shortUpperSpaceLedger(gray, width, height, head, shaft.left(), row, gap, rule == 4)) continue;
            if (earlier == null || lower == null || rule < 3 || row < lower.minY() - .15f * gap
                    || row > lower.maxY() + .15f * gap
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, lower.centerX(), lower.centerY(), gap))
                return false;
        }
        return true;
    }

    /** Four short ledger rules and a closed double rail identify a high filled terminal head. */
    static boolean closedDoubleRailUpperLedger(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            java.util.Set<Component> closingLedgerSixths) {
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        if (raw == null || owner.count != 1 || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || Math.abs(position - 18) > .30f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs))
            return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] rawShaft = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || !sameDownwardLedgerShaft(shaft, rawShaft)
                || Math.abs(head.minX() - shaft[0]) > gap * .22f
                || shaft[1] < physical.top + gap * 1.8f
                || shaft[1] > physical.bottom + gap * .5f) return false;
        Component companion = null;
        for (int rule = 1; rule <= 4; rule++) {
            float y = physical.top - rule * gap;
            if (shortUpperSpaceLedger(gray, width, height, head, shaft[0], y, gap, false)
                    && shortUpperSpaceLedger(raw, width, height, head, rawShaft[0], y, gap, false))
                continue;
            if (rule != 2 && rule != 3) return false;
            if (companion == null) companion = closingHighLedgerSixthCompanion(
                    labels, gray, raw, width, height, head, owner, staffs, heads, gap, shaft, rawShaft);
            if (companion == null || y < companion.minY() - gap * .18f || y > companion.maxY() + gap * .18f)
                return false;
        }
        Component previous = null;
        for (var peer : heads) {
            float dx = head.centerX() - peer.centerX();
            if (dx < gap * 1.8f || dx > gap * 3.15f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.7f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !hasHeadLedgerSupport(labels, gray, width, height, peer, physical, false, staffs))
                continue;
            if (previous != null) return false;
            previous = peer;
        }
        if (previous == null) return false;
        int[] incoming = attachedRawStem(gray, width, height, previous, gap, 2, 170);
        int[] rawIncoming = attachedRawStem(raw, width, height, previous, gap, 2, 170);
        boolean closed = incoming != null && incoming[2] == 1 && sameDownwardLedgerShaft(incoming, rawIncoming)
                && LinkedFilledThirds.ends(gray, width, gap, incoming, shaft)
                && LinkedFilledThirds.ends(raw, width, gap, rawIncoming, rawShaft);
        if (closed && companion != null) closingLedgerSixths.add(head);
        return closed;
    }

    static boolean provedClosingLedgerSharp(byte[] gray, byte[] raw, int width,
            int height, Component head, Component glyph, float gap) {
        if (raw == null || glyph.maxX() >= head.minX() || head.minX() - glyph.maxX() > gap * .45f
                || Math.abs(glyph.centerY() - head.centerY()) > gap * .30f) return false;
        int left = Math.max(0, glyph.minX() - Math.round(gap * .22f));
        int right = Math.min(head.minX() + 1, glyph.maxX() + Math.round(gap * .12f));
        int top = Math.max(0, glyph.minY() - Math.round(gap * .12f));
        int bottom = Math.min(height - 1, glyph.maxY() + Math.round(gap * .12f));
        return DoubleSharpEvidence.rawSharpInBounds(gray, width, height, head, gap, left, right, top, bottom, false, true)
                && DoubleSharpEvidence.rawSharpInBounds(raw, width, height, head, gap, left, right, top, bottom, false, true);
    }

    /** The lower filled member can cover the two middle ledger rules of a closing sixth. */
    private static Component closingHighLedgerSixthCompanion(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff owner, List<Staff> staffs, List<Component> heads, float gap, int[] shaft, int[] rawShaft) {
        Component lower = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .20f
                    || Math.abs((peer.centerY() - head.centerY()) / gap - 2.5f) > .25f
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !sameDownwardLedgerShaft(shaft,
                            attachedRawStem(gray, width, height, peer, gap, 2, 170))
                    || !sameDownwardLedgerShaft(rawShaft,
                            attachedRawStem(raw, width, height, peer, gap, 2, 170))) continue;
            if (lower != null) return null;
            lower = peer;
        }
        return lower;
    }

    /** A filled sixth on the fifth ledger can meet another dyad's rules on the beam side. */
    private record RemoteSixth(Component upper, Component lower) {
        float x() { return (upper.centerX()+lower.centerX())*.5f; }
    }

    /** A complete closed double-beam quartet can carry real sixths through crowded upper ledger ink. */
    static int closedRemoteSixthQuartetStep(byte[] labels,byte[] gray,byte[] raw,int w,int h,
            Component head,Staff physical,Staff owner,List<Staff> staffs,List<Component> heads) {
        float gap=physical.pitchGap;
        float step=(physical.pitchBottom-head.centerY())*2/gap;
        if(raw==null || owner.count!=1 || gap<12 || gap>24 || step<10.5f || step>20.5f
                || Math.abs(physical.pitchBottom-owner.pitchBottom)>.55f*gap
                || competingPrintedCore(labels,gray,w,h,head,physical,staffs)) return 0;
        var window=new ArrayList<Component>();
        for(var h1:heads) {
            float height=(physical.pitchBottom-h1.centerY())*2/gap;
            if(Math.abs(h1.centerX()-head.centerX())<=8.6f*gap && height>=8.6f && height<=22.4f
                    && FilledSparseBeamHead.completeInterior(gray,w,h,h1.centerX(),h1.centerY(),gap)
                    && FilledSparseBeamHead.completeInterior(raw,w,h,h1.centerX(),h1.centerY(),gap))
                window.add(h1);
        }
        var columns=new ArrayList<RemoteSixth>();
        for(var upper:window) {
            Component lower=null;
            for(var peer:window) {
                if(Math.abs(upper.centerX()-peer.centerX())>.23f*gap
                        || Math.abs((peer.centerY()-upper.centerY())/gap-2.5f)>.30f) continue;
                if(lower!=null) return 0;
                lower=peer;
            }
            if(lower!=null) columns.add(new RemoteSixth(upper,lower));
        }
        columns.sort(Comparator.comparingDouble(RemoteSixth::x));
        int matching=-1;
        for(int i=0;i<columns.size();i++) {
            var column=columns.get(i);
            if(column.upper==head || column.lower==head) {
                if(matching!=-1) return 0;
                matching=i;
            }
        }
        if(matching<0) return 0;
        for(int start=Math.max(0,matching-3);start<=matching && start+4<=columns.size();start++) {
            var row=columns.subList(start,start+4);
            var shapes=row.stream().map(c -> new ClosedFourDyadBeam.Head(c.x(),c.upper.centerY(),c.lower.centerY()))
                    .toArray(ClosedFourDyadBeam.Head[]::new);
            if(!remoteQuartetRails(gray,w,h,shapes,gap,physical.pitchBottom)
                    || !remoteQuartetRails(raw,w,h,shapes,gap,physical.pitchBottom)) continue;
            for(var c:row) {
                if(c.lower==head || c.upper==head) continue;
                if(staffForHead(labels,gray,w,h,staffs,c.lower)==owner
                        && CrossedChordRecovery.hasHeadLedgerSupport(labels,gray,w,h,c.lower,physical,false,staffs,heads)) {
                    var target=columns.get(matching);
                    var lower=target.lower;
                    var current=localStaffPitch(labels,gray,w,h,owner,lower);
                    int normal=printedPitchStep(gray,w,h,lower,
                            printedLedgerBottom(gray,w,h,lower,current[0],current[1]),current[1]);
                    var original=localStaffPitch(labels,raw,w,h,owner,lower);
                    int source=printedPitchStep(raw,w,h,lower,
                            printedLedgerBottom(raw,w,h,lower,original[0],original[1]),original[1]);
                    if(normal!=source || normal<9 || normal>17) return 0;
                    return head==lower?normal:normal+5;
                }
            }
        }
        return 0;
    }

    private static boolean remoteQuartetRails(byte[] plane,int w,int h,ClosedFourDyadBeam.Head[] shapes,
            float gap,float floor) {
        return ClosedFourDyadBeam.proves(plane,w,h,shapes,gap,1)
                || ClosedFourDyadBeam.provesAcrossDistinctStaffRules(plane,w,h,shapes,gap,floor,1);
    }

    /** A filled upper head may use the lower sixth's shaft where ledger strokes are crowded. */
    static int pairedFarLedgerSixthStep(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component high, Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        float nominal = (physical.pitchBottom - high.centerY()) * 2 / gap;
        if (raw == null || owner.count != 1 || gap < 12 || gap > 24
                || nominal < 16.65f || nominal > 18.6f
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > .55f * gap
                || !FilledSparseBeamHead.completeInterior(gray, width, height, high.centerX(), high.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, high.centerX(), high.centerY(), gap)
                || competingPrintedCore(labels, gray, width, height, high, physical, staffs)) return 0;
        Component lower = null;
        var neighbors = new ArrayList<Component>();
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - high.centerX()), dy = peer.centerY() - high.centerY();
            if (dx <= .22f * gap && dy >= 2.33f * gap && dy <= 2.70f * gap
                    && staffForHead(labels, gray, width, height, staffs, peer) == owner) {
                if (lower != null) return 0;
                lower = peer;
            } else if (dx >= 2.05f * gap && dx <= 3.4f * gap && dy >= 1.85f * gap && dy <= 3.25f * gap) {
                neighbors.add(peer);
            }
        }
        if (lower == null || neighbors.isEmpty()
                || !hasHeadLedgerSupport(labels, gray, width, height, lower, physical, false, staffs)
                || !FilledSparseBeamHead.completeInterior(gray, width, height, lower.centerX(), lower.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, lower.centerX(), lower.centerY(), gap))
            return 0;
        var a = localStaffPitch(labels, gray, width, height, owner, lower);
        var b = localStaffPitch(labels, raw, width, height, owner, lower);
        int lowerStep = printedPitchStep(gray, width, height, lower,
                printedLedgerBottom(gray, width, height, lower, a[0], a[1]), a[1]);
        int rawStep = printedPitchStep(raw, width, height, lower,
                printedLedgerBottom(raw, width, height, lower, b[0], b[1]), b[1]);
        if ((lowerStep != 12 && lowerStep != 13) || lowerStep != rawStep
                || Math.abs(nominal - (lowerStep + 5)) > .55f) return 0;
        var budget = new PrintedBeamShafts.Budget(120_000);
        var shaft = downShaft(gray, width, height, high, gap, budget);
        var printed = downShaft(raw, width, height, high, gap, budget);
        if (!overlappingDownShafts(shaft, printed)
                || !overlappingDownShafts(shaft, downShaft(gray, width, height, lower, gap, budget))
                || !overlappingDownShafts(printed, downShaft(raw, width, height, lower, gap, budget))
                || shaft.endY() < physical.top + .65f * gap || shaft.endY() > physical.bottom + .25f * gap) return 0;
        for (var peer : neighbors) {
            if (staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !hasHeadLedgerSupport(labels, gray, width, height, peer, physical, false, staffs)) continue;
            var peerNormal = downShaft(gray, width, height, peer, gap, budget);
            var peerRaw = downShaft(raw, width, height, peer, gap, budget);
            if (!overlappingDownShafts(peerNormal, peerRaw)) continue;
            boolean before = peer.centerX() < high.centerX();
            if (WrappedEighthTriplets.matchesBeamRails(gray, width, height,
                        before ? peerNormal : shaft, before ? shaft : peerNormal, gap, 2)
                    && WrappedEighthTriplets.matchesBeamRails(raw, width, height,
                        before ? peerRaw : printed, before ? printed : peerRaw, gap, 2)) return lowerStep + 5;
        }
        return 0;
    }

    static boolean linkedHighLedgerSixth(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        float ledgerY = physical.pitchBottom - gap * 9;
        if (raw == null || owner.count != 1 || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || Math.abs(head.centerY() - ledgerY) > gap * .19f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return false;
        float normalized = printedLedgerLine(gray, width, height, head, ledgerY, gap, true);
        float original = printedLedgerLine(raw, width, height, head, ledgerY, gap, true);
        if (!Float.isFinite(normalized) || !Float.isFinite(original)
                || Math.abs(normalized - original) > gap * .12f) return false;
        var budget = new PrintedBeamShafts.Budget(200_000);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        var printed = downShaft(raw, width, height, head, gap, budget);
        if (!overlappingDownShafts(shaft, printed)
                || Math.abs(shaft.left() - head.minX()) > gap * .22f
                || shaft.endY() < physical.top + gap * 1.8f
                || shaft.endY() > physical.bottom + gap * .6f) return false;

        Component lower = null, following = null, distant = null;
        boolean ordinaryLower = false, ambiguousDistant = false;
        for (var peer : heads) {
            float dx = (peer.centerX() - head.centerX()) / gap;
            float step = (physical.pitchBottom - peer.centerY()) * 2 / gap;
            boolean same = Math.abs(dx) <= .2f && Math.abs(step - 13) <= .40f;
            boolean near = dx >= 1.60f && dx <= 2.45f && Math.abs(step - 13) <= 2.3f;
            boolean far = dx > 2.45f && dx <= 4.75f && Math.abs(step - 13) <= 2.3f;
            if ((!same && !near && !far) || staffForHead(labels, gray, width, height, staffs, peer) != owner)
                continue;
            boolean ordinary = filledBeamEndpointCore(gray, width, height, peer, gap)
                    && filledBeamEndpointCore(raw, width, height, peer, gap);
            if (!ordinary && (!same
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)))
                continue;
            if (same) {
                if (lower != null) return false;
                lower = peer;
                ordinaryLower = ordinary;
            } else if (near) {
                if (following != null) return false;
                following = peer;
            } else {
                if (distant != null) ambiguousDistant = true;
                distant = peer;
            }
        }
        boolean extended = following == null;
        if (extended && !ambiguousDistant) following = distant;
        if (!extended && !ordinaryLower) return false;
        if (lower == null || following == null
                || !overlappingDownShafts(shaft, downShaft(gray, width, height, lower, gap, budget))
                || !overlappingDownShafts(printed, downShaft(raw, width, height, lower, gap, budget))) return false;
        int witnessed = 0;
        for (int step = 10; step < 18; step += 2) {
            float row = physical.pitchBottom - step * gap * .5f;
            if (row >= lower.minY() - gap * .16f && row <= lower.maxY() + gap * .16f) continue;
            if (!UpperLedgerEvidence.finiteStemsideLedger(gray, width, height, head.centerX(), shaft.left(), row, gap)
                    || !UpperLedgerEvidence.finiteStemsideLedger(raw, width, height, head.centerX(), printed.left(), row, gap))
                return false;
            witnessed++;
        }
        var next = downShaft(gray, width, height, following, gap, budget);
        var nextPrinted = downShaft(raw, width, height, following, gap, budget);
        if (witnessed < 2 || budget.refused() || !overlappingDownShafts(next, nextPrinted)) return false;
        if (!extended)
            return WrappedEighthTriplets.matchesBeamRails(gray, width, height, shaft, next, gap, 2)
                    && WrappedEighthTriplets.matchesBeamRails(raw, width, height, printed, nextPrinted, gap, 2);
        var track = physical.pitchTrack;
        if (track == null) {
            track = StaffPitchTrack.linear(width, physical.pitchBottom, gap, physical.pitchSlope);
            int middle = (shaft.right() + next.left()) / 2;
            var estimated = track.at(middle);
            int confirmed = 0, tolerance = Math.round(gap * .12f);
            for (int i = 0; i < 5; i++) {
                int rule = Math.round(estimated[0] - i * estimated[1]);
                for (int y = rule - tolerance; y <= rule + tolerance; y++) {
                    if (FlagRootStaffRule.matches(gray, width, height, y, middle, gap, 165)
                            && FlagRootStaffRule.matches(raw, width, height, y, middle, gap, 165)) {
                        confirmed++;
                        break;
                    }
                }
            }
            if (confirmed < 3) return false;
        }
        return WrappedEighthTriplets.matchesExactlyTwoBeamRails(gray, width, height, shaft, next, gap, track)
                && WrappedEighthTriplets.matchesExactlyTwoBeamRails(raw, width, height, printed, nextPrinted, gap, track);
    }

    private static boolean overlappingDownShafts(
            PrintedBeamShafts.Shaft one, PrintedBeamShafts.Shaft two) {
        return one != null && two != null && one.left() <= two.right() && two.left() <= one.right()
                && Math.abs(one.endY() - two.endY()) <= 2;
    }

    /** Read a widened ledger ladder when the lower octave head borders two of its rules. */
    static int sharedOctaveLedgerApex(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff physical, Staff owner,
            List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        if (owner.count != 1 || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap * .25f
                || head.centerY() >= physical.top - 4.5f * gap) return 0;
        float phase = (physical.pitchBottom - head.centerY()) * 2 / gap;
        if (phase < 17.5f || phase > 20.9f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return 0;

        Component lower = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > .16f * gap
                    || Math.abs(peer.centerY() - head.centerY() - 3.5f * gap) > .31f * gap
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            if (lower != null) return 0;
            lower = peer;
        }
        if (lower == null
                || !FilledSparseBeamHead.completeInterior(gray, width, height, lower.centerX(), lower.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, lower.centerX(), lower.centerY(), gap))
            return 0;
        float lowerPhase = (physical.pitchBottom - lower.centerY()) * 2 / gap;
        int lowerStep = Math.round(lowerPhase), step = lowerStep + 7;
        if ((step != 18 && step != 20) || Math.abs(lowerPhase - lowerStep) > .33f
                || phase - step < .35f || phase - step > .87f) return 0;

        var next = UpperLedgerEvidence.nextDescendingLedgerPeer(lower, gap, 2.86f, labels, gray, width, height, owner, staffs, heads);
        if (next == null) return 0;
        var last = UpperLedgerEvidence.nextDescendingLedgerPeer(next, gap, 2.86f, labels, gray, width, height, owner, staffs, heads);
        if (last == null) return 0;
        return provesSharedOctaveApex(gray, width, height, head, lower, next, last, physical, step)
                && provesSharedOctaveApex(raw, width, height, head, lower, next, last, physical, step)
                ? step : 0;
    }

    private static boolean provesSharedOctaveApex(byte[] plane, int width, int height,
            Component head, Component lower, Component next, Component last, Staff staff, int step) {
        float gap = staff.pitchGap;
        var budget = new PrintedBeamShafts.Budget(200_000);
        var upperShaft = downShaft(plane, width, height, head, gap, budget);
        var shaft = downShaft(plane, width, height, lower, gap, budget);
        var middle = downShaft(plane, width, height, next, gap, budget);
        var end = downShaft(plane, width, height, last, gap, budget);
        if (!overlappingDownShafts(upperShaft, shaft) || middle == null || end == null || budget.refused()
                || Math.abs(upperShaft.left() - head.minX()) > .22f * gap
                || !WrappedEighthTriplets.matchesRailBridge(plane, width, height, shaft, middle, gap, true)
                || !WrappedEighthTriplets.matchesRailBridge(plane, width, height, middle, end, gap, true))
            return false;
        int rules = (step - 8) / 2;
        float ledgerGap = (staff.top - head.centerY()) / rules;
        if (ledgerGap < 1.03f * gap || ledgerGap > 1.12f * gap
                || !Float.isFinite(printedLedgerLine(plane, width, height, head, head.centerY(), gap, true)))
            return false;
        int occluded = 0;
        for (int i = 1; i < rules; i++) {
            float row = staff.top - i * ledgerGap;
            if (UpperLedgerEvidence.finiteStemsideLedger(plane, width, height, head.centerX(), shaft.left(), row, gap)) continue;
            if (!ledgerFlanksOutsideOctaveHead(plane, width, height, lower, shaft.left(), row, gap))
                return false;
            int side = row < lower.centerY() ? 1 : 2;
            if ((occluded & side) != 0) return false;
            occluded |= side;
        }
        return occluded != 0;
    }

    private static boolean ledgerFlanksOutsideOctaveHead(byte[] plane, int width, int height,
            Component lower, int shaft, float expected, float gap) {
        float offset = Math.abs(expected - lower.centerY());
        if (offset < .35f * gap || offset > .70f * gap) return false;
        int left = shaft - Math.round(gap * .19f);
        int right = Math.max(lower.maxX(), Math.round(lower.centerX() + gap * .64f));
        int length = Math.max(3, Math.round(gap * .22f));
        int radius = Math.round(gap * .16f), flank = Math.round(gap * .43f);
        int mid = Math.round(expected);
        if (left < 0 || right + length > width || mid - radius - flank < 0
                || mid + radius + flank >= height) return false;
        for (int y = mid - radius; y <= mid + radius; y++) {
            if ((plane[y * width + left] & 255) >= 165) continue;
            int dark = 0;
            for (int x = left; x < right + length; x++)
                if ((plane[y * width + x] & 255) < 165) dark++;
            if (dark < .93f * (right + length - left)) continue;
            int isolated = 0;
            for (int x = right; x < right + length; x++)
                if ((plane[y * width + x] & 255) < 165
                        && (plane[(y - flank) * width + x] & 255) >= 210
                        && (plane[(y + flank) * width + x] & 255) >= 210) isolated++;
            if (isolated == length) return true;
        }
        return false;
    }

    record ParallelRows(float top, float gap) {}
}
