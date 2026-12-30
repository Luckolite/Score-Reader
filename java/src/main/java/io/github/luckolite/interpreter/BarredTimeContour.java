// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Historic cut C with a ball terminal touching the middle rule.
 * Above the rule the ball joins the spine. Below, the thin tail and
 * broad left arc must both separate from that same spine. */
final class BarredTimeContour {
    private BarredTimeContour() {}

    private record Band(int left, int right) {
        int width() { return right - left + 1; }
        float center() { return (left + right) * .5f; }
    }

    private static Band run(byte[] ink, int offset, int start, int end, int limit) {
        while (start <= end && (ink[offset + start] & 255) >= limit) start++;
        if (start > end) return null;
        int right = start;
        while (right < end && (ink[offset + right + 1] & 255) < limit) right++;
        return new Band(start, right);
    }

    static boolean matches(byte[] ink, int w, int h, int x, float mid, float g) {
        if (ink == null || ink.length != (long) w*h || !(g >= 8 && g <= 42)
                || !(mid > 1.6f*g && mid < h-1.6f*g)) return false;
        int left = x - Math.round(1.35f*g), right = x + Math.round(1.35f*g);
        if (left < 0 || right >= w) return false;
        int top = Math.round(mid-.5f*g)*w, bottom = Math.round(mid+.5f*g)*w;
        int light = 0, dark = 255;
        for (int i = left; i <= right; i++) {
            int value = ink[bottom+i] & 255;
            light = Math.max(value, light);
            dark = Math.min(value, dark);
        }
        if (light-dark < 55) return false;
        int limit = (light+dark)/2;
        var arc = run(ink, bottom, left, right, limit);
        if (arc == null || arc.width() < .27f*g || arc.width() > .76f*g || arc.left <= left) return false;
        var stem = run(ink, bottom, arc.right+1, right, limit);
        if (stem == null || Math.abs(stem.center()-x) > .24f*g || stem.width() > .48f*g
                || stem.left-arc.right < .16f*g) return false;
        var tail = run(ink, bottom, stem.right+1, right, limit);
        if (tail == null || tail.right >= right || tail.width() >= arc.width()
                || tail.left-stem.right < .16f*g || tail.right-arc.left < 1.22f*g
                || tail.right-arc.left > 2.15f*g || run(ink, bottom, tail.right+1, right, limit) != null) return false;
        var upper = run(ink, top, left, right, limit);
        if (upper == null || Math.abs(upper.center()-arc.center()) > .25f*g || upper.width() < .28f*g) return false;
        var ball = run(ink, top, upper.right+1, right, limit);
        if (ball == null || ball.width() < .58f*g || ball.width() > 1.25f*g
                || Math.abs(ball.right-tail.right) > .32f*g || ball.left > stem.center()+.15f*g
                || ball.left-upper.right < .15f*g || run(ink, top, ball.right+1, right, limit) != null) return false;
        // Both ends of the stroke must project beyond the arc.
        var cap = run(ink, Math.round(mid-1.24f*g)*w, left, right, limit);
        var foot = run(ink, Math.round(mid+1.24f*g)*w, left, right, limit);
        if (cap == null || foot == null || cap.width() > .60f*g || foot.width() > .46f*g
                || Math.abs(cap.center()-foot.center()) > .32f*g || Math.abs(foot.center()-stem.center()) > .2f*g)
            return false;
        int missed = 0;
        for (int y = Math.round(mid-1.2f*g); y <= Math.round(mid+1.2f*g); y++) {
            int axis = Math.round((cap.center()+foot.center())*.5f+(foot.center()-cap.center())*(y-mid)/(2.48f*g));
            if (run(ink, y*w, axis-1, axis+1, limit) == null && ++missed > .1f*g) return false;
        }
        return true;
    }

    private static final float[] GAP_SCALES = {1, .9f, 1.1f, .8f};

    record Sign(int x, float middle, float gap) {}

    static Sign find(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int start, int attack, float center, float gap) {
        if (gray == null || raw == gray || raw == null || labels == null
                || gray.length != (long) w*h || raw.length != gray.length || labels.length != gray.length
                || !(gap >= 8 && gap <= 38 && center > 4*gap && center < h-4*gap)) return null;
        int lo = Math.max(Math.round(3*gap), Math.round(Math.max(start-9*gap, attack-13*gap)));
        int hi = Math.min(Math.round(w-3*gap), Math.round(attack+gap));
        Sign found = null;
        for (int x = lo; x <= hi; x++) {
            if (found != null && x-found.x < 1.5f*gap) continue;
            // A continuous vertical cut must cross both spaces around the central rule.
            int count = 0;
            for (int y = Math.round(center-.6f*gap); y <= center+.6f*gap; y++)
                if ((gray[y*w+x] & 255) < 150) count++;
            if (count < .85f*gap) continue;
            Sign previous = found;
            for (float scale : GAP_SCALES) {
                float g = gap*scale;
                int radius = Math.round(g*.72f);
                for (int i = 0; i <= 2*radius; i++) {
                    int mid = Math.round(center)+(i%2 == 0?i/2:-(i+1)/2);
                    if (!matches(gray, w, h, x, mid, g) || !matches(raw, w, h, x, mid, g)) continue;
                    if (found != null && Math.abs(found.x-x) > 1.5f*gap) return null;
                    found = new Sign(x, mid, g);
                    break;
                }
                if (found != previous) break;
            }
        }
        return found;
    }

    static MeterChangeDetector.OpeningMeterOwnership capture(
            MeterChangeDetector.OpeningMeterOwnership prior, MeasureRegion bar, ScoreNoteEvent first,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        float span = (bar.right()-bar.left())*w, edge = bar.left()*w;
        float center = (bar.top()+bar.bottom())*.5f*h;
        // The region includes margins. Use it only to seed a search, then verify all five lines.
        float gap = (bar.bottom()-bar.top())*h/8.5f;
        float attack = edge + first.positionInMeasure()*span;
        var sign = find(labels, gray, raw, w, h, Math.round(edge), Math.round(attack), center, gap);
        if (sign == null) return prior;
        int x = sign.x;
        float hint = sign.middle + 2*sign.gap;
        var a = PrintedDirectionStaff.printedRules(gray, w, h, x, hint, sign.gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, hint, sign.gap);
        if (a == null || b == null || Math.abs(a[0]-b[0]) > .15f*gap
                || Math.abs(a[1]-b[1]) > .08f*gap || Math.abs(a[0]-2*a[1]-sign.middle) > .26f*gap) return prior;
        float g = a[1], middle = a[0]-2*g;
        int clef = 0;
        for (int y = Math.max(0, Math.round(middle-3*g)); y < Math.min(h, middle+3*g); y++)
            for (int col = Math.max(0, Math.round(x-16*g)); col < x-1.5f*g; col++)
                if (labels[y*w+col] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    clef++;
                    break;
                }
        if (clef < 2*g) return prior;
        boolean alias = false, music = false;
        for (var note:prior.notes()) {
            if (note.measureIndex() != 0) continue;
            float dx = edge + note.positionInMeasure()*span - x;
            if (dx > 2*g) {
                if (note.kind() == ScoreNoteEvent.Kind.PITCHED) music = true;
                continue;
            }
            if (alias || note != first || Math.abs(dx) > g || Math.abs(note.pageY()*h-middle) > g
                    || note.beamCount() != 0 || note.augmentationDots() != 0 || note.tupletDivisor() != 1
                    || note.tiedFromPrevious() || note.crossStaffBeam()
                    || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return prior;
            alias = true;
        }
        if (!music) return prior;
        // Both rasters describe a single physical staff, hence one vote.
        return new MeterChangeDetector.OpeningMeterOwnership(
                alias ? prior.notes().stream().filter(n -> n != first).toList() : prior.notes(),
                new ScoreMeterChange(0, 2, 2), new PairedStaffHeader.TimeSign(true, x-g, x+g, a[0]-4*g, g, 1));
    }
}
