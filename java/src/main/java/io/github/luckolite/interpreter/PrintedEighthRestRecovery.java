// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.SixteenthRestDetector.Staff;
import java.util.ArrayList;
import java.util.List;

/** Recovers literal eighth rests from a proved staff, body, and neighboring notes. */
final class PrintedEighthRestRecovery {
    private PrintedEighthRestRecovery() {}

    record Exchange(ScoreRestEvent rest, ScoreNoteEvent alias) {}

    /** In an exchange of eighths, the end of one hand's run locates the other hand's rest.
     * Timing suggests a search window only. A bulb and a detached sloping tail must survive. */
    static List<Exchange> exchanges(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> measures, List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || gray == null || raw == null || w < 1 || h < 1
                || gray.length != (long) w * h || raw.length != gray.length) return List.of();
        var rows = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var r : rests)
            if (r.staffCount() == 2 && r.staffIndex() == 0 && r.durationBeats() == 1
                    && r.positionInMeasure() < .27f && r.measureIndex() >= 0 && r.measureIndex() < measures.size())
                rows.computeIfAbsent(r.measureIndex(), ignored -> new ArrayList<>());
        var found = new ArrayList<Exchange>();
        closingEighths(found, notes, rests, measures, gray, raw, w, h);
        displacedRests(found, notes, rests, measures, staffs, gray, raw, w, h);
        restsOverHolds(found, notes, rests, measures, staffs, gray, raw, w, h);
        clippedClosingEighths(found, notes, rests, measures, staffs, gray, raw, w, h);
        if (rows.isEmpty()) return found;
        var silence = new java.util.HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : rests) if (rows.containsKey(r.measureIndex()))
            silence.computeIfAbsent(r.measureIndex(), ignored -> new ArrayList<>()).add(r);
        for (var n : notes) {
            var row = rows.get(n.measureIndex());
            if (row != null) row.add(n);
        }
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            if (row.size() < 6 || row.size() > 8) continue;
            var bar = measures.get(entry.getKey());
            row.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            float first = row.get(0).positionInMeasure();
            float stride = (row.get(row.size() - 1).positionInMeasure() - first) / 5;
            if (!(stride > .095f && stride < .2f)) continue;
            ScoreNoteEvent[] attacks = new ScoreNoteEvent[6], aliases = new ScoreNoteEvent[2];
            boolean valid = true;
            for (var n : row) {
                float phase = (n.positionInMeasure() - first) / stride;
                int slot = Math.round(phase);
                if (slot < 0 || slot > 5 || n.staffCount() != 2 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                        || n.augmentationDots() != 0 || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.unbeamedDurationBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0) {
                    valid = false;
                    break;
                }
                if (n.staffIndex() == (slot < 3 ? 1 : 0)) {
                    if (Math.abs(slot - phase) > .19f || n.beamCount() != 1 || attacks[slot] != null) valid = false;
                    attacks[slot] = n;
                } else if (slot == 2 || slot == 3) {
                    int side = slot - 2;
                    if (aliases[side] != null || phase > slot + .08f || phase < slot - .42f
                            || n.beamCount() < 1 || n.beamCount() > 2 || n.articulations() != 0
                            || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || n.tiedFromPrevious() || n.boundaryTies() != 0) valid = false;
                    aliases[side] = n;
                } else if (slot != 4 || n.staffIndex() != 1 || n.beamCount() != 1) valid = false;
            }
            if (!valid || java.util.Arrays.asList(attacks).contains(null)) continue;
            for (int side = 0; side < 2; side++) {
                var opposite = attacks[side + 2];
                float position = opposite.positionInMeasure();
                float x = w * (bar.left() + position * (bar.right() - bar.left()));
                boolean occupied = false, supported = false;
                for (var rest : silence.get(entry.getKey())) {
                    if (rest.staffCount() != 2 || rest.isFullMeasure()) occupied = true;
                    if (rest.staffIndex() == side && Math.abs(rest.positionInMeasure() - position) < stride * .7f)
                        occupied = true;
                    if (rest.staffIndex() != side && Math.abs(rest.positionInMeasure()
                            - attacks[3 - side].positionInMeasure()) < .45f * stride) supported = true;
                }
                if (occupied || !supported) continue;
                var alias = aliases[side];
                for (var staff : staffs) {
                    if (staff.count() != 2 || staff.index() != side) continue;
                    float[] frame = PrintedRestFrameEvidence.restFrame(staff, x);
                    float gap = frame[1], y = frame[0] - 2 * gap;
                    float dy = (opposite.pageY() * h - y) * (side == 0 ? 1 : -1);
                    if (!(gap >= 10 && gap <= 42 && dy > 3 * gap && dy < 12 * gap
                            && x > 2 * gap && x < w - 2 * gap && y > 2 * gap && y < h - 2 * gap)) continue;
                    if (alias != null && Math.abs(alias.pageY() * h - y + gap * .54f) > gap * .30f) continue;
                    int center = exchangeCenter(gray, raw, w, x, y, gap);
                    if (center < 0) continue;
                    float at = (center / (float) w - bar.left()) / (bar.right() - bar.left());
                    found.add(new Exchange(new ScoreRestEvent(entry.getKey(), at, y / h, 1.7f * gap / h,
                            side, 2, .5), alias));
                    break;
                }
            }
        }
        return found;
    }

    // A flagged chord can hide the next rest from a broad symbol window.
    // Search only the gap before a literal quarter, never the flag itself.
    private static void closingEighths(List<Exchange> found, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, byte[] gray, byte[] raw, int w, int h) {
        var candidates = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var r : rests) {
            int m = r.measureIndex();
            if (r.staffCount() == 1 && r.durationBeats() == 1 && m >= 0 && m < measures.size()
                    && r.positionInMeasure() >= .55f) candidates.put(m, new ArrayList<>());
        }
        if (candidates.isEmpty()) return;
        var seen = new java.util.HashSet<Integer>();
        for (var r : rests) {
            int m = r.measureIndex();
            if (candidates.containsKey(m) && !seen.add(m)) candidates.remove(m);
        }
        for (var n : notes) {
            var group = candidates.get(n.measureIndex());
            if (group != null) group.add(n);
        }
        for (var quarter : rests) {
            int m = quarter.measureIndex();
            var group = candidates.remove(m);
            if (group == null || group.size() < 2) continue;
            var bar = measures.get(m);
            float gap = quarter.pageHeight() * h / 3, span = (bar.right() - bar.left()) * w;
            if (!(gap >= 8 && gap <= 36 && span >= 5 * gap && span <= 10 * gap)) continue;
            float first = group.get(0).positionInMeasure();
            if (group.stream().anyMatch(n -> n.staffCount() != 1 || n.positionInMeasure() > .22f
                    || n.beamCount() != 1 || n.stemDirection() < 0 || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1
                    || Math.abs(n.positionInMeasure() - first) > ScoreNoteTiming.SAME_ONSET_POSITION)) continue;
            float left = bar.left() * w, qx = left + quarter.positionInMeasure() * span;
            float cy = quarter.pageY() * h;
            int start = Math.round(Math.max(left + first * span + 2.5f * gap, qx - 2.25f * gap));
            int end = Math.round(qx - 1.4f * gap);
            if (start < 2 * gap || end + 2 * gap >= w || cy < 3 * gap || cy + 3 * gap >= h) continue;
            search: for (int x = start; x <= end; x++) {
                for (int y = Math.round(cy - .35f * gap); y <= cy + .18f * gap; y++) {
                    if (exchangeInk(gray, w, x, y, gap) && exchangeInk(raw, w, x, y, gap)) {
                        found.add(new Exchange(new ScoreRestEvent(m, (x-left)/span, (float)y/h,
                                1.7f * gap / h, 0, 1, .5), null));
                        break search;
                    }
                }
            }
        }
    }

    // A second voice's opening eighth rest may sit to the left of a sustained
    // interval. Its bulb alone can receive the beam value of the next attack.
    private static void displacedRests(List<Exchange> found, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        for (var n : notes) {
            int m = n.measureIndex();
            if (n.staffCount() < 2 || m < 0 || m >= measures.size() || n.stemDirection() != 0
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var bar = measures.get(m);
            float span = w * (bar.right() - bar.left()), x = w * bar.left() + span * n.positionInMeasure();
            float y = h * n.pageY();
            for (var staff : staffs) {
                if (staff.index() != n.staffIndex() || staff.count() != n.staffCount()) continue;
                var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                float gap = frame[1];
                if (!(gap >= 10 && gap <= 40 && x > 2 * gap && x + 2 * gap < w
                        && y > 2 * gap && y + 2 * gap < h && frame[0] - y > .5f * gap
                        && frame[0] - y < 2.2f * gap && span > gap * 7)) continue;
                boolean upper = false, lower = false, later = false, conflict = false;
                float chord = Float.NaN;
                for (var other : notes) {
                    if (other == n || other.measureIndex() != m || other.staffIndex() != n.staffIndex()) continue;
                    float dx = span * (other.positionInMeasure() - n.positionInMeasure()) / gap;
                    if (dx < 1.05f || other.staffCount() != n.staffCount()) { conflict = true; break; }
                    if (dx > 2.1f) {
                        if (dx < 8 && other.beamCount() > 0) later = true;
                        continue;
                    }
                    if (other.unbeamedDurationBeats() != 2 || other.beamCount() != 0
                            || Math.abs(dx - chord) > .25f) { conflict = true; break; }
                    chord = dx;
                    float dy = (h * other.pageY() - y) / gap;
                    if (dy < -.65f && dy > -3) upper = true;
                    else if (dy > 1.85f && dy < 4) lower = true;
                    else { conflict = true; break; }
                }
                if (conflict || !upper || !lower || !later) continue;
                for (var rest : rests)
                    if (rest.measureIndex() == m && rest.staffIndex() == n.staffIndex()
                            && span * (rest.positionInMeasure() - n.positionInMeasure()) < 2 * gap) conflict = true;
                if (conflict) continue;
                int cy = Math.round(y), radius = Math.round(.32f * gap);
                if (possibleStem(gray, w, Math.round(x), cy, gap)
                        || possibleStem(raw, w, Math.round(x), cy, gap)) continue;
                for (int cx = Math.round(x) - radius; cx <= Math.round(x) + radius; cx++) {
                    if (!displacedInk(gray, w, cx, cy, gap) || !displacedInk(raw, w, cx, cy, gap)) continue;
                    found.add(new Exchange(new ScoreRestEvent(m, n.positionInMeasure(),
                            (y + gap * .6f) / h, gap * 1.8f / h, n.staffIndex(), n.staffCount(), .5), n));
                    break;
                }
                break;
            }
        }
    }

    private static boolean possibleStem(byte[] ink, int w, int x, int y, float gap) {
        int start = Math.round(.35f * gap), end = Math.round(1.65f * gap);
        for (int dx = -Math.round(.85f * gap); dx <= .85f * gap; dx++) {
            int up = 0, down = 0;
            for (int dy = start; dy < end; dy++) {
                if ((ink[(y - dy) * w + x + dx] & 255) < 165) up++;
                if (dx < -.22f * gap && (ink[(y + dy) * w + x + dx] & 255) < 165) down++;
            }
            if (Math.max(up, down) >= .9f * (end - start)) return true;
        }
        return false;
    }

    private static boolean displacedInk(byte[] ink, int w, int x, int y, float gap) {
        int bulb = 0, bridge = 0, tail = 0, rows = 0;
        int pad = Math.round(.36f * gap);
        for (int i = -Math.round(gap * .10f); i <= gap * 1.55f; i++) {
            int row = (y + i) * w, mid = x + Math.round(.88f * gap - i * .39f);
            if (i <= gap * .16f) {
                if ((ink[row + x] & 255) < 165 && (ink[row + mid] & 255) < 170
                        && (ink[row + mid - Math.round(.42f * gap)] & 255) > 160) bulb++;
            } else if (i < gap * .5f) {
                if ((ink[row + x + pad] & 255) < 165) bridge++;
            } else if (i >= gap * .95f) {
                rows++;
                if ((ink[row + mid] & 255) < 165 && (ink[row + mid - pad] & 255) > 175
                        && (ink[row + mid + pad] & 255) > 175) tail++;
            }
        }
        return bulb >= 2 && bridge >= gap * .2f && tail >= rows * .75f;
    }


    /** A small stemless head can be the bulb of a repeated opening eighth rest. */
    static ScoreRestEvent openingBulb(byte[] gray, byte[] raw, int w, int h,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            Staff staff, ScoreNoteEvent head, float x) {
        if (raw == null || gray == raw || gray.length != (long) w * h || raw.length != gray.length
                || head.stemDirection() != 0 || head.staffStep() != 5 || head.augmentationDots() != 0
                || head.tupletDivisor() != 1 || head.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || head.positionInMeasure() > .2f || head.articulations() != 0) return null;
        int m = head.measureIndex();
        float[] frame = PrintedRestFrameEvidence.restFrame(staff, x);
        float gap = frame[1], y = frame[0] - 2 * gap;
        if (!(gap >= 10 && gap <= 42 && x > 2 * gap && x < w - 2 * gap && y > 2 * gap
                && y < h - 2 * gap && Math.abs(head.pageY() * h - y + .54f * gap) < .31f * gap))
            return null;
        int center = exchangeCenter(gray, raw, w, x + gap * .35f, y, gap);
        if (center < 0) return null;
        boolean repeated = false;
        for (var rest : rests) {
            if (rest.staffIndex() != head.staffIndex() || rest.staffCount() != head.staffCount()) continue;
            if (rest.measureIndex() == m && rest.positionInMeasure() <= .2f) return null;
            if (Math.abs(rest.measureIndex() - m) == 1 && rest.durationBeats() == .5
                    && Math.abs(rest.positionInMeasure() - head.positionInMeasure()) < .06f
                    && Math.abs(rest.pageY() * h - y) < gap) repeated = true;
        }
        if (!repeated) return null;
        var bar = measures.get(m);
        float at = (center / (float) w - bar.left()) / (bar.right() - bar.left());
        float span = (bar.right() - bar.left()) * w;
        if (!(at > 0 && at <= .22f)) return null;
        boolean following = false;
        for (var n : notes) {
            if (n == head || n.measureIndex() != m || n.staffIndex() != head.staffIndex()) continue;
            float distance = (n.positionInMeasure() - at) * span;
            if (distance < gap * 1.2f) return null;
            // Stem directions on following chords are resolved after rest ownership.
            if (distance < gap * 5 && n.beamCount() == 1
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && (n.articulations() & NoteOrnament.GRACE) == 0) following = true;
        }
        return following ? new ScoreRestEvent(m, at, y / h, 1.7f * gap / h,
                head.staffIndex(), head.staffCount(), .5) : null;
    }

    // A short pickup on the lead staff can leave a whole accompaniment staff
    // without any note anchors. The onset localizes a search, never a rest.
    private static void silentPickups(List<ScoreRestEvent> found, List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        var singles = new java.util.HashMap<Integer, ScoreNoteEvent>();
        for (var n : notes) {
            int m = n.measureIndex();
            if (n.staffCount() < 3 || m < 0 || m >= bars.size() || bars.get(m).right()-bars.get(m).left() > .12f)
                continue;
            singles.put(m, singles.containsKey(m) ? null : n);
        }
        for (var n : singles.values()) {
            if (n == null || n.staffIndex() != 0 || n.beamCount() != 1 || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam()) continue;
            int m = n.measureIndex();
            var bar = bars.get(m);
            if (m > 0 && bar.top() <= bars.get(m-1).bottom()) continue;
            float left = bar.left()*w, span = (bar.right()-bar.left())*w;
            float x = left + span*n.positionInMeasure();
            for (var staff : staffs) {
                if (staff.count() != n.staffCount() || staff.index() == 0
                        || staff.bottom() < bar.top()*h || staff.top() > bar.bottom()*h
                        || rests.stream().anyMatch(r -> r.measureIndex() == m && r.staffIndex() == staff.index())
                        || found.stream().anyMatch(r -> r.measureIndex() == m && r.staffIndex() == staff.index())) continue;
                float[] hint = PrintedRestFrameEvidence.restFrame(staff, x);
                if (span < 2*hint[1] || span > 8*hint[1]) continue;
                var rest = pickupBody(gray, raw, w, h, x, hint[0], hint[1], left, span, m, staff.index(), n.staffCount());
                if (rest != null) found.add(rest);
            }
        }
    }

    static ScoreRestEvent pickupBody(byte[] gray, byte[] raw, int w, int h, float x, float bottom,
            float gap, float left, float span, int bar, int index, int count) {
        if (gray == raw || !(gap >= 9 && gap <= 24 && x >= 5*gap && x+5*gap < w)) return null;
        var a = PrintedDirectionStaff.printedRules(gray, w, h, x, bottom, gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, bottom, gap);
        if (a == null || b == null || Math.abs(a[0]-b[0]) > .18f*gap || Math.abs(a[1]-b[1]) > .08f*gap)
            return null;
        float g = .5f*(a[1]+b[1]), y = .5f*(a[0]+b[0])-2*g;
        if (!(y >= 3*g && y+3*g < h && x >= 4*g && x+4*g < w)) return null;
        int top = Math.round(y-2*g), low = Math.round(y+2*g);
        int cut = BeamInkThreshold.at(gray,w,h,Math.round(x),top,low,g);
        int original = BeamInkThreshold.at(raw,w,h,Math.round(x),top,low,g);
        int first = -1, last = -1;
        for (int u = Math.round(Math.max(left+.25f*g,x-2*g)); u <= Math.min(left+span-.4f*g,x+2*g); u++) {
            int hits = 0;
            for (int v = Math.round(y-.2f*g); v <= y+.2f*g; v++) {
                if (exchangeInk(gray,w,u,v,g,cut,cut,cut) && exchangeInk(raw,w,u,v,g,original,original,original))
                    hits++;
            }
            if (hits < 2) continue;
            if (first < 0) first = u;
            last = u;
        }
        if (first < 0 || last-first > .45f*g) return null;
        return new ScoreRestEvent(bar, ((first+last)*.5f-left)/span, y/h, g*1.65f/h, index, count, .5);
    }


    private static int exchangeCenter(byte[] gray, byte[] raw, int w, float x, float y, float gap) {
        for (int shift = 0; shift <= Math.round(.40f * gap); shift++) {
            int cx = Math.round(x) + (shift % 2 == 0 ? shift / 2 : -(shift + 1) / 2);
            if (exchangeInk(gray, w, cx, y, gap) && exchangeInk(raw, w, cx, y, gap)) return cx;
        }
        return -1;
    }

    private static boolean exchangeInk(byte[] ink, int w, int cx, float y, float gap) {
        return exchangeInk(ink, w, cx, y, gap, 155, 165, 180);
    }

    private static boolean exchangeInk(byte[] ink, int w, int cx, float y, float gap, int bulbTone, int dark, int light) {
        // The bulb connects to the hook, then only a narrow diagonal remains below the middle rule.
        int start = Math.round(y - .61f * gap), bottom = Math.round(y - .26f * gap);
        int bulb = 0, hook = 0;
        for (int row = start; row <= bottom; row++) {
            int left = cx - Math.round(.48f * gap);
            if ((ink[row * w + left] & 255) < bulbTone && (ink[row * w + left + Math.round(.27f * gap)] & 255) < bulbTone)
                bulb++;
            if ((ink[row * w + cx + Math.round(.28f * gap)] & 255) < bulbTone) hook++;
        }
        if (bulb < .23f * gap || hook < .14f * gap) return false;
        int first = Math.round(y + .23f * gap), last = Math.round(y + .68f * gap);
        int tail = 0;
        for (int row = first; row <= last; row++) {
            int mid = cx + Math.round(.22f * gap - .35f * (row - y));
            int pad = Math.round(.35f * gap);
            if ((ink[row * w + mid] & 255) < dark && (ink[row * w + mid - pad] & 255) > light
                    && (ink[row * w + mid + pad] & 255) > light) tail++;
        }
        if (tail < .78f * (last - first + 1)) return false;
        // Preserve a genuine note even when a diagonal slur crosses it.
        int radius = Math.round(.98f * gap);
        for (int col = cx - radius; col <= cx + radius; col++) {
            int up = 0, down = 0;
            for (int k = Math.round(.87f * gap); k <= Math.round(1.85f * gap); k++) {
                if ((ink[(Math.round(y) - k) * w + col] & 255) < dark) up++;
                if ((ink[(Math.round(y) + k) * w + col] & 255) < dark) down++;
            }
            if (up > .8f * gap || down > .8f * gap) return false;
        }
        return true;
    }

    /** A lowered bulb can generate a compact false notehead while its tail crosses the last rule. */
    static ScoreRestEvent loweredLeadingEighth(
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, Staff staff, ScoreNoteEvent head, float headX) {
        int measure = head.measureIndex();
        MeasureRegion region = measures.get(measure);
        float[] frame = PrintedRestFrameEvidence.restFrame(staff, headX);
        float bottom = frame[0], gap = frame[1];
        float headY = head.pageY() * height;
        if (!Float.isFinite(bottom) || gap < 6 || gap > 64
                || headY < bottom - gap * .95f || headY > bottom - gap * .15f) return null;
        float span = (region.right() - region.left()) * width;
        float firstX = Float.POSITIVE_INFINITY, lastX = Float.POSITIVE_INFINITY;
        ScoreNoteEvent first = null, last = null;
        for (var note : notes) {
            if (note.measureIndex() != measure || note.staffIndex() != head.staffIndex()
                    || note.staffCount() != head.staffCount() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.crossStaffBeam() || note.beamCount() != 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            float x = region.left() * width + note.positionInMeasure() * span;
            float y = note.pageY() * height;
            if (x - headX < gap * 1.7f || x - headX > gap * 5.8f
                    || y < headY + gap * .25f || y > headY + gap * 2.4f) continue;
            if (x < firstX) {
                last = first;
                lastX = firstX;
                first = note;
                firstX = x;
            } else if (x < lastX) {
                last = note;
                lastX = x;
            }
        }
        if (first == null || last == null || firstX - headX > gap * 3.2f
                || lastX - firstX < gap * 1.35f || lastX - firstX > gap * 3.2f
                || !PrintedTupletBeamOwner.connectedHeads(gray, width, height, firstX,
                        first.pageY() * height, lastX, last.pageY() * height, gap, -1)) return null;

        int scanLeft = Math.round(headX - gap * .8f), scanRight = Math.round(headX + gap * 1.2f);
        int top = Math.round(bottom - gap * 1.28f), end = Math.round(bottom + gap * 1.45f);
        int leftRule = Math.round(headX - gap * 1.9f), rightRule = Math.round(headX + gap * 1.9f);
        if (leftRule < 0 || rightRule >= width || top <= 0 || end >= height) return null;
        int[] ink = new int[end - top + 1];
        boolean[] rule = new boolean[ink.length];
        boolean[] ruleCore = new boolean[ink.length];
        boolean[] ruleFringe = new boolean[ink.length];
        int left = width, right = 0, minY = height, maxY = 0, ruleRows = 0;
        boolean bothRuleTails = false;
        for (int y = top; y <= end; y++) {
            int row = y * width;
            boolean nearBottomRule = Math.abs(y - bottom) <= gap * .24f;
            if (nearBottomRule || Math.abs(y - (bottom - gap)) <= gap * .24f) {
                int leftTail = restRuleTailInk(gray, row + leftRule, row + scanLeft);
                int rightTail = restRuleTailInk(gray, row + scanRight, row + rightRule + 1);
                ruleCore[y - top] = leftTail >= (scanLeft - leftRule) * .85f
                        && rightTail >= (rightRule - scanRight + 1) * .85f;
                ruleFringe[y - top] = leftTail >= (scanLeft - leftRule) * .18f
                        || rightTail >= (rightRule - scanRight + 1) * .18f;
                bothRuleTails |= nearBottomRule && ruleCore[y - top];
            }
        }
        for (int y = top; y <= end; y++) {
            int at = y - top;
            if (ruleCore[at] || ruleFringe[at] && at > 0 && at + 1 < rule.length
                    && (ruleCore[at - 1] || ruleCore[at + 1])) {
                rule[at] = true;
                if (Math.abs(y - bottom) <= gap * .24f) ruleRows++;
                continue;
            }
            int row = y * width;
            for (int x = scanLeft; x <= scanRight; x++) {
                if ((gray[row + x] & 255) >= 170) continue;
                if (x == scanLeft || x == scanRight || y == top || y == end) return null;
                ink[y - top]++;
                left = Math.min(left, x);
                right = Math.max(right, x);
                minY = Math.min(minY, y);
                maxY = y;
            }
        }
        if (!bothRuleTails || ruleRows > gap * .34f || minY > headY || maxY < bottom + gap * .75f
                || maxY > bottom + gap * 1.25f || maxY - minY < gap * 1.3f
                || maxY - minY > gap * 2.2f || right - left < gap * .85f
                || right - left > gap * 1.65f) return null;
        var lowered = new Staff(bottom - 2 * gap, bottom + 2 * gap, gap, staff.index(), staff.count());
        if (!FlaggedRestContourEvidence.completeFlaggedRestContour(gray, width, height, measures, notes, lowered, top, end,
                rule, left, right, minY, maxY, gap, true, false, false, true, true, false,
                ink, false, null)) return null;
        return new ScoreRestEvent(measure, head.positionInMeasure(), (minY + maxY) * .5f / height,
                (maxY - minY + 1f) / height, staff.index(), staff.count(), .5);
    }

    private static int restRuleTailInk(byte[] gray, int start, int end) {
        int count = 0;
        for (int at = start; at < end; at++)
            if ((gray[at] & 255) < 170) count++;
        return count;
    }

    /** A separated eighth rest above a simultaneous lower rest needs both printed dot and body. */
    static List<ScoreRestEvent> recoverAlignedDottedEighths(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (source == null || gray == null || source.length != gray.length
                || labels == null || labels.length != gray.length || gray.length != (long) width * height)
            return rests;
        List<ScoreRestEvent> recovered = new ArrayList<>();
        for (var lower : rests) {
            int m = lower.measureIndex();
            if (lower.staffCount() != 2 || lower.staffIndex() != 1 || lower.kind() != ScoreRestEvent.Kind.LITERAL
                    || lower.durationBeats() != .5 || m < 0 || m >= measures.size()) continue;
            var bar = measures.get(m);
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + lower.positionInMeasure() * span;
            for (var staff : staffs) {
                if (staff.index() != 0 || staff.count() != 2 || staff.bottom() / height < bar.top()
                        || staff.top() / height >= bar.bottom()) continue;
                float gap = staff.gap();
                if (gap < 10 || gap > 24 || rests.stream().anyMatch(r -> r.measureIndex() == m
                        && r.staffCount() == 2 && r.staffIndex() == 0
                        && Math.abs(r.positionInMeasure() - lower.positionInMeasure()) * span < gap))
                    continue;
                if (rests.stream().noneMatch(r -> r.staffIndex() == 0 && r.staffCount() == 2
                        && r.kind() == ScoreRestEvent.Kind.LITERAL && r.durationBeats() == .75
                        && Math.abs(r.pageY() * height - (staff.top() + staff.bottom()) * .5f) <= gap * 2))
                    continue;
                var upperNotes = notes.stream().filter(n -> n.measureIndex() == m && n.staffIndex() == 0
                        && n.staffCount() == 2).toList();
                if (upperNotes.stream().anyMatch(note ->
                        Math.abs(note.positionInMeasure() - lower.positionInMeasure()) * span < gap)) continue;
                float first = Float.POSITIVE_INFINITY;
                for (var note : upperNotes)
                    if (note.positionInMeasure() > lower.positionInMeasure())
                        first = Math.min(first, note.positionInMeasure());
                float nextDistance = (first - lower.positionInMeasure()) * span;
                if (nextDistance < gap * 2 || nextDistance > gap * 6) continue;
                ScoreNoteEvent anchor = null;
                int owners = 0;
                for (var note : upperNotes) {
                    if (Math.abs(note.positionInMeasure() - first) * span > gap * .3) continue;
                    if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() != 2
                            || note.tupletDivisor() != 1 || note.crossStaffBeam()
                            || (note.articulations() & NoteOrnament.GRACE) != 0) {
                        owners = 0;
                        break;
                    }
                    anchor = note;
                    owners++;
                }
                if (owners < 2 || anchor == null) continue;
                float hint = anchor.pageY() * height + anchor.staffStep() * gap * .5f;
                var a = localFramedEighth(labels, gray, width, height, measures, notes, m, x, hint, gap, 2, true, false);
                if (a == null) continue;
                var b = source == gray ? a : localFramedEighth(labels, source, width, height, measures, notes, m, x, hint, gap, 2, true, false);
                if (b != null && Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span <= gap * .16
                        && Math.abs(a.pageY() - b.pageY()) * height <= gap * .16)
                    recovered.add(a);
            }
        }
        if (source != gray) silentPickups(recovered, rests, notes, measures, staffs, gray, source, width, height);
        if (source != gray) closingRestBodies(recovered, rests, notes, measures, staffs, labels, gray, source, width, height);
        if (recovered.isEmpty()) return rests;
        recovered.addAll(rests);
        recovered.sort(java.util.Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(recovered);
    }

    static ScoreRestEvent localFramedEighth(
            byte[] labels, byte[] pixels, int width, int height, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, int measure, float x, float hint, float nominalGap, int staffCount, boolean dotted, boolean requireShift) {
        return localFramedEighth(labels, pixels, width, height, measures, notes, measure,
                x, hint, nominalGap, staffCount, dotted, requireShift, false);
    }

    static ScoreRestEvent localFramedEighth(
            byte[] labels, byte[] pixels, int width, int height, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, int measure, float x, float hint, float nominalGap,
            int staffCount, boolean dotted, boolean requireShift, boolean betweenChords) {
        var frame = PrintedDirectionStaff.printedRules(pixels, width, height, x, hint, nominalGap);
        if (frame == null || Math.abs(frame[0] - hint) > nominalGap * .5f
                || requireShift && Math.abs(frame[0] - hint) < nominalGap * .30f) return null;
        float gap = frame[1], top = frame[0] - gap * 4;
        int scanTop = Math.max(0, Math.round(top + gap * .25f)),
                scanBottom = Math.min(height - 1, Math.round(frame[0] + gap * .3f));
        int first = Math.max(1, Math.round(x - gap * 1.15f)), last = Math.min(width - 2, Math.round(x + gap * 1.15f));
        int left = last, right = first;
        int bodyTop = Math.max(0, Math.round(top + gap * .8f));
        int bodyBottom = Math.min(height - 1, Math.round(top + gap * 3.4f));
        for (int column = first; column <= last; column++) {
            int ink = 0;
            for (int y = bodyTop; y <= bodyBottom; y++)
                if (labels[y * width + column] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (pixels[y * width + column] & 255) < 175) ink++;
            if (ink >= 2) {
                left = Math.min(left, column);
                right = Math.max(right, column);
            }
        }
        if (right - left < gap * .65f || right - left > gap * 1.3f
                || left == first || right == last || Math.abs((left + right) * .5f - x) > gap * .45f)
            return null;
        // Bounds from classified dark body pixels exclude the staff rule and the separated dot.
        boolean[] lines = new boolean[scanBottom - scanTop + 1];
        for (int y = scanTop; y <= scanBottom; y++) {
            float offset = (y - top) / gap;
            lines[y - scanTop] = Math.abs(offset - Math.round(offset)) <= .16f;
        }
        int[] ink = new int[lines.length];
        int minY = scanBottom, maxY = scanTop;
        for (int y = scanTop; y <= scanBottom; y++) {
            for (int column = left; column <= right; column++) {
                if (labels[y * width + column] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (pixels[y * width + column] & 255) < 175) ink[y - scanTop]++;
            }
            if (ink[y - scanTop] >= 2) {
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        var staff = new Staff(top, frame[0], gap, 0, staffCount);
        if (maxY - minY < gap * 1.45f || maxY - minY > gap * 2.05f) return null;
        if (!FlaggedRestContourEvidence.completeFlaggedRestContour(pixels, width, height, measures, notes, staff,
                scanTop, scanBottom, lines, left, right, minY, maxY, gap,
                true, false, false, false, false, false, ink, false, null)
                && !(betweenChords && chordRestInk(pixels, width, height, (left + right) / 2,
                        frame[0] - 2 * gap, gap))) return null;
        var bar = measures.get(measure);
        var dots = PrintedRestDotEvidence.augmentationDots(pixels, width, height, staff, right, bar, notes, measure);
        if (dotted ? dots.size() != 1 || dots.get(0).x() - right > gap * 1.25f : !dots.isEmpty())
            return null;
        float position = ((left + right) * .5f / width - bar.left()) / (bar.right() - bar.left());
        return new ScoreRestEvent(measure, position, (minY + maxY) * .5f / height, (maxY - minY + 1f) / height,
                0, staffCount, dotted ? .75 : .5);
    }

    // A faint detached hook can be split at the centre rule. Search only beyond
    // the last attack and require the entire eighth contour on both ink planes.
    private static void closingRestBodies(List<ScoreRestEvent> found, List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        var byBar = new java.util.HashMap<Integer,List<ScoreNoteEvent>>();
        for (var note : notes)
            byBar.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(note);
        for (var rest : rests) byBar.remove(rest.measureIndex());
        for (var row : byBar.values()) {
            if (row.size()!=2) continue;
            var first=row.get(0);
            var n=row.get(1);
            if (first.kind()!=ScoreNoteEvent.Kind.PITCHED || first.beamCount()!=0
                    || first.unbeamedDurationBeats()!=1 || first.augmentationDots()!=0
                    || first.staffCount()!=1 || n.staffCount()!=1 || n.measureIndex()<0 || n.measureIndex()>=bars.size()
                    || n.positionInMeasure()<=first.positionInMeasure() || first.followingRestBeats()!=0) continue;
            if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.beamCount()!=1 || n.augmentationDots()!=0
                    || n.staffStep()>0 || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE)!=0 || n.followingRestBeats()!=0) continue;
            int m=n.measureIndex();
            var bar=bars.get(m);
            float left=bar.left()*w, span=bar.right()*w-left, end=left+span*n.positionInMeasure();
            for (var staff : staffs) {
                float gap=staff.gap(), center=(staff.top()+staff.bottom())*.5f;
                if (staff.count()!=1 || center<bar.top()*h || center>bar.bottom()*h
                        || gap<10 || gap>32 || span+left-end<3.1f*gap || span+left-end>7*gap
                        || Math.abs(n.pageY()*h+n.staffStep()*.5f*gap-staff.bottom())>.4f*gap) continue;
                var rest=closingBody(labels,gray,raw,w,h,end,left+span,center,gap,m,left);
                if (rest!=null) {
                    int edge=Math.round(left+rest.positionInMeasure()*span+.5f*gap);
                    if (PrintedRestDotEvidence.augmentationDots(gray,w,h,staff,edge,bar,notes,m).isEmpty()
                            && PrintedRestDotEvidence.augmentationDots(raw,w,h,staff,edge,bar,notes,m).isEmpty())
                        found.add(rest);
                }
                break;
            }
        }
    }

    static ScoreRestEvent closingBody(byte[] labels,byte[] gray,byte[] raw,int w,int h,
            float end,float right,float center,float gap,int m,float left) {
        int top=Math.round(center-1.3f*gap), bottom=Math.round(center+1.3f*gap);
        int first=Math.round(end+1.35f*gap), last=Math.round(right-.43f*gap);
        if (top<gap || bottom+gap>=h || first<gap || last>=w || last<=first) return null;
        int start=-1;
        ScoreRestEvent found=null;
        for (int col=first; col<=last; col++) {
            int count=0;
            for (int row=top;row<=bottom;row++)
                if (labels[row*w+col]==OmrMeasurePostProcessor.STEM_OR_REST) count++;
            if (count>=2) {
                if (start<0) start=col;
                continue;
            }
            int a=start;
            start=-1;
            if (a<=first || col-a<.72f*gap || col-a>1.36f*gap) continue;
            int mid=(a+col-1)/2, y0=bottom, y1=top, area=0;
            for (int y=top;y<=bottom;y++) for (int x=a;x<col;x++) {
                if (labels[y*w+x]!=OmrMeasurePostProcessor.STEM_OR_REST) continue;
                y0=Math.min(y0,y);
                y1=Math.max(y1,y);
                area++;
            }
            if (y1-y0<1.5f*gap || y1-y0>2.15f*gap || area<.66f*gap*gap || area>1.52f*gap*gap
                    || Math.abs((y0+y1)*.5f-center)>.25f*gap || mid+2*gap>=w) continue;
            search: for (int x=mid-2;x<=mid+2;x++) for (int y=Math.round(center-.22f*gap);y<=center+.22f*gap;y++) {
                if (!exchangeInk(gray,w,x,y,gap) || !exchangeInk(raw,w,x,y,gap)) continue;
                if (found!=null) return null;
                found=new ScoreRestEvent(m,(x-left)/(right-left),(y0+y1)*.5f/h,(y1-y0+1f)/h,0,1,.5);
                break search;
            }
        }
        return found;
    }


    // A shadow can join the diagonal foot to a staff rule. Require the
    // complete bulb, hook and detached tail at the local paper contrast.
    static boolean chordRestInk(byte[] ink, int w, int h, int x, float y, float gap) {
        int radius = Math.round(gap * 1.25f), cy = Math.round(y);
        if (gap < 8 || gap > 30 || x < radius || x + radius >= w || cy < gap * 2 || cy + gap * 2 >= h)
            return false;
        int low = 255, high = 0;
        for (int row = cy - radius; row <= cy + radius; row++)
            for (int col = x - radius; col <= x + radius; col++) {
                int v = ink[row * w + col] & 255;
                low = Math.min(low, v);
                high = Math.max(high, v);
            }
        int contrast = high - low;
        if (contrast < 90) return false;
        int dark = low + Math.round(.55f * contrast), light = low + Math.round(.65f * contrast);
        for (int dx = -Math.round(.16f * gap); dx <= Math.round(.16f * gap); dx++)
            if (exchangeInk(ink, w, x + dx, y, gap, dark, dark, light)) return true;
        return false;
    }

    /** A returning eighth flag can look like a separate rest after staff suppression.
     * Check ink ownership before the rest contributes time to any voice. */
    static List<ScoreRestEvent> withoutAttachedFlags(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || w <= 0 || h <= 0 || gray.length != (long) w * h
                || raw.length != gray.length) return rests;
        List<ScoreRestEvent> kept = null;
        for (var rest : rests) {
            if (rest.durationBeats() != .5 || rest.measureIndex() < 0 || rest.measureIndex() >= measures.size())
                continue;
            var bar = measures.get(rest.measureIndex());
            float span = w * (bar.right() - bar.left());
            float rx = w * bar.left() + span * rest.positionInMeasure(), ry = h * rest.pageY();
            for (var staff : staffs) {
                if (staff.index() != rest.staffIndex() || staff.count() != rest.staffCount()) continue;
                float gap = staff.gap();
                boolean caption = rest.staffCount() == 2 && rest.staffIndex() == 1 && raw != gray
                        && ry > staff.bottom() + 2.5f * gap && ry < staff.bottom() + 6 * gap
                        && rest.pageHeight() * h >= 1.2f * gap && rest.pageHeight() * h < 1.75f * gap
                        && suffixSeven(gray, w, h, rx, ry, gap) && suffixSeven(raw, w, h, rx, ry, gap);
                if (caption || leadGlyph(rest, notes, staff, span, rx, ry, gray, raw, w, h)) {
                    if (kept == null) kept = new ArrayList<>(rests);
                    kept.remove(rest);
                    break;
                }
                if (!(gap >= 5.5f && gap <= h / 4f && rest.pageHeight() * h >= 1.45f * gap
                        && rest.pageHeight() * h <= 2.65f * gap
                        && ry >= staff.top() - gap && ry <= staff.bottom() + gap)) continue;
                if (!ownsFlag(notes, rest, span, rx, ry, gap, gray, raw, w, h)) continue;
                if (kept == null) kept = new ArrayList<>(rests);
                kept.remove(rest);
                break;
            }
        }
        return kept == null ? rests : kept;
    }

    // The top part may contain lyrics beneath a complete run of short notes.
    // A glyph still needs a printed flag connection or a repeated text baseline.
    private static boolean leadGlyph(ScoreRestEvent rest, List<ScoreNoteEvent> notes, Staff staff,
            float span, float rx, float ry, byte[] gray, byte[] raw, int w, int h) {
        float g = staff.gap();
        if (rest.staffCount() < 3 || rest.staffIndex() != 0 || raw == gray || g < 9 || g > 22
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || ry < staff.top()-g || ry > staff.bottom()+6*g
                || rest.pageHeight()*h < g || rest.pageHeight()*h > 2.4f*g) return false;
        int attacks = 0;
        ScoreNoteEvent owner = null;
        for (var n : notes) {
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != rest.staffCount()) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.stemDirection() < 0 && n.beamCount()==0)
                return false;
            attacks++;
            if (Math.abs(rest.positionInMeasure()-n.positionInMeasure())*span > 2*g) continue;
            if (owner != null) return false;
            owner = n;
        }
        if (attacks < 4 || owner == null || owner.stemDirection() < 0 || owner.beamCount() != 1) return false;
        float dx = (rest.positionInMeasure()-owner.positionInMeasure())*span;
        float dy = owner.pageY()*h-ry;
        if (dy < -2.75f*g && dy > -5*g && Math.abs(dx) < g && ry > staff.bottom()+1.7f*g) {
            int l = Math.round(rx-.42f*g), r = Math.round(rx+.42f*g);
            int t = Math.round(ry-.32f*g), b = Math.round(ry+1.38f*g);
            return FlaggedRestContourEvidence.eighthRestLetterRow(gray,w,h,l,r,t,b,g,false)
                    && FlaggedRestContourEvidence.eighthRestLetterRow(raw,w,h,l,r,t,b,g,false,110);
        }
        if (dx < g || dx > 1.84f*g || dy < g || dy > 2.2f*g) return false;
        float x = rx-dx, y = ry+dy;
        var a = PairedTremoloInk.stem(gray,w,h,x,y,g,1);
        var b = PairedTremoloInk.stem(raw,w,h,x,y,g,1);
        if (a == null || b == null || Math.abs(a.x()-b.x()) > .18f*g || Math.abs(a.endY()-b.endY()) > .24f*g
                || y-a.endY() < 3*g || y-a.endY() > 4.1f*g) return false;
        for (int offset = -1; offset <= 2; offset++) {
            float gap = offset == 2 ? Math.min(g*1.16f, rest.pageHeight()*h*.57f) : g + offset*.06f*g;
            for (int u = a.x()-1; u <= a.x()+1; u++)
                if (attachedFlag(gray,w,h,u,Math.round(ry),gap,dy)
                        && attachedFlag(raw,w,h,u,Math.round(ry),gap,dy)) return true;
        }
        return false;
    }


    // A closing glyph may touch the right side of the rule. Do not borrow an
    // attack from the next measure: the same staff must be visibly silent there.
    private static void clippedClosingEighths(List<Exchange> found, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        for (var full : rests) {
            int m = full.measureIndex() - 1;
            if (m < 0 || m + 1 >= bars.size() || full.staffCount() != 2 || !full.isFullMeasure()) continue;
            var bar = bars.get(m);
            var next = bars.get(m + 1);
            int index = full.staffIndex();
            ScoreRestEvent previous = null;
            boolean conflict = false;
            for (var rest : rests) {
                if (rest.staffIndex() != index || rest.staffCount() != 2) continue;
                if (rest.measureIndex() == m + 1 && rest != full) conflict = true;
                if (rest.measureIndex() == m && rest.positionInMeasure() > .76f) {
                    if (previous != null || rest.durationBeats() != .25) conflict = true;
                    previous = rest;
                }
            }
            if (conflict || previous == null || previous.positionInMeasure() > .94f) continue;
            boolean run = false;
            for (var n : notes) {
                if (n.staffIndex() != index || n.staffCount() != 2) continue;
                if (n.measureIndex() == m + 1) conflict = true;
                if (n.measureIndex() != m) continue;
                if (n.positionInMeasure() > previous.positionInMeasure()) conflict = true;
                if (n.positionInMeasure() > .45f && n.beamCount() == 2) run = true;
            }
            if (!run || conflict) continue;
            float boundary = (bar.right() + next.left()) * w * .5f;
            for (var staff : staffs) {
                float g = staff.gap();
                if (staff.index() != index || staff.count() != 2 || !(g >= 9 && g <= 36)
                        || Math.abs(previous.pageY() * h - staff.top() - 2.5f * g) > .42f * g
                        || Math.abs(next.left() - bar.right()) * w > 1.6f * g
                        || boundary < g || boundary + 2 * g >= w || staff.top() < 1 || staff.bottom() >= h - 1)
                    continue;
                int x = Math.round(boundary);
                if (!ruleAndHook(gray, w, x, staff.top(), g) || !ruleAndHook(raw, w, x, staff.top(), g))
                    continue;
                found.add(new Exchange(new ScoreRestEvent(m, 1f, (staff.top() + 2 * g) / h,
                        1.9f * g / h, index, 2, .5), null));
                break;
            }
        }
    }

    private static boolean ruleAndHook(byte[] ink, int w, int x, float top, float g) {
        int start = Math.round(top + .25f * g), stop = Math.round(top + 3.75f * g);
        int bar = -1;
        for (int col = x - Math.round(.24f * g); col <= x + .24f * g; col++) {
            int count = 0;
            for (int y = start; y <= stop; y++) if ((ink[y * w + col] & 255) < 160) count++;
            if (count >= .9f * (stop - start + 1)) bar = col;
        }
        if (bar < 0) return false;
        // Broad bulb under the second rule, then a narrow shaft bending back
        // toward the bar. Require a gap between the rule and the free tail.
        int bulb = 0, neck = 0, foot = 0;
        for (int y = Math.round(top + 1.28f * g); y <= top + 2.95f * g; y++) {
            int first = -1, last = -1, count = 0;
            for (int col = bar + 1; col <= bar + 1.42f * g; col++) {
                if ((ink[y * w + col] & 255) >= 145) continue;
                if (first < 0) first = col;
                last = col;
                count++;
            }
            if (y < top + 1.9f * g && first > 0 && first - bar <= .25f * g && count >= .62f * g) bulb++;
            if (count < .12f * g || count > .45f * g || last - first > .45f * g) continue;
            float center = (first + last) * .5f - bar;
            if (y > top + 2 * g && y < top + 2.5f * g && center >= .55f * g && center <= g) neck++;
            if (y >= top + 2.5f * g && center >= .26f * g && center <= .52f * g) foot++;
        }
        return bulb >= .21f * g && neck >= .14f * g && foot >= .13f * g;
    }

    // Cropping a sharp immediately before a beamed note can leave its lower
    // crossbar in the rest lane. A real eighth rest must also have a free foot.
    private static boolean croppedSharp(byte[] ink, int w, int h, float x, float y, float gap, float foot) {
        if (!(gap >= 10 && gap <= 28 && x > gap && x + gap < w && y > 1.5f * gap
                && foot + gap < h)) return false;
        int cx = Math.round(x), half = Math.round(.48f * gap);
        for (int row = Math.round(foot + .58f * gap); row <= foot + .85f * gap; row++)
            for (int col = cx - half; col <= cx + half; col++)
                if ((ink[row * w + col] & 255) < 180) return false;
        for (int sign : new int[]{-1, 1}) {
            int cross = 0;
            for (int i = Math.round(.3f * gap); i <= .8f * gap; i++) {
                int at = (Math.round(y) + sign * i) * w + cx;
                int count = 0;
                for (int j = -half; j <= half; j++) if ((ink[at + j] & 255) < 145) count++;
                if (count >= .65f * gap) cross++;
            }
            if (cross < .17f * gap) return false;
            boolean rail = false;
            for (int j = Math.round(.15f * gap); j <= .45f * gap; j++) {
                int count = 0;
                for (int row = Math.round(y - gap); row <= y + gap; row++)
                    if ((ink[row * w + cx + sign * j] & 255) < 185) count++;
                if (count >= 1.7f * gap) rail = true;
            }
            if (!rail) return false;
        }
        return true;
    }

    // A low half note can support a separate run beginning with an eighth
    // rest on the upper rule. Check both halves of the glyph across that rule.
    private static void restsOverHolds(List<Exchange> found, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        for (var n : notes) {
            int m = n.measureIndex();
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.stemDirection() > 0
                    || n.unbeamedDurationBeats() != 2 || n.beamCount() != 0 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || m < 0 || m >= bars.size()) continue;
            var bar = bars.get(m);
            float span = w * (bar.right() - bar.left());
            float x = w * bar.left() + span * n.positionInMeasure(), y = h * n.pageY();
            for (var staff : staffs) {
                float g = staff.gap(), top = staff.top();
                if (staff.count() != 2 || staff.index() != 1 || !(g >= 10 && g <= 24
                        && y > top + 2 * g && y < top + 5 * g && x > 2 * g && x < w - 2 * g
                        && top > 2 * g && top < h - 2 * g)) continue;
                if (!upperHook(gray, w, x, top, g) || !upperHook(raw, w, x, top, g)) continue;
                boolean next = false, occupied = false;
                for (var a : notes) {
                    if (a == n || a.measureIndex() != m || a.staffIndex() != 1) continue;
                    float dx = span * (a.positionInMeasure() - n.positionInMeasure());
                    if (Math.abs(dx) < 1.3f * g) occupied = true;
                    if (dx > 2.4f * g && dx < 6 * g && a.stemDirection() >= 0 && a.beamCount() == 1
                            && a.pageY() * h < y - .8f * g && !a.crossStaffBeam() && a.tupletDivisor() == 1) next = true;
                }
                if (!next || occupied) break;
                for (var r : rests)
                    if (r.measureIndex() == m && r.staffIndex() == 1
                            && Math.abs(r.positionInMeasure() - n.positionInMeasure()) * span < 1.5f * g)
                        occupied = true;
                for (var e : found)
                    if (e.rest().measureIndex() == m && e.rest().staffIndex() == 1
                            && Math.abs(e.rest().positionInMeasure() - n.positionInMeasure()) * span < 1.5f * g)
                        occupied = true;
                if (!occupied) found.add(new Exchange(new ScoreRestEvent(m, n.positionInMeasure(),
                        top / h, 2 * g / h, 1, 2, .5), null));
                break;
            }
        }
    }

    private static boolean upperHook(byte[] ink, int w, float x, float y, float g) {
        int bulb = 0, neck = 0, tail = 0;
        for (int i = Math.round(-.88f * g); i <= .85f * g; i++) {
            if (Math.abs(i) < .18f * g) continue;
            int at = (Math.round(y) + i) * w + Math.round(x);
            if (i < -.52f * g) {
                int dark = 0;
                for (int j = Math.round(-.75f * g); j <= -.1f * g; j++)
                    if ((ink[at + j] & 255) < 130) dark++;
                if (dark >= .29f * g) bulb++;
                continue;
            }
            int mid = at + Math.round(-.055f * g - .35f * i);
            int value = 255;
            for (int j = Math.round(-.16f * g); j <= .16f * g; j++)
                value = Math.min(value, ink[mid + j] & 255);
            int pad = Math.round(.42f * g);
            if (value < 192 && (ink[mid - pad] & 255) > value + 30 && (ink[mid + pad] & 255) > value + 30) {
                if (i < 0) neck++;
                else tail++;
            }
        }
        return bulb >= .18f * g && neck >= .15f * g && tail >= .46f * g;
    }

    // A chord suffix 7 has a flat cap alongside text, not a round bulb.
    private static boolean suffixSeven(byte[] ink, int w, int h, float x, float y, float g) {
        if (!(g >= 10 && g <= 24 && x > 5 * g && x < w - g && y > g && y < h - g)) return false;
        int cap = 0, strokes = 0;
        for (int i = Math.round(-.78f * g); i < -.5f * g; i++) {
            int run = 0;
            for (int j = Math.round(-.45f * g); j <= .5f * g; j++) {
                int at = (Math.round(y) + i) * w + Math.round(x) + j;
                run = (ink[at] & 255) < 155 ? run + 1 : 0;
                if (run >= .65f * g) {
                    cap++;
                    break;
                }
            }
        }
        if (cap == 0) return false;
        boolean prior = false;
        for (int j = Math.round(-4 * g); j < -.57f * g; j++) {
            int count = 0;
            for (int i = 0; i <= .85f * g; i++)
                if ((ink[(Math.round(y) + i) * w + Math.round(x) + j] & 255) < 190) count++;
            boolean stroke = count >= .57f * g;
            if (stroke && !prior) strokes++;
            prior = stroke;
        }
        return strokes >= 3;
    }

    private static boolean croppedNatural(byte[] ink, int w, int h, float x, float y, float gap) {
        if (!(gap >= 10 && gap <= 24 && x > gap && x < w - gap && y > 2 * gap && y < h - gap)) return false;
        int cross = 0;
        for (int i = Math.round(-gap); i <= .85f * gap; i++) {
            int dark = 0, at = (Math.round(y) + i) * w + Math.round(x);
            for (int j = Math.round(-.36f * gap); j <= .52f * gap; j++)
                if ((ink[at + j] & 255) < 185) dark++;
            if (i > .48f * gap && dark != 0) return false;
            if (i < -.5f * gap && dark >= .55f * gap) cross++;
        }
        return cross >= .18f * gap;
    }

    private static boolean ownsFlag(List<ScoreNoteEvent> notes, ScoreRestEvent rest, float span,
            float rx, float ry, float gap, byte[] gray, byte[] raw, int w, int h) {
        boolean paired = rest.staffCount() == 2 && gray != raw && gap <= 24;
        boolean left = false, right = false, occupied = false;
        for (var n : notes) {
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != rest.staffCount()) continue;
            float dx = span * (rest.positionInMeasure() - n.positionInMeasure());
            if (paired) {
                float y = h * n.pageY();
                if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        && n.unbeamedDurationBeats() >= 2 && rest.positionInMeasure() * span < .4f * gap
                        && dx < -1.3f * gap && dx > -2.35f * gap && ry - y > .75f * gap && ry - y < 1.65f * gap
                        && croppedNatural(gray, w, h, rx, ry, gap)
                        && croppedNatural(raw, w, h, rx, ry, gap)) return true;
                if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP && n.beamCount() >= 1
                        && dx < -1.05f * gap && dx > -1.9f * gap
                        && ry - y > .8f * gap && ry - y < 1.5f * gap
                        && croppedSharp(gray, w, h, rx, y, gap, ry)
                        && croppedSharp(raw, w, h, rx, y, gap, ry)) return true;
                if (Math.abs(dx) < 1.4f * gap) occupied = true;
                if (Math.abs(h * n.pageY() - ry) < 1.6f * gap && !n.crossStaffBeam()) {
                    if (dx > 1.6f * gap && dx < 3.3f * gap) left = true;
                    if (dx < -1.6f * gap && dx > -3.3f * gap) right = true;
                }
            }
            if (n.beamCount() != 1 || n.stemDirection() < 0 || n.crossStaffBeam()
                    || n.unbeamedDurationBeats() > 0) continue;
            float dy = h * n.pageY() - ry;
            if (dx < .95f * gap || dx > 1.55f * gap || dy < 1.15f * gap || dy > 2.25f * gap) continue;
            boolean deep = rest.staffCount()==1 && gap>=8.5f && gap<=24
                    && dy<=1.62f*gap && gray!=raw && n.tupletDivisor()==1 && !n.tiedFromPrevious()
                    && !n.compactOpening() && n.visualSize()==ScoreNoteEvent.VisualSize.FULL;
            // A faint original may lose the thin stem and returning tip.
            // Keep the dark shoulder and require the prepared flag, raw
            // head and matching raw contour at the same coordinates.
            for (int x = Math.round(rx - dx + .43f * gap); x <= rx - dx + .75f * gap; x++)
                if (attachedFlag(gray, w, h, x, Math.round(ry), gap, dy)
                        && (gray == raw || attachedFlag(raw, w, h, x, Math.round(ry), gap, dy)
                        || gap >= 10 && n.tupletDivisor() == 1 && !n.tiedFromPrevious()
                            && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                            && headInk(raw, w, h, rx - dx, ry + dy, gap)
                            && attachedFlag(raw, w, h, x, Math.round(ry), gap, dy, 190))) {
                    // A broken shoulder can pass this test even with the owner entirely absent.
                    // Keep faint heads eligible. Only blank paper vetoes an existing match.
                    if (!deep || gap < 10 || headInk(gray,w,h,rx-dx,ry+dy,gap)
                            && headInk(raw,w,h,rx-dx,ry+dy,gap)) return true;
                }
            if (deep) {
                var a=PairedTremoloInk.stem(gray,w,h,rx-dx,ry+dy,gap,1);
                if (a!=null && deepReturn(gray,w,h,rx-dx,ry+dy,rx,ry,gap,a)) {
                    var b=PairedTremoloInk.stem(raw,w,h,rx-dx,ry+dy,gap,1);
                    if (b!=null && Math.abs(a.x()-b.x())<=.18f*gap && Math.abs(a.endY()-b.endY())<=.25f*gap
                            && deepReturn(raw,w,h,rx-dx,ry+dy,rx,ry,gap,b)) return true;
                }
            }
            if (paired && flagPocket(gray, raw, w, h, rx - dx, ry + dy, rx, ry, gap, 1)) return true;
        }
        // Staff suppression can split a down-stem head away from its flag.
        // Only probe a vacant column flanked by nearby attacks in the same lane.
        return left && right && !occupied && flagPocket(gray, raw, w, h, rx, ry - .8f * gap, rx, ry, gap, -1);
    }

    private static boolean headInk(byte[] image,int w,int h,float x,float y,float gap) {
        var ink=new LoopedDownFlags.Ink(image,w,h,gap);
        int u=Math.round(x),v=Math.round(y),r=ink.dx(.25);
        for (int j=v-r;j<=v+r;j++) if (ink.band(j,u-r,u+r,190)>0) return true;
        return false;
    }

    // On a long upstem return the curved stroke nearly reaches the head.
    // Measure from the stem tip instead of the center of the proposed rest.
    // An independent bulb has no attached shoulder or continuous open bow.
    private static boolean deepReturn(byte[] image,int w,int h,float x,float y,float rx,float ry,
            float gap,PairedTremoloInk.Stem stem) {
        int sx=stem.x(), tip=stem.endY();
        if (rx-sx<.4f*gap || rx-sx>.95f*gap || ry-tip<1.8f*gap || ry-tip>2.55f*gap
                || y-tip<3.2f*gap || y-tip>3.95f*gap || sx-x<.3f*gap || sx-x>.82f*gap) return false;
        var ink=new LoopedDownFlags.Ink(image,w,h,gap);
        if (ink.mass(Math.round(x),Math.round(y))<76) return false;
        return (gap >= 10 && flagReturn(ink, stem, gap, false))
                || (gap <= 10.5f && flagReturn(ink, stem, gap, true))
                || (gap > 10.5f && ry-tip >= 2.2f*gap && rx-x >= 1.15f*gap
                    && flagReturn(ink, stem, gap, true));
    }

    // On small staves the rule masks the shoulder. Check the extended join and
    // the dark core of the return independently of the gray staff-line fringe.
    private static boolean flagReturn(LoopedDownFlags.Ink ink, PairedTremoloInk.Stem stem, float gap, boolean compact) {
        int sx=stem.x(), tip=stem.endY();
        int limit=compact ? 130 : 170;
        // A low return can cross a rule on shaded paper. Read only its dark
        // core and demand a rejoining shoulder, an aperture and a real bend.
        boolean low = compact && gap > 10.5f;
        if (low) {
            int light = 0;
            for (int j = Math.max(0,tip+ink.dx(1)); j <= stem.headY() && j < ink.h(); j++)
                for (int i = sx+ink.dx(.3); i <= sx+ink.dx(1.3) && i < ink.w(); i++)
                    light = Math.max(light, ink.gray()[j*ink.w()+i] & 255);
            if (light < 170) return false;
            limit = Math.min(limit,Math.round(.48f*light));
        }
        int joined=0,open=0,back=0,shaft=0,wide=0,widest=0;
        for (int v=ink.dx(.45);v<=stem.headY()-tip-ink.dx(compact ? .11 : .21);v++) {
            int j=tip+v;
            if (ink.band(j,sx-1,sx+1,compact ? 145 : 166)==0) continue;
            shaft++;
            if (v<=(compact ? 1.38f : 1f)*gap) {
                int edge=ink.dx(.31);
                if (ink.band(j,sx,sx+edge,160)==edge+1 && ink.band(j,sx+ink.dx(.82),sx+ink.dx(1.2),150)==0)
                    joined++;
                continue;
            }
            if (v<(compact ? 1.41f : 1.55f)*gap) continue;
            int start=sx+ink.dx(compact ? .31 : .2),end=sx+ink.dx(1.24);
            int u=start;
            while (u<=end && !ink.dark(u,j,limit)) u++;
            int width=ink.band(j,u,end,limit);
            if (width>.38f*gap) {
                if (ink.band(j,sx+ink.dx(1.3),sx+ink.dx(1.67),170)<.21f*gap) wide++;
                continue;
            }
            if (width==0) continue;
            if (v<=2.65f*gap && u-sx>=.62f*gap && u-sx<=1.08f*gap) {
                open++;
                widest=Math.max(widest,u-sx);
            }
            if (v>=2.8f*gap && u-sx>=.32f*gap && widest-(u-sx)>=.11f*gap) back++;
        }
        if (compact) return shaft >= 2.72f * gap && joined >= .2f * gap && open >= .48f * gap
                && back >= .18f * gap && wide <= (low ? Math.round(.15f*gap) : .15f*gap);
        return shaft>=2.52f*gap && joined>=.15f*gap && open>=.6f*gap && back>=.12f*gap && wide<=.3f*gap;
    }

    // A flag can close around a pale gap with a rest-sized bounding box.
    // The same shaft, filled head and open pocket must survive on both rasters.
    private static boolean flagPocket(byte[] gray, byte[] raw, int w, int h, float x, float y,
            float rx, float ry, float gap, int direction) {
        if (gray == raw) return false;
        var a = PairedTremoloInk.stem(gray, w, h, x, y, gap, direction);
        if (a == null || !pocket(gray, w, h, x, y, rx, ry, gap, direction, a)) return false;
        var b = PairedTremoloInk.stem(raw, w, h, x, y, gap, direction);
        return b != null && Math.abs(a.x() - b.x()) <= .18f * gap
                && Math.abs(a.endY() - b.endY()) <= .25f * gap
                && pocket(raw, w, h, x, y, rx, ry, gap, direction, b);
    }

    private static boolean pocket(byte[] image, int w, int h, float x, float y,
            float rx, float ry, float gap, int direction, PairedTremoloInk.Stem stem) {
        float phase = direction * (ry - stem.endY()) / gap;
        float length = direction * (y - stem.endY()) / gap;
        if (phase < 1.4f || phase > 2.8f || length < 2.8f || length > 4.3f
                || rx - stem.x() < .38f * gap || rx - stem.x() > .98f * gap) return false;
        var ink = new LoopedDownFlags.Ink(image, w, h, gap);
        if (ink.mass(Math.round(x), Math.round(y)) < 70
                || !FloatingTremoloPairs.printedFlag(image, w, h, stem, gap, direction > 0)) return false;
        int clear = 0;
        for (int v = Math.round(ry - .6f * gap); v <= Math.round(ry + .6f * gap); v++) {
            if (!ink.dark(stem.x(), v, 170)
                    || ink.band(v, stem.x() + ink.dx(.19), stem.x() + ink.dx(.57), 173) != 0) continue;
            int edge = ink.band(v, stem.x() + ink.dx(.57) + 1, stem.x() + ink.dx(1.2), 175);
            if (edge > 0 && edge < .5f * gap) clear++;
        }
        return clear >= .55f * gap;
    }

    // A solid shaft and joined shoulder above an open aperture. The outer stroke
    // must bend back towards the shaft below the widest part of the flag.
    static boolean attachedFlag(byte[] ink, int w, int h, int x, int y, float gap, float dy) {
        return attachedFlag(ink, w, h, x, y, gap, dy, 170);
    }

    private static boolean attachedFlag(byte[] ink, int w, int h, int x, int y, float gap, float dy, int shaftLimit) {
        int start = y - Math.round(1.38f * gap), end = y + Math.round(dy - .15f * gap);
        if (x < 0 || x + Math.ceil(1.25 * gap) >= w || start < 0 || end >= h) return false;
        // Preserve a final return sample when the bend falls between pixel rows.
        float lastReturn = gap < 9 ? (float) Math.ceil(.9f * gap) / gap : .9f;
        int shaft = 0, joins = 0, open = 0, returns = 0;
        for (int row = start; row <= end; row++) {
            int at = row * w + x;
            if ((ink[at] & 255) > shaftLimit) continue;
            shaft++;
            float phase = (row - y) / gap;
            if (phase < -.85f) {
                int i = 1;
                while (i <= .48f * gap && (ink[at + i] & 255) <= 170) i++;
                if (i > .48f * gap) joins++;
            } else if (phase >= -.55f && phase <= lastReturn) {
                int i = Math.round(.22f * gap);
                while (i <= 1.2f * gap && (ink[at + i] & 255) > Math.max(175, shaftLimit)) i++;
                if (phase < .15f && i >= .57f * gap && i <= 1.15f * gap) open++;
                if (phase >= .42f && i >= .32f * gap && i <= .75f * gap) returns++;
            }
        }
        return shaft >= .91f * (end - start + 1) && joins >= (gap < 9 ? 2 : .12f * gap)
                && open >= .35f * gap && returns >= .14f * gap;
    }

}
