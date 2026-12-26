// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Right-attached stems may cross a shared beam in either direction. */
final class ScriptRailGroups {
    private ScriptRailGroups() {}
    record Head(int x, int y, int shaft, int dir) {}
    record Reader(LoopedDownFlags.Ink ink, float top, float gap, boolean centered) {
        Reader(LoopedDownFlags.Ink ink, float top, float gap) {
            this(ink, top, gap, false);
        }

        int d(double n) { return ink.dx(n); }

        int stem(int x, int y, int dir) {
            int best = d(centered ? .84 : .9), position = -1;
            for (int u = x+d(centered ? -.08 : .2); u <= x+d(centered ? .4 : .78); u++) {
                int count = 0;
                for (int j = d(.64); j < d(1.94); j++)
                    if (ink.dark(u, y+dir*j, 158) || ink.dark(u+1, y+dir*j, 158)) count++;
                if (count >= best) { best = count; position = u; }
            }
            return position;
        }

        // Keep the square and threshold identical to Ink.mass. A padded
        // integral image pays for itself only after repeated dark probes.
        private record Density(int x0,int y0,int stride,int size,int[] sums) {
            int mass(int x,int y) {
                int i=(y-y0)*stride+x-x0,j=i+size*stride;
                return 100*(sums[j+size]-sums[j]-sums[i+size]+sums[i])/(size*size);
            }
        }

        private Density density(int left,int right,int topY,int bottom) {
            int r=d(.32),pad=d(.7);
            int x0=left-r,y0=topY-pad-r,x1=right+d(.8)+r,y1=bottom+pad+r+1;
            if (x0<0 || y0<0 || x1>ink.w() || y1>ink.h() || x0>=x1 || y0>=y1) return null;
            int stride=x1-x0+1;
            if ((long)stride*(y1-y0+1)>131072) return null;
            int[] sums=new int[stride*(y1-y0+1)];
            for (int y=y0;y<y1;y++) {
                int next=(y-y0+1)*stride+1,count=0;
                for (int x=x0;x<x1;x++) {
                    if ((ink.gray()[y*ink.w()+x]&255)<82) count++;
                    sums[next]=sums[next-stride]+count;
                    next++;
                }
            }
            return new Density(left,topY-pad,stride,2*r+1,sums);
        }

        List<Head> read(int left, int right) {
            var result = new ArrayList<Head>();
            var occupied = new ArrayList<Head>();
            int topY = Math.max(0, Math.round(top-2.4f*gap)), bottom = Math.min(ink.h()-1, Math.round(top+(centered ? 6.8f : 5.6f)*gap));
            Density area = null;
            int probes = 0;
            for (int x = left; x < right; x++) next: for (int y = topY; y <= bottom; y++) {
                if (!ink.dark(x, y, 82)) continue;
                for (var prior : occupied) if (Math.abs(x-prior.x) < gap && Math.abs(y-prior.y) < gap) continue next;
                if (centered && ++probes == 48) area = density(left,right,topY,bottom);
                if ((area == null ? ink.mass(x,y) : area.mass(x,y)) < 76) continue;
                int bx = x, by = y, best = 0;
                for (int a = x; a <= x+d(.8); a++)
                    for (int b = y-d(.7); b <= y+d(.7); b++) {
                        int value = area == null ? ink.mass(a,b) : area.mass(a,b);
                        if (value > best || value == best && b < by) {best = value; bx = a; by = b;}
                    }
                int spread = 0;
                for (int v = by-d(.38); v <= by+d(.38); v++) {
                    spread += ink.band(v, bx-d(1.16), bx-d(.77), 125);
                    spread += ink.band(v, bx+d(.77), bx+d(1.16), 125);
                }
                int up = stem(bx, by, -1), down = stem(bx, by, 1);
                if (spread < (centered ? .44 : .21)*gap*gap && (up < 0) != (down < 0))
                    result.add(new Head(bx, by, Math.max(up, down), up < 0?1:-1));
                if (occupied.size() > 128) return List.of();
                occupied.add(new Head(bx, by, 0, 0));
            }
            if (centered) resolveStemEnds(result);
            return result;
        }

        // Require several cross-sections through the interior, excluding the heads.
        // The first and last stems may approach the rails from opposite sides.
        int bridges(Head a, Head b) {
            return bridges(a,b,false);
        }

        int bridges(Head a, Head b, boolean rejectThird) {
            return bridges(a,b,rejectThird,false);
        }

        boolean singleRail(Head a,Head b) {
            return bridges(a,b,true,true)==1;
        }

        private int bridges(Head a,Head b,boolean rejectThird,boolean continuous) {
            if (b.shaft-a.shaft > (continuous?5.6:4)*gap || b.shaft-a.shaft < gap) return 0;
            int first = 0, second = 0;
            for (int j = 1; j <= 5; j++) {
                int x = a.shaft + (b.shaft-a.shaft)*j/6;
                int lo = Math.max(Math.min(a.y, b.y)-d(5.5), 0), hi = Math.min(Math.max(a.y, b.y)+d(5.5), ink.h()-1);
                int start = -1, prev = -500, count = 0;
                for (int y = lo; y <= hi; y++) {
                    if (ink.dark(x, y, centered ? 91 : 126)) { if (start < 0) start = y; continue; }
                    if (start < 0) continue;
                    int size = y-start, mid = (start+y)/2;
                    start = -1;
                    if (size < (centered ? .23 : .26)*gap || size > (centered ? 1.04 : .88)*gap || (mid-a.y)*a.dir < .75*gap || (mid-b.y)*b.dir < .75*gap) continue;
                    if (count==2) {
                        if (mid-prev<1.25*gap) return 3;
                        break;
                    }
                    count = mid-prev < 1.25*gap?2:1;
                    prev = mid;
                    if (count == 2 && !rejectThird) break;
                }
                if (continuous && count!=1) return 0;
                if (count > 0) first++;
                if (count == 2) second++;
            }
            return second >= 3 ? 2 : first >= (centered ? 3 : 4) ? 1 : 0;
        }
        private void resolveStemEnds(List<Head> result) {
            result.sort(java.util.Comparator.comparingInt(Head::x));
            // A thick beam can resemble a second head at the opposite end
            // of the same stem. Require a unique continuation on one side.
            for (int i = result.size()-1; i > 0; i--) {
                var a = result.get(i-1);
                var b = result.get(i);
                if (b.x-a.x >= .6*gap || a.dir == b.dir) continue;
                int ap = 0, bp = 0;
                if (i >= 2) {
                    ap += bridges(result.get(i-2), a);
                    bp += bridges(result.get(i-2), b);
                }
                if (i+1 < result.size()) {
                    ap += bridges(a, result.get(i+1));
                    bp += bridges(b, result.get(i+1));
                }
                if (ap != bp) result.remove(ap > bp ? i : i-1);
            }
            for (int i = result.size()-1; i >= 0; i--) {
                var n = result.get(i);
                if (n.dir != -1) continue;
                boolean rail = result.stream().anyMatch(a -> Math.abs(n.x-a.x) < gap
                        && (a.dir == 1 && n.y > a.y+gap && n.y < top+5*gap
                        || a.dir == -1 && n.y > top+4*gap && a.y > n.y+.8*gap));
                if (rail) result.remove(i);
            }
        }

        int ledgerStep(Head head) {
            int sign = head.y < top ? -1 : 1;
            int bands = 0, previous = -100;
            for (int v = head.y-d(1.45); v <= head.y+d(1.45); v++) {
                if ((v-top)*sign < (sign < 0 ? .42 : 4.4)*gap
                        || ink.band(v, head.x-d(1), head.x+d(1), 105) < 1.6*gap) continue;
                if (v-previous > .20*gap) bands++;
                previous = v;
            }
            if (bands < 1 || bands > 2) return -1;
            if (sign < 0) return 8+2*bands;
            // A head below the outer ledger has a broad, dark body below
            // the final dash, even when the core centroid fell on the rule.
            int body = 0;
            for (int v = previous+1; v <= previous+d(1); v++)
                if (ink.band(v, head.x-d(.52), head.x+d(.52), 112) >= .45*gap) body++;
            return -2*bands-(body >= .45*gap ? 1 : 0);
        }

        private boolean dot(Head first, Head next) {
            return dot(first,next,null);
        }
        boolean dot(Head first, Head next, Reader source) {
            for (int x = first.x+d(1.2); x < next.x-d(.9); x++) {
                for (int y = first.y-d(.74); y <= first.y+d(.4); y++) {
                    if (dotAt(x,y,101) && (source==null || source.dotAt(x,y,117))) return true;
                }
            }
            return false;
        }
        // A dot isolated on the source may touch a staff line after
        // contrast correction. Require exactly one registered source mark.
        boolean sourceDot(Head first,Head next,Reader source) {
            return sourceDot(first.x+d(1.2),next.x-d(1.2),first.y,source);
        }
        boolean sourceDot(int left,int right,int mid,Reader source) {
            int found=-1,row=-1;
            boolean registered=false;
            for (int x=left;x<right;x++) {
                for (int y=mid-d(.8);y<=mid+d(.8);y++) {
                    if (!source.dotAt(x,y,117)) continue;
                    if (found<0) { found=x; row=y; }
                    if (x-found>d(.4) || Math.abs(y-row)>d(.4)) return false;
                    if (ink.dark(x,y,91)) registered=true;
                }
            }
            return registered;
        }

        private boolean dotAt(int x, int y, int tone) {
            if (!ink.dark(x,y,91)) return false;
            int inside = 0, radius = d(.34);
            for (int v = y-radius; v <= y+radius; v++) {
                int row = ink.band(v, x-radius, x+radius, tone);
                if (Math.abs(y-v)==radius ? row>0 : ink.dark(x-radius,v,tone) || ink.dark(x+radius,v,tone)) return false;
                inside += row;
            }
            // A matching original can lose one boundary pixel to resampling.
            // Keep the full dark-area requirement for the prepared mark.
            return inside+(tone==101?0:1) >= .07*gap*gap && inside < .23*gap*gap;
        }

        // Opposed curves are the two old rest forms, not pitched heads.
        private int curve(int first, int last, int sign) {
            int high = Math.round(top+.36f*gap), low = Math.round(top+3.88f*gap);
            int left = last, right = first;
            for (int x = first; x <= last; x++) {
                int count = 0;
                for (int y = high; y < low; y++) if (ink.dark(x,y,91)) count++;
                if (count >= .16*gap) {
                    left = Math.min(left,x);
                    right = Math.max(right,x);
                }
            }
            if (right-left < gap || right-left > 2.65*gap) return 0;
            int middle = (left+right)/2, sum = 0, arms = 0, body = 0;
            for (int y = high; y < low; y++) {
                int hits = 0, position = 0;
                for (int x = left; x <= right; x++) if (ink.dark(x,y,91)) { hits++; position += x; }
                if (hits == 0 || hits > gap*1.35) continue;
                int offset = sign*(position/hits-middle);
                if (Math.abs(y-top-2*gap) < .55*gap && offset > .12*gap) body++;
                if (Math.abs(y-top-2*gap) > .88*gap && offset < 0) arms++;
                sum++;
            }
            return sum >= 2*gap && arms > .17*gap && body > .4*gap ? middle : 0;
        }

        Unit lead(Head a, Head b) {
            if (a.dir != -1 || a.y <= top+4.5*gap || ledgerStep(a) != -2) return null;
            if (dot(a,b)) return new Unit(List.of(a), List.of(), 0, 0, true, 0, 0);
            if (b.x-a.x < 7*gap) return null;
            int middle = (a.x+b.x)/2;
            int quarter = curve(a.x+d(1.25), middle, -1);
            int eighth = curve(middle, b.x-d(1.25), 1);
            if (quarter == 0 || eighth == 0) return null;
            return new Unit(List.of(a), List.of(), 0, 0, false, quarter, eighth);
        }

        int step(Head head) {
            if (centered && (head.y <= top-.43*gap || head.y > top+4.5*gap)) {
                int value = ledgerStep(head);
                if (value != -1) return value;
            }
            int value = ink.localStep(head.x, head.y, top);
            if (value >= 10 || value < 0 && head.y < top) {
                for (int v = head.y-d(.32); v <= head.y+d(.32); v++)
                    if (ink.band(v, head.x-d(1), head.x+d(1), 113) > 1.42*gap) return 10;
                if (head.y > top-1.12*gap) return 9;
            }
            if (value < 0 && Math.abs(head.y-top) < .27*gap) return 8;
            return value;
        }
        // A split cap and a single narrow tip are independent evidence for a
        // short silence before a group that otherwise leaves a sixteenth open.
        boolean fork(int x, int y) {
            int arms = 0, tip = 0;
            for (int v = y-d(.44); v <= y+d(.35); v++)
                if (ink.band(v, x-d(1), x-1, 116) >= .24*gap && ink.band(v, x+1, x+d(1), 116) >= .24*gap) arms++;
            for (int v = y+d(.42); v <= y+d(1.14); v++)
                if (ink.band(v, x-d(.32), x+d(.32), 135) > 0 && ink.band(v, x-d(1), x+d(1), 135) < .64*gap) tip++;
            return arms >= .22*gap && tip >= .26*gap;
        }
        boolean natural(Head n) {
            int upper = -1;
            for (int x = n.x-d(2.34); x <= n.x-d(.86); x++) {
                int above = 0, below = 0;
                for (int i = d(.22); i <= d(1.95); i++) {
                    if (ink.band(n.y-i, x, x+2, 159) > 0) above++;
                    if (ink.band(n.y+i, x, x+2, 159) > 0) below++;
                }
                if (above > gap && below < gap) upper = x;
                if (below > gap && upper >= 0 && x-upper >= .25*gap && x-upper < gap) return true;
            }
            return false;
        }

        List<Unit> units(int left, int right) {
            var heads = read(left, right);
            var result = new ArrayList<Unit>();
            for (int i = 0; i < heads.size(); ) {
                var links = new ArrayList<Integer>();
                int begin = i;
                for (; i+1 < heads.size(); i++) {
                    int level = bridges(heads.get(i), heads.get(i+1));
                    if (level == 0) break;
                    links.add(level);
                }
                i++;
                if (links.isEmpty()) {
                    if (centered && begin == 0 && i < heads.size()) {
                        var lead = lead(heads.get(0), heads.get(i));
                        if (lead != null) { result.add(lead); continue; }
                    }
                    if (centered) return List.of();
                    if (i < heads.size() && heads.get(i).x-heads.get(begin).x < 2.34*gap && natural(heads.get(i))) continue;
                    return List.of();
                }
                var part = heads.subList(begin, i);
                int sum = 0;
                for (int j = 0; j < part.size(); j++) sum += level(links, j) == 1?2:1;
                int rest = 0, ry = 0;
                if (centered) {
                    if (sum > 8) return List.of();
                } else if (sum == 3 && begin > 0 && links.stream().allMatch(v -> v == 2)) {
                    int mid = (heads.get(begin-1).x+part.get(0).x)/2;
                    for (int x = mid-d(.8); x <= mid+d(.8); x++) {
                        for (int y = Math.round(top-2*gap); y <= top+gap; y++) {
                            if (fork(x, y)) { rest = x; ry = y; break; }
                        }
                        if (rest != 0) break;
                    }
                    if (rest == 0) return List.of();
                } else if (sum != 4) return List.of();
                result.add(new Unit(part, links, rest, ry, false, 0, 0));
            }
            return result;
        }
    }

    static int level(List<Integer> links, int j) {
        return Math.max(j == 0?0:links.get(j-1), j == links.size()?0:links.get(j));
    }
    record Unit(List<Head> notes, List<Integer> links, int rest, int y, boolean dotted, int quarter, int eighth) {
        int ticks() {
            if (links.isEmpty()) return dotted ? 6 : 10;
            int count = rest > 0 ? 1 : 0;
            for (int j=0; j<notes.size(); j++) count += level(links,j) == 1 ? 2 : 1;
            return count;
        }
    }
    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, int page) {
        if (page != 0 || staffs == null || w <= 0 || h <= 0 || staffs.size() != 1 || gray == null || gray.length != (long) w*h || w < 5L*h || w > 4608) return score;
        var staff = staffs.get(0);
        if (!(staff.gap() >= 10 && staff.gap() <= 32)) return score;

        if (!score.meterChanges().isEmpty() || !score.clockContextSource().meters().isEmpty()
                || score.openingPickup() || score.firstMeasureNumber() > 1 || !score.multiRestGroups().isEmpty()
                || score.measures().size() < 3 || score.measures().size() > 16
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()
                || score.notes().size() > 256 || score.notes().size() < 12 || score.notes().stream().anyMatch(n ->
                n.staffCount() != 1 || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.augmentationDots() != 0
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || NoteOrnament.tremoloBeams(n.articulations()) != 0
                || n.octaveShift() != 0 || n.harmonicSemitones() != 0 || n.openStringTouch() != null)) return score;
        var ink = new LoopedDownFlags.Ink(gray, w, h, staff.gap());
        // Separate the two stem conventions. A centered shaft commonly
        // passes through the head; an edge shaft is consistently to its right.
        var result = read(score, new Reader(ink, staff.top(), staff.gap()), page);
        if (result != score || !score.rests().isEmpty()
                || score.notes().stream().noneMatch(n -> n.staffStep() < 0 || n.staffStep() >= 10)) return result;
        return read(score, new Reader(ink, staff.top(), staff.gap(), true), page);
    }

    private static ScorePageInterpretation read(ScorePageInterpretation score, Reader r, int page) {
        int w = r.ink.w(), h = r.ink.h();
        var rows = new ArrayList<List<Unit>>();
        int full = 0, shortGroups = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            var bar = score.measures().get(m);
            if (!(bar.left() >= 0 && bar.right() <= 1 && bar.left() < bar.right()) || bar.cadenceQuarterBeats() != 0) return score;
            var units = r.units(Math.max(0, Math.round(bar.left()*w)-(m == 0 && !r.centered?r.d(4):0)), Math.round(bar.right()*w));
            if (r.centered) {
                int ticks = units.stream().mapToInt(Unit::ticks).sum();
                if (ticks != 16) units = List.of();
            } else if (units.size() != 4 && (m != 0 || units.isEmpty() || units.size() > 3)) units = List.of();
            rows.add(units);
            if (r.centered ? !units.isEmpty() : units.size() == 4) full++;
            for (var u : units) if (u.rest > 0) shortGroups++;
        }
        // Two independent closed bars establish the beat grouping. A sole
        // shortened opening may then supply a pickup without changing meter.
        if (full < 2 || !r.centered && shortGroups < 2) return score;
        if (r.centered && rows.stream().flatMap(List::stream).filter(u -> u.links.size() >= 3
                && u.notes.stream().anyMatch(n -> n.dir == -1) && u.notes.stream().anyMatch(n -> n.dir == 1)).count() < 2) return score;
        var bars = new ArrayList<>(score.measures());
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var rests = new ArrayList<ScoreRestEvent>();
        var context = score.clockContextSource();
        var removed = new java.util.BitSet();
        if (context.noteCount() != score.notes().size() || context.restCount() != score.rests().size()) return score;
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            int m = rest.measureIndex();
            if (m < 0 || m >= rows.size()) return score;
            if (rows.get(m).isEmpty()) { rests.add(rest); continue; }
            var bar = bars.get(m);
            float x = w*(bar.left()+(bar.right()-bar.left())*rest.positionInMeasure());
            if (context.ownsRest(i, m) || rows.get(m).stream().noneMatch(u->
                    Math.abs(u.notes.get(0).x-x) < .6f*r.gap && r.natural(u.notes.get(0)))) return score;
            removed.set(i);
        }
        int begin = score.beamSource().noteOrigins().stream().flatMap(java.util.Optional::stream)
                .filter(a -> a.pageIndex() == page).mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        if (begin+16*rows.size()+score.notes().size() >= ScoreBeamSource.MAX_NOTES) return score;
        int pos = 0;
        for (int m = 0; m < rows.size(); m++) {
            int first = pos;
            while (pos < score.notes().size() && score.notes().get(pos).measureIndex() == m) pos++;
            var units = rows.get(m);
            if (units.isEmpty()) {
                for (int i = first; i < pos; i++) {notes.add(score.notes().get(i)); owners.add(i);}
                continue;
            }
            if (first == pos) return score;
            var original = bars.get(m);
            int left = Math.round(w*original.left()), right = Math.round(w*original.right()), old = left;
            if (m == 0 && units.get(0).notes.get(0).x < left) {
                left = Math.max(0, units.get(0).notes.get(0).x-r.d(.8));
                bars.set(m, new MeasureRegion((float) left/w, original.right(), original.top(), original.bottom()));
            }
            final int originalIndex = m;
            int clef = score.notes().get(first).clefBottomDiatonic();
            var used = new java.util.BitSet();
            var carried = new java.util.HashMap<Integer, Integer>();
            for (var u : units) {
                var cols = new ArrayList<ScoreBeamSource.Column>();
                if (u.quarter > 0) {
                    float y = (r.top+2*r.gap)/h;
                    rests.add(new ScoreRestEvent(m, (float)(u.quarter-left)/(right-left), y, 2.4f*r.gap/h, 0, 1, 1, ScoreRestEvent.Kind.LITERAL));
                    rests.add(new ScoreRestEvent(m, (float)(u.eighth-left)/(right-left), y, 2.4f*r.gap/h, 0, 1, .5, ScoreRestEvent.Kind.LITERAL));
                }
                if (u.rest > 0) rests.add(new ScoreRestEvent(m, (float)(u.rest-left)/(right-left), (float) u.y/h, 1.5f*r.gap/h, 0, 1, .25, ScoreRestEvent.Kind.LITERAL));
                for (int j = 0; j < u.notes.size(); j++) {
                    var head = u.notes.get(j);
                    int step = r.step(head);
                    if (step == -1 || step < -5 || step > 12 || head.x < left || head.x >= right) return score;
                    int owner = -1, acc = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                    for (int i = first; i < pos; i++) {
                        var a = score.notes().get(i);
                        if (Math.abs(old+a.positionInMeasure()*(right-old)-head.x) > .58*r.gap
                                || Math.abs(h*a.pageY()-head.y) > .65*r.gap) continue;
                        if (owner >= 0 || used.get(i) || a.clefBottomDiatonic() != clef) return score;
                        owner = i;
                        used.set(i);
                        acc = a.writtenAccidental();
                    }
                    if (j == 0 && r.natural(head) && acc == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            && removed.stream().anyMatch(id -> {
                                var rest = score.rests().get(id);
                                return rest.measureIndex() == originalIndex && Math.abs(old+rest.positionInMeasure()*(right-old)-head.x) < .6f*r.gap;
                            })) acc = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                    // The omitted inner head can have been assigned as a sharp
                    // to its neighbor. Keep any distinct sign with its own space.
                    if (acc == ScoreNoteEvent.ACCIDENTAL_SHARP && j > 0 && head.x-u.notes.get(j-1).x < 1.85*r.gap
                            && owners.get(owners.size()-1) < 0 && carried.containsKey(r.step(u.notes.get(j-1)))) acc = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                    if (acc == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && carried.containsKey(step)) acc = carried.get(step);
                    else if (acc != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) carried.put(step, acc);
                    float posX = (float)(head.x-left)/(right-left);
                    float posY = (float)head.y/h;
                    // In an unchanged bar preserve the exact accidental owner.
                    // Even a slight centroid shift may detach the printed sign.
                    if (owner >= 0 && left == old && acc != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                        var prior = score.notes().get(owner);
                        if (prior.staffStep() == step && prior.writtenAccidental() == acc) {
                            posX = prior.positionInMeasure();
                            posY = prior.pageY();
                        }
                    }
                    var n = new ScoreNoteEvent(m, posX, step, 0, 1, posY, false, u.dotted ? 1 : 0,
                            level(u.links, j), acc, u.links.isEmpty() ? 1 : 0).withClef(clef).withStemDirection(-head.dir);
                    if (owner >= 0) n = n.withArticulations(score.notes().get(owner).articulations());
                    if (u.quarter > 0) n = n.withFollowingRest(1.5f);
                    if (j == 0 && u.rest > 0) n = n.withLeadingRest(.25f);
                    cols.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(page, begin+notes.size()))));
                    notes.add(n);
                    owners.add(owner);
                }
                if (cols.size() > 1) groups.add(new ScoreBeamSource.Group("script-rail-"+page+"-"+m+"-"+groups.size(), cols, u.links.stream().map(level -> (1<<level)-1).toList(), List.of()));
            }
            if (2*used.cardinality() < pos-first || 2*used.cardinality() < units.stream().mapToInt(u -> u.notes.size()).sum()) return score;
            for (int i = first; i < pos; i++) if (!used.get(i)) {
                var a = score.notes().get(i);
                float x = old+a.positionInMeasure()*(right-old);
                if (context.ownsNote(i) || a.articulations() != 0 || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || a.stemDirection() != 0 && a.beamCount() == 0
                        || units.stream().noneMatch(u -> u.rest > 0 && Math.abs(x-u.rest) < r.gap
                        || u.quarter > 0 && Math.abs(u.quarter-x) < 1.45*r.gap
                        || r.centered && u.notes.stream().anyMatch(n -> Math.abs(n.x-x) < 1.1*r.gap
                                && (a.pageY()*h-n.y)*n.dir >= .72*r.gap && (a.pageY()*h-n.y)*n.dir <= 4.6*r.gap
                                && r.ink.band(Math.round(a.pageY()*h), Math.round(x-r.gap*.65f), Math.round(x+r.gap*.65f), 119) >= .82*r.gap)
                        || u.notes.stream().anyMatch(n -> Math.abs(n.shaft-x) < .52*r.gap && (a.pageY()*h-n.y)*n.dir > r.gap))) return score;
            }
        }
        if (pos != score.notes().size()) return score;
        var edited = score.withNotes(notes, owners);
        var origins = new ArrayList<>(edited.beamSource().noteOrigins());
        for (int i = 0; i < notes.size(); i++) if (!rows.get(notes.get(i).measureIndex()).isEmpty())
            origins.set(i, java.util.Optional.of(new ScoreBeamSource.Anchor(page, begin+i)));
        var beams = new ScoreBeamSource(groups, List.of(), origins);
        return new ScorePageInterpretation(bars, notes, score.firstMeasureNumber(), score.keyChanges(), score.tempoChanges(),
                score.meterChanges(), rests, score.techniqueChanges(), score.dynamicChanges(), score.playbackDirections(),
                score.expressiveEvents(), edited.slurSource(), !r.centered && !rows.get(0).isEmpty() && rows.get(0).size() < 4,
                edited.tremoloSource(), score.multiRestGroups(), beams, context.afterNoteInsertions(owners)
                .withoutRestAliases(removed).withRestCount(rests.size()));
    }

    static void place(ScorePageInterpretation score, java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (score.beamSource().groups().isEmpty() || !score.meterChanges().isEmpty()
                || score.notes().size() > 256 || score.beamSource().groups().stream().noneMatch(g -> g.id().startsWith("script-rail-"))) return;
        var covered = new java.util.BitSet();
        for (var group : score.beamSource().resolve().groups()) {
            if (!group.source().id().startsWith("script-rail-")) continue;
            for (var column : group.columns()) if (column.usable() && column.owners().size() == 1) covered.set(column.owners().get(0));
        }
        for (int i = 0, end; i < score.notes().size(); i = end) {
            end = i+1;
            int m = score.notes().get(i).measureIndex();
            while (end < score.notes().size() && score.notes().get(end).measureIndex() == m) end++;
            boolean lead = score.notes().get(i).beamCount() == 0 && score.notes().get(i).unbeamedDurationBeats() == 1;
            if (covered.nextClearBit(lead ? i+1 : i) < end || m == 0 && score.openingPickup()) continue;
            double at = 0;
            var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            for (int j = i; j < end; j++) {
                var n = score.notes().get(j);
                if (lead && i == j && n.staffCount() == 1 && n.boundaryTies() == 0 && !n.tiedFromPrevious() && (n.augmentationDots() == 1 || n.followingRestBeats() == 1.5)) {
                    double length = n.augmentationDots() == 1 ? 1.5 : 1;
                    plan.put(n,new GrandStaffPulseClock.Placement(0,length,4));
                    at = length+n.followingRestBeats();
                    continue;
                }
                if (n.tupletDivisor() != 1 || n.staffCount() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.augmentationDots() != 0 || n.followingRestBeats() != 0 || n.beamCount() < 1 || n.beamCount() > 2) break;
                at += n.leadingRestBeats();
                double length = n.beamCount() == 2?.25:.5;
                plan.put(n, new GrandStaffPulseClock.Placement(at, length, 4));
                at += length;
            }
            if (at == 4 && plan.size() == end-i) out.putAll(plan);
        }
    }
}
