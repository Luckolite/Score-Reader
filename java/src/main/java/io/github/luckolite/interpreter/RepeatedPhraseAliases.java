// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Verify an isolated stemless fragment against another printing of its complete phrase. */
final class RepeatedPhraseAliases {
    private RepeatedPhraseAliases() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || notes.size() > 512 || page.measures().size() < 2
                || gray == null || w <= 0 || h <= 0 || gray.length != (long) w*h
                || notes.stream().noneMatch(n -> n.stemDirection() == 0 && n.articulations() == 0)
                || page.meterChanges().size() > 1 || page.rests().size() > 512) return page;
        var rows = new HashMap<Integer,List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()) return page;
            rows.computeIfAbsent(2*n.measureIndex()+n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        int probes = 0;
        var remove = new BitSet();
        var rests = new ArrayList<>(page.rests());
        var fixed = new ArrayList<>(notes);
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            if (row.size() < 4 || row.size() > 12) continue;
            int id = -1;
            for (int i : row) {
                var n = notes.get(i);
                if (n.stemDirection() != 0 || ScoreNoteTiming.grace(n)) continue;
                if (id >= 0) { id = -1; break; }
                id = i;
            }
            if (id < 0 || page.clockContextSource().ownsNote(id)) continue;
            var alias = notes.get(id);
            if (alias.kind() != ScoreNoteEvent.Kind.PITCHED || alias.augmentationDots() != 0
                    || alias.visualSize() != ScoreNoteEvent.VisualSize.FULL || alias.boundaryTies() != 0
                    || alias.articulations() != 0 || alias.tiedFromPrevious() || alias.tupletDivisor() != 1
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || alias.crossStaffBeam()
                    || alias.octaveShift() != 0 || alias.harmonicSemitones() != 0 || alias.openStringTouch() != null
                    || alias.beamCount() == 0 && alias.unbeamedDurationBeats() != 1) continue;
            int staff = alias.staffIndex(), m = alias.measureIndex();
            float gap = staffs.get(staff).gap();
            int x = x(page, alias, w), y = Math.round(alias.pageY()*h);
            for (int off = -2; off <= 2; off++) {
                if (off == 0) continue;
                var other = rows.get(entry.getKey() + off*2);
                if (other == null || other.size() != row.size()-1) continue;
                var first = notes.get(other.get(0));
                int own = row.get(0) == id ? row.get(1) : row.get(0);
                int dx = x(page, first, w) - x(page, notes.get(own), w);
                int dy = 0, closest = Integer.MAX_VALUE;
                int peak = 0;
                var used = new BitSet();
                for (int i : row) {
                    if (i == id) continue;
                    var a = notes.get(i);
                    for (int j : other) {
                        var b = notes.get(j);
                        if (used.get(j) || a.staffStep() != b.staffStep() || a.stemDirection() != b.stemDirection()
                                || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                                || a.writtenAccidental() != b.writtenAccidental()
                                || Math.abs(x(page,b,w)-x(page,a,w)-dx) > .9f*gap) continue;
                        int distance = Math.abs(x(page,a,w)-x);
                        if (distance < closest) {
                            dy = Math.round((b.pageY()-a.pageY())*h);
                            closest = distance;
                        }
                        used.set(j);
                        peak = Math.max(peak, x(page,a,w) - x(page,notes.get(own),w));
                        break;
                    }
                }
                if (used.cardinality() != other.size() || peak < 3*gap) continue;
                if (id != row.get(0) && !touchesBeam(page, row, alias, w, h, gap)) continue;
                if (++probes > 10 || !matches(gray,w,h,x,y,x+dx,y+dy,Math.round(gap))) continue;
                if (id == row.get(0)) {
                    var attack = notes.get(own);
                    if (alias.beamCount() != 0 || alias.leadingRestBeats() != 0 || alias.followingRestBeats() != .5 || attack.leadingRestBeats() != 0
                            || !ScoreNoteTiming.grace(attack) || first.leadingRestBeats() != 1
                            || page.rests().stream().noneMatch(r -> r.staffIndex() == staff && r.measureIndex() == first.measureIndex()
                                && Math.abs(restX(page,r,w) - (x+dx)) < gap)) continue;
                    fixed.set(own,attack.withLeadingRest(1));
                    rests.add(new ScoreRestEvent(m,alias.positionInMeasure(),alias.pageY(),2*gap/h,staff,2,1));
                } else if (alias.followingRestBeats() != 0 || alias.leadingRestBeats() != 0) continue;
                remove.set(id);
                break;
            }
        }
        if (remove.isEmpty()) return page;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
            kept.add(fixed.get(i));
            owners.add(i);
        }
        return page.withNotes(kept,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove).withRestCount(rests.size()));
    }

    // The extra ink must sit at a downward flag tip or below a beamed pair,
    // never at a separate stem.
    private static boolean touchesBeam(ScorePageInterpretation page, List<Integer> row,
            ScoreNoteEvent alias, int w, int h, float gap) {
        boolean left = false, right = false;
        for (int i : row) {
            var note = page.notes().get(i);
            if (note == alias || note.beamCount() != 1 || note.augmentationDots() != 0) continue;
            int dx = x(page,note,w)-x(page,alias,w);
            float dy = (alias.pageY()-note.pageY())*h;
            if (alias.beamCount() == 0 && note.stemDirection() == -1
                    && dx >= .15f*gap && dx < .9f*gap && dy > 2.3f*gap && dy < 4.6f*gap) return true;
            if (alias.beamCount() == 2 && note.stemDirection() == 1 && dy > 0 && dy < 3.5f*gap) {
                left |= dx < -gap && dx > -4*gap;
                right |= dx > gap && dx < 4*gap;
            }
        }
        return left && right;
    }

    private static int x(ScorePageInterpretation page, ScoreNoteEvent n, int w) {
        var bar = page.measures().get(n.measureIndex());
        return Math.round(w*(bar.left() + n.positionInMeasure()*(bar.right()-bar.left())));
    }

    private static int restX(ScorePageInterpretation page, ScoreRestEvent r, int w) {
        var bar = page.measures().get(r.measureIndex());
        return Math.round(w*(bar.left() + r.positionInMeasure()*(bar.right()-bar.left())));
    }

    static boolean matches(byte[] g, int w, int h, int x, int y, int u, int v, int r) {
        if (r < 10 || r > 26 || Math.min(x,u) < 2*r || Math.max(x,u)+2*r >= w
                || Math.min(y,v) < 2*r || Math.max(y,v)+2*r >= h) return false;
        int side = Math.round(.85f*r), rows = 2*side+1, margin = r/3;
        long mask = (1L << rows) - 1;
        long[] source = new long[rows], candidate = new long[rows+2*margin];
        for (int j = 0; j < rows; j++) source[j] = bits(g,(y+j-side)*w+x,side);
        for (int j = 0; j < candidate.length; j++)
            candidate[j] = bits(g,(v+j-side-margin)*w+u,side+margin);
        int occupied = 0;
        for (long line : source) {
            int count = Long.bitCount(line);
            if (count > 0 && count < rows) occupied++;
        }
        if (occupied < r/2) return false;
        for (int dx = 0; dx <= 2*margin; dx++) for (int dy = 0; dy <= 2*margin; dy++) {
            int total = 0, both = 0;
            for (int j = 0; j < rows; j++) {
                long a=source[j], b=(candidate[j+dy]>>>dx)&mask;
                total += Long.bitCount(a|b);
                both += Long.bitCount(a&b);
            }
            if (both >= .48f*r*r && both >= .76f*total) return true;
        }
        return false;
    }

    private static long bits(byte[] gray, int p, int r) {
        long bits = 0;
        for (int i = -r; i <= r; i++) if ((gray[p+i]&255) < 155) bits |= 1L << (i+r);
        return bits;
    }
}
