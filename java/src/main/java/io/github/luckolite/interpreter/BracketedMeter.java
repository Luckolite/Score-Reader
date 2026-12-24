// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Locate the complete clef column after a bracket, even if part names contain head-like ink. */
final class BracketedMeter {
    private BracketedMeter() {}

    record Result(List<MeasureRegion> bars, int digits, List<PlayingTechniqueDetector.Staff> lines) {}

    static Result recover(List<MeasureRegion> bars, byte[] labels, byte[] gray, byte[] source, int w, int h) {
        if (bars.size() < 3 || labels == null || gray == null || w < 200 || h < 160
                || labels.length != (long) w * h || gray.length != labels.length) return null;
        var lead = bars.get(0);
        var next = bars.get(1);
        int top = Math.round(lead.top() * h), bottom = Math.round(lead.bottom() * h);
        int height = bottom - top, left = Math.round(lead.left() * w);
        if (top < 0 || bottom > h || height < 160 || lead.cadenceQuarterBeats() != 0
                || left < w / 16 || left > w / 3 || Math.abs(lead.top() - next.top()) > .02f
                || Math.abs(lead.bottom() - next.bottom()) > .02f) return null;
        boolean narrow = lead.right() - lead.left() < .6f * (next.right() - next.left());
        int end = narrow ? Math.round(next.left() * w) : left;
        if (end > w / 3 || end < 40) return null;
        int x = bracket(labels, gray, w, top, bottom, Math.max(0, end - Math.min(300, height / 3)), end);
        if (x < 0 || (narrow && x <= left)) return null;
        if (narrow) {
            int staff = 0;
            for (int y = top; y < bottom; y++)
                for (int c = left; c < x; c++)
                    if (labels[w*y+c] == OmrMeasurePostProcessor.STAFF && ++staff > height/5) return null;
        }
        var target = narrow ? next : lead;
        var restored = new ArrayList<>(bars.subList(narrow ? 1 : 0, bars.size()));
        var lines = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, restored);
        if (lines.size() < 3) return null;
        float g = lines.get(0).gap();
        int edge = openingEdge(x, end, g, narrow);
        if (edge < 0 || target.right() > 1 || edge >= target.right()*w - 8*g) return null;
        restored.set(0, new MeasureRegion(edge / (float)w, target.right(), target.top(), target.bottom(), target.cadenceQuarterBeats()));
        if (source == null || source.length != labels.length) return null;
        lines = aligned(source,w,h,restored.get(0),lines);
        int digits = EnsembleDupleHeader.end(labels, gray, source, w, h, restored, lines);
        return digits > end ? new Result(List.copyOf(restored), digits, List.copyOf(lines)) : null;
    }

    // A proposed divider can fall immediately after the second bracket stroke.
    // Only a discarded name column can move the left edge into the score.
    // A full-width opening must retain every pixel from its original left edge.
    static int openingEdge(int bracket, int end, float gap, boolean narrow) {
        if (!(gap >= 8 && gap <= 40) || bracket < 4 * gap || end <= bracket
                || end - bracket > 9 * gap) return -1;
        int edge = Math.round(bracket + 2.25f * gap);
        return narrow || edge <= end ? edge : -1;
    }

    private static int strongest(byte[] source, int width, int x, int right, int y, int radius) {
        int best = -1, peak = y;
        for (int row = y-radius; row <= y+radius; row++) {
            int weight = 0;
            for (int i = row*width+x; i < row*width+right; i++) weight += 255 - (source[i]&255);
            if (weight > best) {
                peak = row;
                best = weight;
            }
        }
        return peak;
    }

    static List<PlayingTechniqueDetector.Staff> aligned(byte[] source, int width, int height, MeasureRegion first,
            List<PlayingTechniqueDetector.Staff> lines) {
        int x = Math.round(first.left()*width), right = Math.round(first.right()*width);
        var aligned = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (var line : lines) {
            int r = Math.round(line.gap()*.24f);
            if (!(line.gap() >= 8 && line.gap() <= 40)) return lines;
            if (line.top() < r || line.bottom()+r >= height-.5f) return lines;
            int y = strongest(source,width,x,right,Math.round(line.top()),r);
            int z = strongest(source,width,x,right,Math.round(line.bottom()),r);
            aligned.add(new PlayingTechniqueDetector.Staff(y,z,(z-y)*.25f,line.index(),line.count()));
        }
        return aligned;
    }
    static int bracket(byte[] labels, byte[] gray, int w, int top, int bottom, int start, int end) {
        if (bottom <= top) return -1;
        int height = bottom - top, first = -1, last = -1, strokes = 0, span = 0;
        for (int x = start; x < end; x++) {
            // Reject gaps between the staff lines before scanning an entire column.
            int marks = 0;
            for (int row = top; row < bottom; row += (height + 15) / 16)
                if ((gray[row*w+x]&255) < 155) marks++;
            if (marks < 10) {
                span = 0;
                continue;
            }
            int ink = 0, stems = 0;
            for (int i = top*w+x; i < bottom*w; i += w) {
                if ((gray[i]&255) < 155) ink++;
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST) stems++;
            }
            if (ink * 5 >= height * 4 && stems * 3 >= height) {
                if (++span == 2) {
                    if (first < 0) first = x-1;
                    strokes++;
                }
                last = x;
            } else span = 0;
        }
        if (strokes != 2 || last-first > 50 || first < 32 || last+32 >= w) return -1;
        int staff = 0, clefs = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = first-32; x < first; x++)
                if (labels[w*y+x] == OmrMeasurePostProcessor.STAFF) staff++;
            for (int x = last+1; x <= last+32; x++)
                if (labels[w*y+x] == OmrMeasurePostProcessor.CLEF_OR_KEY) clefs++;
        }
        return staff < height / 6 && clefs > 2*height ? last : -1;
    }

    static OmrScoreInterpreter.Analysis keys(OmrScoreInterpreter.Analysis score, Result opening,
            byte[] gray, int w, int h) {
        if (opening == null || score.keyChanges().size() != 1) return score;
        var key = score.keyChanges().get(0);
        if (key.measureIndex() != 0 || key.fifths() != 2 || !singleSharp(
                gray, w, h, opening.digits(), opening.lines())) return score;
        return new OmrScoreInterpreter.Analysis(score.notes(), List.of(new ScoreKeyChange(0, 1)),
                score.rests(), score.tremoloSource(), score.clockProducerSource(), score.clockContextSource());
    }

    // Verify the two uprights and both crossbars between a clef and an
    // independently registered meter. The empty channels beside the sharp
    // must persist through the possible position of the second accidental.
    static boolean singleSharp(byte[] gray, int w, int h, int end, List<PlayingTechniqueDetector.Staff> lines) {
        if (gray == null || w <= 0 || h <= 0 || gray.length != (long) w*h || lines.size() < 3) return false;
        int prior = -1, treble = 0, center = -1;
        for (var line : lines) {
            float g = line.gap();
            if (!(g >= 8 && g <= 40) || line.top() <= prior) return false;
            int top = Math.round(line.top()), low = Math.round(top - 1.3f*g), high = Math.round(top + 3*g);
            if (low < 0 || high > h || end < 6*g || end > w) return false;
            int found = -1;
            for (int step = 0; step <= 2 && found < 0; step++) {
                int mid = Math.round(top + step*.5f*g);
                int offset = Math.round(.32f*g), half = Math.round(1.22f*g);
                for (int x = Math.round(end - 3.95f*g); x < end - 3.05f*g; x++) {
                    if (vertical(gray,w,x-offset,mid-half,mid+half) < 2.08f*g
                            || vertical(gray,w,x+offset,mid-half,mid+half) < 2.08f*g
                            || !bridge(gray,w,x-offset,x+offset,mid,g,-1)
                            || !bridge(gray,w,x-offset,x+offset,mid,g,1)) continue;
                    if (!clear(gray,w,x,g,low,high,-1) || !clear(gray,w,x,g,low,high,1)) continue;
                    if (step == 0) treble++;
                    found = x;
                    break;
                }
            }
            if (found < 0) return false;
            if (center >= 0 && Math.abs(found-center) > .5f*g) return false;
            if (center < 0) center = found;
            prior = high;
        }
        return treble >= 2;
    }

    private static boolean clear(byte[] gray,int w,int x,float g,int low,int high,int side) {
        int blank = 0;
        for (int dx = Math.round(.82f*g); dx <= 1.3f*g; dx++) {
            int ink = vertical(gray,w,x+side*dx,low,high);
            if (ink > 2.45f*g) return false;
            if (ink < 1.65f*g) blank++;
        }
        return blank >= .2f*g;
    }

    private static boolean bridge(byte[] gray,int w,int a,int b,int mid,float gap,int dir) {
        for (int dy = Math.round(.26f*gap); dy <= .62f*gap; dy++) {
            int hits = 0;
            for (int x = a; x <= b; x++) if ((gray[(mid+dir*dy)*w+x]&255) < 165) hits++;
            if (hits >= .86f*(b-a+1)) return true;
        }
        return false;
    }

    private static int vertical(byte[] gray,int w,int x,int low,int high) {
        int ink = 0;
        for (int y = low; y < high; y++) if ((gray[y*w+x]&255) < 165) ink++;
        return ink;
    }

    // Each accidental has two shafts crossed by two bars. Locate the first
    // sharp optically, then require the next two at their printed intervals.
    static boolean sharpTriplet(byte[] gray, int w, int h, int edge, List<PlayingTechniqueDetector.Staff> lines) {
        if (lines.size() < 4 || gray == null || gray.length != (long)w*h) return false;
        int confirmed = 0;
        for (var line : lines) {
            float gap = line.gap();
            if (!(gap >= 10 && gap <= 28) || edge < 7*gap || edge+gap >= w
                    || line.top() < 5*gap || line.top()+6*gap >= h) return false;
            boolean found = false;
            for (int mid = Math.round(line.top()-2*gap); mid <= line.top()+gap && !found; mid++) {
                int first = sharp(gray,w,edge-3.75f*gap,mid,gap,.6f);
                if (first < 0) continue;
                int second = sharp(gray,w,first+1.2f*gap,Math.round(mid+1.5f*gap),gap,.25f);
                if (second < 0) continue;
                int third = sharp(gray,w,second+1.2f*gap,Math.round(mid-.5f*gap),gap,.25f);
                if (third > 0 && Math.abs(third-edge+1.3f*gap) < .45f*gap) found = true;
            }
            if (found) confirmed++;
        }
        return confirmed >= 3 && confirmed*4 >= lines.size()*3;
    }

    private static int sharp(byte[] gray,int w,float center,int mid,float gap,float tolerance) {
        int half = Math.round(1.15f*gap);
        for (int x = Math.round(center-tolerance*gap); x <= center+tolerance*gap; x++) {
            for (int d = Math.round(.22f*gap); d <= .34f*gap; d++) {
                if (vertical(gray,w,x-d,mid-half,mid+half) >= 2*gap
                        && vertical(gray,w,x+d,mid-half,mid+half) >= 2*gap
                        && bridge(gray,w,x-d,x+d,mid,gap,-1)
                        && bridge(gray,w,x-d,x+d,mid,gap,1)) return x;
            }
        }
        return -1;
    }
}
