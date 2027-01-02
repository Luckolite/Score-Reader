// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class SingleStaffRecovery {
    private SingleStaffRecovery() {}

    // At a bar edge a spot on a rule can be segmented as an extra quarter.
    // A filled head needs independent lateral ink or a shaft. Reject only a
    // taper ending flush with a continuous rule, isolated above and below.
    static boolean ruleTaper(byte[] ink, int w, int h, int x, int y, float gap) {
        int r = Math.round(.66f * gap), span = 2*r + 1;
        if (gap < 10 || gap > 32 || x < r || x+r >= w || y-gap < 0 || y+gap >= h) return false;
        int tip = -1, rule = -1, last = 0;
        for (int row = y - Math.round(.56f * gap); row <= y + Math.round(.56f * gap); row++) {
            int count = 0;
            for (int col = x-r; col <= x+r; col++) if ((ink[row*w+col]&255)<150) count++;
            if (rule >= 0) {
                if (row > rule + .42f*gap && count > 0) return false;
                continue;
            }
            if (count == 0 && tip < 0) continue;
            if (tip < 0) {
                if (count > .3f*gap || row > y - .3f*gap) return false;
                tip = row;
            }
            if (count < last || count == 0) return false;
            if (count == span) {
                if (row < y || row - tip < gap*.4f || row > y + gap*.24f || last < gap*.72f) return false;
                rule = row;
            }
            last = count;
        }
        return rule >= 0;
    }

    /** Two short ledger lines plus an independently printed downstem and
     * its beam locate a note in the space below the second ledger. */
    private static boolean beamedSecondLedgerSpace(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff) {
        if (staff == null || staff.count != 2 || staff.index != 1 || raw == gray || !sameRaster(gray, raw)
                || labels == null || raw.length != labels.length || raw.length != (long) w * h) return false;
        float gap = staff.pitchGap;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (gap < 12 || y - staff.pitchBottom < gap * 1.9f || y - staff.pitchBottom > gap * 2.8f
                || head.area() < gap * gap * .5f || x < gap || x + 2 * gap >= w || y < 2 * gap || y + 3.5f * gap >= h
                || labels[y * w + x] != OmrMeasurePostProcessor.NOTEHEAD) return false;
        int radius = Math.round(gap * .44f);
        for (int ledger = 0; ledger < 2; ledger++) {
            boolean rule = false;
            for (int i = Math.round(gap * (ledger + .39f)); i <= gap * (ledger + .73f); i++) {
                int dark = 0, paper = 0;
                for (int col = x - radius; col <= x + radius; col++) {
                    int p = (y - i) * w + col;
                    if ((raw[p] & 255) < 130 && (gray[p] & 255) < 130) dark++;
                    if ((raw[p - w * Math.round(.23f * gap)] & 255) > 180) paper++;
                }
                if (dark > radius * 1.8f && paper > radius * 1.5f) rule = true;
            }
            if (!rule) return false;
        }
        for (int col = x - Math.round(.60f * gap); col < x - .20f * gap; col++) {
            int shaft = 0;
            for (int i = 1; i < gap * 3.4f; i++) {
                int p = (y + i) * w + col;
                if ((gray[p] & 255) > 140 || (raw[p] & 255) > 140) break;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if (shaft < gap * 1.5f || i < gap * 2.1f) continue;
                int rail = 0;
                for (int k = 1; k <= gap * 1.7f; k++) {
                    if ((raw[p + k] & 255) > 130 || (gray[p + k] & 255) > 130) break;
                    if (labels[p + k] == OmrMeasurePostProcessor.SYMBOL) rail++;
                }
                if (rail >= gap * 1.4f) return true;
            }
        }
        return false;
    }

    /** Resolve independently printed historical opening symbols before pitch assignment. */
    static int reviewSingleStaffOpening(List<DetectedNote> detected, List<Staff> staffs,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] annotationGray,
            int width, int height) {
        if (staffs.size() == 1 && !measures.isEmpty() && !detected.isEmpty()) {
            var frame = staffs.get(0);
            float left = measures.get(0).left() * width;
            if (detected.stream().anyMatch(n -> n.head().centerX() > left + 5 * frame.gap))
                detected.removeIf(n -> n.event().measureIndex() == 0 && n.event().stemDirection() == 0
                        && n.event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                        && OpeningConnectorInk.covers(gray, width, height, left, frame.bottom, frame.gap, n.head().centerX())
                        && OpeningConnectorInk.covers(annotationGray, width, height, left, frame.bottom, frame.gap, n.head().centerX()));
            for (int i = 0; i < detected.size(); i++) {
                var n = detected.get(i);
                if (n.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
                DetectedNote prev = null;
                for (var candidate : detected) {
                    if (candidate.event().measureIndex() == n.event().measureIndex() && candidate.head().centerX() < n.head().centerX()
                            && (prev == null || prev.head().centerX() < candidate.head().centerX())) prev = candidate;
                }
                if (prev != null
                        && prev.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.event().staffStep() == prev.event().staffStep() && n.event().staffStep() % 2 != 0
                        && n.head().centerX() > prev.head().centerX() + 3 * frame.gap
                        && OpeningConnectorInk.fleck(gray, width, height, n.head().centerX(), n.head().centerY(), frame.gap)
                        && OpeningConnectorInk.fleck(annotationGray, width, height, n.head().centerX(), n.head().centerY(), frame.gap)) {
                    var event = n.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
                    detected.set(i, new DetectedNote(event, n.head(), n.staffGap()));
                }
            }
        }
        int historicFifths = 0;
        if (staffs.size() == 1 && !detected.isEmpty()
                && detected.get(0).event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_SOPRANO) {
            var frame = staffs.get(0);
            var key = PrintedCClef.signature(gray, width, height, frame.bottom, frame.gap);
            if (key != null) {
                boolean valid = true;
                for (var note : detected) {
                    if (note.head().centerX() > key.last() + .6f * frame.gap) continue;
                    if (!key.owns(note.head().centerX(), note.head().centerY())
                            || note.event().stemDirection() != 0 || note.event().beamCount() != 0) valid = false;
                }
                if (valid && detected.stream().anyMatch(n -> n.head().centerX() > key.last() + frame.gap)) {
                    detected.removeIf(n -> key.owns(n.head().centerX(), n.head().centerY()));
                    historicFifths = key.fifths();
                }
            }
            if (key == null || historicFifths > 0) {
                for (int i = 0; i < detected.size(); i++) {
                    var note = detected.get(i);
                    var head = note.head();
                    if (note.event().clefBottomDiatonic() != ScoreNoteEvent.CLEF_SOPRANO
                            || note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || note.event().staffStep() % 2 == 0) continue;
                    int x = PrintedCClef.cross(gray, width, head.centerY(),
                            head.centerX() - 1.5f * frame.gap, head.centerX() - .9f * frame.gap, frame.gap);
                    if (x < 0 && historicFifths > 0) {
                        for (int dir : new int[]{-1, 1}) {
                            x = PrintedCClef.cross(gray, width, head.centerY() + dir * .08f * frame.gap,
                                    head.centerX() - 1.5f * frame.gap, head.centerX() - .9f * frame.gap, frame.gap);
                            if (x >= 0) break;
                        }
                    }
                    if (x < 0) continue;
                    int owned = 0;
                    int radius = Math.round(.4f * frame.gap);
                    for (int dy = -radius; dy <= radius; dy++)
                        for (int dx = -radius; dx <= radius; dx++) {
                            int pixel = (Math.round(head.centerY()) + dy) * width + x + dx;
                            if ((labels[pixel] == OmrMeasurePostProcessor.CLEF_OR_KEY
                                    || historicFifths > 0 && labels[pixel] == OmrMeasurePostProcessor.SYMBOL)
                                    && (gray[pixel] & 255) < 165)
                                owned++;
                        }
                    if (owned < .18f * frame.gap * frame.gap) continue;
                    detected.set(i, new DetectedNote(note.event().withWrittenAccidental(1), head, note.staffGap()));
                }
            }
        }

        if (staffs.size() == 1 && !detected.isEmpty()
                && detected.get(0).event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN) {
            var frame = staffs.get(0);
            var opening = FlatTrebleHeader.read(gray, width, height, frame.bottom, frame.gap);
            if (opening != null) {
                boolean valid = true, music = false;
                for (var n : detected) {
                    if (opening.owns(n.head().centerX(), n.head().centerY())) {
                        if (n.event().stemDirection() != 0 || n.event().beamCount() != 0 || n.event().measureIndex() != 0)
                            valid = false;
                    } else if (n.head().centerX() < opening.rule() + 7 * frame.gap) valid = false;
                    else music = true;
                }
                if (valid && music) {
                    historicFifths = -opening.flats();
                    detected.removeIf(n -> opening.owns(n.head().centerX(), n.head().centerY()));
                    for (int i = 0; i < detected.size(); i++) {
                        var n = detected.get(i);
                        if (n.event().clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN) break;
                        detected.set(i, new DetectedNote(n.event().withClef(ScoreNoteEvent.CLEF_TREBLE), n.head(), n.staffGap()));
                    }
                }
            }
        }
        return historicFifths;
    }

    // Opposed hook rests sometimes produce two small head owners. Require
    // simultaneous evidence in both rasters and another complete pair.
    // In two voices a short quarter-rest zigzag beneath a sustained whole
    // can split into two unrelated "heads". Require the complete turn in
    // both native exposures before adjudicating the components together.
    private static List<ScoreRestEvent> lowQuarterTurns(List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            List<Component> heads, List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        if (joined.size() > 2048 || gray.length != (long) w * h) return rests;
        var remove = new ArrayList<DetectedNote>();
        List<ScoreRestEvent> result = null;
        next: for (var anchor : joined) {
            var n = anchor.event();
            float g = anchor.staffGap();
            if (n.staffCount() != 1 || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 4 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.staffStep() < 8 || n.measureIndex() < 0 || n.measureIndex() >= bars.size()
                    || !(g >= 9 && g <= 32)) continue;
            int x = Math.round(anchor.head().centerX()), y = Math.round(anchor.head().centerY());
            var bar = bars.get(n.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            if (width < 6*g || n.positionInMeasure() > .28f) continue;
            for (var rest : rests) if (rest.measureIndex() == n.measureIndex()
                    && Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * width < g) continue next;
            var aliases = new ArrayList<DetectedNote>();
            DetectedNote early = null;
            boolean wide = false;
            int later = 0;
            for (var d : joined) {
                var e = d.event();
                if (d == anchor || e.measureIndex() != n.measureIndex()) continue;
                var c = d.head();
                float dx = c.centerX() - x;
                if (dx > 2*g) {
                    if (c.centerY() > y + 2*g) later++;
                    continue;
                }
                if (e.staffCount() != 1 || e.kind() != ScoreNoteEvent.Kind.PITCHED
                        || e.stemDirection() != 0 || e.augmentationDots() != 0 || e.tiedFromPrevious()
                        || e.crossStaffBeam() || e.articulations() != 0 || e.boundaryTies() != 0
                        || e.tupletDivisor() != 1 || e.unbeamedDurationBeats() > 1
                        || e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || e.visualSize() != ScoreNoteEvent.VisualSize.FULL || !ownership.mayRemove(c))
                    continue next;
                if (dx < -g && early == null && e.beamCount() == 1 && e.staffStep() == -2) {
                    early = d;
                    continue;
                }
                if (Math.abs(dx) > .52f*g || c.centerY() < y + 3*g || c.centerY() > y + 6*g
                        || c.maxX()-c.minX()+1 > 1.5f*g || c.maxY()-c.minY()+1 > Math.round(1.3f*g)) continue next;
                wide |= c.maxX()-c.minX()+1 > 1.2f*g;
                aliases.add(d);
            }
            if (later < 2 || aliases.size() > 2 || aliases.isEmpty() && early != null) continue;
            // A rest can leave no head component, or a broad merged one. In
            // either case require its full silhouette on both exposures.
            boolean compact = !aliases.isEmpty() && !wide;
            // Split rest lobes give an independent lower staff reference when
            // the system-wide gap underestimates the local spacing.
            float hint = g;
            if (aliases.size() == 2) {
                float lower = Math.max(aliases.get(0).head().centerY(), aliases.get(1).head().centerY());
                float estimated = (lower - y) / 5;
                if (estimated > g * 1.05f && estimated <= g * 1.20f) hint = estimated;
            }
            float[] a = lowTurnRules(gray, w, h, x, y, hint, compact);
            if (a == null) continue;
            float[] b = lowTurnRules(raw, w, h, x, y, hint, compact);
            if (b == null || Math.abs(a[0]-b[0]) > .16f*g || Math.abs(a[1]-b[1]) > .06f*g) continue;
            float floor = a[0], gap = a[1];
            for (var d : aliases) if (d.head().centerY() < floor - gap * 1.85f
                    || d.head().centerY() > floor + gap * .1f) continue next;
            if (early != null) {
                var c = early.head();
                if (Math.abs(c.centerY()-floor-gap) > gap*.2f || c.centerX() < bar.left()*w
                        || c.centerX() > bar.left()*w+gap || c.maxX()-c.minX()+1 > gap*1.12f
                        || c.maxY()-c.minY()+1 > gap*.85f
                        || !unsupportedLowerSpot(gray,w,h,c,gap) || !unsupportedLowerSpot(raw,w,h,c,gap))
                    continue;
                remove.add(early);
            }
            for (var d : joined) {
                var e = d.event();
                if (e.measureIndex() != n.measureIndex() || e.staffCount() != 1
                        || e.positionInMeasure() < .85f || e.stemDirection() != 0 || e.beamCount() != 0
                        || e.unbeamedDurationBeats() != 1 || e.augmentationDots() != 0 || e.tiedFromPrevious()
                        || e.boundaryTies() != 0 || e.articulations() != 0 || e.tupletDivisor() != 1
                        || e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || e.kind() != ScoreNoteEvent.Kind.PITCHED || !ownership.mayRemove(d.head())) continue;
                var c = d.head();
                int cx = Math.round(c.centerX()), cy = Math.round(c.centerY());
                if (c.maxX()-c.minX()+1 < gap && c.maxY()-c.minY()+1 < gap && bar.right()*w-cx < 1.4f*gap
                        && ruleTaper(gray,w,h,cx,cy,gap) && ruleTaper(raw,w,h,cx,cy,gap)) remove.add(d);
            }
            if (result == null) result = new ArrayList<>(rests);
            remove.addAll(aliases);
            result.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(), (floor-gap)/h,
                    2*gap/h, 0, 1, 1));
        }
        if (result == null) return rests;
        for (var d : remove) {
            int i = joined.indexOf(d);
            if (i < 0) continue;
            joined.remove(i);
            notes.remove(i);
            heads.remove(d.head());
        }
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    private static boolean unsupportedLowerSpot(byte[] gray, int w, int h, Component c, float g) {
        int x = Math.round(c.centerX()), y = Math.round(c.centerY());
        int r = Math.round(.68f*g);
        if (x < r || x+r >= w || y < r || y+r >= h) return false;
        int threshold = BeamInkThreshold.at(gray, w, h, x, y-r, y+r, g);
        int clear = 0;
        for (int row = y - r; row <= y - .4f*g; row++) {
            boolean blank = true;
            for (int i = -r; i <= r; i++)
                if ((gray[row*w+x+i]&255) < threshold) blank = false;
            if (blank) clear++;
            else if (clear < 2) clear = 0;
        }
        if (clear < 2) return false;
        for (int i = -r; i <= r; i++)
            if ((gray[(y+i)*w+x-r]&255) < threshold || (gray[(y+i)*w+x+r]&255) < threshold
                    || (gray[(y+r)*w+x+i]&255) < threshold) return false;
        return true;
    }

    private static float[] lowTurnRules(byte[] ink, int w, int h, int x, int y, float g, boolean compact) {
        for (float factor : new float[]{1, .95f, .90f, 1.05f}) {
            var frame = PrintedDirectionStaff.printedRules(ink, w, h, x, y+5.6f*g*factor, g*factor);
            if (frame != null) {
                boolean turn = compact && lowQuarterShape(ink, w, h, x, frame[0], frame[1]);
                return turn || lowerVoiceTurn(ink, w, h, x, frame[0], frame[1]) ? frame : null;
            }
        }
        return null;
    }

    static boolean lowerVoiceTurn(byte[] plane, int w, int h, int x, float bottom, float gap) {
        int radius = Math.round(1.1f * gap);
        if (gap < 9 || gap > 32 || x < radius || x + radius >= w
                || bottom < 3 * gap || bottom + gap >= h) return false;
        int high = 0, low = 255;
        for (int i = Math.round(bottom - 2 * gap); i < bottom; i++)
            for (int c = x - radius; c <= x + radius; c++) {
                int value = plane[i * w + c] & 255;
                high = Math.max(high, value);
                low = Math.min(low, value);
            }
        if (high - low < 60) return false;
        int cut = (high + low) / 2;
        int[] left = new int[2], right = new int[2], widest = new int[2];
        int[] tip = {-radius, -radius};
        for (int space = -1; space <= 2; space++) {
            int hits = 0;
            boolean outside = space < 0 || space > 1;
            int from = Math.round(bottom + (space - 2 + (outside ? .34f : .22f)) * gap);
            int to = Math.round(bottom + (space - 2 + (outside ? .55f : .78f)) * gap);
            int solid = 0;
            for (int y = from; y <= to; y++) {
                int a = radius, b = -radius, n = 0;
                for (int c = -radius; c <= radius; c++) if ((plane[y * w + x + c] & 255) < cut) {
                    a = Math.min(a, c);
                    b = c;
                    n++;
                }
                if (n == 0) continue;
                hits++;
                if (outside) continue;
                int span = b - a + 1;
                if (span > 1.18f * gap || span - n > .19f * gap) continue;
                solid++;
                if (span > widest[space]) {
                    left[space] = a;
                    right[space] = b;
                    widest[space] = span;
                }
                if (y == from) tip[space] = a;
            }
            if (outside) {
                if (hits > .20f * gap) return false;
            } else if (solid < .38f * gap || widest[space] < (.52f + space * .12f) * gap
                    || Math.abs(left[space] + right[space]) > gap) return false;
        }
        // A taller engraving begins above the middle line and curls
        // inward again before the lowest line.
        int top = Math.round(bottom - 2.32f * gap) * w + x;
        int foot = Math.round(bottom - .25f * gap) * w + x;
        int tipWidth = 0, toeWidth = 0, tipRight = -radius, toeRight = -radius;
        for (int c = -radius; c <= radius; c++) {
            if ((plane[top + c] & 255) < cut) { tipWidth++; tipRight = c; }
            if ((plane[foot + c] & 255) < cut) { toeWidth++; toeRight = c; }
        }
        if (tipWidth >= .12f * gap && tipWidth <= .48f * gap
                && toeWidth >= .16f * gap && toeWidth <= .64f * gap
                && right[0] - tipRight > .14f * gap && right[1] - toeRight > .20f * gap
                && right[1] > right[0] && toeRight > left[1] && tipRight > left[0]) return true;
        return (widest[1] > widest[0] || right[1] > right[0]) && tip[0] - left[0] >= .08f * gap
                && tip[1] - left[1] >= .1f * gap
                && left[1] <= left[0] && right[1] >= right[0] - .1f * gap;
    }

    static boolean lowQuarterShape(byte[] ink, int w, int h, int x, float floor, float g) {
        if (g < 9 || g > 32 || x < 2*g || x + 2*g >= w || floor < 3*g || floor + g >= h) return false;
        int r = Math.round(1.1f*g), lo = 255, hi = 0;
        for (int row = Math.round(floor-2*g); row < floor; row++) {
            for (int col = x-r; col <= x+r; col++) {
                int level = ink[row*w+col] & 255;
                lo = Math.min(lo, level);
                hi = Math.max(hi, level);
            }
        }
        if (hi-lo < 55) return false;
        int threshold = (hi+lo)/2;
        int[] left = new int[6], right = new int[6];
        for (int k = 0; k < 8; k++) {
            float rise = k < 6 ? 1.7f - k/3 - .2f*(k%3) : k == 6 ? 2.5f : -.55f;
            int p = w*Math.round(floor-rise*g)+x;
            int l = r+1, u = -r-1;
            for (int j = -r; j <= r; j++) {
                if ((ink[p+j]&255) >= threshold) continue;
                l = Math.min(l,j);
                u = j;
            }
            if (k >= 6) {
                if (l <= u) return false;
                continue;
            }
            if (u-l+1 < g*.14f || u-l+1 > g*1.18f) return false;
            left[k]=l; right[k]=u;
        }
        return left[0]-left[2] >= .15f*g && left[3]-left[5] >= .18f*g
                && right[2]-left[2] >= .48f*g && right[5]-left[5] >= .55f*g
                && left[2]-left[5] >= .08f*g && right[0] <= right[2];
    }

    // A terminal quarter turn can leave just its lower hook in the head
    // mask. Require an isolated fragment and a complete rest in both planes.
    private static List<ScoreRestEvent> terminalTurnFragments(List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            List<Component> heads, List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        if (joined.size() > 2048 || gray.length != (long) w * h) return rests;
        List<ScoreRestEvent> result = null;
        next: for (int i = joined.size() - 1; i >= 0; i--) {
            var hit = joined.get(i);
            var n = hit.event();
            var head = hit.head();
            float gap = hit.staffGap();
            if (n.staffCount() != 1 || n.measureIndex() < 0 || n.measureIndex() >= bars.size()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffStep() != 2
                    || n.beamCount() != 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.positionInMeasure() < .6f || !ownership.mayRemove(head)
                    || gap < 10 || gap > 26 || head.area() > gap * gap * .3f
                    || head.maxX() - head.minX() + 1 > .78f * gap || head.maxY() - head.minY() + 1 > gap) continue;
            var bar = bars.get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            if (span * (1 - n.positionInMeasure()) < gap * 2) continue;
            boolean prior = false;
            for (var peer : joined) {
                if (peer == hit || peer.event().measureIndex() != n.measureIndex()) continue;
                if (peer.head().centerX() > head.centerX() - 2.3f * gap) continue next;
                prior = true;
            }
            if (!prior) continue;
            for (var r : rests) if (r.measureIndex() == n.measureIndex()
                    && (n.positionInMeasure() - r.positionInMeasure()) * span < 2 * gap) continue next;
            float spacing = (bar.bottom() - bar.top()) * h / 8.2f;
            if (Math.abs(spacing - gap) > gap * .15f) continue;
            var turn = StaffRestSilhouette.terminalTurn(gray, raw, w, h, head.centerX(), head.centerY(), spacing);
            if (turn == null) continue;
            if (result == null) result = new ArrayList<>(rests);
            result.add(new ScoreRestEvent(n.measureIndex(), (turn[0] - bar.left() * w) / span,
                    turn[1] / h, 3 * turn[2] / h, 0, 1, 1));
            joined.remove(i);
            notes.remove(i);
            heads.remove(head);
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    static List<ScoreRestEvent> ensembleHooks(List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            List<Component> heads, List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        if (!sameRaster(gray, raw) || gray == raw || joined.size() != notes.size()) return rests;
        rests = lowQuarterTurns(rests, ownership, joined, notes, heads, bars, gray, raw, w, h);
        rests = terminalTurnFragments(rests, ownership, joined, notes, heads, bars, gray, raw, w, h);
        record Pair(int lower, int upper, int measure, int part, float x, float y, float g) {}
        var pairs = new ArrayList<Pair>();
        for (int i = 0; i < joined.size(); i++) {
            var lower = joined.get(i);
            var n = lower.event();
            float g = lower.staffGap(), x = lower.head().centerX(), y = lower.head().centerY();
            if (n.staffCount() < 4 || n.staffStep() % 2 == 0 || n.staffStep() < -1 || n.staffStep() > 7
                    || n.measureIndex() < 0 || n.measureIndex() >= bars.size()
                    || !hookOwner(lower, ownership, gray, raw, w, h, 1)) continue;
            int partner = -1;
            float cx = x + .26f * g, cy = y - .5f * g;
            boolean conflict = false;
            for (int j = 0; j < joined.size(); j++) {
                var upper = joined.get(j);
                if (i == j || upper.event().measureIndex() != n.measureIndex()
                        || upper.event().staffIndex() != n.staffIndex()) continue;
                float dx = (upper.head().centerX() - x) / g, dy = (y - upper.head().centerY()) / g;
                if (dx < -.45f || dx > 1.05f || dy < -.48f || dy > 1.48f) continue;
                if (partner >= 0 || dx < .32f || dx > .79f || dy < .82f || dy > 1.25f
                        || upper.event().staffStep() - n.staffStep() != 2
                        || !hookOwner(upper, ownership, gray, raw, w, h, -1)) {
                    conflict = true;
                    break;
                }
                partner = j;
                cx = (upper.head().centerX() + x) / 2;
                cy = (upper.head().centerY() + y) / 2;
            }
            if (conflict) continue;
            if (partner < 0 && (!QuarterHookPair.lobe(gray, w, h, x + .52f * g, y - g, g, -1)
                    || !QuarterHookPair.lobe(raw, w, h, x + .52f * g, y - g, g, -1))) continue;
            pairs.add(new Pair(i, partner, n.measureIndex(), n.staffIndex(), cx, cy, g));
        }
        if (pairs.stream().filter(p -> p.upper >= 0).count() < 2) return rests;
        var removed = new java.util.BitSet();
        var out = new ArrayList<>(rests);
        for (var p : pairs) {
            if (pairs.stream().noneMatch(q -> q != p && q.measure == p.measure && q.part != p.part
                    && Math.abs(q.x - p.x) < 1.4f * p.g && (p.upper >= 0 || q.upper >= 0))) continue;
            var bar = bars.get(p.measure);
            float span = (bar.right() - bar.left()) * w;
            if (span < 4 * p.g) continue;
            float at = (p.x - bar.left() * w) / span;
            if (at < 0 || at > 1) continue;
            removed.set(p.lower);
            if (p.upper >= 0) removed.set(p.upper);
            if (out.stream().noneMatch(r -> r.measureIndex() == p.measure && r.staffIndex() == p.part
                    && Math.abs(r.positionInMeasure() - at) * span < .65f * p.g
                    && Math.abs(r.pageY() * h - p.y) < p.g))
                out.add(new ScoreRestEvent(p.measure, at, p.y / h, 1.65f * p.g / h, p.part,
                        joined.get(p.lower).event().staffCount(), 1));
        }
        for (int i = removed.length() - 1; i >= 0; i = removed.previousSetBit(i - 1)) {
            heads.remove(joined.remove(i).head());
            notes.remove(i);
        }
        return out;
    }

    private static boolean hookOwner(DetectedNote d, CompactRestArbitration ownership, byte[] gray,
            byte[] raw, int w, int h, int dir) {
        var n = d.event();
        var c = d.head();
        float g = d.staffGap();
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.stemDirection() == 0 && n.beamCount() == 0 && !n.crossStaffBeam()
                && n.articulations() == 0 && n.augmentationDots() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && c.maxX() - c.minX() + 1 < .84f * g && c.maxY() - c.minY() + 1 < .78f * g
                && ownership.mayRemove(c)
                && QuarterHookPair.lobe(gray, w, h, c.centerX(), c.centerY(), g, dir)
                && QuarterHookPair.lobe(raw, w, h, c.centerX(), c.centerY(), g, dir);
    }

    static void recoverScriptNaturals(List<DetectedNote> notes, byte[] gray, byte[] raw, int w, int h) {
        if (notes.size() < 3 || w < 6L * h || !sameRaster(gray, raw) || raw == gray) return;
        for (int k = notes.size() - 1; k >= 0; k--) {
            var mark = notes.get(k);
            var n = mark.event();
            if (n.staffCount() != 1 || n.beamCount() == 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.articulations() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            float gap = mark.staffGap(), x = mark.head().centerX(), y = mark.head().centerY();
            if (!ScriptNatural.printed(gray, w, h, x, y, gap)
                    || !ScriptNatural.printed(raw, w, h, x, y, gap)) continue;
            int before = -1, after = -1;
            boolean conflict = false;
            for (int i = 0; i < notes.size(); i++) {
                var note = notes.get(i);
                if (i == k || note.event().measureIndex() != n.measureIndex()) continue;
                float dx = (note.head().centerX() - x)/gap;
                if (Math.abs(dx) > 2.25f) continue;
                if (dx < -1 && before < 0) before = i;
                else if (dx > 1.12f && after < 0) after = i;
                else conflict = true;
            }
            if (conflict || before < 0 || after < 0) continue;
            var prev = notes.get(before).event();
            var next = notes.get(after);
            if (prev.beamCount() == 0 || next.event().beamCount() == 0
                    || Math.abs(next.event().staffStep() - prev.staffStep()) != 1
                    || next.event().staffStep() - n.staffStep() != 2
                    || next.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            notes.set(after, new DetectedNote(next.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL),
                    next.head(), next.staffGap()));
            notes.remove(k);
        }
    }

    static List<ScoreRestEvent> separateWriting(List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            List<Component> heads, List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        if (w < 6L * h || !sameRaster(gray, raw) || raw == gray || joined.size() != notes.size()) return rests;
        for (int i = joined.size()-1; i >= 0; i--) {
            var d = joined.get(i);
            var n = d.event();
            var c = d.head();
            float g = d.staffGap();
            if (n.staffCount() != 1 || n.stemDirection() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.augmentationDots() != 0 || n.boundaryTies() != 0 || n.tiedFromPrevious()
                    || n.articulations() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || c.maxX()-c.minX()+1 > .82f*g || c.maxY()-c.minY()+1 > .8f*g || !ownership.mayRemove(c)) continue;
            if (n.staffStep() == 9 && n.beamCount() == 0 && n.unbeamedDurationBeats() >= 2
                    && ScriptTerminalInk.lettering(gray,w,h,c.centerX(),c.centerY(),g)
                    && ScriptTerminalInk.lettering(raw,w,h,c.centerX(),c.centerY(),g)) {
                boolean earlier = false, later = false;
                for (var other : joined) {
                    if (other.event().measureIndex() != n.measureIndex() || other.event().staffStep() >= 4) continue;
                    earlier |= other.head().centerX() < c.centerX();
                    later |= other.head().centerX() > c.centerX();
                }
                if (!earlier || !later) continue;
            } else if (n.staffStep() == 3 && n.beamCount() > 0 && n.measureIndex() == bars.size()-1
                    && ScriptTerminalInk.squareRest(gray,w,h,c.centerX(),c.centerY(),g)
                    && ScriptTerminalInk.squareRest(raw,w,h,c.centerX(),c.centerY(),g)) {
                if (joined.stream().anyMatch(other -> other != d && other.event().measureIndex() == n.measureIndex()
                        && other.head().centerX() >= c.centerX()-g)) continue;
                var region = bars.get(n.measureIndex());
                if (region.right()*w-c.centerX() > 4*g) continue;
                float span = (region.right()-region.left())*w;
                if (rests.stream().noneMatch(r -> r.measureIndex() == n.measureIndex()
                        && Math.abs(r.positionInMeasure()-n.positionInMeasure())*span < g)) {
                    rests = new ArrayList<>(rests);
                    rests.add(new ScoreRestEvent(n.measureIndex(),n.positionInMeasure(),n.pageY(),2.22f*g/h,0,1,1));
                }
            } else continue;
            heads.remove(joined.remove(i).head());
            notes.remove(i);
        }
        return rests;
    }

    /** Restrict recovery to a corroborated set of complete, isolated high downward shafts. */
    static Map<Component,Integer> recoverLongLedgerStrip(List<Component> heads,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        Map<Component,Integer> result = new IdentityHashMap<>();
        SplitBeamRecovery.recoverHighLedgerBeams(result, heads, staffs, labels, gray, raw, w, h);
        for (var head : heads)
            if (beamedSecondLedgerSpace(labels, gray, raw, w, h, head, StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY())))
                result.put(head, -5);
        if (staffs.size()!=1 || gray==null || raw==null || w<3L*h) return result;
        Staff staff=staffs.get(0);float gap=staff.pitchGap;
        if (gap<10 || gap>28 || heads.stream().filter(head -> head.centerY() < staff.top-gap).count()<3)
            return result;
        List<LongLedgerStrip.Stem> stems=new ArrayList<>();
        for (Component c:ComponentExtraction.findComponents(labels,w,h,OmrMeasurePostProcessor.STEM_OR_REST))
            if(c.maxY()-c.minY()>=3*gap && c.maxX()-c.minX()<=.9f*gap)
                stems.add(new LongLedgerStrip.Stem(c.minX(),c.maxX(),c.minY(),c.maxY()));
        var proofs=LongLedgerStrip.find(labels,gray,raw,w,h,staff.top,gap,stems);
        for(var proof:proofs) {
            List<Component> aliases=new ArrayList<>();
            Component existing=null;
            boolean conflict=false;
            for(Component head:heads) {
                if(Math.abs(head.centerX()-proof.shaft())>.65f*gap || head.centerY()>proof.topRule()-.15f*gap)
                    continue;
                if(Math.abs(head.centerY()-proof.centerY())<=.65f*gap) {
                    if(existing!=null) { conflict=true;break; }
                    existing=head;
                } else if((LongLedgerStrip.railAlias(gray,w,h,proof,head.centerX(),head.centerY(),gap,165)
                        && LongLedgerStrip.railAlias(raw,w,h,proof,head.centerX(),head.centerY(),gap,180))
                        || LongLedgerStrip.railFragment(gray,raw,w,proof,head.minX(),head.maxX(),head.minY(),head.maxY(),
                                head.area(),head.centerX(),head.centerY(),gap)) {
                    aliases.add(head);
                }
            }
            if(conflict)continue;
            Component recovered=existing;
            if(recovered==null || Math.abs(recovered.centerY()-proof.centerY())>.29f*gap || recovered.area()<.30f*gap*gap) {
                int x=proof.centerX(),y=proof.centerY(),rx=Math.round(.55f*gap),ry=Math.round(.4f*gap);
                if(x<rx || x+rx>=w || y<ry || y+ry>=h)continue;
                recovered=new Component(proof.area(),x-rx,x+rx,y-ry,y+ry,x,y);
                if(existing!=null)aliases.add(existing);
                heads.add(recovered);
            }
            heads.removeAll(aliases);
            result.put(recovered,proof.step());
        }
        return result;
    }
}
