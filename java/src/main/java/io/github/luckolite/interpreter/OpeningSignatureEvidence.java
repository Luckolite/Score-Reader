// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import io.github.luckolite.interpreter.PlayingTechniqueDetector.Staff;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

/** Check the opening key against independent printed headers before inheriting a prior page. */
final class OpeningSignatureEvidence {
    private OpeningSignatureEvidence() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray,
            int w, int h, List<Staff> staffs) {
        if (labels == null || gray == null || labels.length != (long)w*h || gray.length != labels.length
                || score.measures().isEmpty() || staffs == null) return score;
        if (score.meterChanges().isEmpty() || score.meterChanges().get(0).measureIndex() != 0)
            score = pairedTime(score, labels, gray, w, h, staffs);
        if (score.keyChanges().isEmpty() || score.keyChanges().get(0).measureIndex() > 0) {
            var compact = compactHeaders(score, labels, gray, w, h, staffs);
            if (compact != score) return compact;
        }
        if (score.keyChanges().isEmpty()) {
            // A confirmed meter on the second system is compatible with a free
            // introduction. It must not suppress independent empty-key evidence.
            if ((score.meterChanges().isEmpty() || score.meterChanges().get(0).measureIndex() == 1)
                    && unkeyedIntro(score.measures(), labels, gray, w, h, staffs))
                return score.withKeyChanges(List.of(new ScoreKeyChange(0, 0)));
            return score;
        }
        var change = score.keyChanges().get(0);
        var bar = score.measures().get(0);
        int count = -change.fifths(), edge = Math.round(bar.left()*w);
        if (count < 2 || count > 7 || edge < 1 || edge >= w
                || score.keyChanges().stream().anyMatch(k -> k != change
                        && k.measureIndex() == change.measureIndex())) return score;
        boolean delayed = change.measureIndex() > 0;
        if (delayed) {
            if (change.measureIndex() >= score.measures().size()) return score;
            for (int i = 1; i <= change.measureIndex(); i++) {
                var region = score.measures().get(i);
                if ((region.top() > bar.bottom()) != (i == change.measureIndex())) return score;
            }
        } else if (score.meterChanges().isEmpty() || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).numerator() < 2) return score;
        int rows = 0, expected = 0;
        for (var staff : staffs) {
            float center = .5f * (staff.top()+staff.bottom()) / h;
            if (center < bar.top() || center > bar.bottom()) continue;
            float gap = staff.gap();
            if (!(gap >= 8 && gap <= 44) || staff.index() != rows || staff.count() < 2
                    || staff.count() > 4 || rows > 0 && expected != staff.count()
                    || staff.top() < gap*2 || staff.bottom()+gap*2 >= h || edge < 8*gap) return score;
            expected = staff.count();
            if (delayed ? !flatRun(labels, gray, w, edge, staff, count)
                    : !emptySlot(labels, gray, w, edge, staff)) return score;
            rows++;
        }
        if (rows < 2 || rows != expected) return score;
        var keys = new ArrayList<>(score.keyChanges());
        keys.set(0, new ScoreKeyChange(0, delayed ? -count : 0));
        return score.withKeyChanges(keys);
    }

    // A pair of blurry flat runs is not sufficient on its own. Require the
    // same key in the next system, with independently aligned staff rules.
    private static ScorePageInterpretation compactHeaders(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h, List<Staff> staffs) {
        if (staffs.size() < 4 || staffs.size() > 64) return score;
        var bars = score.measures();
        var keys = new ArrayList<>(score.keyChanges());
        int staff = 0, previous = 0, previousStart = -1, current = 0;
        for (int i = 0; i < bars.size(); i++) {
            var bar = bars.get(i);
            if (i > 0 && bar.top() <= bars.get(i-1).bottom()) continue;
            int from = staff;
            while (staff < staffs.size() && staffs.get(staff).top() < bar.bottom()*h) staff++;
            int n = staff-from != 2 || staffs.get(from).top() < bar.top()*h ? 0
                    : PairedStaffHeader.compactFlats(labels, gray, w, h, Math.round(bar.left()*w),
                            staffs.get(from), staffs.get(from+1));
            if (current == 0 && (n == 0 || i > 0 && n != previous)) return score;
            if (n != 0 && n == previous) {
                if (current != n) {
                    int at = 0;
                    while (at < keys.size() && keys.get(at).measureIndex() < previousStart) at++;
                    if (at == keys.size() || keys.get(at).measureIndex() > previousStart)
                        keys.add(at, new ScoreKeyChange(previousStart, -n));
                    current = n;
                }
                // A local accidental between identical printed runs may have
                // supplied the only key vote. Keep a real paired inline change.
                int start = previousStart, end = i;
                if (n >= 3 && score.keyChanges().size() == 1) {
                    var vote = score.keyChanges().get(0);
                    if (vote.measureIndex() > start && vote.measureIndex() < end && vote.fifths() == -1
                            && unilateral(labels, w, h, Math.round(bars.get(vote.measureIndex()).left()*w),
                                    staffs.get(from-2), staffs.get(from-1))) keys.remove(vote);
                }
            }
            previousStart = i;
            previous = n;
        }
        return current == 0 ? score : score.withKeyChanges(keys);
    }

    private static boolean unilateral(byte[] labels, int w, int h, int edge, Staff upper, Staff lower) {
        int marked = 0, blank = 0;
        for (var row : List.of(upper, lower)) {
            float g = row.gap();
            int left = Math.round(edge-1.5f*g), right = Math.round(edge+1.8f*g);
            if (left < 0 || right >= w || row.top() < g || row.bottom()+g >= h) return false;
            int votes = 0;
            for (int y = Math.round(row.top()-.5f*g); y <= row.bottom()+.5f*g; y++)
                for (int x = left; x <= right; x++)
                    if (labels[y*w+x] == CLEF_OR_KEY) votes++;
            if (votes >= g*g) marked++;
            if (votes < .35f*g*g) blank++;
        }
        return marked == 1 && blank == 1;
    }

    // A full-width free introduction may defer its time signature until
    // the second system. Require compact clefs on the introduction and
    // two visibly empty key slots beside the following stacked digits.
    static boolean unkeyedIntro(List<MeasureRegion> bars, byte[] labels, byte[] gray,
            int w, int h, List<Staff> staffs) {
        if (bars.size() < 3 || staffs.size() < 4) return false;
        var first = bars.get(0);
        var next = bars.get(1);
        if (first.right()-first.left() < .65f || next.top() <= first.bottom()
                || bars.get(2).top() >= next.bottom() || next.left() >= first.left()) return false;
        float gap = staffs.get(0).gap();
        if (!(gap >= 9 && gap <= 36)) return false;
        for (int i = 0; i < 4; i++) {
            var staff = staffs.get(i);
            var bar = i < 2 ? first : next;
            int edge = Math.round(bar.left()*w);
            if (staff.count() != 2 || staff.index() != i%2 || Math.abs(staff.gap()-gap) > gap*.12f
                    || staff.top() < bar.top()*h || staff.bottom() >= bar.bottom()*h
                    || staff.top() < 0 || staff.bottom() >= h-1 || edge < 6.1f*gap || edge >= w) return false;
            if (i >= 2) continue;
            int left = edge, right = -1;
            for (int x = Math.round(edge-5*gap); x < edge; x++) {
                int ink = 0;
                for (int y = Math.round(staff.top()); y <= staff.bottom(); y++)
                    if (labels[y*w+x] == CLEF_OR_KEY && (gray[y*w+x]&255)<170) ink++;
                if (ink > .3f*gap) { left = Math.min(left,x); right = x; }
            }
            if (right-left < 1.75f*gap || right-left > 2.75f*gap
                    || edge-right < .3f*gap || edge-right > 2*gap) return false;
        }
        for (int edge = Math.round(next.left()*w + gap); edge <= next.left()*w+3*gap; edge++) {
            if (edge >= w || edge+gap > next.right()*w) break;
            if (emptySlot(labels, gray, w, edge, staffs.get(2))
                    && emptySlot(labels, gray, w, edge, staffs.get(3))) return true;
        }
        return false;
    }

    // A later page can open with its own common-time mark. Look for the
    // open bowl on both staves, including its filled upper terminal. Use
    // local staff lines because a photographed page can slope at the margin.
    private static ScorePageInterpretation pairedTime(ScorePageInterpretation score,
            byte[] labels, byte[] gray, int w, int h, List<Staff> staffs) {
        var first = score.measures().get(0);
        int edge = Math.round(first.left()*w);
        int[] columns = new int[2];
        int seen = 0;
        for (var staff : staffs) {
            float y = (staff.top()+staff.bottom())*.5f / h;
            if (y < first.top() || y > first.bottom()) continue;
            if (seen == 2 || staff.count()!=2 || staff.index()!=seen || !(staff.gap()>=9 && staff.gap()<=42))
                return score;
            int mark = commonMark(labels, gray, w, h, edge, staff);
            if (mark == 0 || seen > 0 && Math.abs(mark-columns[0]) > staff.gap()*.55f) return score;
            columns[seen++] = mark;
        }
        if (seen != 2) return score;
        if (score.notes().stream().anyMatch(n -> n.measureIndex() == 0
                && (first.left() + n.positionInMeasure()*(first.right()-first.left()))*w
                        <= Math.max(Math.abs(columns[0]),Math.abs(columns[1])))) return score;
        var meters = new ArrayList<>(score.meterChanges());
        int unit = columns[0] < 0 ? 2 : 4;
        meters.add(0, new ScoreMeterChange(0, unit, unit));
        return score.withMeterChanges(meters);
    }

    static int commonMark(byte[] labels, byte[] gray, int w, int h, int edge, Staff staff) {
        float g = staff.gap();
        int from = Math.round(edge-1.8f*g), to = Math.round(edge+2.9f*g);
        if (from < 0 || to >= w || staff.top() < 2*g || staff.top()+5*g >= h
                || staff.bottom()+2*g >= h) return 0;
        int center = Math.round(staff.top()+2*g);
        for (int y = Math.round(center-.92f*g); y <= center+.92f*g; y++) {
            int ink = 0;
            for (int x = from; x <= to; x++) if ((gray[y*w+x]&255)<175) ink++;
            if (ink < .75*(to-from)) continue;
            int mark = bowl(labels, gray, w, from, to, y, g);
            if (mark != 0) {
                // A neighboring staff rule may also run through one of the figures.
                int left = Math.abs(mark);
                if (stackedFigures(labels, gray, w, left, y, g)
                        || Math.abs(y - center) > .5f*g
                                && stackedFigures(labels, gray, w, left, center, g)) return 0;
                return mark;
            }
        }
        int cut = cutStroke(labels, gray, w, edge, center, g);
        if (cut == 0) return 0;
        int left = Math.max(from, -cut - Math.round(.72f*g));
        return stackedFigures(labels, gray, w, left, center, g) ? 0 : cut;
    }

    // The inner halves of two stacked digits can form a convincing C. Unlike
    // the narrow cut-time stroke, both figures extend into the outer spaces.
    private static boolean stackedFigures(byte[] labels, byte[] gray, int width, int left, int center, float gap) {
        int right = Math.min(width, left + Math.round(1.5f*gap));
        for (int side = -1; side <= 1; side += 2) {
            int ink = 0;
            for (int dy = Math.round(1.5f*gap); dy <= 1.85f*gap; dy++) {
                int row = center + side*dy;
                if (row < 0 || row >= gray.length / width) return false;
                int base = row*width;
                for (int x = left; x < right; x++)
                    if (labels[base+x] == SYMBOL && (gray[base+x]&255) < 175) ink++;
            }
            if (ink < gap*gap*.035f) return false;
        }
        return true;
    }

    // A thick center stroke can fill the hollow tested below. The two
    // tips must project beyond the bowl but stop short of the outer rules.
    private static int cutStroke(byte[] labels, byte[] gray, int w, int edge, int center, float g) {
        int first = 0;
        for (int x = Math.round(edge-.6f*g); x <= edge+1.9f*g; x++) {
            for (int y = Math.round(center-.4f*g); y <= center+.4f*g; y++) {
                int end = Math.round(1.63f*g), tip = Math.round(1.18f*g);
                if ((gray[(y-end)*w+x]&255)<180 || (gray[(y+end)*w+x]&255)<180
                        || (gray[(y-tip)*w+x]&255)>165 || (gray[(y+tip)*w+x]&255)>165) continue;
                int ink = 0, symbols = 0;
                for (int j = y-tip; j <= y+tip; j++) {
                    if ((gray[j*w+x]&255)<175) ink++;
                    if (labels[j*w+x]==SYMBOL) symbols++;
                }
                if (ink < 2.24f*g || symbols < .48f*g) continue;
                int left = 0, cap = 0, open = 0;
                for (int j = Math.round(.29f*g); j <= .68f*g; j++) {
                    int upper = (y-j)*w+x, lower = (y+j)*w+x;
                    int side = Math.round(.54f*g);
                    if ((gray[upper-side]&255)<170 && (gray[lower-side]&255)<170) left++;
                    if ((gray[upper+side]&255)<170) cap++;
                    if ((gray[lower+Math.round(.38f*g)]&255)>180) open++;
                }
                if (left < .24f*g || cap < .18f*g || open < .19f*g) continue;
                if (first != 0 && x-first > .36f*g) return 0;
                if (first == 0) first = x;
                break;
            }
        }
        return -first;
    }

    private static int bowl(byte[] labels, byte[] gray, int w, int from, int to, int mid, float g) {
        int left = to, right = from;
        for (int x = from; x <= to; x++) {
            int count = 0;
            for (int dy = 1; dy < .85f*g; dy++) for (int side = -1; side <= 1; side += 2) {
                int at = (mid+dy*side)*w+x;
                if (labels[at]==SYMBOL && (gray[at]&255)<175) count++;
            }
            if (count > .28f*g) { left = Math.min(left,x); right = x; }
        }
        if (right-left < 1.05f*g || right-left > 1.95f*g) return 0;
        int upper = 0, lower = 0, terminal = 0, open = 0, hollow = 0, spine = 0;
        for (int dy = Math.round(.25f*g); dy <= .75f*g; dy++) {
            boolean a=false, b=false, c=false, d=false, hole=false;
            for (int x = left; x <= right; x++) {
                boolean above = (gray[(mid-dy)*w+x]&255)<170, below = (gray[(mid+dy)*w+x]&255)<170;
                double u = (double)(x-left)/(right-left);
                if (u < .32) { a |= above; b |= below; }
                if (u > .74) { c |= above; d |= below; }
                if (u >= .36 && u <= .68 && !above && !below) hole=true;
            }
            if (a) upper++;
            if (b) lower++;
            if (c) terminal++;
            if (!d && dy < .62f*g) open++;
            if (hole) hollow++;
        }
        if (upper < .34*g || lower < .34*g || terminal < .25*g || open < .11*g || hollow < .18*g) return 0;
        for (int x = Math.round(left + .36f*(right-left)); x <= left + .65f*(right-left); x++) {
            int ink = 0;
            for (int dy = Math.round(-1.4f*g); dy <= 1.4f*g; dy++)
                if ((gray[(mid+dy)*w+x]&255)<175) ink++;
            int beyond = Math.round(1.23f*g);
            if ((gray[(mid-beyond)*w+x]&255)<175 && (gray[(mid+beyond)*w+x]&255)<175)
                spine = Math.max(spine,ink);
        }
        return spine > 2.35*g ? -left : left;
    }

    // A repeated flat sequence has long, narrow uprights. Its alternating vertical
    // intervals survive skew and the bass-clef displacement of the whole sequence.
    static boolean flatRun(byte[] labels, byte[] gray, int w, int edge, Staff staff, int count) {
        float gap = staff.gap();
        int top = Math.round(staff.top() - gap*1.9f), bottom = Math.round(staff.bottom()+gap*1.7f);
        int[] steps = {0, -3, 1, -2, 2, -1, 3};
        int[] tails = new int[count + 3], positions = new int[tails.length];
        int found = 0;
        for (int x = Math.max(0,Math.round(edge - (count*1.2f+1)*gap)); x < edge; x++) {
            int run = 0, tail = -1, missing = 0;
            for (int y = top; y <= bottom; y++) {
                int p = y*w+x;
                if (labels[p] == CLEF_OR_KEY && (gray[p]&255) < 175) {
                    run++;
                    missing = 0;
                    if (run > 1.45f*gap) tail = y;
                } else if (++missing > 1) run = 0;
            }
            if (tail < 0) continue;
            if (found > 0 && x-positions[found-1] < .48f*gap) {
                tails[found-1] = Math.max(tails[found-1], tail);
            } else {
                if (found == tails.length) return false;
                positions[found] = x;
                tails[found++] = tail;
            }
        }
        if (found < count || edge-positions[found-1] > 2.4f*gap) return false;
        int first = found-count;
        // Discard clef stems only across a distinct break in the sequence.
        if (first > 0 && positions[first]-positions[first-1] < 1.45f*gap) return false;
        float depth = (tails[first]-staff.top())/gap;
        if (Math.min(Math.abs(depth-2.7f), Math.abs(depth-3.7f)) > .82f) return false;
        for (int i = 1; i < count; i++) {
            float spacing = (positions[first+i]-positions[first+i-1])/gap;
            if (spacing < .58f || spacing > 1.45f
                    || Math.abs(tails[first+i]-tails[first]-steps[i]*.5f*gap) > .46f*gap) return false;
        }
        return true;
    }

    // The two dots of a bass clef can be mistaken for flats. Require a compact
    // clef immediately followed by both halves of a stacked time signature.
    static boolean emptySlot(byte[] labels, byte[] gray, int w, int edge, Staff staff) {
        float g = staff.gap();
        int from = Math.round(edge-6*g), to = Math.min(w-1, Math.round(edge+g));
        int top = Math.round(staff.top()), bottom = Math.round(staff.bottom());
        int first = to, last = -1, left = to, right = -1, high = 0, low = 0;
        for (int x = from; x <= to; x++) {
            int clef = 0, upper = 0, lower = 0;
            for (int y = top; y <= bottom; y++) {
                int p = y*w+x;
                if ((gray[p]&255) >= 170) continue;
                if (labels[p] == CLEF_OR_KEY) clef++;
                if (labels[p] == SYMBOL) {
                    if (y < (top+bottom)/2) upper++; else lower++;
                }
            }
            if (clef > .32f*g) {
                first = Math.min(first,x);
                last = x;
            }
            if (x > edge-2.25f*g && upper+lower > .45f*g) {
                left = Math.min(left,x);
                right = x;
                high += upper;
                low += lower;
            }
        }
        return last-first >= 1.65f*g && last-first < 2.9f*g && left-last > .2f*g && left-last < 1.45f*g
                && right-left >= .9f*g && right-left < 2*g && high > .55f*g*g && low > .55f*g*g;
    }
}
