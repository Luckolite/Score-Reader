// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class NarrowStackRecovery {
    private NarrowStackRecovery() {}

    // Dense narrow notation may leave an entire chord member classified as a symbol.
    // Require repeated full stacks before testing gaps in these same columns.
    static void recoverNarrowStacks(byte[] labels, byte[] gray, byte[] raw, int w, int h, List<Staff> staffs,
            List<Component> heads, List<Component> filled) {
        if (staffs.size() != 1 || heads.size() < 12 || !sameRaster(gray, raw) || !sameRaster(gray, labels) || gray == raw) return;
        Staff staff = staffs.get(0);
        float g = staff.pitchGap;
        if (g < 11 || g > 44) return;
        int pairs = 0, stacks = 0;
        for (Component c : heads) {
            if (c.maxX() - c.minX() > g || c.area() < .28f * g * g) continue;
            int members = 0;
            for (Component d : heads) {
                float span = (d.centerY() - c.centerY()) / g;
                if (span >= .76f && span <= 2.77f && Math.abs(c.centerX() - d.centerX()) < .48f * g
                        && d.maxX() - d.minX() <= g && d.area() >= .28f * g * g) members++;
            }
            if (members > 0) pairs++;
            if (members > 1) stacks++;
        }
        if (pairs < 5 || stacks < 3) return;
        for (int pass = 0; pass < 3; pass++) {
            int count = heads.size();
            for (int index = 0; index < count; index++) {
                Component c = heads.get(index);
                if (c.maxX() - c.minX() > g || c.area() < .24f * g * g) continue;
                float bottom = staff.pitchBottom + staff.pitchSlope * (c.centerX() - w * .5f);
                int origin = Math.round((bottom - c.centerY()) * 2 / g);
                if (origin < -1 || origin > 11 || c.centerX() < g || c.centerX() + g > w) continue;
                int bx = 0, by = 0, best = 0;
                for (int step = Math.max(0, origin - 4); step <= Math.min(8, origin + 4); step++) {
                    if (Math.abs(step - origin) < 2) continue;
                    int x = Math.round(c.centerX()), y = Math.round(bottom - step * g * .5f);
                    if (y < g || y + g > h || heads.stream().anyMatch(d -> Math.abs(x - d.centerX()) < .77f * g
                            && Math.abs(y - d.centerY()) < .71f * g)) continue;
                    // Reject blank or note-only search windows before scanning individual centers.
                    // Every admitted center needs this much dark symbol ink in its own subwindow.
                    int rx = Math.round(.46f * g) + Math.round(.26f * g);
                    int ry = Math.round(.17f * g) + Math.round(.23f * g);
                    int minSymbols = (int) (.29f * (2 * Math.round(.26f * g) + 1)
                            * (2 * Math.round(.23f * g) + 1));
                    for (int j = y - ry; j <= y + ry && minSymbols > 0; j++)
                        for (int i = x - rx; i <= x + rx; i++) {
                            int k = j * w + i;
                            if (labels[k] == OmrMeasurePostProcessor.SYMBOL && (gray[k] & 255) < 155
                                    && (raw[k] & 255) < 165) minSymbols--;
                        }
                    if (minSymbols > 0) continue;
                    for (int row = y - Math.round(.17f * g); row <= y + .17f * g; row++) {
                        for (int col = x - Math.round(.46f * g); col <= x + .46f * g; col++) {
                            int score = narrowStackInk(labels, gray, raw, w, h, col, row, g);
                            if (score == 0) continue;
                            score -= Math.abs(x - col) + 4 * Math.abs(y - row);
                            if (score > best) { best = score; bx = col; by = row; }
                        }
                    }
                }
                if (best == 0) continue;
                // Recenter from the broad ink rows, excluding the staff lines.
                int sum = 0, samples = 0;
                int side = Math.round(.29f * g);
                for (int j = by - Math.round(.63f * g); j <= by + .63f * g; j++) {
                    int dark = 0;
                    for (int i = bx - side; i <= bx + side; i++) if ((gray[j * w + i] & 255) < 160) dark++;
                    if (dark >= .42f * g && (gray[j * w + bx - Math.round(g * .66f)] & 255) > 155) {
                        samples++;
                        sum += j;
                    }
                }
                if (samples < g * .45f) continue;
                by = Math.round((float) sum / samples);
                int size = Math.round(.36f * g);
                var d = new Component(Math.round(.42f * g * g), bx - size, bx + size, by - size, by + size, bx, by);
                heads.add(d);
                filled.add(d);
            }
            if (count == heads.size()) break;
        }
    }

    static int narrowStackInk(byte[] labels, byte[] gray, byte[] raw, int w, int h, int col, int row, float g) {
        if (col < g || col + g >= w || row < .7f * g || row + .7f * g >= h) return 0;
        int rx = Math.round(.26f * g), ry = Math.round(.23f * g);
        int ink = 0, symbols = 0;
        for (int j = row - ry; j <= row + ry; j++)
            for (int i = col - rx; i <= col + rx; i++) {
                int k = j * w + i;
                if ((gray[k] & 255) < 155 && (raw[k] & 255) < 165) {
                    ink++;
                    if (labels[k] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                }
            }
        if (ink < .70f * (2 * rx + 1) * (2 * ry + 1) || symbols < ink * .42f) return 0;
        // Exclude horizontal beams, ledger strokes and the narrow tails of symbols.
        int rows = 0, left = 0, right = 0;
        int ext = Math.round(.65f * g), core = Math.round(.30f * g);
        for (int j = row - core; j <= row + core; j++) {
            int dark = 0;
            for (int i = col - core; i <= col + core; i++) if ((gray[j * w + i] & 255) < 160) dark++;
            if (dark > g * .42f) rows++;
            if ((gray[j * w + col - ext] & 255) < 160) left++;
            if ((gray[j * w + col + ext] & 255) < 160) right++;
        }
        return rows < g * .55f || Math.max(left, right) > g * .22f ? 0 : ink * 2 + rows * 10;
    }

    // Do not give the rest detector the lower member of a repeated compact third.
    // A short left shaft and the lower end of a rising beam may look like an eighth rest.
    // Keep a pair only if both compact heads and the same connecting stroke survive.
    static boolean risingPairMember(List<DetectedNote> joined, DetectedNote note,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        float g = note.staffGap();
        if (note.event().staffCount() != 1 || g < 11 || g > 30 || raw == gray || !sameRaster(gray, raw)
                || !narrowThirdMember(note.head(), labels, w, g)) return false;
        for (var peer : joined) {
            float dx = (note.head().centerX() - peer.head().centerX()) / g;
            float dy = (peer.head().centerY() - note.head().centerY()) / g;
            if (dx < 1.8f || dx > 3.8f || dy < 1.55f || dy > 2.78f
                    || peer.event().measureIndex() != note.event().measureIndex()
                    || !narrowThirdMember(peer.head(), labels, w, g)) continue;
            int x = Math.round(note.head().centerX()), y = Math.round(note.head().centerY());
            int px = Math.round(peer.head().centerX()), py = Math.round(peer.head().centerY());
            if (risingPairInk(gray, w, h, x, y, px, py, g)
                    && risingPairInk(raw, w, h, x, y, px, py, g)) return true;
        }
        return false;
    }

    static boolean risingPairInk(byte[] ink, int w, int h, int x, int y, int px, int py, float g) {
        if (px < g || x + g > w || y < g || py + 2.3f * g >= h || x <= px || y >= py) return false;
        int left = px - Math.round(.3f * g), right = x - Math.round(.3f * g);
        int best = 0;
        for (int k = right - Math.round(.15f * g); k <= right + .12f * g; k++) {
            int dark = 0;
            for (int j = y + Math.round(.24f * g); j < py; j++) {
                int i = j * w + k;
                if ((ink[i] & 255) < 190 || (ink[i + 1] & 255) < 190 || (ink[i + 2] & 255) < 190) dark++;
            }
            best = Math.max(best, dark);
        }
        if (best < .72f * (py - y - .24f * g)) return false;
        int span = right - left;
        for (int end = Math.max(py, y + Math.round(2.15f * g)); end <= py + g; end++) {
            for (int start = Math.max(py + Math.round(.75f * g), end + Math.round(.18f * span));
                    start <= Math.min(py + 1.88f * g, end + .55f * span); start++) {
                int columns = 0;
                for (int i = left; i <= right; i++) {
                    int cy = start - Math.round((start - end) * (float) (i - left) / span);
                    int dark = 0;
                    for (int j = cy - Math.round(.18f * g); j <= cy + .18f * g; j++)
                        if ((ink[j * w + i] & 255) < 173) dark++;
                    if (dark >= .29f * g) columns++;
                }
                if (columns > span * .92f) return true;
            }
        }
        return false;
    }

    static boolean alignedThirds(List<DetectedNote> joined, DetectedNote note, byte[] labels, int w) {
        float g = note.staffGap();
        var a = note.head();
        if (note.event().staffCount() != 1 || !narrowThirdMember(a, labels, w, g)) return false;
        for (var upper : joined) {
            if (!narrowThird(note, upper, labels, w, g)) continue;
            for (var next : joined) {
                float dx = Math.abs(next.head().centerX() - a.centerX());
                if (next.event().measureIndex() != note.event().measureIndex() || dx < 1.25f * g || dx > 4 * g
                        || !narrowThirdMember(next.head(), labels, w, g)) continue;
                for (var peer : joined)
                    if (narrowThird(next, peer, labels, w, g)) return true;
            }
            break;
        }
        return false;
    }

    private static boolean narrowThird(DetectedNote lower, DetectedNote upper, byte[] labels, int w, float g) {
        return upper.event().staffStep() == lower.event().staffStep() + 2
                && upper.event().measureIndex() == lower.event().measureIndex()
                && Math.abs(upper.head().centerX() - lower.head().centerX()) < .28f * g
                && Math.abs(lower.head().centerY() - upper.head().centerY() - g) < .24f * g
                && narrowThirdMember(upper.head(), labels, w, g);
    }

    private static boolean narrowThirdMember(Component a, byte[] labels, int w, float g) {
        if (a.area() < .3f * g * g || a.maxX() - a.minX() > 1.04f * g || a.maxY() - a.minY() > 1.21f * g
                || a.minX() < 0 || a.maxX() >= w || a.minY() < 0 || a.maxY() >= labels.length / w) return false;
        int covered = 0;
        for (int i = a.minY(); i <= a.maxY(); i++)
            for (int j = a.minX(); j <= a.maxX(); j++)
                if (labels[i * w + j] == OmrMeasurePostProcessor.NOTEHEAD) covered++;
        return covered >= .28f * g * g;
    }

    static void resolveLongNaturals(List<DetectedNote> notes, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        for (int i = 0; i < notes.size(); i++) {
            var d = notes.get(i);
            var event = d.event();
            if (event.staffCount() != 1 || event.writtenAccidental() != -1 || event.tiedFromPrevious()
                    || event.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(event)) continue;
            float x = d.head().centerX(), y = d.head().centerY(), g = d.staffGap();
            if (ScriptNatural.longNatural(gray, w, h, x, y, g)
                    && ScriptNatural.longNatural(raw, w, h, x, y, g))
                notes.set(i, new DetectedNote(event.withWrittenAccidental(0), d.head(), g));
        }
    }

    static LedgerHeads printedLedgerSteps(List<Component> heads,
            List<Staff> staffs, byte[] gray, byte[] raw, int w, int h, Map<Component,Float> columns) {
        var steps = narrowLedgerSteps(heads,staffs,gray,raw,w,h);
        var owners = new IdentityHashMap<Component,Staff>();
        if (gray==raw || !sameRaster(gray,raw)) return new LedgerHeads(steps,owners);
        Map<Component,Integer> resolved = null;
        for (var head : heads) {
            if (steps.containsKey(head) || columns.containsKey(head)) continue;
            // On sloping systems a global nearest-row search can prefer the
            // next row. Verify the local ledger band before choosing an owner.
            Component upper = null;
            Staff owner = null;
            for (var staff : staffs) {
                float gap = staff.pitchGap;
                if (staff.count != 1 || gap < 9 || gap > 24) continue;
                float floor = staff.pitchBottom + staff.pitchSlope*(head.centerX()-w*.5f);
                // A curved continuation preserves the unverified status of its linear seed.
                // Use it only to locate candidates. Both images must still prove the octave.
                if (staff.pitchTrack != null && !staff.pitchTrack.verified() && staff.pitchSlope < -.035f
                        && head.centerY() > floor+3.5f*gap && head.centerY() < floor+8*gap) {
                    var point = staff.pitchTrack.at(head.centerX());
                    if (point[0] - floor > 2*gap) {
                        floor = point[0];
                        gap = point[1];
                    }
                }
                if (head.centerY() < floor+1.45f*gap || head.centerY() > floor+3.5f*gap) continue;
                var peer = inclinedLedgerOctave(gray,raw,w,h,head,heads,gap);
                if (peer == null || Math.abs(peer.centerY()+gap-floor)>.85f*gap) continue;
                if (upper != null) { upper = null; break; }
                upper = peer;
                owner = staff;
            }
            if (upper == null) continue;
            if (resolved == null) resolved = new IdentityHashMap<>(steps);
            columns.put(head,upper.centerX());
            owners.put(head,owner);
            resolved.put(head,-5);
        }
        return new LedgerHeads(resolved == null ? steps : resolved,owners);
    }

    // A tilted shaft shifts the lower octave away from its upper attack.
    // Attribute the ledger head before filtering remote marks, but only
    // when both planes resolve the upper rule, both ledgers and one stem.
    private static Component inclinedLedgerOctave(byte[] gray, byte[] raw, int w, int h,
            Component lower, List<Component> heads, float gap) {
        if (gap < 9 || gap > 24 || gray == raw || !sameRaster(gray,raw)
                || lower.area() < .62f*gap*gap || lower.area() > 1.6f*gap*gap
                || lower.centerY() < 8*gap || lower.centerY()+gap >= h || w < 10*gap) return null;
        Component upper = null;
        for (var peer : heads) {
            float rise = lower.centerY()-peer.centerY();
            float drift = Math.abs(lower.centerX()-peer.centerX());
            if (rise < 3.18f*gap || rise > 3.94f*gap || drift > .74f*gap
                    || peer.area() < .62f*gap*gap || peer.area() > 1.6f*gap*gap) continue;
            if (upper != null) return null;
            upper = peer;
        }
        if (upper == null) return null;
        float dx = Math.abs(upper.centerX()-lower.centerX());
        if (gap < 12 || dx < .2f*gap || dx > .4f*gap || lower.centerY()-upper.centerY() > 3.8f*gap) {
            return lowerOctaveInk(gray,w,h,lower.centerX(),lower.centerY(),upper.centerX(),upper.centerY())
                    && lowerOctaveInk(raw,w,h,lower.centerX(),lower.centerY(),upper.centerX(),upper.centerY()) ? upper : null;
        }
        var shaft = FlaggedDyadRails.fittedDyadShaft(gray,raw,w,h,upper,lower,gap,32,2.75f);
        if (shaft == null || Math.abs(shaft.lean())<.05f
                || Math.abs(lower.centerX()-upper.centerX() + shaft.lean()*(lower.centerY()-upper.centerY()))>.12f*gap)
            return null;
        float local = (lower.centerY()-upper.centerY())/3.5f;
        float x = Math.max(4.25f*gap,Math.min(w-4.25f*gap,upper.centerX()));
        if (Math.abs(x-upper.centerX())>1.65f*gap) return null;
        for (var plane : new byte[][] {gray,raw}) {
            if (!FilledSparseBeamHead.completeInterior(plane,w,h,upper.centerX(),upper.centerY(),local)
                    || !FilledSparseBeamHead.completeInterior(plane,w,h,lower.centerX(),lower.centerY(),local)) return null;
            var lines = PrintedDirectionStaff.printedRules(plane,w,h,x,upper.centerY()+local,local);
            if (lines == null || Math.abs(lines[1]-local)>.10f*local
                    || Math.abs(lines[0]-lines[1]-upper.centerY())>.25f*local) return null;
        }
        return RegionalPitchFrames.provedMeasuredLedgerStep(raw,gray,w,h,lower,upper.centerY()+local,local,-5) ? upper : null;
    }

    // The shaft of a photographed octave can lean by more than half
    // a staff space. Trace the segment between its two independent
    // masks, and require both short ledger lines on both images.
    static boolean lowerOctaveInk(byte[] plane, int w, int h, float x, float y,
            float upperX, float upperY) {
        float g = (y-upperY)/3.5f;
        if (g < 9 || g > 24 || x < 2*g || x >= w-2*g || Math.abs(upperX-x) > .72f*g
                || upperY < g || y >= h-g || plane == null || plane.length != (long)w*h) return false;
        int threshold = BeamInkThreshold.at(plane, w, h, Math.round(x),
                Math.round(upperY), Math.round(y), g);
        for (int i = 0; i < 2; i++) {
            boolean found = false;
            float cx = x + (upperX - x) * (i+.58f) / 3.5f;
            int left = Math.round(cx-.58f*g), right = Math.round(cx+.55f*g);
            for (int j = Math.round(y-(i+.79f)*g); j <= Math.round(y-(i+.37f)*g); j++)
                if (RasterEvidence.grayInk(plane, w, left, right, j, j, threshold) >= .78f*(right-left+1)) {
                    found = true;
                    break;
                }
            if (!found) return false;
        }
        int shaft = 0;
        for (int j = Math.round(upperY); j <= Math.round(y); j++) {
            float cx = x + (upperX-x) * (y-j)/(y-upperY);
            if (RasterEvidence.grayInk(plane, w, Math.round(cx+.28f*g), Math.round(cx+.75f*g), j, j, threshold) > 0)
                shaft++;
        }
        if (shaft < 3.08f*g) return false;
        int end = Math.round(upperX);
        int left = Math.max(0, end - Math.round(1.55f*g)), right = Math.min(w-1, end + Math.round(1.55f*g));
        for (int j = Math.round(upperY+.78f*g); j <= Math.round(upperY+1.22f*g); j++)
            if (RasterEvidence.grayInk(plane, w, left, right, j, j, threshold) >= .7f*(right-left+1)) return true;
        return false;
    }

    private static java.util.Map<Component, Integer> narrowLedgerSteps(
            List<Component> heads, List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        if (staffs.size() != 1 || gray == raw || !sameRaster(gray, raw) || heads.size() < 9)
            return java.util.Collections.emptyMap();
        var staff = staffs.get(0);
        float gap = staff.pitchGap;
        if (gap < 12 || gap > 36) return java.util.Collections.emptyMap();
        var result = new IdentityHashMap<Component, Integer>();
        int stacked = 0;
        for (Component head : heads) {
            float top = staff.pitchBottom + staff.pitchSlope * (head.centerX() - w * .5f) - 4 * gap;
            if (head.centerY() < top - 1.78f * gap || head.centerY() > top - .38f * gap
                    || head.maxX() - head.minX() > gap * 1.24f) continue;
            int x = Math.round(head.centerX()), y = Math.round(top);
            int step = narrowLedgerStep(gray, w, h, x, y, gap);
            if (step == 0 || step != narrowLedgerStep(raw, w, h, x, y, gap)) continue;
            int below = 0;
            for (Component lower : heads) {
                if (Math.abs(head.centerX() - lower.centerX()) < gap * .72f && lower.centerY() > top - gap * .15f
                        && lower.centerY() < top + 4.28f * gap && lower.area() > gap * gap * .22f
                        && lower.maxX() - lower.minX() < gap * 1.15f) below++;
            }
            if (below > 1) stacked++;
            if (below > 0) result.put(head, step);
        }
        return result.size() >= 3 && stacked >= 2 ? result : java.util.Collections.emptyMap();
    }

    static int narrowLedgerStep(byte[] ink, int w, int h, int x, int top, float g) {
        if (x < 2 * g || x + 2 * g >= w || top < 2.4f * g || top + g >= h) return 0;
        int count = 0, sx = 0, sy = 0;
        for (int j = top - Math.round(1.27f * g); j <= top - .24f * g; j++) {
            if ((ink[j * w + x] & 255) >= 175) continue;
            int left = x, right = x;
            while (left > x - 1.55f * g && (ink[j * w + left - 1] & 255) < 175) left--;
            while (right < x + 1.55f * g && (ink[j * w + right + 1] & 255) < 175) right++;
            int width = right - left + 1;
            if (width < 1.02f * g || width > 1.65f * g) continue;
            sx += left + right;
            sy += j;
            count++;
        }
        if (count < .34f * g || count > .81f * g) return 0;
        int cx = Math.round(.5f * sx / count), cy = Math.round((float) sy / count);
        if (Math.abs(cx - x) > .59f * g || cy > top - .38f * g) return 0;
        int body = 0;
        for (int j = cy - Math.round(g); j < cy - count / 2; j++) {
            int dark = 0;
            for (int i = cx - Math.round(.33f * g); i <= cx + .33f * g; i++)
                if ((ink[j * w + i] & 255) < 175) dark++;
            if (dark > .24f * g) body++;
        }
        if (body < .12f * g) return 0;
        return cy - top > -.66f * g && body >= .42f * g ? 11 : 10;
    }

    static void recoverDoubleRailEnds(List<Component> symbols, List<Component> heads,
            List<Component> filled, List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        if (staffs.size() != 1 || heads.isEmpty() || raw == gray || !sameRaster(gray, raw)) return;
        float gap = staffs.get(0).pitchGap;
        if (!(gap >= 12 && gap <= 32)) return;
        for (Component mark : symbols) {
            int x = Math.round(mark.centerX()), y = Math.round(mark.centerY());
            if (mark.area() < .22f * gap * gap || mark.area() > .72f * gap * gap
                    || mark.maxX() - mark.minX() > .98f * gap || mark.maxY() - mark.minY() > .91f * gap
                    || mark.maxX() - mark.minX() < .48f * gap || mark.maxY() - mark.minY() < .47f * gap) continue;
            boolean occupied = false, paired = false;
            for (Component c : heads) {
                if (Math.abs(c.centerX() - x) < gap * .8f && Math.abs(c.centerY() - y) < gap * .84f) occupied = true;
                if (c.area() < .3f * gap * gap || x - c.centerX() < .98f * gap || x - c.centerX() > 1.72f * gap
                        || c.centerY() - y < .76f * gap || c.centerY() - y > 1.45f * gap) continue;
                if (doubleRailEnd(gray, w, h, x, y, gap, Math.round(c.centerX()))
                        && doubleRailEnd(raw, w, h, x, y, gap, Math.round(c.centerX()))) paired = true;
            }
            if (!occupied && paired) {
                heads.add(mark);
                filled.add(mark);
            }
        }
    }

    static boolean doubleRailEnd(byte[] ink, int w, int h, int x, int y, float g, int peer) {
        if (x < 3 * g || x + g >= w || y < g || y + 3.6f * g >= h || x - peer < .98f * g || x - peer > 1.72f * g)
            return false;
        int wide = 0;
        for (int j = y - Math.round(.31f * g); j <= y + .31f * g; j++) {
            int dark = 0;
            for (int i = x - Math.round(.35f * g); i <= x + .35f * g; i++)
                if ((ink[j * w + i] & 255) < 165) dark++;
            if (dark > .45f * g && (ink[j * w + x - Math.round(.55f * g)] & 255) > 160
                    && (ink[j * w + x + Math.round(.55f * g)] & 255) > 160) wide++;
        }
        if (wide < .43f * g) return false;
        // The right shaft must reach the higher beam with clear space to its left.
        int depth = 0;
        for (int j = y + Math.round(.26f * g); j <= y + 1.68f * g; j++) {
            int shaft = 0;
            if ((ink[j * w + x - Math.round(.23f * g)] & 255) < 155) continue;
            for (int i = x; i <= x + .4f * g; i++) if ((ink[j * w + i] & 255) < 175) shaft++;
            if (shaft >= .1f * g && shaft <= .32f * g) depth++;
        }
        if (depth < 1.05f * g) return false;
        int columns = 0;
        for (int i = peer + Math.round(.44f * g); i <= x - .08f * g; i++) {
            int upper = 0, lower = 0, white = 0;
            for (int j = y + Math.round(1.38f * g); j <= y + 3.22f * g; j++) {
                if ((ink[j * w + i] & 255) < 165) {
                    if (white > 0) lower++;
                    else upper++;
                } else if (upper < .23f * g) upper = 0;
                else if (lower > 0) break;
                else white++;
            }
            if (upper >= .23f * g && lower >= .24f * g && white > .2f * g && white < .8f * g) columns++;
        }
        return columns >= .52f * g;
    }
}
