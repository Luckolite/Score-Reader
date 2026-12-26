// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.ArrayList;

/** Staggered shafts joined by two slanting bars, not an extra beamed attack. */
final class ScriptNatural {
    static boolean printed(byte[] ink, int w, int h, float cx, float cy, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 10 && g <= 32
                && cx > 2*g && cx + 2*g < w && cy > 4*g && cy + 2*g < h)) return false;
        int x = Math.round(cx), y = Math.round(cy);
        int left = shaft(ink, w, x, y, g, -.55f, -.12f, -2.25f, -1.14f);
        int right = shaft(ink, w, x, y, g, .14f, .62f, -.32f, .82f);
        if (left < 0 || right - left < .46f * g || right - left > 1.02f * g) return false;
        int n = 0;
        for (int row = y - Math.round(.83f*g); row < y - .36f*g; row++)
            if ((ink[row*w + (left+right)/2] & 255) > 165) n++;
        return n > .12f*g && bar(ink,w,left,right,y,g) && bar(ink,w,left,right,y-Math.round(1.1f*g),g);
    }

    private static int shaft(byte[] ink, int w, int x, int y, float g, float a, float b, float c, float d) {
        int start = y + Math.round(c*g), end = y + Math.round(d*g);
        int best = -1, max = 0;
        for (int col = x + Math.round(a*g); col <= x + Math.round(b*g); col++) {
            int n = 0;
            for (int row = start; row <= end; row++) {
                int i = row*w + col;
                if ((ink[i]&255) < 185 || (ink[i+1]&255) < 185) n++;
            }
            if (n > max) { max = n; best = col; }
        }
        return max >= .86f * (end - start + 1) ? best : -1;
    }

    private static boolean bar(byte[] ink, int w, int left, int right, int y, float g) {
        int solid = 0;
        for (int row = y-Math.round(.36f*g); row <= y+.25f*g; row++) {
            int count = 0;
            for (int x = left; x <= right; x++)
                if ((ink[(row-Math.round(.55f*(x-left)))*w+x]&255)<185) count++;
            if (count >= .78f * (right-left+1)) solid++;
        }
        return solid >= .13f*g;
    }

    // In a long handwritten natural the left shaft may end above the lower bar.
    // Check both separated crossbars, the hollow center and the staggered tails.
    static boolean longNatural(byte[] ink, int w, int h, float x, float y, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 36
                && x > 3 * gap && x + gap < w && y > 2.2f * gap && y + 2.2f * gap < h)) return false;
        for (int cx = Math.round(x - 1.8f * gap); cx <= x - 1.06f * gap; cx++) {
            int cy = Math.round(y);
            int left = shaft(ink, w, cx, cy, gap, -.43f, -.16f, -1.45f, -.82f);
            int right = shaft(ink, w, cx, cy, gap, .05f, .34f, 1.03f, 1.79f);
            if (left < 0 || right < 0 || right - left < .18f * gap || right - left > .64f * gap) continue;
            int open = 0, stroke = 0;
            for (int j = cy - Math.round(.19f * gap); j <= cy + .36f * gap; j++) {
                int i = j * w + cx;
                if ((ink[i] & 255) > 175) open++;
                for (int k = right; k <= right + .3f * gap; k++) {
                    if ((ink[j * w + k] & 255) < 170) { stroke++; break; }
                }
            }
            if (open < .36f * gap || stroke < .43f * gap) continue;
            int l = cx - Math.round(.3f * gap), r = cx + Math.round(.3f * gap);
            if (bar(ink, w, l, r, cy - Math.round(.32f * gap), gap)
                    && bar(ink, w, l, r, cy + Math.round(.94f * gap), gap)) return true;
        }
        return false;
    }

    // The first pass can mistake the loop for a flat or discard the sign
    // entirely. Keep all existing owners and clocks when changing the mark.
    static ScorePageInterpretation ensemble(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        if (rows == null || rows.size() < 3 || raw == null || gray == null || raw == gray
                || raw.length != (long) w*h || gray.length != raw.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (var row : rows) {
            float gap = row.gap();
            if (row.count() < 3 || !(gap >= 9 && gap <= 26)) continue;
            var source = new LoopedDownFlags.Ink(raw,w,h,gap);
            var prepared = new LoopedDownFlags.Ink(gray,w,h,gap);
            ScoreNoteEvent previous = null;
            for (int i=0; i<notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffCount() != row.count() || n.staffIndex() != row.index()) continue;
                // Columns are commonly ordered by measure and x, interleaving the staves.
                // Skip crowded pairs cheaply, then verify the full lane for each match.
                var before = previous;
                previous = n;
                if (n.staffStep()<0 || n.staffStep()>8 || n.tiedFromPrevious() || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                        || n.measureIndex()<0 || n.measureIndex()>=score.measures().size()) continue;
                int y = Math.round(n.pageY()*h);
                if (Math.abs(y-row.top()-(8-n.staffStep())*.5f*gap)>.62f*gap) continue;
                var measure = score.measures().get(n.measureIndex());
                float width = (measure.right()-measure.left())*w;
                int x = Math.round(measure.left()*w+n.positionInMeasure()*width);
                if (x < measure.left()*w+2.4f*gap || !source.dark(x,y,150)) continue;
                float prior = before == null ? Float.POSITIVE_INFINITY : clearance(before,n,width,gap);
                if (prior<2.12f*gap || prior<2.45f*gap && !supported(source,x-source.dx(1.16),y,-1)) continue;
                if (!possibleSign(source,x,y) || source.mass(x,y)<48 || prepared.mass(x,y)<55) continue;
                float room = prior;
                for (var other : notes) {
                    room = Math.min(room,clearance(other,n,width,gap));
                    if (room < 2.12f*gap) break;
                }
                if (room<2.12f*gap || prior>=2.45f*gap && room<2.45f*gap
                        && !supported(source,x-source.dx(1.16),y,-1)) continue;
                // Keep the accidental center clear of the previous head and barline.
                float reach = Math.min(room-1.04f*gap, x-measure.left()*w-.58f*gap);
                boolean natural = staggered(source,prepared,x,y,reach);
                boolean sharp = sharp(source,prepared,x,y);
                if (natural == sharp || sharp && (room<2.45f*gap || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY))
                    continue;
                if (edited == null) edited = new ArrayList<>(notes);
                edited.set(i,n.withWrittenAccidental(sharp ? ScoreNoteEvent.ACCIDENTAL_SHARP
                        : ScoreNoteEvent.ACCIDENTAL_NATURAL));
            }
        }
        if (edited == null) return score;
        return new ScorePageInterpretation(score.measures(), edited, score.firstMeasureNumber(),
                score.keyChanges(), score.tempoChanges(), score.meterChanges(), score.rests(), score.techniqueChanges(),
                score.dynamicChanges(), score.playbackDirections(), score.expressiveEvents(), score.slurSource(),
                score.openingPickup(), score.tremoloSource(), score.multiRestGroups(), score.beamSource(),
                score.clockContextSource());
    }

    private static float clearance(ScoreNoteEvent n, ScoreNoteEvent owner, float width, float gap) {
        if (n == owner || n.measureIndex() != owner.measureIndex() || n.staffIndex() != owner.staffIndex())
            return Float.POSITIVE_INFINITY;
        float d = (owner.positionInMeasure()-n.positionInMeasure())*width;
        return d > -.7f*gap ? d : Float.POSITIVE_INFINITY;
    }

    private static boolean possibleSign(LoopedDownFlags.Ink raw,int x,int y) {
        // An adjacent head may fill the middle. Check for a shaft on
        // both sides of the staff position before searching for an eye.
        for (int sign=-1;sign<=1;sign+=2) {
            int shaft=0;
            for (int d=0;d<6;d++) {
                int v=y+sign*raw.dx(.94+.13*d);
                if (raw.band(v,x-raw.dx(2.58),x-raw.dx(.64),183)>0) shaft++;
            }
            if (shaft<3) return false;
        }
        int hits=0,split=0;
        for (int d=-4;d<=4;d++) {
            int v=y+raw.dx(d*.12);
            int ink=raw.band(v,x-raw.dx(2.48),x-raw.dx(.74),177);
            if (ink>0) hits++;
            if (ink>=raw.dx(.3)) split++;
        }
        return hits>=7 && split>=4;
    }

    // Staggered stems of a handwritten natural can lean away from
    // the eye. Both tails must end on opposite sides of the opening.
    static boolean staggered(LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,int x,int y) {
        return naturalAtScale(raw,gray,x,y,raw.dx(2.12),raw,raw.dx(.28));
    }

    // A smaller eye can be part of a full-height sign. Keep the search
    // window and tail length in staff units even when the center shrinks.
    static boolean staggered(LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,int x,int y,float free) {
        float gap=raw.gap();
        int reach=Math.min(raw.dx(2.28),Math.round(free));
        if (naturalAtScale(raw,gray,x,y,reach,raw,raw.dx(.36))) return true;
        var small=new LoopedDownFlags.Ink(raw.gray(),raw.w(),raw.h(),gap*.875f);
        var smallGray=new LoopedDownFlags.Ink(gray.gray(),gray.w(),gray.h(),gap*.875f);
        return naturalAtScale(small,smallGray,x,y,reach,raw,raw.dx(.36));
    }

    private static boolean naturalAtScale(LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,
            int x,int y,int reach,LoopedDownFlags.Ink source,int r) {
        for (int cx=x-reach;cx<=x-raw.dx(.94);cx++) {
            for (int cy=y-r;cy<=y+r;cy++) {
                if (!eye(raw,cx,cy) || !eye(gray,cx,cy)) continue;
                if (!rails(raw,cx,cy,-1) && !rails(raw,cx,cy,1)
                        && tail(raw,cx,cy,-1) && tail(raw,cx,cy,1)
                        && tail(gray,cx,cy,-1) && tail(gray,cx,cy,1)
                        && supported(source,cx,y,1) && supported(source,cx,y,-1)) return true;
            }
        }
        return false;
    }

    // Measure from the note center. Sliding a compact eye toward a short
    // stem must not turn that stem into a full accidental tail.
    private static boolean supported(LoopedDownFlags.Ink source,int x,int y,int sign) {
        int hits=0,limit=source.dx(1.65),half=source.dx(.55),need=source.dx(.18);
        for (int i=source.dx(1.15);i<=limit;i++) {
            int row=y+sign*i;
            for (int u=x-half;u<=x+half;u++) {
                if (!source.dark(u,row,183)) continue;
                if (++hits>=need) return true;
                break;
            }
        }
        return false;
    }

    private static boolean eye(LoopedDownFlags.Ink ink,int x,int y) {
        int a=ink.dx(.44),b=ink.dx(.26),middle=0;
        for (int v=y-b;v<=y+b;v++)
            if (!ink.dark(x,v,136) && ink.band(v,x-a,x-1,180)>0 && ink.band(v,x+1,x+a,180)>0) middle++;
        if (middle<ink.dx(.18)) return false;
        for (int sign=-1;sign<=1;sign+=2) {
            int bars=0;
            for (int j=ink.dx(.25);j<=ink.dx(.64);j++) {
                int row=y+sign*j;
                // Long horizontal ink crossing both margins is a staff line.
                if (ink.band(row,x-b,x+b,175)>.36*ink.gap()
                        && (ink.band(row,x-ink.dx(.94),x-a,175)<ink.dx(.34)
                        || ink.band(row,x+a,x+ink.dx(.87),175)<ink.dx(.31))) bars++;
            }
            if (bars<ink.dx(.11)) return false;
        }
        return true;
    }

    private static boolean tail(LoopedDownFlags.Ink ink,int x,int y,int sign) {
        // A single continuous stem through the eye is insufficient.
        int n=0,far=0,offset=0;
        for (int v=ink.dx(.75);v<=ink.dx(1.68);v++) {
            int j=y+sign*v;
            int lo=x-ink.dx(.56),hi=x+ink.dx(.56);
            int arm=sign<0?ink.band(j,lo,x+1,183):ink.band(j,x-1,hi,183);
            int blank=sign<0?ink.band(j,x+ink.dx(.19),hi,151):ink.band(j,lo,x-ink.dx(.19),151);
            if (arm>0 && blank==0 && arm<=ink.dx(.39)) {
                n++;
                if (v>=ink.dx(1.27)) far++;
                int outside=sign<0?ink.band(j,lo,x-ink.dx(.09),183):ink.band(j,x+ink.dx(.09),hi,183);
                if (outside>0) offset++;
            }
        }
        return offset>=ink.dx(.18) && n>=ink.dx(.35) && far>=Math.max(2,ink.dx(.11));
    }

    // A sharp has two distinct rails above and below the staff step.
    // Require a gap between the crossbars before accepting a dense mark.
    static boolean sharp(LoopedDownFlags.Ink raw, LoopedDownFlags.Ink gray, int x, int y) {
        for (int cx=x-raw.dx(2.04);cx<=x-raw.dx(.81);cx++) {
            if (!rails(raw,cx,y,-1) || !rails(raw,cx,y,1)) continue;
            if (!rails(gray,cx,y,-1) || !rails(gray,cx,y,1)) continue;
            for (int cy=y-raw.dx(.16);cy<=y+raw.dx(.16);cy++)
                if (bars(raw,cx,cy) && bars(gray,cx,cy) && hollow(raw,cx,cy)) return true;
        }
        return false;
    }

    private static boolean rails(LoopedDownFlags.Ink z,int x,int y,int sign) {
        int separate=0;
        for (int v=z.dx(.74);v<=z.dx(1.64);v++) {
            int j=y+sign*v;
            int a=x-z.dx(.52),b=x+z.dx(.52);
            for (int center=x-z.dx(.14);center<=x+z.dx(.14);center++) {
                if (z.dark(center,j,145)) continue;
                int left=z.band(j,a,center-1,180),right=z.band(j,center+1,b,180);
                if (left>0 && right>0 && left<=z.dx(.28) && right<=z.dx(.28)) {
                    separate++;
                    break;
                }
            }
        }
        return separate>=z.dx(.52);
    }

    private static boolean bars(LoopedDownFlags.Ink z, int x, int y) {
        int first=0,second=0;
        for (int k=z.dx(.14);k<=z.dx(.56);k++) {
            if (z.band(y-k,x-z.dx(.34),x+z.dx(.34),141)>=z.dx(.52)) first++;
            if (z.band(y+k,x-z.dx(.34),x+z.dx(.34),141)>=z.dx(.52)) second++;
        }
        return first>=z.dx(.16) && second>=z.dx(.16);
    }

    private static boolean hollow(LoopedDownFlags.Ink z,int x,int y) {
        for (int u=x-z.dx(.19);u<=x+z.dx(.19);u++) {
            int up=0,down=0,light=0;
            for (int d=z.dx(.15);d<=z.dx(.54);d++) {
                if (stroke(z,u,y-d)) up++;
                if (stroke(z,u,y+d)) down++;
            }
            if (up<z.dx(.15) || down<z.dx(.15)) continue;
            for (int v=y-z.dx(.13);v<=y+z.dx(.13);v++)
                if (!z.dark(u,v,105) && z.band(v,u-z.dx(.4),u-1,149)>0
                        && z.band(v,u+1,u+z.dx(.4),149)>0) light++;
            if (light>=z.dx(.12)) return true;
        }
        return false;
    }

    private static boolean stroke(LoopedDownFlags.Ink z,int x,int y) {
        return z.dark(x,y,111) && (z.band(y,x-z.dx(.93),x-z.dx(.57),167)<z.dx(.28)
                || z.band(y,x+z.dx(.57),x+z.dx(.93),167)<z.dx(.28));
    }
}
