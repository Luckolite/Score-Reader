// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** In old engravings the two turns of a quarter rest can each be labelled as a small head. */
final class RepeatedQuarterRestTurns {
    private RepeatedQuarterRestTurns() {}

    record Turn(int index, ScoreNoteEvent note, float x, float y, float gap) {}
    record Pair(Turn lower, Turn upper, ScoreRestEvent rest) {}

    static boolean possible(ScoreNoteEvent note, int area, float gap, boolean carried) {
        return (note.staffStep() == 3 || note.staffStep() == 5)
                && gap >= 8 && gap <= 64 && area <= .45f * gap * gap
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.stemDirection() == 0 && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.boundaryTies() == 0
                && (carried || note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                && note.augmentationDots() == 0 && note.articulations() == 0 && note.tupletDivisor() == 1;
    }

    static List<Pair> find(List<Turn> turns, List<ScoreRestEvent> rests,
            byte[] gray, byte[] raw, int width, int height) {
        if (turns.size() < 4 || turns.size() > 128 || gray == null || raw == null || gray.length != (long) width * height
                || raw.length != gray.length) return List.of();
        var pairs = new ArrayList<Pair>();
        for (var lower : turns) {
            var note = lower.note();
            if (note.staffStep() != 3) continue;
            float gap = lower.gap();
            for (var upper : turns) {
                var other = upper.note();
                if (other.staffStep() != 5 || other.measureIndex() != note.measureIndex()
                        || other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()) continue;
                float dx = upper.x() - lower.x(), dy = lower.y() - upper.y();
                if (dx < .2f * gap || dx > .6f * gap || dy < .7f * gap || dy > 1.2f * gap) continue;
                float x = (lower.x() + upper.x()) / 2, y = (lower.y() + upper.y()) / 2;
                float position = (note.positionInMeasure() + other.positionInMeasure()) / 2;
                if (!body(raw, width, height, x, y, gap) || !body(gray, width, height, x, y, gap)) continue;
                if (rests.stream().anyMatch(rest -> rest.measureIndex() == note.measureIndex()
                        && rest.staffIndex() == note.staffIndex() && (rest.isFullMeasure()
                        || Math.abs(rest.positionInMeasure() - position) < .04f))) continue;
                pairs.add(new Pair(lower, upper, new ScoreRestEvent(note.measureIndex(), position,
                        y / height, 1.5f * gap / height, note.staffIndex(), note.staffCount(), 1)));
                break;
            }
        }
        // Independent repetitions in different measures on the same staff.
        return pairs.stream().filter(p -> pairs.stream().anyMatch(q ->
                q.rest().measureIndex() != p.rest().measureIndex()
                        && q.rest().staffIndex() == p.rest().staffIndex()
                        && Math.abs(q.lower().y() - p.lower().y()) <= .5f * p.lower().gap()
                        && Math.abs(q.lower().x() - p.lower().x()) >= 2 * p.lower().gap())).toList();
    }

    private static boolean body(byte[] raster, int w, int h, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(.91f * gap);
        int extent = Math.round(1.65f * gap);
        if (cx < radius || cx + radius >= w || cy < extent || cy + extent >= h) return false;
        int dark = 255, light = 0;
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                int value = raster[(cy + dy) * w + cx + dx] & 255;
                dark = Math.min(dark, value);
                light = Math.max(light, value);
            }
        if (light - dark < 55) return false;
        int threshold = (dark + light) / 2;
        int top = 0, bottom = 0, above = 0, below = 0, side = 0, topX = 0, bottomX = 0;
        // Skip rule crossings. A note stem or accidental continues beyond the short paired turns.
        for (int dy = -extent; dy <= extent; dy++) {
            float offset = Math.abs(dy) / gap;
            if (offset < .19f || Math.abs(offset - 1) < .25f) continue;
            for (int dx = -radius; dx <= radius; dx++) {
                if ((raster[(cy + dy) * w + cx + dx] & 255) > threshold) continue;
                if (offset > 1) {
                    if (dy < 0) above++; else below++;
                    break;
                } else if (Math.abs(dx) > .61f * gap) side++;
                else if (dy < 0) { top++; topX += dx; }
                else { bottom++; bottomX += dx; }
            }
        }
        float area = gap * gap;
        return above < .18f * gap && below < .18f * gap && side < .025f * area
                && top > .12f * area && bottom > .12f * area && top < .43f * area && bottom < .43f * area
                && topX / (float) top - bottomX / (float) bottom > .14f * gap;
    }

    // The lower return of an engraved quarter rest can be a full-sized mask.
    // Fit the printed staff before reading the zigzag in the intervening spaces.
    static float openingTurn(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        return printedTurn(gray, raw, w, h, x, y, gap, false);
    }

    // The two turns can also survive as a single apparent sixteenth rest.
    // Check the complete printed silhouette before attaching rests to notes.
    static ScoreRestEvent printedDuration(ScoreRestEvent rest, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] prepared, byte[] source, int w, int h) {
        boolean dotted = rest.durationBeats() == .375;
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || !dotted && rest.durationBeats() != .25
                || rest.measureIndex() < 0 || rest.measureIndex() >= bars.size()) return rest;
        var bar = bars.get(rest.measureIndex());
        float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * w;
        float y = rest.pageY() * h;
        for (var staff : staffs) {
            if (staff.index() != rest.staffIndex() || staff.count() != rest.staffCount()
                    || y < staff.top() - staff.gap() || y > staff.bottom() + staff.gap()) continue;
            float[] frame = staff.pitchTrack() == null ? null : staff.pitchTrack().at(x);
            float gap = frame == null ? staff.gap() : frame[1];
            float middle = (frame == null ? staff.bottom() : frame[0]) - 2 * gap;
            float size = rest.pageHeight() * h;
            if (dotted) {
                // A lower turn can shift the box down and a staff-line spur can
                // supply a false dot. Never discard a detached dot on this proof.
                if (size < 2.35f * gap || size > 3.45f * gap || y - middle < .35f * gap
                        || y - middle > .9f * gap) continue;
                float turn = printedTurn(prepared, source, w, h, x, middle + gap, gap, true);
                if (Math.abs(turn - middle) <= .25f * gap
                        && ruleSpur(prepared, w, x, turn, gap) && ruleSpur(source, w, x, turn, gap))
                    return new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), turn / h,
                            rest.pageHeight(), rest.staffIndex(), rest.staffCount(), 1, rest.kind());
                continue;
            }
            if (size < 2.25f * gap || size > 3.4f * gap || Math.abs(y - middle) > .45f * gap) continue;
            float turn = printedTurn(prepared, source, w, h, x, y + gap, gap, true);
            if (Math.abs(turn - middle) <= .32f * gap)
                return new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                        rest.pageHeight(), rest.staffIndex(), rest.staffCount(), 1, rest.kind());
        }
        return rest;
    }

    private static boolean ruleSpur(byte[] ink, int w, float x, float middle, float gap) {
        int from = Math.round(x + .85f * gap), to = Math.round(x + 1.55f * gap);
        int top = Math.round(middle - .33f * gap), base = Math.round(middle);
        int joined = 0;
        for (int col = from; col <= to; col++) {
            int row = top;
            while (row < base && (ink[row*w + col] & 255) < 125) row++;
            joined = row == base ? joined + 1 : 0;
            if (joined >= Math.max(2, Math.round(.12f * gap))) return true;
        }
        return false;
    }

    static float printedTurn(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap,
            boolean heavy) {
        if (gray == null || raw == null || gray == raw || gray.length != (long)w*h
                || raw.length != gray.length || !Float.isFinite(x+y+gap)
                || gap < 10 || gap > 27 || x < 3*gap || x + 3*gap >= w || y < 5*gap || y + 3*gap >= h)
            return Float.NaN;
        int best = 0, middle = 0, cx = Math.round(x);

        for (float g = gap * .90f; g <= gap * 1.105f; g += .5f) {
            int a = Math.round(1.12f*g), b = Math.round(1.65f*g);
            for (int cy = Math.round(y - (heavy ? 1.45f : 1.31f)*g); cy <= y - (heavy ? .5f : .66f)*g; cy++) {
                int support = 0;
                for (int line = -2; line <= 2; line++) {
                    int row = Math.round(cy + line*g) * w;
                    for (int dx = a; dx <= b; dx++) {
                        if ((gray[row+cx-dx]&255)<135) support++;
                        if ((gray[row+cx+dx]&255)<135) support++;
                    }
                }
                int score = support * 100 / (b - a + 1);
                if (score > best && (heavy
                        ? score >= 780 && heavyBody(gray,w,cx,cy,g,132) && heavyBody(raw,w,cx,cy,g,96)
                        : score >= 620 && zigzag(gray,w,cx,cy,g,132) && zigzag(raw,w,cx,cy,g,92))) {
                    best = score;
                    middle = cy;
                }
            }
        }
        return best == 0 ? Float.NaN : middle;
    }

    private static boolean zigzag(byte[] ink, int w, int x, int y, float gap, int limit) {
        float top = 0, left = 0, neck = 0, foot = 0;
        for (int i = 0; i < 6; i++) {
            float dy = switch(i) {
                case 0 -> -.62f;
                case 1 -> -.34f;
                case 2 -> .33f;
                case 3 -> .68f;
                case 4 -> 1.44f;
                default -> -1.30f;
            };
            int row = Math.round(y + gap*dy)*w + x;
            int first = 0, last = 0, n = 0;
            for (int dx = -Math.round(.84f*gap); dx <= Math.round(.9f*gap); dx++) {
                if ((ink[row+dx]&255) >= limit) continue;
                if (n++ == 0) first = dx;
                last = dx;
            }
            if (n < 2 || last - first + 1 > n + 1 || n > 1.1f*gap) return false;
            float center = (first+last)*.5f/gap;
            if (i == 0) { top = center; if (n < .44f*gap) return false; }
            if (i == 1) { left = center; if (top - left < .11f || n < .46f*gap) return false; }
            if (i == 2) { neck = center; if (n > .48f*gap || neck - left < .05f) return false; }
            if (i == 3 && n < .6f*gap) return false;
            if (i == 4) { foot = center; if (n > .62f*gap || neck - foot < .14f) return false; }
            if (i == 5 && center - foot < .08f) return false;
        }
        return true;
    }

    // A small, shaftless patch touching the last line may survive as a
    // separate attack. A conventional oval or an isolated dot is not enough.
    // A stain hanging from the last rule can taper to a point alongside a
    // detached fleck. Require both silhouettes on the same rows in both planes.
    static boolean pairedRuleFlecks(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        if (!hangingSpeck(gray, raw, w, h, x, y, gap)) return false;
        int cx = Math.round(x), cy = Math.round(y);
        int reach = Math.round(1.72f*gap), tip = Math.round(.5f*gap), rows = 0;
        for (int dy = 0; dy <= .86f*gap; dy++) {
            int at = (cy+dy)*w + cx, left = 0, center = 0;
            for (int dx = -reach; dx <= gap; dx++) {
                if ((gray[at+dx]&255) >= 145 || (raw[at+dx]&255) >= 105) continue;
                if (dx <= -.8f*gap) left++;
                else if (Math.abs(dx) <= tip || dy < .32f*gap) center++;
                else return false;
            }
            if (dy == 0 && (center < .55f*gap || center > 1.07f*gap)) return false;
            if (left > 0 && (dy < .25f*gap || left > .65f*gap)) return false;
            if (dy >= .32f*gap && left >= .16f*gap && center > 0 && center <= .42f*gap)
                rows++;
        }
        return rows >= 2;
    }

    static boolean hangingSpeck(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        if (gray == null || raw == null || gray == raw || gray.length != (long)w*h
                || raw.length != gray.length || !Float.isFinite(x+y+gap) || gap < 10 || gap > 27
                || x < 2*gap || x + 2*gap >= w || y < 6*gap || y + 2*gap >= h) return false;
        int cx = Math.round(x), cy = Math.round(y);
        for (float scale : new float[]{gap, gap * 1.07f, gap * .93f})
            if (onRule(gray,raw,w,cx,cy,scale)) return true;
        return false;
    }

    private static boolean onRule(byte[] gray, byte[] raw, int w, int cx, int cy, float gap) {
        int centers = 0, count = 0;
        for (int side : new int[]{-1,1}) {
            int votes = 0;
            for (float offset : new float[]{.82f, .96f, 1.10f, 1.24f}) {
                int row = lastRule(gray, raw, w, cx + side * Math.round(offset*gap), cy, gap);
                if (row >= 0) {
                    votes++;
                    centers += row;
                }
            }
            count += votes;
            if (votes < 2) return false;
        }
        // The mark joins the rule on both planes. A detached dot is independent.
        int rule = Math.round(centers / (float)count);
        if (cy - rule < .14f*gap || cy - rule > .65f*gap) return false;
        for (int dy = rule; dy <= cy; dy++) {
            int i = dy*w + cx;
            if ((gray[i]&255) >= 145 || (raw[i]&255) >= 105) return false;
        }
        int radius = Math.round(.78f*gap);
        for (int dx = -radius; dx <= radius; dx++) {
            int run = 0;
            for (int dy = -Math.round(1.2f*gap); dy <= Math.round(1.55f*gap); dy++) {
                int i = (cy+dy)*w + cx+dx;
                if ((gray[i]&255) < 135 || (raw[i]&255) < 85) {
                    if (dy > 1.1f*gap || ++run > 2.05f*gap) return false;
                } else run = 0;
            }
        }
        return true;
    }

    private static int lastRule(byte[] gray, byte[] raw, int w, int col, int cy, float gap) {
        int bands = 0, end = cy - Math.round(.1f*gap), start = cy - Math.round(4.9f*gap);
        int run = 0, previous = 0, center = 0;
        for (int row = start; row <= end+1; row++) {
            int at = row*w + col;
            if (row <= end && (gray[at]&255) < 145 && (raw[at]&255) < 105) { run++; continue; }
            if (run >= 2) {
                if (run > .65f*gap || previous != 0 && Math.abs(row-previous-gap) > .35f*gap)
                    bands = 0;
                if (run <= .65f*gap) bands++;
                previous = row;
                center = row - (run + 1)/2;
            }
            run = 0;
        }
        return bands >= 4 && cy - previous <= .57f*gap ? center : -1;
    }

    // Heavy impressions close the narrow waist. Verify the roll of the upper
    // stroke, constriction, widening return and displaced toe between the rules.
    private static boolean heavyBody(byte[] plane, int w, int x, int y, float g, int limit) {
        float crown = 0, turn = 0, waist = 0;
        int narrow = 0;
        for (int i = 0; i < 7; i++) {
            float dy = switch (i) {
                case 0 -> -.67f;
                case 1 -> -.34f;
                case 2 -> .29f;
                case 3 -> .65f;
                case 4 -> 1.33f;
                case 5 -> -1.61f;
                default -> 1.72f;
            };
            int at = Math.round(y + g*dy)*w + x;
            int first = 0, last = 0, n = 0, radius = Math.round(1.14f*g);
            for (int dx = -radius; dx <= radius; dx++) {
                if ((plane[at+dx]&255) >= limit) continue;
                if (n++ == 0) first = dx;
                last = dx;
            }
            if (i >= 5) {
                if (n > .15f*g) return false;
                continue;
            }
            if (n < 2 || last - first + 1 > n + 1 || n > 1.5f*g) return false;
            float center = (first+last)*.5f/g;
            if (Math.abs(center) > .62f) return false;
            if (i == 0) { crown = center; if (n < .46f*g || n > 1.14f*g) return false; }
            if (i == 1) { turn = center; if (crown - turn < .13f || n < .45f*g || n > 1.1f*g) return false; }
            if (i == 2) { waist = center; narrow = n; if (n > .68f*g || waist < turn - .06f) return false; }
            if (i == 3 && (n < .78f*g || n < narrow + .32f*g)) return false;
            if (i == 4 && (n > .62f*g || waist - center < .18f)) return false;
        }
        return true;
    }

    // In a split voice the glyph can sit on either outer rule instead of
    // the middle one. Follow its contour from the lower bend rather than
    // treating the intervening staff lines as part of the silhouette.
    static boolean offsetTurn(byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        if (gray == null || raw == null || gray == raw || gray.length != (long)width*height
                || raw.length != gray.length || !(gap >= 10 && gap <= 27)
                || !(x > 2*gap && x+2*gap < width && y > 3*gap && y+2*gap < height)) return false;
        int cx = Math.round(x), cy = Math.round(y);
        return bentBody(gray, width, cx, cy, gap, 132) && bentBody(raw, width, cx, cy, gap, 105);
    }

    private static boolean bentBody(byte[] plane, int width, int x, int y, float gap, int threshold) {
        int tip = 0, shoulder = 0, waist = 0, hook = 0, toe = 0;
        int wide = 0, narrow = Integer.MAX_VALUE, base = 0;
        int radius = Math.round(1.23f*gap);
        for (int dy = -Math.round(2.31f*gap); dy <= .70f*gap; dy++) {
            int at = (y+dy)*width+x, first = 0, last = 0, n = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                if ((plane[at+dx]&255) >= threshold) continue;
                if (n++ == 0) first = dx;
                last = dx;
            }
            if (n == 0 || last-first+1 > n+2 || n > 1.5f*gap) continue;
            float center = (first+last)*.5f/gap, t = dy/gap, span = n/gap;
            if (Math.abs(center) >= .6f) continue;
            if (t <= -1.42f && span > .12f && span < .52f) tip++;
            if (t >= -1.65f && t <= -.9f && span > .54f) {
                shoulder++;
                wide = Math.max(wide, n);
            }
            if (t >= -.88f && t <= -.45f && span > .10f && span < .75f) {
                waist++;
                narrow = Math.min(narrow, n);
            }
            if (t >= -.28f && t <= .13f && span > .72f && Math.abs(center) < .45f) {
                hook++;
                base = Math.max(base, n);
            }
            if (t >= .2f && span > .15f && span < .69f && center < -.02f) toe++;
        }
        return tip >= 2 && shoulder >= 2 && waist >= 2 && hook >= 2 && toe >= 1
                && base - narrow >= .23f*gap && wide - narrow >= .09f*gap;
    }
}
