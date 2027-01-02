// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class PackedHeadRecovery {
    private PackedHeadRecovery() {}

    /** A small courtesy sharp still needs semantic shape and independently verified raw strokes. */
    static int[] verifiedSmallCourtesySharp(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            int top,
            int bottom,
            float gap) {
        if (left < 0
                || right >= width
                || top < 0
                || bottom >= height
                || left >= right
                || top >= bottom) return null;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] crop = new byte[w * h];
        for (int y = 0; y < h; y++)
            System.arraycopy(labels, (top + y) * width + left, crop, y * w, w);
        var glyphs = ComponentExtraction.findComponents(crop, w, h, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (glyphs.size() != 1) return null;
        var c = glyphs.get(0);
        if (c.minX() == 0 || c.maxX() == w - 1 || c.minY() == 0 || c.maxY() == h - 1) return null;
        var glyph =
                new Component(
                        c.area(),
                        c.minX() + left,
                        c.maxX() + left,
                        c.minY() + top,
                        c.maxY() + top,
                        c.centerX() + left,
                        c.centerY() + top);
        var candidate = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (!AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)) return null;
        float raw = Float.NaN;
        for (float margin : new float[] {.15f, .3f, .45f, .6f}) {
            raw = AccidentalPitchCenters.printedSignatureSharpInCrop(gray, width, height, candidate, gap, true, margin);
            if (Float.isFinite(raw)) break;
        }
        if (!Float.isFinite(raw)) return null;
        return new int[] {glyph.minX(), glyph.maxX(), glyph.minY(), glyph.maxY()};
    }

    static boolean printedFilledComponent(
            byte[] gray,
            int width,
            int height,
            int count,
            int left,
            int top,
            int right,
            int bottom,
            float cx,
            float cy,
            float gap) {
        if (gray == null
                || gray.length != (long) width * height
                || width < 1
                || height < 1
                || count < 1
                || gap < 6
                || gap > 64
                || left < 0
                || top < 0
                || right >= width
                || bottom >= height
                || left > right
                || top > bottom
                || !Float.isFinite(cx + cy + gap)) return false;
        var head = new Component(count, left, right, top, bottom, cx, cy);
        return FilledHeadContours.printedFilledOval(gray, width, head, gap) && !HollowChordRecovery.enclosedHollowInk(gray, width, head);
    }

    // The ledger strokes above and below a filled note can absorb most of its
    // mask. Both printed planes must show a narrower, solid body between them.
    static boolean packedSpace(byte[] ink, int w, int h, int x, int y, float gap) {
        int side = Math.round(.77f*gap), body = Math.round(.42f*gap);
        if (x < side+1 || x+side+1>=w || y<gap || y+gap>=h) return false;
        int depth = Math.round(.23f*gap);
        int dark = 0, white = 0;
        for (int j=y-depth; j<=y+depth; j++) {
            for (int i=x-body; i<=x+body; i++) if ((ink[j*w+i]&255)<150) dark++;
            if ((ink[j*w+x+side]&255)>165) white++;
        }
        if (dark < (2*depth+1)*(2*body+1)*.87f || white < depth) return false;
        for (int sign : new int[]{-1,1}) {
            boolean line = false;
            for (int j=Math.round(gap*.35f); j<=gap*.68f; j++) {
                int row=(y+j*sign)*w+x;
                int span=0;
                for (int i=-side; i<=side; i++) if ((ink[row+i]&255)<160) span++;
                if (span >= 2*side-1) line = true;
            }
            if (!line) return false;
        }
        return true;
    }

    static void recoverPackedSpaces(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            List<Staff> staffs, List<Component> heads, List<Component> filled) {
        if (!RasterEvidence.sameRaster(gray,raw) || !RasterEvidence.sameRaster(gray,labels) || gray.length != (long)w*h || heads.size()<12) return;
        int count=heads.size();
        for (int i=0; i<count; i++) {
            var anchor=heads.get(i);
            var staff=StaffHeadAssignment.nearestHeadStaff(staffs,anchor.centerY());
            if (staff==null || staff.count!=2) continue;
            float g=staff.gap;
            if (g<9 || g>28 || anchor.centerY()>staff.top-.2f*g || anchor.centerY()<staff.top-7*g
                    || anchor.maxX()-anchor.minX()<.7f*g || anchor.maxY()-anchor.minY()>1.6f*g) continue;
            int x=Math.round(anchor.centerX());
            for (int pitch=5; pitch<=19; pitch+=2) {
                int nominal=Math.round(staff.bottom-pitch*.5f*g);
                if (Math.abs(anchor.centerY()-nominal)<1.1f*g || Math.abs(anchor.centerY()-nominal)>2.65f*g) continue;
                boolean occupied=false, bounded=anchor.centerY()<nominal;
                for (var peer : heads) {
                    if (Math.abs(peer.centerX()-x)>=.85f*g) continue;
                    if (Math.abs(peer.centerY()-nominal)<.77f*g) {
                        occupied=true;
                        break;
                    }
                    if (peer.centerY()<nominal && nominal-peer.centerY()<3*g) bounded=true;
                }
                // An unbounded mark above the chord can be the end of a beam.
                if (occupied || !bounded) continue;
                for(int dy=0;dy<=.7f*g;dy++) {
                    int y=nominal+(dy%2==0 ? dy/2 : -(dy+1)/2);
                    if (!packedSpace(gray,w,h,x,y,g) || !packedSpace(raw,w,h,x,y,g)) continue;
                    int symbols=0;
                    for(int row=y-Math.round(.25f*g);row<=y+.25f*g;row++)
                        for(int col=x-Math.round(.35f*g);col<=x+.35f*g;col++)
                            if (labels[row*w+col]==OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (symbols<.11f*g*g || heads.stream().anyMatch(other -> Math.abs(other.centerX()-x)<.85f*g
                            && Math.abs(other.centerY()-y)<.75f*g)) continue;
                    int rx=Math.round(g*.53f), ry=Math.round(g*.42f);
                    var extra=new Component(Math.round(.78f*g*g),x-rx,x+rx,y-ry,y+ry,x,y);
                    heads.add(extra);
                    filled.add(extra);
                    break;
                }
            }
        }
    }

    // A tiny note mask in the slit between beams has no independent body.
    // Require two long, solid semantic rails bracketing the same fragment.
    static boolean pairedRailFragment(byte[] labels, byte[] gray, int w, int h,
            int x, int y, float gap) {
        if (gray == null || labels == null || gray.length != (long) w*h || labels.length != gray.length
                || !(gap >= 8 && gap <= 36) || x < 2*gap || x+2*gap >= w || y<gap || y+gap>=h) return false;
        int reach = Math.round(1.35f*gap);
        for (int sign : new int[]{-1,1}) {
            int rails=0;
            for (int k=Math.round(.26f*gap); k<=.65f*gap; k++) {
                int row=(y+k*sign)*w+x;
                int symbols=0;
                for (int i=-reach; i<=reach; i++)
                    if (labels[row+i] == OmrMeasurePostProcessor.SYMBOL && (gray[row+i]&255)<155)
                        symbols++;
                if (symbols>=.86f*(2*reach+1)) rails++;
            }
            if (rails<.15f*gap) return false;
        }
        return true;
    }
}
