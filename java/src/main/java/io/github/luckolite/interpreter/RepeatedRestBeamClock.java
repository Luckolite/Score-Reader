// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Reconcile repeated rest-led attacks when the first beam is partly merged with a rule. */
final class RepeatedRestBeamClock {
    private RepeatedRestBeamClock() {}

    private record Row(List<Integer> first, int rest, int x, double tail, double prefix, int columns, int dot, List<Integer> next) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = score.measures().size();
        if (score.firstMeasureNumber() != 0 || count < 3 || count > 32 || w < 2L*h || h < 1 || raw == null || raw.length != (long)w*h
                || staffs.size() != 2 || !score.meterChanges().isEmpty() || score.openingPickup()
                || score.notes().size() > 1024 || score.rests().size() < count*2
                || score.notes().stream().noneMatch(n -> n.beamCount() == 3)) return score;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() != 2 || staff.index() < 0 || staff.index() > 1 || !(gap >= 10 && gap <= 36)) continue;
            var rows = new ArrayList<Row>();
            for (int i = 0; i < count; i++) {
                var row = row(score, i, staff, raw, w, h);
                if (row == null) break;
                rows.add(row);
            }
            if (rows.size() != count || rows.stream().filter(r -> r.dot < 0).count() < 3) continue;
            var first = rows.get(0);
            if (rows.stream().anyMatch(r -> r.tail != first.tail || r.prefix != first.prefix
                    || r.columns != first.columns)) continue;
            // Only use an observed rest value, independently read in two bars,
            // that closes every complete bar on the same whole beat.
            var values = rows.stream().map(r -> score.rests().get(r.rest).durationBeats()).toList();
            var candidates = values.stream().distinct().filter(t -> java.util.Collections.frequency(values, t) >= 2
                    && first.tail + first.prefix + t == Math.rint(first.tail + first.prefix + t)).toList();
            if (candidates.size() != 1) continue;
            double value = candidates.get(0);
            int beats = (int)(first.tail + first.prefix + value);
            if (beats < 2 || beats > 4) continue;
            var edits = new ArrayList<>(score.notes());
            var rests = new ArrayList<>(score.rests());
            boolean valid = true;
            for (var row : rows) {
                var r = rests.get(row.rest);
                if (r.durationBeats() != value) {
                    long matches = rows.stream().filter(other -> score.rests().get(other.rest).durationBeats() == value
                            && sameRest(raw, w, h, staff, row.x, other.x)).count();
                    if (matches < 2) { valid = false; break; }
                    rests.set(row.rest, new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(),
                            r.pageY(), r.pageHeight(), r.staffIndex(), r.staffCount(), value));
                }
                if (row.dot >= 0) {
                    edits.set(row.dot, edits.get(row.dot).withoutAugmentationDots());
                    for (int i : row.next) {
                        var n = edits.get(i);
                        edits.set(i, n.withArticulations(n.articulations() | NoteArticulation.STACCATO));
                    }
                }
                for (int i : row.first)
                    edits.set(i, edits.get(i).withBeamCount(3).withLeadingRest((float)(row.prefix + value)));
            }
            if (!valid) continue;
            var result = score.withNotes(edits, IntStream.range(0, edits.size()).boxed().toList()).withRests(rests);
            return result.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)))
                    .withClockContextSource(score.clockContextSource());
        }
        return score;
    }

    private static Row row(ScorePageInterpretation score, int m, PlayingTechniqueDetector.Staff staff,
            byte[] raw, int w, int h) {
        var bar = score.measures().get(m);
        if (bar.cadenceQuarterBeats() != 0 || bar.top()*h > staff.top() || bar.bottom()*h < staff.bottom()
                || m > 0 && score.measures().get(m-1).left() >= bar.left()) return null;
        var notes = score.notes();
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == m && n.staffIndex() == staff.index()) ids.add(i);
        }
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var columns = new ArrayList<List<Integer>>();
        float start = -1;
        for (int i : ids) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.boundaryTies() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (n.positionInMeasure() - start > .018f) {
                start = n.positionInMeasure();
                columns.add(new ArrayList<>());
            }
            columns.get(columns.size()-1).add(i);
        }
        if (columns.size() < 3 || start < .62f) return null;
        var a = notes.get(ids.get(0));
        var b = notes.get(columns.get(1).get(0));
        if (b.beamCount() != 3
                || a.stemDirection() != -1 || b.stemDirection() != -1) return null;
        float left = bar.left()*w, span = (bar.right()-bar.left())*w;
        if (columns.get(0).stream().anyMatch(i -> notes.get(i).augmentationDots() != 0
                || notes.get(i).beamCount() < 1 || notes.get(i).beamCount() > 3)) return null;
        int dot = -1;
        if (b.augmentationDots() != 0) {
            if (b.augmentationDots() != 1 || columns.get(1).size() != 1 || !aboveNext(raw,w,h,
                    staff.gap(),left,span,b,columns.get(2).stream().map(notes::get).toList())) return null;
            dot = columns.get(1).get(0);
        }
        double tail = .125;
        for (int k = 1; k < columns.size(); k++) {
            var column = columns.get(k);
            double duration = ScoreNoteTiming.writtenDurationBeats(notes.get(column.get(0)));
            for (int i : column) if (notes.get(i).leadingRestBeats() != 0
                    || ScoreNoteTiming.writtenDurationBeats(notes.get(i)) != duration) return null;
            tail += k == 1 ? .125 : duration;
        }
        var rests = score.rests();
        var rr = new ArrayList<Integer>();
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.measureIndex() != m || r.staffIndex() != staff.index()) continue;
            if (r.staffCount() != 2 || Math.abs(r.pageY()*h - (staff.bottom()-2*staff.gap())) > staff.gap() || r.isFullMeasure() || r.positionInMeasure() >= a.positionInMeasure()) return null;
            rr.add(i);
        }
        if (rr.size() < 2) return null;
        rr.sort(Comparator.comparingDouble(i -> rests.get(i).positionInMeasure()));
        int last = rr.remove(rr.size()-1);
        double prefix = rr.stream().mapToDouble(i -> rests.get(i).durationBeats()).sum();
        if (prefix + rests.get(last).durationBeats() != a.leadingRestBeats()) return null;
        if (!rails(raw,w,h,staff,left+span*a.positionInMeasure(),left+span*b.positionInMeasure())) return null;
        return new Row(columns.get(0), last, Math.round(left + span*rests.get(last).positionInMeasure()),
                tail, prefix, columns.size(), dot, columns.get(2));
    }

    // A detached dot directly over the following downstem can be mistaken
    // for an augmentation on the preceding short note.
    static boolean aboveNext(byte[] raw,int w,int h,float g,float left,float span,ScoreNoteEvent b,
            List<ScoreNoteEvent> chord) {
        if (chord.stream().anyMatch(n -> n.stemDirection() != -1)) return false;
        var high = chord.stream().min(Comparator.comparingDouble(ScoreNoteEvent::pageY)).orElseThrow();
        int x = Math.round(left + span*high.positionInMeasure()), y = Math.round(high.pageY()*h);
        if (x < 2*g || x+g >= w || y < 2*g || y >= h || high.staffStep()+1 != b.staffStep()
                || (high.positionInMeasure()-b.positionInMeasure())*span < 1.35f*g) return false;
        // A separate dot beside the short note must keep its value.
        int bx = Math.round(left + span*b.positionInMeasure()), by = Math.round(b.pageY()*h);
        if (bx < 0 || by < g || by + g >= h) return false;
        for (int j = -Math.round(.18f*g); j <= .18f*g; j++)
            for (int i = Math.round(.86f*g); i <= 1.2f*g; i++)
                if ((raw[(by+j)*w+bx+i]&255)<155) return false;
        int dark = 0;
        for (int j = Math.round(.7f*g); j <= 1.35f*g; j++)
            for (int i = -Math.round(.43f*g); i <= .43f*g; i++)
                if ((raw[(y-j)*w+x+i]&255)<155) {
                    if (Math.abs(i) > .36f*g || j > 1.33f*g || j < .76f*g) return false;
                    dark++;
                }
        return dark >= .055f*g*g && dark <= .24f*g*g;
    }

    static boolean rails(byte[] raw,int w,int h,PlayingTechniqueDetector.Staff staff,float a,float b) {
        float g = staff.gap();
        int top = Math.round(staff.top()+.7f*g), bottom = Math.round(staff.bottom()+g);
        if (top < 0 || bottom >= h || a < g || b >= w || b-a < g || b-a > 4*g) return false;
        int streak = 0;
        for (int x = Math.round(a-.22f*g); x <= b-.7f*g; x++) {
            int last = -1000, count = 0;
            for (int y = top; y < bottom;) {
                if ((raw[y*w+x]&255) >= 155) { y++; continue; }
                int from = y++;
                while (y < bottom && (raw[y*w+x]&255)<155) y++;
                if (y-from < .33f*g || y-from > .88f*g) continue;
                count = from-last >= .6f*g && from-last <= 1.12f*g ? count+1 : 1;
                last = from;
                if (count == 3) break;
            }
            streak = count == 3 ? streak+1 : 0;
            if (streak >= .17f*g) return true;
        }
        return false;
    }

    private static boolean sameRest(byte[] raw,int w,int h,PlayingTechniqueDetector.Staff staff,int a,int b) {
        float g = staff.gap();
        int center = Math.round(staff.bottom()-2*g), radius = Math.round(.8f*g);
        if (Math.min(a,b)<2*g || Math.max(a,b)+2*g>=w || center<2*g || center+2*g>=h) return false;
        for (int shift = -Math.round(.3f*g); shift <= .3f*g; shift++) {
            int both = 0, total = 0;
            for (int y = -Math.round(1.35f*g); y <= 1.75f*g; y++) {
                if (Math.abs(y-Math.round(y/g)*g) < .15f*g) continue;
                int row = (center+y)*w;
                for (int x = -radius; x <= radius; x++) {
                    boolean l = (raw[row+x+a]&255)<155, r = (raw[row+x+b+shift]&255)<155;
                    if (l && r) both++;
                    if (l || r) total++;
                }
            }
            if (both > .32f*g*g && both >= .55f*total) return true;
        }
        return false;
    }
}
