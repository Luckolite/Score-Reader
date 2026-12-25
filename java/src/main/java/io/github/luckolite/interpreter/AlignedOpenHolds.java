// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Repeated open heads on a reduction staff can be swallowed by a tie and a rule. */
final class AlignedOpenHolds {
    private AlignedOpenHolds() {}

    record Body(int x, int y) {}

    record Ink(byte[] labels, byte[] ink, int w, int h, float gap) {
        int d(double v) { return (int)Math.round(v*gap); }
        boolean dark(int x, int y) {
            return x >= 0 && y >= 0 && x < w && y < h && (ink[y*w+x]&255) < 150;
        }

        boolean open(int x, int y) {
            if (x < gap || x+gap >= w || y < gap || y+gap >= h) return false;
            int sides = 0, hole = 0, support = 0;
            for (int v = -d(.36); v <= d(.36); v++) {
                int center = x-Math.round(.82f*v);
                if (!dark(center,y+v) && !dark(center+1,y+v)) hole++;
                if (dark(center-d(.29),y+v) && dark(center+d(.29),y+v)) sides++;
                for (int u = x-d(.5); u <= x+d(.5); u++)
                    if (labels[(y+v)*w+u] == OmrMeasurePostProcessor.NOTEHEAD) support++;
            }
            return hole >= .24*gap && sides >= .24*gap && support >= .055*gap*gap;
        }

        Body find(int at, int y) {
            if (at < 3*gap || at+3*gap >= w || y < 3*gap || y+gap >= h) return null;
            Body found = null;
            for (int shaft = at-d(.6); shaft <= at+d(1.5); shaft++) {
                int length = 0;
                for (int v = y-d(2.1); v < y-d(.45); v++)
                    if (dark(shaft,v) || dark(shaft+1,v)) length++;
                if (length < 1.39*gap) continue;
                for (int cy = y-d(.33); cy <= y+d(.33); cy++) {
                    int cx = shaft-d(.42);
                    if (!open(cx,cy)) continue;
                    if (found != null && Math.abs(cx-found.x) > .55*gap) return null;
                    if (found == null || Math.abs(cy-y) < Math.abs(found.y-y)) found = new Body(cx,cy);
                }
            }
            return found;
        }

        boolean arch(int from, int to, int y) {
            if (to-from < 4.4*gap || to-from > 18*gap) return false;
            int evidence = 0;
            for (int i = 2; i <= 10; i++) {
                double t = i/12.0;
                int x = (int)Math.round(from+(to-from)*t);
                int middle = y - d(.38+3.3*t*(1-t));
                int count = 0;
                for (int v = middle-d(.32); v <= middle+d(.32); v++) if (dark(x,v)) count++;
                if (count >= .06*gap && count <= .3*gap) evidence++;
            }
            return evidence >= 7;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (labels == null || ink == null || labels.length != (long)w*h || ink.length != labels.length
                || w < 1 || h < 1 || staffs == null || staffs.size() < 4 || score.notes().size() > 512
                || score.meterChanges().size() != 1 || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).quarterBeats() != 2 || score.measures().size() < 3
                || !score.multiRestGroups().isEmpty() || score.clockContextSource().noteCount() != score.notes().size()) return score;
        var staff = staffs.get(staffs.size()-1);
        if (staff.count() != staffs.size() || staff.index() != staffs.size()-1
                || !(staff.gap() >= 10 && staff.gap() <= 34)) return score;
        var raster = new Ink(labels,ink,w,h,staff.gap());
        var notes = score.notes();
        for (var lead : notes) {
            int start = lead.measureIndex();
            if (lead.kind() != ScoreNoteEvent.Kind.PITCHED || lead.harmonicSemitones() != 0
                    || lead.staffCount() != staff.count() || lead.staffIndex() != staff.index()
                    || lead.staffStep() != 9 || lead.stemDirection() != 1 || lead.beamCount() != 0
                    || lead.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || lead.tupletDivisor() != 1
                    || lead.clefBottomDiatonic() < 0 || start < 0 || start+2 >= score.measures().size()) continue;
            int pitch = lead.clefBottomDiatonic()+lead.staffStep()+7*lead.octaveShift();
            for (var voice : notes) {
                if (voice.clefBottomDiatonic() < 0 || voice.kind() != ScoreNoteEvent.Kind.PITCHED
                        || voice.measureIndex() != start || voice.staffIndex() >= lead.staffIndex()
                        || Math.abs(voice.positionInMeasure()-lead.positionInMeasure()) > .08
                        || voice.clefBottomDiatonic()+voice.staffStep()+7*voice.octaveShift() != pitch) continue;
                var additions = new ArrayList<ScoreNoteEvent>();
                int previous = -1;
                for (int bar = start+1; bar < score.measures().size(); bar++) {
                    var region = score.measures().get(bar);
                    var witness = sustained(notes,voice,lead,bar);
                    float left = region.left()*w, width = (region.right()-region.left())*w;
                    if (witness == null || width < 5*staff.gap() || region.cadenceQuarterBeats() != 0) break;
                    int x = Math.round(left+width*witness.positionInMeasure());
                    int y = Math.round(staff.top()-.5f*staff.gap());
                    var body = raster.find(x,y);
                    if (body == null || body.x <= left || body.x >= left+width) break;
                    boolean tie = witness.tiedFromPrevious() && previous >= 0 && raster.arch(previous,body.x,body.y);
                    if (previous >= 0 && !tie) break;
                    additions.add(new ScoreNoteEvent(bar,(body.x-left)/width,9,lead.staffIndex(),staff.count(),
                            (float)body.y/h,tie,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2)
                            .withClef(lead.clefBottomDiatonic()).withOctaveShift(lead.octaveShift()).withStemDirection(1));
                    previous = body.x;
                }
                if (additions.size() >= 2) return insert(score,additions);
            }
        }
        return score;
    }

    private static ScoreNoteEvent sustained(List<ScoreNoteEvent> notes, ScoreNoteEvent voice,
            ScoreNoteEvent lead, int bar) {
        ScoreNoteEvent witness = null;
        for (var n : notes) {
            if (n.measureIndex() != bar) continue;
            if (n.staffIndex() == lead.staffIndex() && (n.stemDirection() != -1
                    || n.staffStep() >= lead.staffStep()-1)) return null;
            if (n.staffIndex() != voice.staffIndex()) continue;
            if (witness != null || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.staffStep() != voice.staffStep()
                    || n.clefBottomDiatonic() != voice.clefBottomDiatonic() || n.octaveShift() != voice.octaveShift()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
            witness = n;
        }
        return witness;
    }

    private static ScorePageInterpretation insert(ScorePageInterpretation score, List<ScoreNoteEvent> added) {
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        int i = 0;
        for (var n : score.notes()) {
            while (!added.isEmpty() && (added.get(0).measureIndex() < n.measureIndex()
                    || added.get(0).measureIndex() == n.measureIndex()
                    && added.get(0).positionInMeasure() < n.positionInMeasure())) {
                edited.add(added.remove(0)); owners.add(-1);
            }
            edited.add(n); owners.add(i++);
        }
        for (var n : added) { edited.add(n); owners.add(-1); }
        return score.withNotes(edited,owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }
}
