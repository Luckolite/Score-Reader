// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Reconsider stemless predictions as a whole glyph, including split rest hooks. */
final class StaffRestSilhouette {
    private StaffRestSilhouette() {}

    record Claim(ScoreRestEvent rest, List<ScoreNoteEvent> aliases) {
        boolean owns(ScoreNoteEvent event) {
            return aliases.get(0) == event || aliases.size() == 2 && aliases.get(1) == event;
        }
    }

    private record Template(int[] rows, int top, int left) {}

    // Bravura (SIL OFL 1.1, Steinberg Media Technologies GmbH), U+E4E5,
    // U+E4F6 and U+E4E6. Ten samples per staff space, low bit at left.
    private static final int[] MODERN = {
            0x6, 0xe, 0x1c, 0x18, 0x38, 0x78, 0xf0, 0x1f0,
            0x1f8, 0x1f8, 0x1fc, 0xfc, 0xfe, 0x7e, 0x7e, 0x7c,
            0x78, 0x70, 0x70, 0xe0, 0x1fe, 0x1ff, 0x3ff, 0x63f,
            0x1f, 0x1e, 0x1e, 0x1c, 0x38, 0x30,
    };
    private static final int[] HISTORIC = {
            0x1c0, 0x3e3, 0x3e7, 0x3fe, 0x3fe, 0x1ec, 0x8, 0x18,
            0x30, 0x30, 0x60, 0x40, 0xde, 0x1ff, 0x1ff, 0x39f,
            0x31e, 0x0,
    };
    private static final int[] EIGHTH = {
            0x20e, 0x31f, 0x3df, 0x1ff, 0x1fe, 0x1c0, 0xc0, 0xc0,
            0xe0, 0xe0, 0x60, 0x70, 0x70, 0x30, 0x38, 0x38,
            0x18,
    };

    private static final List<Template> QUARTERS = new ArrayList<>();
    private static final List<Template> EIGHTHS = new ArrayList<>();

    private static final List<Template> SHORT_EIGHTHS = new ArrayList<>();

    static {
        variants(QUARTERS, MODERN, 11, 24, 4, 0);
        variants(QUARTERS, HISTORIC, 10, 18, 3, 0);
        variants(EIGHTHS, EIGHTH, 10, 18, 3, 2);
        variants(SHORT_EIGHTHS, EIGHTH, 10, 16, 1, 2);
    }

    private static void variants(List<Template> to, int[] glyph, int width, int start, int step, int offset) {
        for (int h = start; h <= start + 2 * step; h += step) {
            for (int w = 10; w <= 14; w += 2) {
                int[] rows = new int[h];
                for (int y = 0; y < h; y++) {
                    int row = glyph[(2 * y + 1) * glyph.length / (2 * h)];
                    for (int x = 0; x < w; x++) {
                        int bit = (2 * x + 1) * width / (2 * w);
                        rows[y] |= ((row >>> bit) & 1) << x;
                    }
                }
                to.add(new Template(rows, 18 - h / 2 + offset, 16 - w / 2));
            }
        }
    }

    private static float match(int[] ink, int area, List<Template> variants) {
        float best = 0;
        for (var shape : variants) {
            for (int y = Math.max(0, shape.top - 3); y <= Math.min(36 - shape.rows.length, shape.top + 3); y++) {
                int total = area;
                for (int j = 0; j < shape.rows.length; j++)
                    if (ink[y + j] != -1) total += Integer.bitCount(shape.rows[j]);
                for (int x = shape.left - 5; x <= shape.left + 5; x++) {
                    int shared = 0;
                    for (int j = 0; j < shape.rows.length; j++) {
                        int row = ink[y + j];
                        if (row != -1) shared += Integer.bitCount(row & (shape.rows[j] << x));
                    }
                    best = Math.max(best, 2f * shared / total);
                }
            }
        }
        return best;
    }

    // Sample both sides independently of the central shape to identify staff lines.
    private static int sides(byte[] image, int row, float x, float step, int cut) {
        int count = 0;
        for (int i = 11; i <= 30; i++) {
            if ((image[row + Math.round(x - i * step)] & 255) < cut) count++;
            if ((image[row + Math.round(x + i * step)] & 255) < cut) count++;
        }
        return count;
    }

    private static int classify(byte[] image, int w, float x, float middle, float gap) {
        return classify(image, w, x, middle, gap, 155);
    }

    private static int classify(byte[] image, int w, float x, float middle, float gap, int cut) {
        float step = gap / 10;
        int best = 0, center = Math.round(middle);
        for (int dy = -5; dy <= 5; dy++) {
            int support = -Math.abs(dy);
            for (int i = -10; i <= 10; i += 10)
                support += sides(image, w * Math.round(middle + (i + dy) * step), x, step, cut);
            if (support > best) {
                center = Math.round(middle + dy * step);
                best = support;
            }
        }
        if (best < 52) return 0;
        return classifyAt(image, w, x, center, step, false, cut);
    }

    // A staff crossing can erase either end of a printed rest mask. Use its
    // surviving ink only for location and verify the entire figure on both planes.
    static ScoreRestEvent quarterAfterChord(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            MeasureRegion bar, int m, float start, float end, float floor, float gap) {
        if (!(gap >= 9 && gap <= 26 && end-start >= 5*gap && end-start <= 12*gap)
                || start < 0 || end > w || floor < 5*gap || floor + gap >= h) return null;
        int left = Math.round(start + 1.8f*gap), right = Math.round(end - 1.55f*gap);
        int x0 = right, x1 = left, count = 0;
        for (int y = Math.round(floor - 3.75f*gap); y < floor - .25f*gap; y++)
            for (int x = left; x <= right; x++) {
                int k = y*w+x;
                if (labels[k] != OmrMeasurePostProcessor.STEM_OR_REST || (gray[k]&255) >= 175) continue;
                x0 = Math.min(x0,x);
                x1 = Math.max(x1,x);
                count++;
            }
        float x = (x0+x1)*.5f;
        if (count < .13f*gap*gap || x1-x0+1 < .38f*gap || x1-x0+1 > 1.55f*gap
                || x0 == left || x1 == right || x < 5*gap || x > w-5*gap) return null;
        var a = PrintedDirectionStaff.printedRules(gray, w, h, x, floor, gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, floor, gap);
        if (a == null || b == null || Math.abs(a[0]-b[0]) > .15f*gap
                || Math.abs(a[1]-b[1]) > .08f*gap || Math.abs(a[0]-floor) > .63f*gap) return null;
        float mid = a[0]-2*a[1], other = b[0]-2*b[1];
        if (Math.min(mid,other) < 3*gap || Math.max(mid,other) + 3*gap >= h) return null;
        int first = -1, last = -1;
        for (int i = Math.round(x-.35f*gap); i <= x+.35f*gap; i++) {
            if (classify(gray,w,i,mid,a[1]) != 1 || classify(raw,w,i,other,b[1],115) != 1) continue;
            if (first < 0) first = i;
            last = i;
        }
        if (first < 0 || last <= first) return null;
        float pos = ((first+last)*.5f/w-bar.left())/(bar.right()-bar.left());
        return pos > .62f && pos < .95f ? new ScoreRestEvent(m,pos,mid/h,2.85f*a[1]/h,0,1,1) : null;
    }

    static float[] terminalTurn(byte[] prepared, byte[] raw, int width, int height,
            float x, float y, float gap) {
        if (prepared == null || raw == null || prepared == raw || prepared.length != (long) width * height
                || raw.length != prepared.length || !(gap >= 10 && gap <= 26)
                || !(x > gap * 4 && x < width - gap * 4 && y > gap * 4 && y < height - gap * 3)) return null;
        float[] a = PrintedDirectionStaff.printedRules(prepared, width, height, x, y + gap, gap);
        float[] b = PrintedDirectionStaff.printedRules(raw, width, height, x, y + gap, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > gap * .14f
                || Math.abs(a[1] - b[1]) > gap * .07f || Math.abs(a[0] - y - a[1]) > gap * .25f) return null;
        float center = x + .4f * a[1], middle = a[0] - 2 * a[1];
        if (!(center > 3.1f * a[1] && center < width - 3.1f * a[1]
                && middle > 2.6f * a[1] && middle < height - 2.6f * a[1])) return null;
        return classify(prepared, width, center, middle, a[1]) == 1
                && classify(raw, width, center, middle, a[1]) == 1
                ? new float[]{center, middle, a[1]} : null;
    }

    static boolean matchesShortEighth(byte[] image, int w, float x, int center, float step) {
        return classifyAt(image, w, x, center, step, true) == 2;
    }

    private static int classifyAt(byte[] image, int w, float x, int center, float step, boolean shortRest) {
        return classifyAt(image, w, x, center, step, shortRest, 155);
    }

    private static int classifyAt(byte[] image, int w, float x, int center, float step, boolean shortRest, int cut) {
        int[] ink = new int[36];
        int area = 0, skipped = 0;
        for (int j = 0; j < ink.length; j++) {
            int row = w * Math.round(center + (j - 18) * step);
            if (sides(image, row, x, step, cut) >= 18) {
                ink[j] = -1;
                skipped++;
                continue;
            }
            for (int i = 0; i < 32; i++)
                if ((image[row + Math.round(x + (i - 16) * step)] & 255) < cut) ink[j] |= 1 << i;
            area += Integer.bitCount(ink[j]);
        }
        if (skipped > 12 || area < (shortRest ? 45 : 65) || area > 325) return 0;
        // Dice overlap excludes staff lines. Reject competing durations with similar support.
        float q = match(ink, area, QUARTERS), e = match(ink, area, shortRest ? SHORT_EIGHTHS : EIGHTHS);
        if (shortRest) return e >= .8f && e > q + .12f ? 2 : 0;
        if (Math.max(q, e) < .65f || Math.abs(q - e) < .09f) return 0;
        return q > e ? 1 : 2;
    }

    // A broken staff crossing can split a quarter into two apparent bulbs.
    // Require the zigzag in both rasters and copies in two independent,
    // complete bars. Never let a proposal serve as another bar's witness.
    static List<ScoreRestEvent> repeatedQuarters(List<ScoreRestEvent> rests,List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars,byte[] gray,byte[] raw,int w,int h) {
        if (rests.size()<3 || rests.size()>256 || notes.size()>1024 || bars.size()<3
                || rests.stream().noneMatch(r->r.staffCount()==1 && r.durationBeats()==.25)) return rests;
        // Count in eighths. Changes within each bar are atomic.
        var pulses=new HashMap<Integer,Integer>();
        var pending=new java.util.HashSet<Integer>();
        var blocked=new java.util.HashSet<Integer>();
        for (var n:notes) {
            int m=n.measureIndex();
            if (n.staffIndex()!=0 || n.staffCount()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.tupletDivisor()!=1 || n.beamCount()==0 && n.unbeamedDurationBeats()!=1 && n.unbeamedDurationBeats()!=2 || n.beamCount()>1 || n.augmentationDots()!=0
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || (n.articulations()&NoteOrnament.GRACE)!=0)
                blocked.add(m);
            else pulses.merge(m,n.beamCount()==1?1:Math.round(2*n.unbeamedDurationBeats()),Integer::sum);
        }
        for (var r:rests) {
            int m=r.measureIndex();
            if (m<0 || m>=bars.size() || !pulses.containsKey(m) || r.staffIndex()!=0 || r.staffCount()!=1
                    || r.kind()!=ScoreRestEvent.Kind.LITERAL || bars.get(m).cadenceQuarterBeats()!=0
                    || r.durationBeats()!=.25 && r.durationBeats()!=.5 && r.durationBeats()!=1) blocked.add(m);
            else {
                if (r.durationBeats()==.25) pending.add(m);
                pulses.merge(m,r.durationBeats()==.5?1:2,Integer::sum);
            }
        }
        if (pending.size()>16) return rests;
        var found=new ArrayList<Integer>();
        int budget=160;
        for (int i=0;i<rests.size();i++) {
            var a=rests.get(i);
            int m=a.measureIndex();
            if (a.durationBeats()!=.25 || blocked.contains(m)) continue;
            int count=pulses.get(m);
            if (count<4 || count>12 || count%2!=0) continue;
            var bar=bars.get(m);
            float gap=h*(bar.bottom()-bar.top())/8.2f;
            int x=Math.round(w*(bar.left()+a.positionInMeasure()*(bar.right()-bar.left())));
            int y=Math.round(h*a.pageY()),g=Math.round(gap);
            if (!Float.isFinite(gap) || gap<10 || gap>24 || h*a.pageHeight()<2.6f*gap || h*a.pageHeight()>3.3f*gap
                    || x<4*g || x>=w-4*g || y<3*g || y>=h-3*g
                    || notes.stream().anyMatch(n->n.measureIndex()==m && Math.abs(n.positionInMeasure()
                            -a.positionInMeasure())*w*(bar.right()-bar.left())<1.65f*gap)
                    || classify(gray,w,x,y,gap)!=1 || classify(raw,w,x,y,gap)!=1) {
                blocked.add(m);
                continue;
            }
            int first=-1;
            boolean confirmed=false;
            for (var b:rests) {
                int j=b.measureIndex();
                if (b.durationBeats()!=1 || j==first || blocked.contains(j) || pending.contains(j)
                        || pulses.get(j)!=count || Math.abs(b.pageHeight()-a.pageHeight())*h>.36f*gap) continue;
                var other=bars.get(j);
                int u=Math.round(w*(other.left()+b.positionInMeasure()*(other.right()-other.left())));
                int v=Math.round(h*b.pageY());
                if (Math.abs(u-x)<4*g && Math.abs(v-y)<4*g) continue;
                if (--budget<0) return rests;
                if (!RepeatedQuarterRests.restCopy(gray,w,h,x,y,u,v,g)
                        || !RepeatedQuarterRests.restCopy(raw,w,h,x,y,u,v,g)) continue;
                if (first<0) first=j;
                else {confirmed=true;break;}
            }
            if (confirmed) found.add(i);
            else blocked.add(m);
        }
        List<ScoreRestEvent> result=null;
        for (int i:found) {
            var a=rests.get(i);
            if (blocked.contains(a.measureIndex())) continue;
            if (result==null) result=new ArrayList<>(rests);
            result.set(i,new ScoreRestEvent(a.measureIndex(),a.positionInMeasure(),a.pageY(),a.pageHeight(),0,1,1));
        }
        return result==null?rests:result;
    }

    // A small model head on a staff line can cover only the notch in a rest.
    // Require the full two-lobed cap and the taper below it on both planes.
    private static List<Claim> singleStaffBulbs(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            byte[] prepared, byte[] raw, int w, int h) {
        var claims = new ArrayList<Claim>();
        for (var n : notes) {
            if (!bulbCandidate(n) || n.staffStep() < 2 || n.staffStep() > 6
                    || n.beamCount() == 2 && !flankedByChords(notes, n)
                    || n.measureIndex() < 0 || n.measureIndex() >= measures.size()) continue;
            var bar = measures.get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            float gap = 0, middle = 0, distance = Float.POSITIVE_INFINITY;
            for (var staff : staffs) {
                float offset = Math.abs(y - (staff.top() + staff.bottom()) / 2);
                if (staff.count() == 1 && offset < distance) {
                    gap = staff.gap();
                    distance = offset;
                    middle = (staff.top() + staff.bottom()) / 2;
                }
            }
            var blurred = blurredBulb(notes, rests, prepared, raw, w, h, n, x, y, span, middle, gap);
            if (blurred != null) {
                claims.add(blurred);
                continue;
            }
            if (!(gap >= 10 && gap <= 32 && distance < 1.6f * gap && span >= gap * 4)
                    || x < gap * 2 || x + gap * 2 >= w || y < gap || y + 2.5f * gap >= h) continue;
            int tip = hookedCap(prepared, w, x, y, gap);
            int otherTip = tip < 0 ? -1 : hookedCap(raw, w, x, y, gap);
            // A staff rule can fill the notch on the second of two rests.
            // A confirmed opening plus beamed chords on both sides lets us
            // test the complete middle glyph independently on both planes.
            if (tip < 0 && n.positionInMeasure() > .35f && n.positionInMeasure() < .8f
                    && gap <= 24 && x >= 3 * gap && x < w - 3 * gap && y >= 3 * gap && y < h - 4 * gap
                    && betweenChords(notes, claims, n)) {
                int radius = Math.round(.2f * gap);
                search:
                for (int v = y; v <= y + .65f * gap; v++) {
                    for (int u = x - radius; u <= x + radius; u++) {
                        if (OmrMeasurePostProcessor.isolatedEighthInk(prepared, w, u, v, gap, 1, Float.NaN, raw)
                                && OmrMeasurePostProcessor.isolatedEighthInk(raw, w, u, v, gap, 1, Float.NaN)) {
                            tip = otherTip = v;
                            break search;
                        }
                    }
                }
            }
            if (tip < 0 || otherTip < 0 || Math.abs(tip - otherTip) > .2f * gap) continue;
            boolean blocked = false;
            for (var other : notes) {
                if (other != n && other.measureIndex() == n.measureIndex()
                        && Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span <= gap) {
                    blocked = true;
                    break;
                }
            }
            for (var rest : rests)
                if (rest.measureIndex() == n.measureIndex()
                        && Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * span < gap)
                    blocked = true;
            if (!blocked) claims.add(new Claim(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(),
                    (y + .7f * gap) / h, 1.8f * gap / h, 0, 1, .5), List.of(n)));
        }
        return claims;
    }

    // On a blurred scan the bulb can touch its hook. A widened shoulder followed
    // by a separate, sloping tail can also be segmented into two false heads.
    private static Claim blurredBulb(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            byte[] prepared, byte[] raw, int w, int h, ScoreNoteEvent n,
            int x, int y, float span, float middle, float gap) {
        if (n.staffStep() != 5 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                || gap < 9 || gap > 32 || span < gap * 4 || Math.abs(middle - y) > 2 * gap
                || x < 2 * gap || x + 2 * gap >= w
                || y < 2 * gap || y + 2.8f * gap >= h) return null;
        // Correct a tilted staff only if both planes agree on its local rules.
        if (gap < 10 || Math.abs(middle - y - .5f * gap) > .35f * gap) {
            float hint = y + 2.5f * gap;
            float[] a = PrintedDirectionStaff.printedRules(prepared, w, h, x, hint, gap);
            if (a == null) return null;
            float[] b = PrintedDirectionStaff.printedRules(raw, w, h, x, hint, gap);
            if (b == null || Math.abs(a[0] - b[0]) > .16f * gap
                    || Math.abs(a[1] - b[1]) > .06f * gap) return null;
            middle = (a[0] + b[0]) * .5f - a[1] - b[1];
            gap = (a[1] + b[1]) * .5f;
            if (gap < 9 || gap > 32 || Math.abs(middle - y - .5f * gap) > .35f * gap
                    || x < 2 * gap || x + 2 * gap >= w || y < 2 * gap || y + 2.8f * gap >= h) return null;
        }
        ScoreNoteEvent split = null;
        boolean nearbyEighth = false;
        ScoreNoteEvent pending = null;
        for (var other : notes) {
            if (other == n || other.measureIndex() != n.measureIndex()) continue;
            float distance = Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span;
            if (distance <= gap) {
                if (split != null || distance > .25f * gap || !bulbCandidate(other)
                        || other.staffStep() != 3 || other.beamCount() != 0
                        || other.unbeamedDurationBeats() != 1
                        || Math.abs(other.pageY() * h - middle - .4f * gap) > .36f * gap) return null;
                split = other;
            } else if (distance < 4.5f * gap && other.beamCount() == 1 && other.stemDirection() >= 0
                    && !other.crossStaffBeam() && other.kind() == ScoreNoteEvent.Kind.PITCHED) {
                // Staff normalization may still leave chord stems undecided here.
                if (other.stemDirection() == 1 || pending != null && pending.staffStep() != other.staffStep()
                        && Math.abs(pending.positionInMeasure() - other.positionInMeasure()) * span < .3f * gap)
                    nearbyEighth = true;
                pending = other;
            }
        }
        if (!nearbyEighth) return null;
        for (var rest : rests)
            if (rest.measureIndex() == n.measureIndex()
                    && Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * span < gap) return null;
        for (int row = Math.round(middle - .25f * gap); row <= middle + .25f * gap; row++) {
            if (Math.abs(row - y - .5f * gap) > .26f * gap
                    || !blurredHook(prepared, w, x, row, gap) || !blurredHook(raw, w, x, row, gap)) continue;
            return new Claim(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(),
                    (float) row / h, 1.8f * gap / h, 0, 1, .5), split == null ? List.of(n) : List.of(n, split));
        }
        return null;
    }

    private static boolean blurredHook(byte[] ink, int w, int x, int y, float gap) {
        int radius = Math.round(.88f * gap);
        for (int sign = -1; sign <= 1; sign += 2) {
            int at = (y + sign * Math.round(1.5f * gap)) * w + x;
            for (int i = -radius; i <= radius; i++)
                if ((ink[at + i] & 255) < 140) return false;
        }
        int high = 0, highRight = 0, width = 0, slope = 0;
        for (int i = 0; i < 5; i++) {
            float offset = switch (i) { case 0 -> -.7f; case 1 -> -.35f; case 2 -> .3f;
                case 3 -> .5f; default -> .68f; };
            int at = (y + Math.round(offset * gap)) * w + x;
            int left = -radius, right = radius;
            while (left <= radius && (ink[at + left] & 255) >= 110) left++;
            while (right >= left && (ink[at + right] & 255) >= 110) right--;
            if (left > right || left == -radius || right == radius) return false;
            for (int c = left; c <= right; c++) if ((ink[at + c] & 255) >= 110) return false;
            int length = right - left + 1;
            if (i == 0) {
                if (length < gap * .33f || length > gap * .78f || left > -.24f * gap) return false;
                high = length;
                highRight = right;
            } else if (i == 1) {
                if (length < .78f * gap || length > 1.27f * gap || length < high + .18f * gap
                        || right < highRight + .22f * gap || left > -.2f * gap) return false;
                width = length;
            } else {
                if (length > width * .58f || length < .12f * gap) return false;
                if (i == 2) slope = left + right;
                if (i == 4 && (slope - left - right < Math.round(.12f * gap) || right > .12f * gap)) return false;
            }
        }
        return true;
    }


    private static boolean betweenChords(List<ScoreNoteEvent> notes, List<Claim> claims, ScoreNoteEvent n) {
        boolean opening = false;
        for (var claim : claims)
            if (claim.rest().measureIndex() == n.measureIndex() && claim.rest().positionInMeasure() < .3f)
                opening = true;
        if (!opening) return false;
        int left = 0, right = 0;
        float first = -1, last = -1;
        for (var other : notes) {
            if (other.measureIndex() != n.measureIndex() || other == n) continue;
            if (other.positionInMeasure() < .3f && claims.stream().anyMatch(c -> c.owns(other))) continue;
            if (other.beamCount() < 1 || other.stemDirection() < 0 || other.staffCount() != 1) return false;
            if (other.positionInMeasure() < n.positionInMeasure()) {
                if (left++ == 0) first = other.positionInMeasure();
                else if (Math.abs(other.positionInMeasure() - first) > ScoreNoteTiming.SAME_ONSET_POSITION) return false;
            } else {
                if (right++ == 0) last = other.positionInMeasure();
                else if (Math.abs(other.positionInMeasure() - last) > ScoreNoteTiming.SAME_ONSET_POSITION) return false;
            }
        }
        return left == 2 && right == 2;
    }

    // A stemless two-beam prediction can borrow the preceding chord's
    // rails. Require separate beamed chords on either side of the hook.
    private static boolean flankedByChords(List<ScoreNoteEvent> notes, ScoreNoteEvent n) {
        float x = n.positionInMeasure();
        float left = -1, right = 2;
        for (var other : notes) {
            if (other.measureIndex() != n.measureIndex()) continue;
            float p = other.positionInMeasure();
            if (p < x && p > left) left = p;
            if (p > x && p < right) right = p;
        }
        int before = 0, after = 0;
        for (var other : notes) {
            if (other.measureIndex() != n.measureIndex() || other == n) continue;
            float p = other.positionInMeasure();
            boolean earlier = p < x;
            if (Math.abs(p - (earlier ? left : right)) > ScoreNoteTiming.SAME_ONSET_POSITION) continue;
            if (other.staffCount() != 1 || other.stemDirection() < 0 || other.crossStaffBeam()
                    || other.beamCount() != (earlier ? 2 : 1)) return false;
            if (earlier) before++;
            else after++;
        }
        return before >= 2 && after >= 2;
    }

    private static boolean bulbCandidate(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.staffIndex() == 0 && n.beamCount() <= 2
                && n.stemDirection() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.augmentationDots() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.articulations() == 0;
    }

    static int hookedCap(byte[] ink, int w, int x, int y, float g) {
        int radius = Math.round(g * 1.5f);
        int light = 0, dark = 255;
        for (int line = y; line <= y + radius; line += 2)
            for (int u = x - radius; u <= x + radius; u += 2) {
                int value = ink[line * w + u] & 255;
                light = Math.max(light, value);
                dark = Math.min(dark, value);
            }
        if (light - dark < 90) return -1;
        int cut = Math.round(dark + .55f * (light - dark));
        for (int v = y - Math.round(g * .25f); v <= y + Math.round(g * .25f); v++) {
            int row = v * w;
            for (int u = x - radius; u <= x + radius;) {
                if ((ink[row + u] & 255) >= cut) { u++; continue; }
                int left = u;
                while (u <= x + radius && (ink[row + u] & 255) < cut) u++;
                if (u - left < g * .35f || u - left > g * .88f) continue;
                int tip = u;
                while (tip < x + radius && (ink[row + tip] & 255) >= cut) tip++;
                if (tip == x + radius || tip - u < g * .14f || tip - u > g * .55f) continue;
                int right = tip;
                while (right < x + radius && (ink[row + right + 1] & 255) < cut) right++;
                if (right - tip + 1 > .38f * g || right - left < .8f * g || right - left > 1.35f * g
                        || right < x || right - x > g || !tailBelow(ink, w, left, right, v, g, cut)) continue;
                return right;
            }
        }
        return -1;
    }

    private static boolean tailBelow(byte[] ink, int w, int left, int right, int y, float g, int cut) {
        int joined = 0;
        for (int v = y + 1; v <= y + .35f * g; v++) {
            int row = v * w, u = left + 2;
            while (u <= right - 2 && (ink[row + u] & 255) < cut) u++;
            if (u > right - 2) joined++;
        }
        if (joined < 2) return false;
        int first = 0, last = 0, count = 0;
        for (int v = y + Math.round(.65f * g); v <= y + 1.55f * g; v++) {
            int row = v * w, a = right - Math.round(1.25f * g), b = right;
            while (a <= b && (ink[row + a] & 255) >= cut) a++;
            while (b >= a && (ink[row + b] & 255) >= cut) b--;
            if (b - a + 1 < .14f * g || b - a + 1 > .55f * g
                    || right - b < .16f * g || right - b > .84f * g) {
                if (count > 0) break;
                continue;
            }
            for (int p = a; p <= b; p++) if ((ink[row + p] & 255) >= cut) return false;
            if (count > 0 && Math.abs(a + b - last) > .35f * g) return false;
            if (count++ == 0) first = a + b;
            last = a + b;
        }
        return count >= .36f * g && first - last >= .23f * g;
    }

    static List<Claim> find(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            byte[] prepared, byte[] raw, int w, int h) {
        if (staffs == null || staffs.isEmpty() || prepared == null || raw == null || raw == prepared
                || prepared.length != (long) w * h || raw.length != prepared.length) return List.of();
        if (staffs.get(0).count() == 1)
            return singleStaffBulbs(notes, rests, measures, staffs, prepared, raw, w, h);
        if (staffs.size() != 2) return List.of();
        var claims = new ArrayList<Claim>();
        var bars = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) bars.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(n);
        for (var n : notes) {
            if (!candidate(n) || n.measureIndex() < 0 || n.measureIndex() >= measures.size()) continue;
            var staff = staffs.get(n.staffIndex());
            if (staff.count() != 2 || staff.index() != n.staffIndex()) continue;
            var bar = measures.get(n.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            float x = bar.left() * w + width * n.positionInMeasure();
            var track = staff.pitchTrack() == null ? null : staff.pitchTrack().at(x);
            float gap = track == null ? staff.gap() : track[1];
            float middle = (track == null ? staff.bottom() : track[0]) - 2 * gap;
            if (!(gap >= 8 && gap <= 32 && width > gap && Math.abs(n.pageY() * h - middle) < 1.35f * gap
                    && middle > 2.6f * gap && middle < h - 2.6f * gap)) continue;
            var aliases = new ArrayList<ScoreNoteEvent>();
            // Require the entire isolated group. Only its first member may claim it.
            boolean seen = false;
            for (var other : bars.get(n.measureIndex())) {
                if (other == n) seen = true;
                if (other.staffIndex() != n.staffIndex()
                        || Math.abs(other.positionInMeasure() - n.positionInMeasure()) * width > gap) continue;
                if (!seen || !candidate(other) || Math.abs(other.pageY() - n.pageY()) * h > 1.7f * gap) {
                    aliases.clear();
                    break;
                }
                aliases.add(other);
            }
            if (aliases.isEmpty() || aliases.size() > 2) continue;
            float pos = n.positionInMeasure();
            if (aliases.size() == 2) pos = .5f * (pos + aliases.get(1).positionInMeasure());
            x = bar.left() * w + width * pos;
            if (!(x > 3.1f * gap && x < w - 3.1f * gap)) continue;
            int type = classify(prepared, w, x, middle, gap);
            if (type == 0 || classify(raw, w, x, middle, gap) != type) {
                var provedX = openingSixteenth(n, bars.get(n.measureIndex()), bar, x, middle, gap, prepared, raw, w, h);
                if (provedX == null) continue;
                type = 4;
                pos = (provedX - bar.left() * w) / width;
                if (pos < 0 || pos > 1) continue;
            }
            boolean present = false;
            for (var r : rests)
                if (r.measureIndex() == n.measureIndex() && r.staffIndex() == n.staffIndex()
                        && Math.abs(r.positionInMeasure() - pos) * width < gap) present = true;
            if (!present) claims.add(new Claim(new ScoreRestEvent(n.measureIndex(), pos, middle / h,
                    (type == 1 ? 2.5f : type == 4 ? 2.8f : 1.7f) * gap / h, n.staffIndex(), 2, 1.0 / type), aliases));
        }
        return claims;
    }

    /** The two rounded bulbs and descending tail are independent of the model's stemless head alias. */
    private static Float openingSixteenth(ScoreNoteEvent alias, List<ScoreNoteEvent> barNotes,
            MeasureRegion region, float x, float middle, float gap, byte[] prepared, byte[] raw, int width, int height) {
        if (alias.beamCount() > 1 || alias.positionInMeasure() > .25f) return null;
        float barWidth = (region.right() - region.left()) * width;
        if (barNotes.stream().anyMatch(n -> n.staffIndex() == alias.staffIndex()
                && n.positionInMeasure() < alias.positionInMeasure() - gap / barWidth)) return null;
        var next = barNotes.stream().filter(n -> n.staffIndex() == alias.staffIndex()
                && n.positionInMeasure() > alias.positionInMeasure() + gap / barWidth)
                .min(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).orElse(null);
        if (next == null || next.beamCount() != 2 || next.tupletDivisor() != 1 || next.crossStaffBeam()) return null;
        float nextX = region.left() * width + barWidth * next.positionInMeasure();
        for (int dy = -2; dy <= 2; dy++) {
            for (int sample = 0; sample < 5; sample++) {
                int dx = sample % 2 == 0 ? sample / 2 : -(sample + 1) / 2;
                float cx = x + dx * gap * .25f, cy = middle + dy * gap * .25f;
                if (nextX - cx < gap * 1.6f || nextX - cx > gap * 3.05f) continue;
                if (RawBeamedTwoBulbRests.twoBulbsAndDescendingTail(prepared, width, height, cx, cy, gap)
                        && RawBeamedTwoBulbRests.twoBulbsAndDescendingTail(raw, width, height, cx, cy, gap)) return cx;
            }
        }
        return null;
    }

    // Rectify a small window along the measured shared stem. Otherwise the
    // five rules can fill in a turn of the quarter on an oblique photograph.
    static float tiltedQuarter(byte[] gray, byte[] raw, int w, int h,
            float x, float mid, float g, float slope) {
        int radius = Math.round(g * 4.5f), depth = Math.round(g * 3.2f);
        if (x < radius + 2 || x >= w - radius - 2 || mid < radius || mid >= h - radius
                || !(g >= 8 && g <= 24) || Math.abs(slope) > .20f) return Float.NaN;
        int width = 2 * radius + 1, size = width * (2 * depth + 1);
        int paper = 0;
        byte[] a = new byte[size], b = new byte[size];
        for (int dx = -radius; dx <= radius; dx++) {
            int source = Math.round(mid + slope * dx) * w + Math.round(x) + dx;
            for (int dy = -depth; dy <= depth; dy++) {
                int target = (depth + dy) * width + radius + dx;
                a[target] = gray[source + dy * w];
                b[target] = raw[source + dy * w];
                paper = Math.max(paper, b[target] & 255);
            }
        }
        if (paper < 120) return Float.NaN;
        int cut = Math.min(155, Math.round(.62f * paper));
        int first = -1, last = -1;
        for (int i = radius - Math.round(.86f * g); i <= radius + .86f * g; i++) {
            for (int t = 0; t < 3; t++) {
                float y = depth + (t == 0 ? 0 : t == 1 ? .28f : -.28f) * g;
                if (classify(a, width, i, y, g, 145) != 1 || classify(b, width, i, y, g, cut) != 1) continue;
                if (last >= 0 && i - last > .3f * g) return Float.NaN;
                if (first < 0) first = i;
                last = i;
                break;
            }
        }
        return first < 0 || last == first || last - first > 1.35f * g ? Float.NaN : x + .5f * (first + last) - radius;
    }


    static float registeredQuarter(byte[] prepared, byte[] raw, int w, int h, float x, float y, float gap) {
        if (prepared == null || raw == null || prepared == raw || prepared.length != (long) w * h
                || raw.length != prepared.length || !(gap >= 10 && gap <= 25)
                || !(x > 5 * gap && x + 5 * gap < w && y > 5 * gap && y + 5 * gap < h)) return Float.NaN;
        var a = PrintedDirectionStaff.printedRules(prepared, w, h, x, y + 1.25f * gap, gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, y + 1.25f * gap, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .18f * gap || Math.abs(a[1] - b[1]) > .07f * gap)
            return Float.NaN;
        float middle = a[0] - 2 * a[1];
        return y > middle + .38f * gap && y < middle + 1.12f * gap
                && classify(prepared, w, x, middle, a[1]) == 1
                && classify(raw, w, x, b[0] - 2 * b[1], b[1], 115) == 1 ? middle : Float.NaN;
    }


    private static boolean candidate(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() >= 0 && n.staffIndex() < 2
                && n.stemDirection() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !ScoreNoteTiming.grace(n);
    }

    // A rest can lie entirely outside the notehead mask. Re-read gaps in a
    // short voice only when both rasters and the complete duration agree.
    // Probe both adjacent spaces before doing a full silhouette match.
    // Sample a narrow vertical band so the five rules alone cannot qualify.
    private static boolean inkInSpaces(byte[] image, int w, float x, float mid, float gap) {
        int rows = 0;
        for (int y = -3; y <= 3; y++) {
            if (y == 0) continue;
            int start = Math.round(mid + y * gap * .216f) * w;
            for (int k = -3; k <= 3; k++) {
                if ((image[start + Math.round(x + k * gap * .18f)] & 255) >= 155) continue;
                rows++;
                break;
            }
        }
        return rows >= 3;
    }

    private record GapRest(float position, float beats) {}

    private static final class RestLane {
        final List<List<Integer>> columns = new ArrayList<>();
        final List<ScoreRestEvent> known = new ArrayList<>();
        final List<GapRest> found = new ArrayList<>();
        double sounding;

        boolean collect(List<Integer> row, List<ScoreNoteEvent> notes, float width, float gap) {
            row.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            float last = -1;
            double length = 0;
            for (int index : row) {
                var n = notes.get(index);
                double d = ScoreNoteTiming.writtenDurationBeats(n);
                if (ScoreNoteTiming.grace(n) || n.crossStaffBeam() || n.tupletDivisor() != 1
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0
                        || d < .5 || d > 1.5 || d * 2 != Math.rint(d * 2)) return false;
                if (last < 0 || (n.positionInMeasure() - last) * width > gap * .8f) {
                    columns.add(new ArrayList<>());
                    last = n.positionInMeasure();
                    length = d;
                    sounding += d;
                } else if (length != d) return false;
                columns.get(columns.size() - 1).add(index);
            }
            return columns.size() >= 2;
        }

        // Two identical dotted beats, each an eighth attack and two distinct
        // rests. A single incomplete measure cannot establish compound time.
        boolean dottedPair(List<ScoreNoteEvent> notes) {
            if (columns.size() != 2 || found.size() != 4) return false;
            for (int i = 0; i < 2; i++) {
                float x = notes.get(columns.get(i).get(0)).positionInMeasure();
                if (Math.abs(x - i * .5f - .08f) > .08f) return false;
                for (int j = 0; j < 2; j++) {
                    var rest = found.get(i * 2 + j);
                    if (rest.beats != .5f || Math.abs(rest.position - x - (j + 1) / 6f) > .075f) return false;
                }
            }
            return true;
        }

        boolean apply(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int m, int staff,
                float width, float middle, float gap, int h) {
            var claimed = new boolean[found.size()];
            for (var r : known) {
                int match = -1;
                for (int i = 0; i < found.size(); i++) {
                    var f = found.get(i);
                    if (Math.abs(f.position - r.positionInMeasure()) * width < gap && f.beats == r.durationBeats()) {
                        if (claimed[i] || match >= 0) return false;
                        match = i;
                    }
                }
                if (match < 0) return false;
                claimed[match] = true;
            }
            float[] silence = new float[columns.size() + 1];
            int before = 0;
            for (var f : found) {
                while (before < columns.size()
                        && notes.get(columns.get(before).get(0)).positionInMeasure() < f.position) before++;
                silence[before] += f.beats;
            }
            for (int i = 0; i < columns.size(); i++) for (int k : columns.get(i)) {
                var n = notes.get(k);
                if (n.leadingRestBeats() > (i == 0 ? silence[0] : 0)
                        || n.followingRestBeats() > silence[i + 1]) return false;
            }
            for (int i = 0; i < found.size(); i++) if (!claimed[i]) {
                var f = found.get(i);
                rests.add(new ScoreRestEvent(m, f.position, middle / h,
                        gap * (f.beats == 1 ? 2.5f : 1.7f) / h, staff, 2, f.beats));
            }
            for (int i = 0; i < columns.size(); i++) for (int k : columns.get(i))
                notes.set(k, notes.get(k).withLeadingRest(i == 0 ? silence[0] : 0).withFollowingRest(silence[i + 1]));
            return true;
        }
    }

    static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 2 || score.measures().size() < 2
                || score.measures().size() > 16 || score.openingPickup()
                || score.meterChanges().stream().anyMatch(m -> m.measureIndex() != 0)) return score;
        if (score.meterChanges().isEmpty() && (score.firstMeasureNumber() != 0
                || score.beamSource().noteOrigins().stream().anyMatch(o -> o.isPresent() && o.get().pageIndex() > 0)))
            return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return score;
            lanes.computeIfAbsent(n.measureIndex() * 2 + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        int budget = 400;
        int upper = 0, lower = 0;
        var accepted = new HashMap<Integer, RestLane>();
        var grid = new HashMap<Integer, RestLane>();
        boolean complete = false;
        double beats = score.meterChanges().isEmpty()
                ? (RestClosedPulses.enclosedRests(score, null) ? 2 : 4) :
                4.0 * score.meterChanges().get(0).numerator() / score.meterChanges().get(0).denominator();
        for (var entry : lanes.entrySet()) {
            int m = entry.getKey() / 2, hand = entry.getKey() % 2;
            if (m < 0 || m >= score.measures().size()) continue;
            var st = staffs.get(hand);
            var region = score.measures().get(m);
            float gap = st.gap(), middle = (st.top() + st.bottom()) / 2;
            float width = (region.right() - region.left()) * w;
            if (st.count() != 2 || st.index() != hand || region.cadenceQuarterBeats() != 0
                    || !(gap >= 8 && gap <= 32 && width >= 10 * gap && width <= w
                            && middle >= gap * 3 && middle <= h - gap * 3)) continue;
            var lane = new RestLane();
            if (!lane.collect(entry.getValue(), notes, width, gap)) continue;
            double used = lane.sounding;
            for (var r : score.rests()) if (r.measureIndex() == m && r.staffIndex() == hand) {
                lane.known.add(r);
                used += r.durationBeats();
            }
            if (used >= beats) {
                if (used == beats) complete = true;
                continue;
            }
            if (lane.known.isEmpty() && beats - used < 1) continue;
            if (lane.known.stream().anyMatch(r -> r.durationBeats() != .5 && r.durationBeats() != 1)) continue;
            double length = lane.sounding;
            for (float dx = gap; dx < width - gap; dx += gap * .30f) {
                float x = region.left() * w + dx;
                if (!(x >= gap * 3.1f && x <= w - gap * 3.1f)) continue;
                boolean clear = true;
                for (var col : lane.columns)
                    if (Math.abs(notes.get(col.get(0)).positionInMeasure() * width - dx) < gap * 1.45f) clear = false;
                if (!clear || !inkInSpaces(prepared, w, x, middle, gap)) continue;
                if (--budget < 0) return score;
                int type = classify(prepared, w, x, middle, gap);
                if (type == 0 || classify(raw, w, x, middle, gap) != type) continue;
                lane.found.add(new GapRest(dx / width, 1f / type));
                length += 1.0 / type;
                if (length > beats) break;
                dx += 1.05f * gap;
            }
            if (lane.found.size() <= lane.known.size() || lane.found.size() < 2) continue;
            if (score.meterChanges().isEmpty() && lane.dottedPair(notes)) {
                if (lane.sounding == 1) {
                    if (hand == 0) upper |= 1 << m;
                    else lower |= 1 << m;
                }
                grid.put(entry.getKey(), lane);
            } else if (length == beats) accepted.put(entry.getKey(), lane);
        }
        boolean compound = !complete && (upper & lower) != 0 && Integer.bitCount(upper | lower) >= 2;
        if (compound) accepted = grid;
        for (var entry : accepted.entrySet()) {
            int m = entry.getKey() / 2, hand = entry.getKey() % 2;
            var st = staffs.get(hand);
            var bar = score.measures().get(m);
            var lane = entry.getValue();
            if (compound && lane.sounding > 1) {
                if (((hand == 0 ? lower : upper) & (1 << m)) == 0 || lane.sounding != 2
                        || lane.columns.stream().flatMap(List::stream).map(notes::get)
                                .anyMatch(n -> n.augmentationDots() != 0 || n.beamCount() != 0
                                        || n.unbeamedDurationBeats() != 1)) continue;
            }
            if (!lane.apply(notes, rests, m, hand, (bar.right() - bar.left()) * w,
                    (st.top() + st.bottom()) / 2, st.gap(), h)) {
                if (compound) return score;
                continue;
            }
            if (compound && lane.sounding == 2)
                for (var col : lane.columns) for (int i : col) notes.set(i, notes.get(i).withBeamCount(1));
        }
        if (rests.size() == score.rests().size()) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        var fixed = score.withNotes(notes, owners).withRests(rests);
        if (compound) fixed = fixed.withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        return fixed.withClockContextSource(score.clockContextSource().withRestCount(rests.size()));
    }

    // A flagged attack can be followed by two separate silent values. A rule crossing
    // the hook hides its notch, so verify its descending tail and the quarter separately.
    static List<ScoreRestEvent> trailingPair(List<ScoreNoteEvent> notes, int m, MeasureRegion bar,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        ScoreNoteEvent high = null, low = null;
        for (var n : notes) {
            if (n.measureIndex() != m) continue;
            if (low != null || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1
                    || n.beamCount() != 1 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.positionInMeasure() > .28f || n.crossStaffBeam() || n.leadingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return List.of();
            if (high == null) high = n;
            else if (n.staffStep() > high.staffStep()) { low = high; high = n; }
            else low = n;
        }
        if (low == null || high.staffStep() - low.staffStep() < 3 || high.stemDirection() * low.stemDirection() < 0
                || Math.abs(high.positionInMeasure() - low.positionInMeasure()) > ScoreNoteTiming.SAME_ONSET_POSITION)
            return List.of();
        float left = bar.left() * w, right = bar.right() * w, span = right - left;
        float x = left + high.positionInMeasure() * span, y = high.pageY() * h;
        float guess = 2 * h * (low.pageY() - high.pageY()) / (high.staffStep() - low.staffStep());
        if (!(guess >= 9 && guess <= 28 && span >= 6 * guess && span < 12 * guess)) return List.of();
        // Ledger pitches can sit outside the extrapolated staff. Blend with the measure span
        // only for the initial search, then use the measured distances between the rules.
        guess = Math.min(guess, span / 8);
        float bottom = y + high.staffStep() * .5f * guess;
        float[] a = PrintedDirectionStaff.printedRules(gray, w, h, x, bottom, guess);
        float[] b = PrintedDirectionStaff.printedRules(raw, w, h, x, bottom, guess);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .16f * guess
                || Math.abs(a[1] - b[1]) > .08f * guess) return List.of();
        float g = a[1], mid = a[0] - 2 * g;
        if (!(g >= 9 && g <= 26 && x > 3 * g && right + 3 * g < w && mid > 3 * g && mid < h - 3 * g))
            return List.of();
        int paper = 0;
        for (int j = Math.round(mid - g); j <= mid + g; j += 2)
            for (int i = Math.round(x + 2 * g); i < right; i += 2)
                paper = Math.max(paper, raw[j * w + i] & 255);
        if (paper < 125) return List.of();
        int cut = Math.min(155, Math.round(paper * .63f));
        int first = -1, last = -1;
        for (int i = Math.round(right - 1.9f * g); i <= right - .5f * g; i++) {
            boolean matched = false;
            for (int t = -1; t <= 1 && !matched; t++) {
                float center = mid + t * .28f * g;
                matched = classify(gray, w, i, center, g) == 1 && classify(raw, w, i, center, g, cut) == 1;
            }
            if (!matched) continue;
            if (first < 0) first = i;
            last = i;
        }
        if (first < 0 || last - first > g) return List.of();
        float q = (first + last) * .5f;
        int start = Math.round(Math.max(x + 1.65f * g, q - 3.3f * g)), end = Math.round(q - .78f * g);
        int u = end, v = start, top = h, base = 0;
        for (int j = Math.round(mid - 1.75f * g); j < mid + 1.35f * g; j++) {
            for (int i = start; i <= end; i++) {
                int k = j * w + i;
                if (labels[k] != OmrMeasurePostProcessor.STEM_OR_REST || (gray[k] & 255) >= 155
                        || (raw[k] & 255) >= cut) continue;
                u = Math.min(u, i); v = Math.max(v, i);
                top = Math.min(top, j); base = Math.max(base, j);
            }
        }
        if (u <= start || v >= end || v - u < .62f * g || v - u > 1.35f * g
                || base - top < 1.45f * g || base - top > 2.25f * g) return List.of();
        if (!descendingHook(gray, w, u, v, top, base, g, 155)
                || !descendingHook(raw, w, u, v, top, base, g, cut)) return List.of();
        return List.of(new ScoreRestEvent(m, ((u + v) * .5f - left) / span,
                        (top + base) * .5f / h, (base - top + 1f) / h, 0, 1, .5),
                new ScoreRestEvent(m, (q - left) / span, mid / h, 2.7f * g / h, 0, 1, 1));
    }

    static boolean descendingHook(byte[] image, int w, int left, int right, int top, int base, float g, int cut) {
        int wide = 0, broad = 0, narrow = 0, first = 0, last = 0;
        for (int y = top; y <= base; y++) {
            int row = y * w;
            int margin = Math.round(.32f * g);
            if ((image[row + left - margin] & 255) < cut || (image[row + right + margin] & 255) < cut)
                continue; // staff line
            int a = left - margin, b = right + margin;
            while (a <= b && (image[row + a] & 255) >= cut) a++;
            while (b >= a && (image[row + b] & 255) >= cut) b--;
            float depth = (y - top) / (float) (base - top);
            int length = b - a + 1;
            if (depth < .42f && length >= .61f * g && length <= 1.3f * g) broad++;
            if (depth < .43f || depth > .94f) continue;
            if (length > .62f * g) { wide++; continue; }
            if (length < .12f * g) continue;
            if (narrow++ == 0) first = a + b;
            last = a + b;
        }
        return wide <= .19f * g && broad >= .14f * g && narrow >= .4f * g && first - last >= .39f * g;
    }

    /** A small head mask can sit wholly inside the kink of a printed quarter rest. */
    static boolean embeddedTurn(byte[] labels, byte[] prepared, byte[] raw, int w, int h,
            int x, int y, int area, int span, int depth, float gap) {
        if (!(gap >= 9 && gap <= 24) || area <= 0 || area > .28f * gap * gap
                || span > .67f * gap || depth > .82f * gap || prepared == raw || raw == null
                || prepared == null || labels == null || labels.length != (long) w * h
                || raw.length != labels.length || prepared.length != labels.length
                || x < 5 * gap || x + 5 * gap >= w || y < 5 * gap || y + 5 * gap >= h) return false;
        int radius = Math.round(.85f * gap), reach = Math.round(1.35f * gap);
        int upper = 0, lower = 0, heads = 0;
        for (int dy = -reach; dy <= reach; dy++) {
            int row = (y + dy) * w + x;
            for (int dx = -radius; dx <= radius; dx++) {
                byte label = labels[row + dx];
                if (label == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                if (label != OmrMeasurePostProcessor.SYMBOL) continue;
                if (dy < -.30f * gap) upper++;
                if (dy > .30f * gap) lower++;
            }
        }
        if (heads > .32f * gap * gap || Math.min(upper, lower) < .37f * gap * gap) return false;
        // A solid closing bar can acquire the same mixed mask at a crossing.
        boolean separated = false;
        for (int dy = Math.round(1.35f * gap); dy <= 1.9f * gap; dy++) {
            int row = (y - dy) * w + x;
            boolean clear = true;
            for (int dx = -2; dx <= 2; dx++) if ((prepared[row + dx] & 255) < 145) clear = false;
            if (clear) { separated = true; break; }
        }
        if (!separated) return false;
        for (int tilt = -1; tilt <= 1; tilt++) {
            float turn = tiltedQuarter(prepared, raw, w, h, x, y, gap, tilt * .10f);
            if (Math.abs(turn - x) < .55f * gap) return true;
            turn = tiltedQuarter(prepared, raw, w, h, x, y + .18f * gap, gap, tilt * .10f);
            if (Math.abs(turn - x) < .55f * gap) return true;
        }
        return false;
    }

    // A long downstem and its accent may look like a beamed neighbour of
    // the turn of a quarter rest. Recover the complete pair on both planes.
    static float accentedEntrance(byte[] prepared, byte[] raw, int w, int h, float gap,
            float x, float y, float u, float v, float headX, float headY) {
        if (prepared == null || raw == null || raw == prepared || prepared.length != (long)w*h
                || raw.length != prepared.length || !Float.isFinite(x+y+u+v+headX+headY+gap)
                || !(gap >= 10 && gap <= 25) || x < 5*gap || u + 4*gap >= w
                || headY < 2*gap || y < 5*gap || y + 5*gap >= h
                || u-x < 2.5f*gap || u-x > 7*gap || Math.abs(v-y-gap) > .55f*gap
                || headX-u < .28f*gap || headX-u > 1.05f*gap
                || v-headY < 4*gap || v-headY > 7*gap) return Float.NaN;
        var a = PrintedDirectionStaff.printedRules(prepared, w, h, x, y + 2.5f*gap, gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, y + 2.5f*gap, gap);
        if (a == null || b == null || Math.abs(a[0]-b[0]) > .18f*gap || Math.abs(a[1]-b[1]) > .07f*gap)
            return Float.NaN;
        float mid = a[0] - 2*a[1], g = a[1];
        if (!(g >= 9 && g <= 26 && Math.abs(g-gap) <= .15f*gap)) return Float.NaN;
        if (Math.abs(mid-y-.5f*g) > .25f*g || Math.abs(v-mid) > .75f*g
                || !accentAtShaft(prepared, w, u, v, headY, g)
                || !accentAtShaft(raw, w, u, v, headY, g)) return Float.NaN;
        if (classify(prepared,w,x,mid,g) == 1 && classify(raw,w,x,b[0]-2*b[1],b[1]) == 1)
            return mid;
        float center = tiltedQuarter(prepared, raw, w, h, x, mid, g, 0);
        return Math.abs(center-x) < .25f*g ? mid : Float.NaN;
    }

    private static boolean accentAtShaft(byte[] image, int w, float x, float y, float headY, float g) {
        // The line under the tip is a staff rule, never proof of a beam.
        // On either side, both arms start at the left and converge right.
        int cx = Math.round(x), cy = Math.round(y - .30f*g);
        for (int side = -1; side <= 1; side += 2) {
            float outer = Float.POSITIVE_INFINITY, inner = Float.NEGATIVE_INFINITY;
            for (int dy = Math.round(.19f*g); dy <= .62f*g; dy++) {
                int row = (cy + side*dy)*w;
                int left = cx - Math.round(1.3f*g), right = cx + Math.round(1.5f*g);
                while (left <= right && (image[row+left]&255) >= 125) left++;
                while (right > left && (image[row+right]&255) >= 125) right--;
                if (right-left < .42f*g) continue;
                float midpoint = .5f*(left+right) - cx;
                if (dy < .34f*g && right > cx+.5f*g) inner = Math.max(inner, midpoint);
                if (dy >= .40f*g && left < cx - .46f*g) outer = Math.min(outer, midpoint);
            }
            if (outer > -.1f*g || inner-outer < .40f*g) return false;
        }
        // No continuing downstem below this mark.
        boolean separated = false;
        for (int row = cy + Math.round(.65f*g); row <= cy+.84f*g; row++) {
            int col = cx - Math.round(.76f*g);
            while (col <= cx+.76f*g && (image[row*w+col]&255) >= 125) col++;
            if (col > cx+.76f*g) separated = true;
        }
        if (!separated) return false;
        int clear = 0;
        for (int row = Math.round(headY + .6f*g); row < cy-.86f*g; row++) {
            int col = cx - Math.round(.30f*g);
            while (col <= cx+.3f*g && (image[row*w+col]&255) >= 125) col++;
            if (col > cx+.3f*g && ++clear > .24f*g) return false;
        }
        return true;
    }

    // A full stem-or-rest mask at a silent entrance can lack any head
    // candidate. Refit the printed staff there, even on a curved system.
    static void lowerEntrances(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] raw, int w, int h) {
        if (staffs.size() < 2 || labels == null || prepared == null || raw == null || prepared == raw
                || labels.length != (long)w*h || prepared.length != labels.length || raw.length != labels.length
                || bars.isEmpty() || bars.size() > 512) return;
        var upper = new ScoreNoteEvent[bars.size()];
        var lower = new ScoreNoteEvent[bars.size()];
        var shortRest = new ScoreRestEvent[bars.size()];
        for (var n : notes) {
            int i = n.measureIndex();
            if (i < 0 || i >= bars.size() || n.staffCount() != 2) continue;
            var lane = n.staffIndex() == 0 ? upper : lower;
            if (lane[i] == null || n.positionInMeasure() < lane[i].positionInMeasure()) lane[i] = n;
        }
        for (var rest : rests) {
            int i = rest.measureIndex();
            if (i >= 0 && i < lower.length && rest.staffIndex() == 1 && lower[i] != null
                    && (rest.isFullMeasure() || rest.positionInMeasure() <= lower[i].positionInMeasure())) {
                if (rest.durationBeats() == .25 && shortRest[i] == null) shortRest[i] = rest;
                else lower[i] = null;
            }
        }
        for (int i = 0; i < bars.size(); i++) {
            var a = upper[i];
            var b = lower[i];
            if (a == null || b == null || a.positionInMeasure() > .22f || a.tiedFromPrevious()
                    || b.tiedFromPrevious() || a.crossStaffBeam() || b.crossStaffBeam()
                    || a.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(a)
                    || b.staffStep() < 7 || b.positionInMeasure()-a.positionInMeasure() < .08f) continue;
            var bar = bars.get(i);
            float span = (bar.right()-bar.left())*w;
            int x = Math.round(bar.left()*w + span*a.positionInMeasure());
            if (shortRest[i] == null && a.unbeamedDurationBeats() == 4 && b.staffStep() >= 11
                    && b.unbeamedDurationBeats() == 1 && b.positionInMeasure() >= .27f
                    && recoverUnderLedgerRun(rests, labels, prepared, raw, w, h, staffs, b, bar, x, span))
                continue;
            for (var staff : staffs) {
                if (staff.count() != 2 || staff.index() != 1 || x < 0 || x >= w) continue;
                float[] local = staff.pitchTrack() == null ? null : staff.pitchTrack().at(x);
                float g = local == null ? staff.gap() : local[1];
                float mid = (local == null ? staff.bottom() : local[0]) - 2*g;
                if (!(mid >= bar.top()*h && mid <= bar.bottom()*h && g >= 10 && g <= 25
                        && x >= 6*g && x < w-6*g && mid >= 7*g && mid < h-7*g
                        && a.positionInMeasure()*span >= 1.6f*g
                        && (b.positionInMeasure()-a.positionInMeasure())*span >= 2.6f*g)) continue;
                var shorter = shortRest[i];
                var turn = lowerQuarter(labels, prepared, raw, w, h, x, mid, g, shorter != null);
                // On a bowed photograph the global frame can miss the entire
                // turn. The first pitched attack supplies a second seed only.
                if (turn == null && b.staffStep() <= 14) {
                    float seed = b.pageY()*h + .5f*(b.staffStep()-4)*g;
                    if (Math.abs(seed-mid) > g && Math.abs(seed-mid) < 5*g
                            && seed >= 7*g && seed < h-7*g && seed <= bar.bottom()*h+g)
                        turn = lowerQuarter(labels, prepared, raw, w, h, x, seed, g, shorter != null);
                }
                if (turn == null) break;
                float pos = (turn.x-bar.left()*w)/span;
                if (shorter != null) {
                    if (Math.abs(pos-shorter.positionInMeasure())*span > .6f*turn.gap
                            || Math.abs(turn.y-shorter.pageY()*h) > .7f*turn.gap) break;
                    rests.remove(shorter);
                }
                rests.add(new ScoreRestEvent(i,pos,turn.y/h,(float)turn.height/h,1,2,1));
                break;
            }
        }
    }

    // A clipped quarter rest can leave only its bottom hook labelled as a
    // head. Accept the claim only inside a complete stem-or-rest mask, with
    // a printed turn and matching local staff rules on both image planes.
    static boolean lowerHook(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (x < 6*gap || x >= w-6*gap || y < 8*gap || y >= h-7*gap) return false;
        var turn = lowerQuarter(labels, ink, raw, w, h, x, y-gap, gap, true);
        if (turn == null || y-turn.y < .8f*turn.gap || y-turn.y > 1.4f*turn.gap
                || Math.abs(x-turn.x) > .42f*turn.gap) return false;
        return true;
    }

    // Project from the first lower attack as well as the sustained upper one.
    // A bowed frame can place the whole turn outside the nominal bar rectangle.
    private static boolean recoverUnderLedgerRun(List<ScoreRestEvent> rests, byte[] labels,
            byte[] ink, byte[] raw, int w, int h, List<SixteenthRestDetector.Staff> staffs,
            ScoreNoteEvent note, MeasureRegion bar, int x, float span) {
        float left = bar.left()*w, y = note.pageY()*h;
        for (var staff : staffs) {
            float g = staff.gap(), seed = y + .5f*(note.staffStep()-4)*g;
            if (staff.count() != 2 || staff.index() != 1 || !(g >= 10 && g <= 24)
                    || Math.abs(staff.bottom()-2*g-seed) > 9*g || x < 6*g || x+6*g >= w
                    || seed < 6*g || seed+6*g >= h) continue;
            int from = Math.max(Math.round(left+.6f*g), Math.round(x-2*g));
            int to = Math.min(Math.round(left+span*note.positionInMeasure()-1.7f*g), Math.round(x+2.4f*g));
            var turn = ruledTurn(labels, ink, raw, w, h, from, to, Math.round(seed), g);
            if (turn == null) continue;
            // A displaced lower frame can also claim isolated marks on the
            // upper staff. Preserve competing rests with any local stem mask.
            rests.removeIf(r -> r.measureIndex() == note.measureIndex() && r.staffIndex() == 1
                    && r.durationBeats() == 1 && r.positionInMeasure() > note.positionInMeasure()
                    && r.pageY()*h < y-3*g && unmarkedTurn(labels, w, h,
                            Math.round(left + span*r.positionInMeasure()), Math.round(r.pageY()*h), g));
            rests.add(new ScoreRestEvent(note.measureIndex(), (turn.x-left)/span, turn.y/h,
                    (float)turn.height/h, 1, 2, 1));
            return true;
        }
        return false;
    }

    private static boolean unmarkedTurn(byte[] labels, int w, int h, int x, int y, float gap) {
        if (x < gap || x+gap >= w || y < 2*gap || y+2*gap >= h) return false;
        for (int j = Math.round(y-gap); j <= y+gap; j++)
            for (int i = Math.round(x-.5f*gap); i <= x+.5f*gap; i++)
                if (labels[j*w+i] == OmrMeasurePostProcessor.STEM_OR_REST) return false;
        return true;
    }

    static LowerTurn ruledTurn(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int from, int to, int seed, float g) {
        if (from < 3*g || to+3*g >= w || seed < 6*g || seed+6*g >= h || raw == ink) return null;
        int left = w, right = 0, top = h, bottom = 0, area = 0, first = -1;
        for (int row = Math.round(seed-4*g); row <= seed+3*g; row++) {
            int before = area;
            for (int col = from; col <= to; col++) {
                int p = row*w+col;
                if (labels[p] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                left = Math.min(left,col);
                right = Math.max(right,col);
                area++;
            }
            if (before == area) first = -1;
            else {
                if (first < 0) first = row;
                if (row-first > bottom-top) {
                    top = first;
                    bottom = row;
                }
            }
        }
        int height = bottom-top+1, x = (left+right)/2, y = (top+bottom)/2;
        if (height < 2.4f*g || height > 3.65f*g || area < 1.05f*g*g
                || right-left < .69f*g || right-left > 1.6f*g) return null;
        float gap = height/3f;
        int offset = Math.round(1.3f*gap);
        if (!fiveRules(ink, raw, w, x-offset, y, gap) || !fiveRules(ink, raw, w, x+offset, y, gap))
            return null;
        int peak = 0, waist = height, hook = 0, total = 0;
        for (int row = top; row <= bottom; row++) {
            int count = 0;
            for (int col = left; col <= right; col++) {
                int p = row*w+col;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (ink[p]&255)<170 && (raw[p]&255)<170)
                    count++;
            }
            total += count;
            float phase = (float)(row-top)/height;
            if (phase > .18f && phase < .45f) peak = Math.max(peak,count);
            if (phase > .45f && phase < .64f) waist = Math.min(waist,count);
            if (phase > .64f && phase < .88f) hook = Math.max(hook,count);
            if ((phase < .04f || phase > .96f) && count > .57f*gap) return null;
        }
        if (total < .79f*area || peak < .66f*gap || hook < .91f*gap || waist > .65f*peak) return null;
        return new LowerTurn(x,y,gap,height);
    }

    private static boolean fiveRules(byte[] a, byte[] b, int w, int x, int y, float g) {
        int start = -1, count = 0;
        float last = 0;
        for (int row = Math.round(y-2.9f*g); row <= y+2.9f*g; row++) {
            int p = row*w+x;
            if ((a[p]&255)<161 && (b[p]&255)<161) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                float center = (row-1+start)*.5f;
                if (row-start > .45f*g || count > 0 && Math.abs(center-last-g) > .21f*g
                        || count == 2 && Math.abs(center-y) > .46f*g) return false;
                count++;
                start = -1;
                last = center;
            }
        }
        return count == 5;
    }


    private record LowerTurn(float x, float y, float gap, int height) {}

    private static LowerTurn lowerQuarter(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, float y, float gap, boolean strong) {
        int l = w, r = 0, t = h, b = 0, n = 0, heads = 0;
        for (int row = Math.round(y-3.2f*gap); row <= y+3.2f*gap; row++) {
            for (int col = Math.round(x-1.55f*gap); col <= x+1.55f*gap; col++) {
                byte value = labels[row*w+col];
                if (value == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                if (value != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                l = Math.min(l,col); r = Math.max(r,col);
                t = Math.min(t,row); b = Math.max(b,row);
                n++;
            }
        }
        if (n < .92f*gap*gap || heads > .54f*gap*gap || b-t < gap*2.35f || b-t > gap*3.65f
                || r-l < gap*.7f || r-l > gap*1.6f) return null;
        int cx = (l+r)/2;
        float center = (t+b)*.5f;
        var p = PrintedDirectionStaff.printedRules(ink,w,h,cx,center+2*gap,gap);
        var q = PrintedDirectionStaff.printedRules(raw,w,h,cx,center+2*gap,gap);
        if (p == null || q == null || Math.abs(p[0]-q[0]) > .17f*gap || Math.abs(p[1]-q[1]) > .07f*gap)
            return null;
        float mid = p[0]-2*p[1], g = p[1];
        if (Math.abs(mid-center) > .28f*g || mid < 4*g || mid >= h-4*g) return null;
        if (strong || heads > .08f*gap*gap) {
            if (!(classify(ink,w,cx,mid,g) == 1 && classify(raw,w,cx,q[0]-2*q[1],q[1]) == 1)
                    && !StaffHeadAssignment.printedQuarterTurn(ink,raw,w,h,cx,Math.round(mid),g)) return null;
            return new LowerTurn(cx,mid,g,b-t+1);
        }
        float pos = Float.NaN;
        if (classify(ink,w,cx,mid,g) == 1 && classify(raw,w,cx,q[0]-2*q[1],q[1]) == 1) pos = cx;
        else for (int k : new int[]{0,1,-1}) {
            pos = tiltedQuarter(ink,raw,w,h,cx,mid,g,k*.16f);
            if (Float.isFinite(pos)) break;
        }
        // Slanted rules can slightly overestimate the turn's vertical scale.
        if (!Float.isFinite(pos)) for (int k : new int[]{1,-1}) {
            pos = tiltedQuarter(ink,raw,w,h,Math.round((l+r)*.5f),mid,g*.95f,k*.16f);
            if (Float.isFinite(pos)) break;
        }
        if (!(Math.abs(pos-cx) < .45f*g)) return null;
        return new LowerTurn(pos,mid,g,b-t+1);
    }


    // A raised, isolated rest has no staff crossings to locate its center.
    // Test the complete shape around the two predicted tips instead.
    static boolean raisedQuarter(byte[] a, byte[] b, int w, int h, float x, float y, float gap) {
        if (!(gap >= 9 && gap <= 24 && x > 4*gap && x < w-4*gap && y > 2*gap && y < h-2*gap))
            return false;
        for (int i = -1; i <= 1; i++) {
            int row = Math.round(y + i*.1f*gap);
            if (classifyAt(a,w,x,row,gap/10,false,145) == 1
                    && classifyAt(b,w,x,row,gap/10,false,145) == 1) return true;
        }
        return false;
    }

    // Locate the lower rest from the simultaneous attack, allowing a slope
    // between that column and the first real note on the lower staff.
    static float[] openingQuarter(byte[] a, byte[] b, int w, int h, float x, float middle, float gap) {
        if (!(gap >= 9 && gap <= 24 && x > 5*gap && x < w-5*gap && middle > 5*gap && middle < h-5*gap))
            return null;
        float[] p = PrintedDirectionStaff.nearbyPrintedRules(a,w,h,Math.round(x),middle+2*gap,gap);
        if (p == null) return null;
        float[] q = PrintedDirectionStaff.nearbyPrintedRules(b,w,h,Math.round(x),p[0],p[1]);
        if (q == null || Math.abs(p[0]-q[0]) > .2f*gap || Math.abs(p[1]-q[1]) > .09f*gap)
            return null;
        float g = p[1], mid = p[0] - 2*g;
        if (Math.abs(mid-middle) > g) return null;
        for (float slope : new float[]{0, -.16f, .16f}) {
            float at = tiltedQuarter(a,b,w,h,x,mid,g,slope);
            if (Math.abs(at-x) < .65f*g) return new float[]{at,mid,g};
        }
        return null;
    }

}
