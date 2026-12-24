// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover repeated quarter rests between a released chord and a single attack. */
final class RepeatedQuarterRests {
    private RepeatedQuarterRests() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || notes.size() > 1024 || g == null || labels == null
                || g.length != (long) w * h || labels.length != g.length) return page;
        page = closing(page, g, w, h, staffs);
        page = leadingPair(page, g, w, h, staffs);
        notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var alias = notes.get(i);
            if (alias.staffCount() != staffs.size() || page.clockContextSource().ownsNote(i) || alias.beamCount() != 1 || alias.stemDirection() != 0
                    || alias.staffStep() < 3 || alias.staffStep() > 5 || alias.articulations() != 0
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || alias.tiedFromPrevious() || alias.boundaryTies() != 0 || alias.augmentationDots() != 0
                    || alias.tupletDivisor() != 1 || alias.kind() != ScoreNoteEvent.Kind.PITCHED
                    || alias.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var staff = staffs.get(alias.staffIndex());
            var bar = page.measures().get(alias.measureIndex());
            float s = staff.gap(), left = bar.left() * w, width = (bar.right() - bar.left()) * w;
            if (!(s >= 12 && s <= 34 && width >= 20 * s)) continue;
            int x = Math.round(left + alias.positionInMeasure() * width);
            int y = Math.round((staff.top() + staff.bottom()) * .5f);
            int first = find(g, w, h, x, y, s);
            if (first < 0) continue;

            int high = -1, low = -1, last = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (i == j || n.staffIndex() != alias.staffIndex() || n.measureIndex() != alias.measureIndex()) continue;
                if (n.positionInMeasure() < alias.positionInMeasure() && n.beamCount() == 1
                        && n.stemDirection() != 0 && n.followingRestBeats() == .5f && n.augmentationDots() == 0
                        && n.tupletDivisor() == 1 && n.clefBottomDiatonic() == alias.clefBottomDiatonic()) {
                    if (n.staffStep() >= 6 && high < 0) high = j;
                    else if (n.staffStep() <= 2 && low < 0) low = j;
                    else conflict = true;
                } else if (last < 0 && n.positionInMeasure() > alias.positionInMeasure()
                        && n.unbeamedDurationBeats() == 1 && n.stemDirection() != 0) last = j;
                else conflict = true;
            }
            if (conflict || Math.min(Math.min(high, low), last) < 0) continue;
            var top = notes.get(high);
            var bottom = notes.get(low);
            if (top.stemDirection() != bottom.stemDirection()
                    || Math.abs(top.positionInMeasure() - bottom.positionInMeasure()) * width > .3f * s) continue;
            int start = Math.round(left + top.positionInMeasure() * width);
            int end = Math.round(left + notes.get(last).positionInMeasure() * width);
            if (first - start < 5 * s || Math.abs((first - start) * 3 - (end - start)) > 2 * s) continue;
            int second = find(g, w, h, (first + end) / 2, y, s);
            if (second < 0) continue;
            int half = 0;
            for (var r : page.rests()) {
                if (r.staffIndex() != alias.staffIndex() || r.measureIndex() != alias.measureIndex()) continue;
                if (r.durationBeats() == .5 && Math.abs(left + r.positionInMeasure() * width
                        - .5f * (start + first)) < s) half++;
                else conflict = true;
            }
            if (conflict || half != 1) continue;
            var rests = new ArrayList<>(page.rests());
            for (int u : new int[]{first, second})
                rests.add(new ScoreRestEvent(alias.measureIndex(), (u - left) / width, (float) y / h,
                        3.25f * s / h, alias.staffIndex(), alias.staffCount(), 1));
            var fixed = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            int step = 0, middle = 0;
            for (int k = bottom.staffStep() + 3; k <= top.staffStep() - 3; k++) {
                int cy = Math.round(y + (4 - k) * .5f * s);
                if (head(labels, g, w, h, start, cy, s)) {
                    if (middle != 0) { middle = 0; break; }
                    middle = cy;
                    step = k;
                }
            }
            for (int j = 0; j < notes.size(); j++) if (j != i) {
                fixed.add(notes.get(j));
                owners.add(j);
                if (middle != 0 && j == Math.min(high, low)) {
                    fixed.add(new ScoreNoteEvent(top.measureIndex(), top.positionInMeasure(), step,
                            top.staffIndex(), top.staffCount(), (float) middle / h, false, 0, 1)
                            .withClef(top.clefBottomDiatonic()).withStemDirection(top.stemDirection())
                            .withFollowingRest(.5f));
                    owners.add(-1);
                }
            }
            return page.withNotes(fixed, owners).withRests(rests).withClockContextSource(
                    page.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
        }
        return page;
    }

    // An old quarter rest can yield an apparent small beamed head at its upper bend.
    // Require two isolated copies before a final quarter, including a confirmed
    // quarter-rest sample from this same staff. Ignore full-width staff rules.
    private static ScorePageInterpretation leadingPair(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 3 || page.rests().size() > 512) return page;
        var notes = page.notes();
        var rests = new ArrayList<>(page.rests());
        var remove = new java.util.BitSet();
        int probes = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.stemDirection() != 0 || n.beamCount() < 1
                    || n.staffStep() < 4 || n.staffStep() > 6 || n.positionInMeasure() > .55f
                    || n.tupletDivisor() != 1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.augmentationDots() != 0 || n.articulations() != 0 || n.boundaryTies() != 0
                    || n.tiedFromPrevious() || n.crossStaffBeam() || page.clockContextSource().ownsNote(i)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                continue;
            int m = n.measureIndex(), lane = n.staffIndex();
            var bar = page.measures().get(m);
            float gap = staffs.get(lane).gap(), width = w*(bar.right() - bar.left());
            if (!(gap >= 10 && gap <= 25 && width > 10*gap) || bar.cadenceQuarterBeats() != 0) continue;
            int attacks = 0;
            float last = -1;
            for (var p : notes) if (p.measureIndex() == m && p.staffIndex() == lane && p != n) {
                attacks++;
                if (p.stemDirection() != 0 && p.beamCount() == 0 && p.augmentationDots() == 0
                        && p.unbeamedDurationBeats() == 1 && p.tupletDivisor() == 1) last = p.positionInMeasure();
            }
            if (attacks != 1 || last < .59f || (last-n.positionInMeasure())*width < 2.5f*gap) continue;
            int mate = -1;
            for (int j = 0; j < page.rests().size(); j++) {
                var r = page.rests().get(j);
                if (r.measureIndex() != m || r.staffIndex() != lane || r.positionInMeasure() > last-.11f) continue;
                if (mate >= 0 || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.pageHeight()*h < 2.4f*gap || Math.abs(r.positionInMeasure()-n.positionInMeasure())*width < 2.5f*gap
                        || page.clockContextSource().ownsRest(j, m)) { mate = -1; break; }
                mate = j;
            }
            if (mate < 0) continue;
            var neighbor = rests.get(mate);
            int x = Math.round(bar.left()*w+n.positionInMeasure()*width);
            int u = Math.round(bar.left()*w+neighbor.positionInMeasure()*width);
            int y = Math.round(n.pageY()*h), v = Math.round(neighbor.pageY()*h);
            int r = Math.round(gap);
            for (var sample : page.rests()) {
                if (sample.staffCount() != staffs.size() || sample.staffIndex() != lane || sample.durationBeats() != 1 || sample.pageHeight()*h < 2.5f*gap
                        || sample.kind() != ScoreRestEvent.Kind.LITERAL) continue;
                if (++probes > 12) break;
                var source = page.measures().get(sample.measureIndex());
                int cx = Math.round(w*(source.left()+sample.positionInMeasure()*(source.right()-source.left())));
                int cy = Math.round(sample.pageY()*h);
                if (!restCopy(g,w,h,cx,cy,x,y,r) || sample != neighbor && !restCopy(g,w,h,cx,cy,u,v,r)) continue;
                remove.set(i);
                rests.set(mate, new ScoreRestEvent(m, neighbor.positionInMeasure(), neighbor.pageY(),
                        neighbor.pageHeight(), lane, staffs.size(), 1));
                rests.add(new ScoreRestEvent(m,n.positionInMeasure(),neighbor.pageY(),neighbor.pageHeight(),lane,staffs.size(),1));
                break;
            }
        }
        if (remove.isEmpty()) return page;
        var owners = new ArrayList<Integer>();
        var kept = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
            owners.add(i);
            kept.add(notes.get(i));
        }
        return page.withNotes(kept,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove).withRestCount(rests.size()));
    }

    static boolean restCopy(byte[] g,int w,int h,int x,int y,int u,int v,int r) {
        if (r < 10 || r > 25 || Math.min(x,u) < 2*r || Math.max(x,u)+2*r >= w
                || Math.min(y,v) < 3*r || Math.max(y,v)+3*r >= h) return false;
        int side = Math.round(.75f*r), half = Math.round(1.5f*r);
        // Each row, including the search margin, fits in one word at these staff sizes.
        int margin = r/2, rows = 2*half+1;
        long mask = (1L << (2*side+1)) - 1;
        long[] source = new long[rows], candidate = new long[rows + 2*margin];
        for (int j = 0; j < rows; j++) {
            long bits = inkRow(g, (j+y-half)*w+x, side);
            source[j] = Long.bitCount(bits) >= 1.3f*r ? -1 : bits;
        }
        for (int j = 0; j < candidate.length; j++)
            candidate[j] = inkRow(g, (j+v-half-margin)*w+u, side + margin);
        for (int dx = 0; dx <= 2*margin; dx++) for (int dy = 0; dy <= 2*margin; dy++) {
            int dark = 0, both = 0;
            for (int j = 0; j < rows; j++) {
                long a = source[j];
                if (a == -1) continue;
                long b = (candidate[j+dy] >>> dx) & mask;
                dark += Long.bitCount(a | b);
                both += Long.bitCount(a & b);
            }
            if (both >= .75f*r*r && both >= dark*.72f) return true;
        }
        return false;
    }

    private static long inkRow(byte[] g, int center, int side) {
        long bits = 0;
        for (int i = -side; i <= side; i++) if ((g[center+i]&255) < 155) bits |= 1L << (i + side);
        return bits;
    }

    static boolean head(byte[] labels, byte[] g, int w, int h, int x, int y, float s) {
        if (x < s || x + s >= w || y < s || y + s >= h) return false;
        int dark = 0, support = 0, total = 0;
        for (int v = -Math.round(.34f*s); v <= .34f*s; v++)
            for (int u = -Math.round(.49f*s); u <= .49f*s; u++) {
                int p = (y + v)*w + x + u;
                if ((g[p] & 255) < 150) dark++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) support++;
                total++;
            }
        return dark > .84f * total && support > .11f * total
                && !ink(g, w, x, y, s, 0, .75f) && !ink(g, w, x, y, s, 0, -.75f);
    }

    // One isolated rest can be assigned a short flag value, shifting every
    // part to the right. Require matching releases and printed quarter signs
    // on all lines before extending a partial rest column.
    static ScorePageInterpretation closing(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || count > 8 || page.meterChanges().isEmpty()
                || page.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return page;
        for (int i = 0; i < count; i++) {
            var line = staffs.get(i);
            if (line.index() != i || line.count() != count || !(line.gap() >= 10 && line.gap() <= 32)) return page;
        }
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var seen = new java.util.BitSet();
        var clock = page.clockContextSource();
        measures: for (var anchor : page.rests()) {
            int m = anchor.measureIndex();
            if (m < 0 || m >= page.measures().size() || seen.get(m) || m == 0 && page.openingPickup()
                    || anchor.positionInMeasure() < .72 || anchor.durationBeats() != .25
                    || page.measures().get(m).cadenceQuarterBeats() != 0) continue;
            seen.set(m);
            var bar = page.measures().get(m);
            float span = w * (bar.right() - bar.left());
            int x = Math.round(w * bar.left() + span * anchor.positionInMeasure());
            var slots = new int[count];
            java.util.Arrays.fill(slots, -1);
            for (int i = 0; i < page.rests().size(); i++) {
                var r = rests.get(i);
                if (r.measureIndex() != m) continue;
                int staff = r.staffIndex();
                if (staff < 0 || staff >= count || slots[staff] != -1 || r.staffCount() != count
                        || r.durationBeats() != .25 && r.durationBeats() != 1 || clock.ownsRest(i, m)
                        || span * Math.abs(r.positionInMeasure() - anchor.positionInMeasure()) > staffs.get(staff).gap() * .5)
                    continue measures;
                slots[staff] = i;
            }
            var releases = new int[count];
            var centers = new int[count];
            float first = -1, last = -1;
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                float gap = line.gap();
                int attacks = 0;
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() != m || n.staffIndex() != k) continue;
                    if (n.staffCount() != count || n.kind() != ScoreNoteEvent.Kind.PITCHED
                            || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() != 0
                            || n.leadingRestBeats() != 0 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                            || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n) || clock.ownsNote(i)) continue measures;
                    if (++attacks == 1) {
                        if (first < 0) first = n.positionInMeasure();
                        if (n.unbeamedDurationBeats() != 2 || n.followingRestBeats() != 0
                                || span * Math.abs(n.positionInMeasure() - first) > .6 * gap) continue measures;
                    } else {
                        if (last < 0) last = n.positionInMeasure();
                        if (n.unbeamedDurationBeats() != 1 || span * Math.abs(n.positionInMeasure() - last) > .6 * gap
                                || n.followingRestBeats() != 0 && (slots[k] < 0
                                || n.followingRestBeats() != rests.get(slots[k]).durationBeats())) continue measures;
                        releases[k] = i;
                    }
                }
                if (attacks != 2 || (last - first) * span < 1.5f * gap
                        || (anchor.positionInMeasure() - last) * span < 1.3f * gap) continue measures;
                centers[k] = quarterAt(g, w, h, x, Math.round((line.top() + line.bottom()) / 2), gap);
                if (centers[k] < 0) continue measures;
            }
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                notes.set(releases[k], notes.get(releases[k]).withFollowingRest(1));
                var mark = new ScoreRestEvent(m, (centers[k] - bar.left() * w) / span,
                        (line.top() + line.bottom()) / (2 * h), 3 * line.gap() / h, k, count, 1);
                if (slots[k] < 0) rests.add(mark);
                else rests.set(slots[k], mark);
            }
        }
        return rests.equals(page.rests()) ? page : page.withNotes(notes,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(clock.withRestCount(rests.size()));
    }

    private static int quarterAt(byte[] g, int w, int h, int x, int y, float gap) {
        for (float scale = .78f; scale <= 1.05f; scale += .04f)
            for (int dy = -Math.round(.64f * gap); dy <= .64f * gap; dy++) {
                int found = find(g, w, h, x, y + dy, gap * scale);
                if (found >= 0) return found;
            }
        return -1;
    }

    static int find(byte[] g, int w, int h, int x, int y, float s) {
        if (x < 2*s || x + 2*s >= w || y < 2*s || y + 2*s >= h) return -1;
        for (int u = x - Math.round(.45f*s); u <= x + .45f*s; u++) {
            if (ink(g, w, u, y, s, -.1f, -1.63f) && ink(g, w, u, y, s, .13f, -1.31f)
                    && ink(g, w, u, y, s, .26f, -.74f) && ink(g, w, u, y, s, -.2f, -.36f)
                    && ink(g, w, u, y, s, .05f, .29f) && ink(g, w, u, y, s, -.51f, .56f)
                    && ink(g, w, u, y, s, -.32f,1.31f) && !ink(g, w, u, y, s, .38f,1.31f)
                    && !ink(g, w, u, y, s, -.51f, -1.31f) && !ink(g, w, u, y, s, .52f, -.34f)
                    && !ink(g, w, u, y, s, -.79f, -.34f)) return u;
        }
        return -1;
    }

    private static boolean ink(byte[] g, int w, int u, int v, float s, float dx, float dy) {
        return (g[(v + Math.round(s * dy)) * w + u + Math.round(s * dx)] & 255) < 155;
    }
}
