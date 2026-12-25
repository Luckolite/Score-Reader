// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover a full downward shaft and its independently written upper ledger chain. */
final class LongLedgerStrip {
    private LongLedgerStrip() {}

    record Stem(int left, int right, int top, int bottom) {}
    record Head(int shaft, int centerX, int centerY, int step, int topRule, int area, List<Band> rails) {}
    record Band(int first, int last) {
        float center() { return (first + last) * .5f; }
    }
    private record Origin(int x, int y) {}

    static List<Head> find(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float staffTop, float gap, List<Stem> stems) {
        if (labels == null || gray == null || raw == null || labels.length != (long) w * h
                || gray.length != labels.length || raw.length != labels.length || gap < 10 || gap > 28
                || w < 3L * h || staffTop < 3 * gap || staffTop + 4 * gap >= h || stems.size() > 512)
            return List.of();
        var found = new ArrayList<Head>();
        for (Stem stem : stems) {
            if (stem.bottom - stem.top < 3 * gap || stem.right - stem.left > .9f * gap
                    || stem.top > staffTop + .15f * gap || stem.bottom < staffTop + 1.5f * gap)
                continue;
            int top = localTop(labels, gray, raw, w, h, stem, staffTop, gap);
            if (top < 0) continue;
            Head a = read(gray, w, h, stem, top, gap, 165);
            if (a == null) continue;
            boolean corroborated = false;
            for (int cutoff : new int[]{190, 180, 195}) {
                Head b = read(raw, w, h, stem, top, gap, cutoff);
                if (b != null && a.step == b.step && Math.abs(a.centerY - b.centerY) <= .25f*gap
                        && Math.abs(a.shaft - b.shaft) <= .3f*gap) { corroborated=true;break; }
            }
            if (!corroborated) continue;
            if (found.stream().noneMatch(other -> Math.abs(other.shaft - a.shaft) < .65f * gap))
                found.add(a);
        }
        // A series of independent deep shafts proves the unusual stretched ledger spacing.
        if (found.stream().filter(head -> head.step >= 13).count() < 3) return List.of();
        return List.copyOf(found);
    }

    private static int localTop(byte[] labels, byte[] gray, byte[] raw, int w, int h, Stem stem, float top, float gap) {
        int x = (stem.left + stem.right) / 2;
        int left = Math.max(0, x - Math.round(2 * gap)), right = Math.min(w, x + Math.round(2 * gap) + 1);
        int best = -1, score = 0;
        int[] lineMass = new int[h], rawMass = new int[h];
        int lo = Math.max(0, Math.round(top - gap));
        int hi = Math.min(h - 1, Math.round(top + 5 * gap));
        for (int y = lo; y <= hi; y++)
            for (int u = left; u < right; u++) {
                int index=y*w+u;
                if (labels[index] == OmrMeasurePostProcessor.STAFF || (gray[index]&255)<190) lineMass[y]++;
                if ((raw[index]&255)<205) rawMass[y]++;
            }
        for (int candidate = Math.max(0, Math.round(top - .8f * gap));
                candidate <= Math.min(h - 1, Math.round(top + .65f * gap)); candidate++) {
            int sum = 0, centered = 0, complete = 0;
            for (int i = 0; i < 5; i++) {
                int y = Math.round(candidate + i * gap), support = 0, sourceSupport=0;
                for (int v = Math.max(0, y - 2); v <= Math.min(h - 1, y + 2); v++) {
                    support = Math.max(support, lineMass[v]);
                    sourceSupport = Math.max(sourceSupport, rawMass[v]);
                }
                if (support >= .38f * (right - left) && sourceSupport >= .38f*(right-left)) complete++;
                sum += support;
                if(y>=0 && y<h)centered+=lineMass[y];
            }
            int quality=8*sum+centered;
            if (complete == 5 && quality > score) { best = candidate; score = quality; }
        }
        return best;
    }

    private static Origin origin(byte[] ink, int w, int h, Stem stem, int top, float gap, int cutoff) {
        int r = Math.max(1, Math.round(.08f * gap)), tolerance = Math.max(1, Math.round(.13f * gap));
        int bottom = Math.min(h - 1, Math.round(top + 1.35f * gap));
        int center = (stem.left + stem.right) / 2;
        Origin best = null;
        for (int x = Math.max(r, Math.round(stem.left - .30f * gap));
                x <= Math.min(w - 1 - r, Math.round(stem.right + .30f * gap)); x++) {
            int start = -1, misses = 0, last = -1;
            for (int y = 0; y <= bottom; y++) {
                boolean dark = false;
                for (int u = x - r; u <= x + r; u++) if ((ink[y * w + u] & 255) < cutoff) {
                    dark = true;
                    break;
                }
                if (dark) {
                    if (start < 0) start = y;
                    last = y;
                    misses = 0;
                } else if (++misses > tolerance) start = -1;
            }
            if (start < 0 || last < bottom - 1 || last - start < 2.5f * gap) continue;
            if (best == null || start < best.y || start == best.y
                    && Math.abs(x - center) < Math.abs(best.x - center)) best = new Origin(x, start);
        }
        return best;
    }

    private static Head read(byte[] ink, int w, int h, Stem stem, int top, float gap, int cutoff) {
        Origin origin = origin(ink, w, h, stem, top, gap, cutoff);
        if (origin == null || origin.y < .25f * gap || origin.y > top - 1.15f * gap
                || origin.x < 1.2f * gap || origin.x + 1.2f * gap >= w) return null;
        int x = origin.x, y = Math.round(origin.y + .42f * gap);
        int left = x - Math.round(1.15f * gap), right = x + Math.round(1.15f * gap);
        int coreLeft = x - Math.round(.45f * gap), coreRight = x + Math.round(.75f * gap);
        int coreTop = Math.max(0, y - Math.round(.4f * gap)), coreBottom = Math.min(h - 1, y + Math.round(.4f * gap));
        int solid = 0;
        for (int v = coreTop; v <= coreBottom; v++)
            for (int u = coreLeft; u <= coreRight; u++) if ((ink[v*w+u] & 255) < cutoff) solid++;
        if (solid < .56f * (coreRight-coreLeft+1) * (coreBottom-coreTop+1)) return null;
        var rails = new ArrayList<Band>();
        int start = -1, last = Math.round(top - .18f * gap);
        for (int v = Math.max(0, origin.y - Math.round(.35f * gap)); v < last; v++) {
            int a = 0, b = 0;
            for (int u = left; u < x; u++) if ((ink[v*w+u] & 255) < cutoff) a++;
            for (int u = x+1; u <= right; u++) if ((ink[v*w+u] & 255) < cutoff) b++;
            boolean rail = a > .26f * gap && b > .26f * gap && a+b > 1.03f * gap;
            if (rail && start < 0) start = v;
            if (!rail && start >= 0) {
                if (v-start >= .17f*gap) rails.add(new Band(start,v-1));
                start = -1;
            }
        }
        if (start >= 0 && last-start >= .17f * gap) rails.add(new Band(start,last-1));
        var resolved = new ArrayList<Band>();
        for (Band band : rails) {
            if (band.last-band.first+1 <= .8f*gap) resolved.add(band);
            else {
                var split=separatePressureBands(ink,w,x,band,gap);
                if(split.isEmpty())return null;
                resolved.addAll(split);
            }
        }
        rails=resolved;
        boolean onRail = false;
        if (!rails.isEmpty() && rails.get(0).first-y < .50f*gap && rails.get(0).last >= origin.y) {
            Band first = rails.get(0); int reach = 0;
            for (int v = first.first; v <= first.last; v++) {
                int n = 0;
                for (int u = left; u <= right; u++) if ((ink[v*w+u] & 255) < cutoff) n++;
                reach = Math.max(reach,n);
            }
            if (reach > 1.42f*gap) onRail = true;
            else rails.remove(0);
        }
        if (rails.isEmpty() || top-rails.get(rails.size()-1).last > .95f*gap) return null;
        for (int i = 0; i < rails.size(); i++) {
            Band band = rails.get(i);
            if (band.last-band.first+1 > .8f * gap) return null;
            if (i>0) {
                float spacing = band.center()-rails.get(i-1).center();
                if (spacing < .48f * gap || spacing > 1.5f * gap) return null;
            }
        }
        int step = 8+2*rails.size()+(onRail?0:1);
        if (step > 21) return null;
        return new Head(x, x + Math.round(.12f*gap), y, step, top, solid, List.copyOf(rails));
    }

    /** Closely spaced manuscript ledger strokes may touch at faint pen-pressure valleys. */
    private static List<Band> separatePressureBands(byte[] ink,int w,int shaft,Band band,float gap) {
        int length=band.last-band.first+1;
        if(length<gap || length>4.5f*gap)return List.of();
        int radius=Math.round(1.15f*gap),shaftRadius=Math.round(.2f*gap);
        int[] pressure=new int[length];
        for(int i=0;i<length;i++) {
            int offset=(band.first+i)*w+shaft;
            for(int x=-radius;x<=radius;x++)
                if(Math.abs(x)>shaftRadius)pressure[i]+=255-(ink[offset+x]&255);
        }
        int margin=Math.max(3,Math.round(.35f*gap)), neighborhood=Math.max(1,Math.round(.13f*gap));
        int reach=Math.max(margin,Math.round(.8f*gap)), minimumSeparation=Math.round(.43f*gap);
        var valleys=new ArrayList<Integer>();
        for(int y=margin;y<length-margin;y++) {
            boolean minimum=true;
            for(int j=Math.max(0,y-neighborhood);j<=Math.min(length-1,y+neighborhood);j++)
                if(pressure[j]<pressure[y]) { minimum=false;break; }
            if(!minimum)continue;
            int before=0,after=0;
            for(int j=Math.max(0,y-reach);j<=y-neighborhood;j++)before=Math.max(before,pressure[j]);
            for(int j=y+neighborhood;j<=Math.min(length-1,y+reach);j++)after=Math.max(after,pressure[j]);
            int peak=Math.min(before,after);
            if(peak<=0 || pressure[y]>.80*peak || peak-pressure[y]<(2*radius-2*shaftRadius)*10)continue;
            if(!valleys.isEmpty() && y-valleys.get(valleys.size()-1)<minimumSeparation) {
                if(pressure[y]<pressure[valleys.get(valleys.size()-1)])valleys.set(valleys.size()-1,y);
            } else valleys.add(y);
        }
        if(valleys.isEmpty())return List.of();
        var result=new ArrayList<Band>();int start=0;
        for(int valley:valleys) {
            int low=valley,high=valley,shoulder=Math.max(1,Math.round(.24f*gap));
            while(low>start && valley-low<shoulder && pressure[low-1]<=pressure[valley]*1.10)low--;
            while(high+1<length && high-valley<shoulder && pressure[high+1]<=pressure[valley]*1.10)high++;
            if(low-start<.17f*gap || low-start>.8f*gap)return List.of();
            result.add(new Band(band.first+start,band.first+low-1));start=high+1;
        }
        if(length-start<.17f*gap || length-start>.8f*gap)return List.of();
        result.add(new Band(band.first+start,band.last));
        return result;
    }

    static boolean railAlias(byte[] ink,int w,int h, Head proof,float candidateX,float candidateY,float gap,int threshold) {
        if (Math.abs(candidateX-proof.shaft)>.65f*gap || candidateY<=proof.centerY+.65f*gap) return false;
        for (int i=0;i<proof.rails.size();i++) {
            Band rail=proof.rails.get(i);
            if (candidateY<rail.first-.20f*gap || candidateY>rail.last+.20f*gap) continue;
            int previous=i==0?proof.centerY+Math.round(.45f*gap):proof.rails.get(i-1).last;
            int next=i+1==proof.rails.size()?proof.topRule:proof.rails.get(i+1).first;
            int left=Math.round(candidateX-.52f*gap),right=Math.round(candidateX+.52f*gap);
            if(left<0||right>=w||previous<0||next>=h)return false;
            int before=Math.max(previous+1,rail.first-Math.max(2,Math.round(.25f*gap)));
            int after=Math.min(next-1,rail.last+Math.max(2,Math.round(.25f*gap)));
            if (before>=rail.first || after<=rail.last) return false;
            int bulge=0;
            for (int v=before;v<=after;v++) {
                if(v>=rail.first && v<=rail.last)continue;
                int dark=0;
                for(int u=left;u<=right;u++)if((ink[v*w+u]&255)<threshold)dark++;
                if(dark>.52f*gap)bulge++;
            }
            return bulge<=1;
        }
        return false;
    }

    /** A tiny semantic island inside an already verified continuous ledger stroke. */
    static boolean railFragment(byte[] gray, byte[] raw, int w, Head proof, int left, int right,
            int top, int bottom, int area, float x, float y, float gap) {
        if (area>.55f*gap*gap || right-left+1>.9f*gap || bottom-top+1>.91f*gap
                || Math.abs(x-proof.shaft)>.65f*gap || y<proof.centerY+.7f*gap)return false;
        for(int i=0;i<proof.rails.size();i++) {
            Band band=proof.rails.get(i);
            boolean edge=i==proof.rails.size()-1 && i>=2 && proof.topRule-band.last<.36f*gap
                    && bottom>=proof.topRule-.2f*gap && bottom<=proof.topRule+.12f*gap
                    && matchingLedgerReach(gray,w,proof,i,gap,165) && matchingLedgerReach(raw,w,proof,i,gap,190);
            if (!edge && area>.42f*gap*gap)continue;
            if (y<band.first-.2f*gap || y>band.last+.2f*gap || top<band.first-.27f*gap
                    || !edge && bottom>band.last+.27f*gap)continue;
            int radius=Math.round(1.1f*gap),center=proof.shaft;
            for(int v=band.first;v<=band.last;v++) {
                int ca=0,cb=0,ra=0,rb=0;
                for(int u=1;u<=radius;u++) {
                    if((gray[v*w+center-u]&255)<165)ca++;
                    if((gray[v*w+center+u]&255)<165)cb++;
                    if((raw[v*w+center-u]&255)<190)ra++;
                    if((raw[v*w+center+u]&255)<190)rb++;
                }
                if(Math.min(Math.min(ca,cb),Math.min(ra,rb))>.25f*gap
                        && ca+cb>1.05f*gap && ra+rb>1.05f*gap)return true;
            }
        }
        return false;
    }

    private static boolean matchingLedgerReach(byte[] ink,int w,Head proof,int index,float gap,int threshold) {
        Band last=proof.rails.get(index);
        int lastReach=reach(ink,w,proof.shaft,last,gap,threshold), previous=0;
        for(int i=index-2;i<index;i++)previous=Math.max(previous,reach(ink,w,proof.shaft,proof.rails.get(i),gap,threshold));
        return lastReach>=.8f*previous && lastReach<=previous+.15f*gap;
    }

    private static int reach(byte[] ink,int w,int shaft,Band band,float gap,int threshold) {
        int radius=Math.round(1.1f*gap),peak=0;
        for(int v=band.first;v<=band.last;v++) {
            int count=0;
            for(int x=shaft-radius;x<=shaft+radius;x++)if((ink[v*w+x]&255)<threshold)count++;
            peak=Math.max(peak,count);
        }
        return peak;
    }
}
