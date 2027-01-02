// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.PairedPulseEvidence.addPrintedAttack;
import static io.github.luckolite.interpreter.PairedPulseEvidence.diagonalBowl;
import static io.github.luckolite.interpreter.PairedPulseEvidence.shortRestInk;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class PrintedReleaseRecovery {
    private PrintedReleaseRecovery() {}

    /** A tall, finite rest classified as a 32nd can retain a printed quarter contour in both planes. */
    static List<ScoreRestEvent> restoreRepeatedQuarterRestKinds(
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (original == null || original == prepared || original.length != labels.length) return rests;
        List<ScoreRestEvent> repaired = null;
        int comparisons = 32;
        for (int i = 0; i < rests.size(); i++) {
            var target = rests.get(i);
            if (target.staffCount() != 2 || target.staffIndex() != 1 || target.durationBeats() != .125
                    || target.kind() != ScoreRestEvent.Kind.LITERAL) continue;
            var bar = measures.get(target.measureIndex());
            int x = BassVoiceRecovery.restGlyphX(target, bar, width), y = Math.round(target.pageY() * height);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 1 || staff.count() != 2 || gap < 12 || gap > 25
                        || y < staff.top() - .6f * gap || y > staff.bottom() + .6f * gap
                        || target.pageHeight() * height < 2.5f * gap
                        || target.pageHeight() * height > 3.9f * gap) continue;
                for (var exemplar : rests) {
                    if (exemplar.staffCount() != 2 || exemplar.staffIndex() != 1
                            || exemplar.durationBeats() != 1 || exemplar.kind() != ScoreRestEvent.Kind.LITERAL)
                        continue;
                    var sourceBar = measures.get(exemplar.measureIndex());
                    int sourceY = Math.round(exemplar.pageY() * height);
                    if (sourceBar.top() >= staff.bottom() / height || sourceBar.bottom() <= staff.top() / height
                            || sourceY < staff.top() - .6f * gap || sourceY > staff.bottom() + .6f * gap
                            || exemplar.pageHeight() * height < 2.45f * gap
                            || exemplar.pageHeight() * height > 3.45f * gap) continue;
                    if (--comparisons < 0) return repaired == null ? rests : repaired;
                    if (!BassVoiceRecovery.repeatedRestContour(labels, prepared, original, width, height,
                            x, y, BassVoiceRecovery.restGlyphX(exemplar, sourceBar, width), sourceY, gap, 1.83f, .89f))
                        continue;
                    if (repaired == null) repaired = new ArrayList<>(rests);
                    repaired.set(i, new ScoreRestEvent(target.measureIndex(), target.positionInMeasure(),
                            target.pageY(), exemplar.pageHeight(), 1, 2, 1));
                    break;
                }
                if (repaired != null && repaired.get(i) != target) break;
            }
        }
        return repaired == null ? rests : repaired;
    }

    /** Two complete matching quarter-rest shapes can be lost where both staffs cross them. */
    static List<ScoreRestEvent> recoverParallelTerminalQuarterRests(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (original == null || original == prepared || original.length != labels.length) return rests;
        List<ScoreRestEvent> result = null;
        for (int measure = 0; measure < measures.size(); measure++) {
            int index = measure;
            // An isolated short-rest proposal can be one of two printed quarter rests.
            ScoreRestEvent suspect = null;
            boolean occupied = false;
            for (var r : rests) {
                if (r.measureIndex() != index || r.kind() != ScoreRestEvent.Kind.LITERAL) continue;
                if (suspect != null || r.staffCount() != 2 || r.positionInMeasure() < .65f
                        || r.durationBeats() != .25 && r.durationBeats() != .125) {
                    occupied = true;
                    break;
                }
                suspect = r;
            }
            if (occupied) continue;
            var bar = measures.get(measure);
            float barWidth = (bar.right() - bar.left()) * width;
            float last = -1;
            for (var note : notes)
                if (note.measureIndex() == measure && note.staffCount() == 2
                        && note.kind() == ScoreNoteEvent.Kind.PITCHED)
                    last = Math.max(last, note.positionInMeasure());
            if (last < .25f || last > .68f) continue;
            float left = bar.left() * width, after = left + Math.max(.62f, last) * barWidth;
            float right = left + barWidth * .91f;
            var pair = new Component[2];
            float gap = 0;
            boolean ambiguous = false;
            for (var staff : staffs) {
                float staffGap = staff.gap();
                if (staff.count() != 2 || staff.index() < 0 || staff.index() > 1 || staffGap < 12 || staffGap > 25
                        || barWidth < staffGap * 8 || barWidth > staffGap * 24
                        || staff.bottom() < bar.top() * height || staff.top() > bar.bottom() * height) continue;
                int from = Math.round(Math.max(after, left + last * barWidth + staffGap * 1.65f));
                var glyph = BassVoiceRecovery.terminalQuarterRestBody(labels, prepared, width, height, staff, from, Math.round(right));
                if (glyph == null || !finiteQuarterRestContour(labels, prepared, width, glyph, staffGap)
                        || !finiteQuarterRestContour(labels, original, width, glyph, staffGap)) continue;
                if (pair[staff.index()] != null) ambiguous = true;
                pair[staff.index()] = glyph;
                gap = staffGap;
            }
            var upper = pair[0];
            var lower = pair[1];
            if (ambiguous || upper == null || lower == null || Math.abs(upper.centerX() - lower.centerX()) > gap * .27f
                    || !BassVoiceRecovery.repeatedRestContour(labels, prepared, original, width, height,
                            Math.round(upper.centerX()), Math.round(upper.centerY()),
                            Math.round(lower.centerX()), Math.round(lower.centerY()), gap, 1.83f, .87f))
                continue;
            if (suspect != null) {
                var glyph = suspect.staffIndex() == 0 ? upper : lower;
                if (Math.abs(BassVoiceRecovery.restGlyphX(suspect, bar, width) - glyph.centerX()) > gap * .32f
                        || Math.abs(suspect.pageY() * height - glyph.centerY()) > gap * .35f
                        || Math.abs(suspect.pageHeight() * height - (glyph.maxY() - glyph.minY() + 1)) > gap * .38f)
                    continue;
            }
            if (result == null) result = new ArrayList<>(rests);
            if (suspect != null) result.remove(suspect);
            for (int staff = 0; staff < pair.length; staff++) {
                var glyph = pair[staff];
                result.add(new ScoreRestEvent(measure, (glyph.centerX() - left) / barWidth,
                        glyph.centerY() / height, (glyph.maxY() - glyph.minY() + 1f) / height, staff, 2, 1));
            }
        }
        return result == null ? rests : result;
    }

    static List<PrintedRelease> printedReleases(List<DetectedNote> notes,
            List<MeasureRegion> bars, List<Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (!RasterEvidence.sameRaster(gray, raw) || raw == gray || notes.isEmpty() || bars.size() > 512) return List.of();
        var lanes = new HashMap<Integer,List<DetectedNote>>();
        for (var n : notes) if (n.event().staffCount() == 2)
            lanes.computeIfAbsent(n.event().measureIndex(), k -> new ArrayList<>()).add(n);
        var found = new ArrayList<PrintedRelease>();
        for (int m = 0; m < bars.size(); m++) {
            var row = lanes.get(m);
            if (row == null || row.size() < 2 || row.size() > 10) continue;
            var bar = bars.get(m);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            Staff a = null, b = null;
            for (var s : staffs)
                if (s.count == 2 && s.top >= bar.top()*h && s.bottom <= bar.bottom()*h) {
                    if (s.index == 0) a = s; else b = s;
                }
            if (a == null || b == null) continue;
            float gap = (a.gap + b.gap) * .5f;
            if (gap < 8 || gap > 24 || span < 6 * gap || span > 20 * gap
                    || Math.abs(a.gap-b.gap) > gap*.18f) continue;
            boolean sign = m > 0 && bar.left() > bars.get(m-1).right()
                    && PairedStaffHeader.sectionCommon(labels, gray, w, h, bar,
                            new PlayingTechniqueDetector.Staff(a.top, a.bottom, a.gap, 0, 2),
                            new PlayingTechniqueDetector.Staff(b.top, b.bottom, b.gap, 1, 2));
            float attack = Float.POSITIVE_INFINITY;
            for (var n : row)
                if (!sign || n.head().centerX() > left + gap * 3.25f) attack = Math.min(attack, n.head().centerX());
            if (!(attack <= left + span * (sign ? .48f : .25f))) continue;
            float pitch = (left + span - attack) / 3;
            if (pitch < gap * 2.25f || pitch > gap * 4.55f) continue;
            var rests = new ArrayList<ScoreRestEvent>();
            for (var staff : List.of(a, b)) {
                float mid = (staff.top + staff.bottom) * .5f;
                for (int i = 1; i <= 2; i++) {
                    boolean half = sign && i == 2;
                    float at = attack + i*pitch;
                    int x = releaseCenter(gray, w, h, mid, staff.gap, at, half);
                    int check = releaseCenter(raw, w, h, mid, staff.gap, at, half);
                    if (x < 0 || check < 0 || Math.abs(x-check) > gap*.32f) continue;
                    rests.add(new ScoreRestEvent(m, (x-left)/span, (mid - gap*.28f)/h,
                            gap*(half ? .55f : 2.8f)/h, staff.index, 2, half ? 2 : 1));
                }
            }
            if (rests.size()!=4 || Math.abs(rests.get(0).positionInMeasure()-rests.get(2).positionInMeasure())*span > .46f*gap
                    || Math.abs(rests.get(1).positionInMeasure()-rests.get(3).positionInMeasure())*span > .46f*gap)
                continue;
            int hands = 0;
            var aliases = new ArrayList<DetectedNote>();
            boolean safe = true;
            for (var n : row) {
                var event = n.event();
                if (event.crossStaffBeam() || ScoreNoteTiming.grace(event) || event.tiedFromPrevious()
                        || event.tupletDivisor()!=1 || event.kind()!=ScoreNoteEvent.Kind.PITCHED) { safe=false; break; }
                float x = n.head().centerX();
                if (Math.abs(x-attack)<gap*.7f) hands |= 1 << event.staffIndex();
                else if (sign && x < left + gap*3.25f && event.staffStep() >= 2 && event.staffStep() <= 7)
                    aliases.add(n);
                else if (Math.abs(event.staffStep()-4)<=2 && rests.stream().anyMatch(r ->
                        r.staffIndex()==event.staffIndex() && r.durationBeats()==1
                                && Math.abs(left+r.positionInMeasure()*span-x)<gap*.56f)) aliases.add(n);
                else { safe=false; break; }
            }
            if (safe && hands == 3) {
                notes.removeAll(aliases);
                found.add(new PrintedRelease(m, (attack-left)/span, gap/span, rests));
            }
        }
        return found;
    }

    static int releaseCenter(byte[] gray, int w, int h, float mid, float gap, float at, boolean half) {
        return releaseCenter(gray,w,h,mid,gap,at,half,1.5f);
    }

    static int releaseCenter(byte[] gray, int w, int h, float mid, float gap, float at, boolean half, float radius) {
        int left = Math.round(at - gap * radius), right = Math.round(at + gap * radius);
        if (left < 0 || right >= w || mid < gap*2.6f || mid + gap*2.6f >= h || gap < 6) return -1;
        int first = -1, last = -1, peak = 0;
        for (int x = left; x <= right; x++) {
            int hits = 0;
            for (int y = Math.round(mid - gap*(half ? .7f : 1.65f)); y < mid + gap*(half ? .04f : 1.27f); y++)
                if ((gray[y*w+x]&255)<130) hits++;
            if (hits < gap*(half ? .36f : 1.15f)) continue;
            if (first < 0) first = x;
            last = x;
            peak = Math.max(peak, hits);
        }
        int width = last-first+1, center = (first+last)/2;
        if (first<0 || Math.abs(center-at)>.82f*gap || width<gap*(half ? .85f : .23f)
                || width>gap*(half ? 1.85f : 1.16f) || peak < gap*(half ? .41f : 1.72f)) return -1;
        int reach = Math.round(gap*.68f);
        if (center < reach || center + reach >= w) return -1;
        // A narrow waist between short shoulders, with paper beyond both tips.
        for (float y : half ? new float[]{-1.5f, .55f} : new float[]{-2.35f, -.64f, .4f, 1.65f}) {
            int ink = 0, row = Math.round(mid + y*gap) * w;
            for (int x = center-reach; x <= center+reach; x++)
                if ((gray[row+x]&255)<133) ink++;
            if (half || Math.abs(y)>1) {
                if (ink>gap*.31f) return -1;
            } else if (ink<gap*.19f || ink>gap*1.2f) return -1;
        }
        if (!half) {
            int widest = 0, narrowest = Integer.MAX_VALUE;
            for (float delta : new float[]{-1.3f, -.74f, -.51f, -.36f, .27f, .48f, .66f, .75f, 1.32f}) {
                int ink = 0, row = Math.round(mid + delta*gap) * w;
                for (int x = center-reach; x <= center+reach; x++)
                    if ((gray[row+x]&255)<133) ink++;
                widest = Math.max(widest, ink);
                narrowest = Math.min(narrowest, ink);
            }
            if (widest < .5f*gap || widest-narrowest < .33f*gap) return -1;
        }
        return center;
    }

    static RestLead applyReleases(RestLead voices, List<PrintedRelease> releases) {
        if (releases.isEmpty()) return voices;
        var notes = new ArrayList<>(voices.notes());
        var rests = new ArrayList<>(voices.rests());
        for (var release : releases) {
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != release.bar() || n.staffCount()!=2
                        || Math.abs(n.positionInMeasure()-release.attack()) > release.gap()) continue;
                notes.set(i,n.withBeamDotsAndStem(0,0,n.stemDirection(),1).withLeadingRest(0)
                        .withFollowingRest((float) release.rests().get(1).durationBeats()+1));
            }
            rests.removeIf(r -> r.measureIndex()==release.bar());
            rests.addAll(release.rests());
        }
        rests.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(notes, rests);
    }

    /** Eight clearly beamed attacks can register a chordal accompaniment. Require
     * an independent dyad or a printed rest for every lower-hand beat. */
    static RestLead pairedEighthPulses(RestLead voices, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        var notes = voices.notes();
        if (!RasterEvidence.sameRaster(gray, raw) || raw==gray || notes.size()<10 || bars.size()>512) return voices;
        var lanes = new HashMap<Integer,List<Integer>>();
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()==2)
                lanes.computeIfAbsent(n.measureIndex()*2+n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        List<ScoreNoteEvent> adjusted = null;
        List<ScoreRestEvent> corrected = null;
        for (int m=0; m<bars.size(); m++) {
            var run = lanes.get(m*2);
            var hand = lanes.get(m*2+1);
            if (run==null || run.size()!=8 || hand==null || hand.size()<2 || hand.size()>12) continue;
            var bar=bars.get(m);
            var lower=PairedPulseEvidence.pulseStaff(staffs,bar,1,h);
            if (lower==null || lower.gap()<8 || lower.gap()>18 || bar.cadenceQuarterBeats()!=0) continue;
            float gap=lower.gap(), mid=(lower.top()+lower.bottom())*.5f;
            float left=bar.left()*w, span=(bar.right()-bar.left())*w;
            var x=new float[8];
            int beams=0, hands=0, stems=0, grace=0;
            boolean safe=true;
            for (int i=0;i<8;i++) {
                var n=notes.get(run.get(i));
                x[i]=left+n.positionInMeasure()*span;
                if (ScoreNoteTiming.grace(n)) {
                    if (i==0 || i==7 || n.beamCount()!=1 || ++grace>1) safe=false;
                    n=n.withArticulations(n.articulations() & ~(NoteOrnament.GRACE|NoteOrnament.GRACE_SLASH));
                }
                if (!plainPulse(n) || n.beamCount()<1 || n.beamCount()>2
                        || i>0 && (x[i]-x[i-1]<gap*1.4f || x[i]-x[i-1]>gap*3.35f)) safe=false;
                stems += Integer.signum(n.stemDirection());
                if (n.beamCount()==1 && n.augmentationDots()==0) beams++;
            }
            if (!safe || beams<7 || Math.abs(stems)<6 || x[7]-x[0]<span*.62f || x[0]-left>gap*5.5f) continue;
            for (int i=1;i<7;i++)
                if (Math.abs(x[i]-x[0]-(x[7]-x[0])*i/7)>.66f*gap) safe=false;
            if (!safe) continue;
            int[] counts=new int[4];
            for (int i:hand) {
                var n=notes.get(i);
                if (!plainPulse(n) || n.unbeamedDurationBeats()>1 || n.beamCount()>2) { safe=false; break; }
                int matched=-1;
                for (int j=0;j<4;j++)
                    if (Math.abs(left+n.positionInMeasure()*span-x[2*j])<.63f*gap) matched=j;
                if (matched<0) { safe=false; break; }
                counts[matched]++;
                hands |= 1<<matched;
            }
            for (int c:counts) if (c==1 || c>4) safe=false;
            if (!safe) continue;
            var proof = new ArrayList<ScoreRestEvent>();
            for (int j=0;j<4;j++) {
                if (counts[j]>0) continue;
                boolean half = j==2 && counts[3]==0;
                int at = releaseCenter(gray,w,h,mid,gap,x[2*j],half);
                int other = releaseCenter(raw,w,h,mid,gap,x[2*j],half);
                if (at<0 || other<0 || Math.abs(other-at)>.32f*gap) { safe=false; break; }
                proof.add(new ScoreRestEvent(m,(at-left)/span,(mid-gap*.28f)/h,gap*(half ? .55f : 2.8f)/h,
                        1,2,half ? 2 : 1));
                if (half) j++;
            }
            if (grace>0 && (proof.size()!=2 || beams!=8 || Math.abs(stems)!=8)) continue;
            if (!safe || proof.isEmpty() && (beams!=8 || hands!=15 || hand.size()!=8)) continue;
            for (var r:voices.rests())
                if (r.measureIndex()==m && (r.staffCount()!=2 || r.staffIndex()!=1 || r.isFullMeasure()
                        || proof.isEmpty())) safe=false;
            if (!safe) continue;
            if (adjusted==null) {
                adjusted=new ArrayList<>(notes);
                corrected=new ArrayList<>(voices.rests());
            }
            for (int i:run) {
                var n=notes.get(i);
                if (grace>0) n=n.withArticulations(n.articulations() & ~(NoteOrnament.GRACE|NoteOrnament.GRACE_SLASH));
                adjusted.set(i,n.withBeamDotsAndStem(1,0,n.stemDirection(),0).withLeadingRest(0).withFollowingRest(0));
            }
            for (int i:hand) {
                var n=notes.get(i);
                int j=0;
                while (j<3 && left+n.positionInMeasure()*span > x[j*2]+gap) j++;
                int rest=0;
                while (j+rest<3 && counts[j+rest+1]==0) rest++;
                adjusted.set(i,n.withBeamDotsAndStem(0,0,n.stemDirection(),1)
                        .withLeadingRest((hands & ((1<<j)-1))==0 ? j : 0).withFollowingRest(rest));
            }
            int owner=m;
            corrected.removeIf(r -> r.measureIndex()==owner);
            corrected.addAll(proof);
        }
        if (adjusted==null) return voices;
        corrected.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(adjusted,corrected);
    }

    static boolean plainPulse(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor()==1 && !ScoreNoteTiming.grace(n) && !n.tiedFromPrevious()
                && n.boundaryTies()==0 && !n.crossStaffBeam();
    }

    // A tall compact chord can lose a member under a ledger line. A nearby
    // complete grip nominates candidates only. Both images must contain the head.
    static void completePrintedGrips(List<DetectedNote> notes,Map<Integer,List<DetectedNote>> byBar,
            List<MeasureRegion> bars,byte[] gray,byte[] raw,int w,int h) {
        for (var entry:byBar.entrySet()) {
            int m=entry.getKey();
            if (m<0 || m>=bars.size() || entry.getValue().size()>24) continue;
            var bar=bars.get(m);
            for (int hand=0;hand<2;hand++) {
                var groups=new ArrayList<List<DetectedNote>>();
                for (int k=Math.max(0,m-2);k<=Math.min(m+2,bars.size()-1);k++) {
                    var candidates=byBar.get(k);
                    if (candidates==null || candidates.size()>24 || Math.abs(bar.top()-bars.get(k).top())*h>18) continue;
                    int lane=hand;
                    for (var d:candidates.stream().filter(n->n.event().staffIndex()==lane)
                            .sorted(Comparator.comparingDouble(n->n.head().centerX())).toList()) {
                        if (groups.isEmpty() || d.head().centerX()-groups.get(groups.size()-1).get(0).head().centerX()>.55f*d.staffGap())
                            groups.add(new ArrayList<>());
                        groups.get(groups.size()-1).add(d);
                    }
                }
                for (var target:groups) {
                    if (target.size()!=2 || target.get(0).event().measureIndex()!=m) continue;
                    target.sort(Comparator.comparingDouble(d->d.head().centerY()));
                    var a=target.get(0);
                    var b=target.get(1);
                    float gap=a.staffGap();
                    if (!plainPulse(a.event()) || !plainPulse(b.event()) || gap<9 || gap>14 || Math.abs(a.head().centerX()-b.head().centerX())>.27f*gap
                            || a.event().unbeamedDurationBeats()>1 || b.event().unbeamedDurationBeats()>1
                            || a.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || b.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
                    int x=Math.round((a.head().centerX()+b.head().centerX())*.5f);
                    for (var source:groups) {
                        if (source.size()!=3 || source.stream().anyMatch(d->!plainPulse(d.event())) || Math.abs(x-source.get(0).head().centerX())>28*gap) continue;
                        source.sort(Comparator.comparingDouble(d->d.head().centerY()));
                        int hi=source.get(0).event().staffStep(),mid=source.get(1).event().staffStep(),lo=source.get(2).event().staffStep();
                        if (hi-lo!=7 || hi-mid<2 || mid-lo<2 || Math.abs(source.get(0).staffGap()-gap)>.15f*gap) continue;
                        boolean fused=a.event().staffStep()==hi-1 && b.event().staffStep()==lo && hi-mid==2
                                && a.head().area()>1.37f*gap*gap;
                        int ix=a.event().staffStep()==hi && b.event().staffStep()==lo ? 1
                                : a.event().staffStep()==mid && b.event().staffStep()==lo ? 0
                                : a.event().staffStep()==hi && b.event().staffStep()==mid ? 2 : -1;
                        if (ix<0 && !fused) continue;
                        if (Math.abs((b.head().centerY()-source.get(2).head().centerY())
                                + (b.event().staffStep()-lo)*gap*.5f)>.38f*gap) continue;
                        int y=Math.round(source.get(fused?0:ix).head().centerY());
                        if (!filledGrip(gray,raw,w,h,x,y,gap)) continue;
                        if (fused) {
                            int other=Math.round(source.get(1).head().centerY());
                            if (!filledGrip(gray,raw,w,h,x,other,gap)) {
                                other--;
                                if (!filledGrip(gray,raw,w,h,x,other,gap)) continue;
                            }
                            notes.remove(a);
                            addPrintedAttack(notes,m,bar,w,h,mid,hand,gap,x,other,0,a.event().beamCount(),0);
                            var merged=notes.get(notes.size()-1);
                            notes.set(notes.size()-1,new DetectedNote(merged.event().withBeamDotsAndStem(
                                    a.event().beamCount(),a.event().augmentationDots(),a.event().stemDirection()),merged.head(),gap));
                        }
                        int beams=Math.min(a.event().beamCount(),b.event().beamCount());
                        addPrintedAttack(notes,m,bar,w,h,source.get(fused?0:ix).event().staffStep(),hand,gap,x,y,
                                beams==0?1:0,beams,0);
                        break;
                    }
                }
            }
        }
    }

    static boolean filledGrip(byte[] gray,byte[] raw,int w,int h,int x,int y,float gap) {
        if (x<gap || y<gap || x+gap>=w || y+gap>=h || gap<8 || gap>16) return false;
        int dx=Math.round(gap*.5f),dy=Math.round(gap*.35f),printed=0;
        for (int j=y-dy;j<=y+dy;j++) {
            int count=0;
            for (int i=x-dx;i<=x+dx;i++)
                if ((gray[j*w+i]&255)<130 && (raw[j*w+i]&255)<130) count++;
            if (count>=dx*1.52f) printed++;
        }
        return printed>=dy*1.6f;
    }

    static boolean compactFlat(byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float gap) {
        if (x<3*gap || y<2*gap || y+gap>=h || x>=w || gap<9 || gap>15) return false;
        for (int i=x-Math.round(2.12f*gap);i<x-1.52f*gap;i++) {
            int stem=0,empty=0,bowl=0;
            for (int j=y-Math.round(1.44f*gap);j<=y+.6f*gap;j++) {
                int at=j*w+i;
                if (labels[at]==OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[at]&255)<172 && (raw[at]&255)<172) stem++;
                for (int k=Math.round(.36f*gap);k<=.88f*gap;k++) {
                    if (labels[at+k]!=OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    if (j<y-.64f*gap) empty++;
                    if (j>=y-.5f*gap && (gray[at+k]&255)<170 && (raw[at+k]&255)<170) bowl++;
                }
            }
            if (stem>1.49f*gap && empty<gap*gap*.05f && bowl>.17f*gap*gap) return true;
        }
        return false;
    }

    static boolean compactFlagPair(byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float gap) {
        int adjust=Math.round(.18f*gap);
        return shortRestInk(labels,gray,raw,w,h,x,y,gap,true)
                || shortRestInk(labels,gray,raw,w,h,x,y-adjust,gap,true)
                || shortRestInk(labels,gray,raw,w,h,x,y+adjust,gap,true);
    }

    /** Opposing shafts can survive even if every hollow head was labelled as text.
     * Require the same short rest on both lines and at least two independent bowls
     * against each shaft. Test the far side of an upstem for a displaced second. */
    static void pairedHollowStacks(List<DetectedNote> notes,List<DetectedNote> a,List<DetectedNote> b,
            MeasureRegion bar,List<Staff> staffs,byte[] labels,byte[] gray,byte[] raw,int w,int h,float g) {
        if (a.size()!=2 || b.size()!=2) return;
        float first=a.get(0).head().centerX();
        for (var hand:List.of(a,b)) for (var d:hand)
            if (d.event().beamCount()==0 || Math.abs(d.head().centerX()-first)>.35f*g) return;
        var top=nearestHeadStaff(staffs,a.get(0).head().centerY());
        var bass=nearestHeadStaff(staffs,b.get(0).head().centerY());
        if (top==null || bass==null || top.index!=0 || bass.index!=1 || top.count!=2 || bass.count!=2
                || top.top<4*g || bass.bottom+3*g>=h || Math.abs(bass.gap-g)>.15f*g) return;
        int rest=Math.round(first+2.32f*g);
        for (var staff:List.of(top,bass))
            if (!shortRestInk(labels,gray,raw,w,h,rest,Math.round((staff.top+staff.bottom)*.5f),staff.gap,false)
                    && !shortRestInk(labels,gray,raw,w,h,rest,(int)((staff.top+staff.bottom)*.5f),staff.gap,false)) return;
        int x=0,best=0;
        for (int i=Math.round(first+4.8f*g);i<bar.right()*w-1.9f*g;i++) {
            int down=0,up=0;
            for (int j=0;j<3.5f*g;j++) {
                int p=(Math.round(top.top-.5f*g)+j)*w+i-Math.round(.83f*g);
                int q=(Math.round(bass.top-.75f*g)+j)*w+i+Math.round(.78f*g);
                if ((gray[p]&255)<180 && (raw[p]&255)<180) down++;
                if ((gray[q]&255)<180 && (raw[q]&255)<180) up++;
            }
            if (down>2.9f*g && up>2.45f*g && down+up>=best) { x=i; best=down+up; }
        }
        if (x==0) return;
        var found=new ArrayList<DetectedNote>();
        for (var staff:List.of(top,bass)) {
            int from=staff==top?6:-2,to=staff==top?13:7;
            int previous=from-2,count=0;
            for (int step=from;step<=to;step++) {
                int y=Math.round(staff.bottom-step*.5f*staff.gap);
                boolean second=step==previous+1;
                if (second && staff==top) continue;
                int cx=second?x+Math.round(1.19f*g):x;
                if (bowlVotes(gray,raw,w,h,cx,y,staff.gap)<8) continue;
                addPrintedAttack(found,a.get(0).event().measureIndex(),bar,w,h,step,staff.index,staff.gap,x,y,
                        2,0,staff==top?-1:1);
                previous=step;
                count++;
            }
            if (count<2 || count>4) return;
        }
        int peak=-1;
        for (int i=0;i<found.size();i++) if (found.get(i).event().staffIndex()==0) peak=i;
        var n=found.get(peak);
        if (compactFlat(labels,gray,raw,w,h,x,Math.round(n.head().centerY()),g))
            found.set(peak,new DetectedNote(n.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT),n.head(),g));
        notes.addAll(found);
    }

    static int bowlVotes(byte[] gray,byte[] raw,int w,int h,int x,int y,float g) {
        int votes=0;
        int radius=Math.round(g*.17f);
        for (int j=y-radius;j<=y+radius;j++) for (int i=x-radius;i<=x+radius;i++)
            if (diagonalBowl(gray,w,h,i,j,g,false) && diagonalBowl(raw,w,h,i,j,g,false)) votes++;
        return votes;
    }

    /** A flagged pickup often runs into a fermata and its hollow chord. Require
     * both rests, both attacks and an independently visible counter at every
     * repeated pitch. A downstem touching its flags can be a detached head alias. */
    static void restoreShortHolds(List<DetectedNote> notes,List<DetectedNote> a,List<DetectedNote> b,
            MeasureRegion bar,List<Staff> staffs,byte[] labels,byte[] gray,byte[] raw,int w,int h,float gap) {
        if (a.size()<2 || a.size()>6 || b.size()<2 || b.size()>6) return;
        float left=bar.left()*w,span=(bar.right()-bar.left())*w;
        float first=a.get(0).head().centerX();
        if (Math.abs(first-b.get(0).head().centerX())>gap*.45f || first-left>gap*2.6f || span>gap*15) return;
        var upper=nearestHeadStaff(staffs,a.get(0).head().centerY());
        var lower=nearestHeadStaff(staffs,b.get(0).head().centerY());
        if (upper==null || lower==null || upper.index!=0 || lower.index!=1 || upper.count!=2 || lower.count!=2) return;
        var pickup=new ArrayList<DetectedNote>();
        var flags=new ArrayList<DetectedNote>();
        float attack=0;
        for (var hand:List.of(a,b)) {
            float at=0;
            for (var d:hand) {
                if (d.head().centerX()-first<gap*.55f) continue;
                if (at==0) at=d.head().centerX();
                if (d.head().centerX()-at>gap*.56f) break;
                int x=Math.round(d.head().centerX()),y=Math.round(d.head().centerY());
                if (x<gap || y<gap || x+gap>=w || y+gap>=h) return;
                int solid=0;
                for (int j=y-3;j<=y+3;j++) for (int i=x-4;i<=x+4;i++)
                    if (labels[j*w+i]==OmrMeasurePostProcessor.NOTEHEAD) solid++;
                if (solid>=35 && d.event().beamCount()>=1) pickup.add(d);
                else if (solid==0 && d.event().beamCount()>=3) flags.add(d);
                else return;
            }
            if (at-first<gap*4.25f || at-first>gap*5.85f || attack>0 && Math.abs(at-attack)>gap*.4f) return;
            attack=at;
        }
        if (pickup.isEmpty() || pickup.size()>4 || pickup.stream().noneMatch(d->d.event().staffIndex()==0)
                || pickup.stream().noneMatch(d->d.event().staffIndex()==1)) return;
        int rest=Math.round((first+attack)*.5f);
        for (var staff:List.of(upper,lower))
            if (!compactFlagPair(labels,gray,raw,w,h,rest,Math.round((staff.top+staff.bottom)*.5f),staff.gap)) return;
        int start=Math.round(attack+gap*1.95f),end=Math.round(Math.min(attack+gap*3.12f,left+span-gap*1.75f));
        for (int x=start;x<=end;x++) {
            boolean valid=true;
            for (var d:pickup) {
                int y=Math.round(d.head().centerY());
                if (!diagonalBowl(gray,w,h,x,y,d.staffGap(),false) || !diagonalBowl(raw,w,h,x,y,d.staffGap(),false)) valid=false;
            }
            if (!valid) continue;
            var replaced=new ArrayList<DetectedNote>();
            for (var hand:List.of(a,b)) for (var d:hand) if (d.head().centerX()>attack+gap) {
                if (Math.abs(d.head().centerX()-x)>.52f*gap || d.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || pickup.stream().noneMatch(n->n.event().staffIndex()==d.event().staffIndex()
                        && Math.abs(n.head().centerY()-d.head().centerY())<gap*.35f)) valid=false;
                replaced.add(d);
            }
            if (!valid) continue;
            notes.removeAll(flags);
            notes.removeAll(replaced);
            for (var d:pickup) addPrintedAttack(notes,d.event().measureIndex(),bar,w,h,d.event().staffStep(),
                    d.event().staffIndex(),d.staffGap(),x,Math.round(d.head().centerY()),2,0,d.event().stemDirection());
            break;
        }
    }

    static void restoreStainedHolds(List<DetectedNote> notes, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || notes.size() < 6 || notes.size() > 8000) return;
        var bars = new HashMap<Integer,List<DetectedNote>>();
        for (var d : notes) {
            var e = d.event();
            if (e.staffCount() == 1 && e.staffStep() == 7 && e.stemDirection() == 0)
                bars.computeIfAbsent(e.measureIndex(), k -> new ArrayList<>());
        }
        if (bars.isEmpty()) return;
        for (var d : notes) {
            var row = bars.get(d.event().measureIndex());
            if (row != null) row.add(d);
        }
        var updates = new IdentityHashMap<DetectedNote, DetectedNote>();
        for (var row : bars.values()) {
            if (row.size() < 6 || row.size() > 7 || row.stream().anyMatch(n ->
                    n.event().staffCount() != 1 || n.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.event().augmentationDots() != 0 || n.event().tupletDivisor() != 1
                    || n.event().articulations() != 0 || n.event().beamCount() > 1
                    || n.event().unbeamedDurationBeats() > 1)) continue;
            row.sort(Comparator.comparingDouble(n -> n.head().centerX()));
            var upper = row.stream().filter(n -> n.event().staffStep() >= 7).toList();
            var lower = row.stream().filter(n -> n.event().staffStep() <= 3).toList();
            if (lower.size() != 4 || upper.size()+4 != row.size()
                    || upper.stream().anyMatch(n -> n.event().stemDirection() != 0
                            || n.event().tiedFromPrevious() || n.event().boundaryTies() != 0
                            || n.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
            var first = upper.get(0);
            var last = upper.get(upper.size()-1);
            float g = first.staffGap();
            if (last.event().staffStep() != 7 || Math.abs(last.head().centerX()-lower.get(1).head().centerX()) > .8f*g
                    || Math.abs(first.head().centerX()-lower.get(0).head().centerX()) > .8f*g) continue;
            if (lower.get(1).head().centerX() - lower.get(0).head().centerX() < 1.5f*g
                    || lower.get(2).head().centerX() - lower.get(1).head().centerX() < 1.5f*g
                    || lower.get(3).head().centerX() - lower.get(2).head().centerX() < 1.5f*g
                    || lower.get(1).event().beamCount() != 0 || lower.get(2).event().beamCount() != 0) continue;
            if (upper.size() == 2 && first.event().staffStep() != 8) continue;
            if (upper.size() == 3 && (first.event().staffStep()+upper.get(1).event().staffStep() != 16
                    || upper.get(1).head().centerX()-first.head().centerX() > .75f*g)) continue;
            int x = Math.round((first.head().centerX()+upper.get(upper.size()-2).head().centerX())*.5f);
            var frame = nearestHeadStaff(staffs, first.head().centerY());
            if (frame == null || frame.count != 1) continue;
            int y = Math.round(PrintedStaffDiscovery.staffRuleAt(frame, 0, x, w));
            if (Math.abs(y-first.head().centerY()) > .85f*g
                    || !stainedHold(gray, raw, w, h, x, y, Math.round(last.head().centerX()), g)) continue;
            int stems = 0;
            for (var d : lower) {
                int[] shaft = StemAttachmentEvidence.attachedRawStem(gray, w, h, d.head(), g,
                        Math.round(.18f*g), 170, 4, null, 1.8f);
                if (shaft != null && shaft[2] > 0) stems++;
            }
            if (stems < 2) continue;
            var e = FloatingTremoloPairs.floatingNote(first.event(), first.event(), 8, y/(float)h, 0)
                    .withBeamAndStem(0, 0, ScoreNoteEvent.DURATION_WHOLE);
            int dx = Math.round(.88f*g), dy = Math.round(.58f*g);
            var hold = new Component(Math.round(g*g), x-dx, x+dx, y-dy, y+dy, x, y);
            for (int i = 1; i < upper.size(); i++) updates.put(upper.get(i), null);
            updates.put(first, new DetectedNote(e, hold, g));
            for (var d : lower) if (d.event().beamCount() == 1)
                updates.put(d, new DetectedNote(d.event().withBeamAndStem(0, -1, 1), d.head(), d.staffGap()));
        }
        if (!updates.isEmpty()) {
            notes.replaceAll(n -> updates.getOrDefault(n, n));
            notes.removeIf(n -> n == null);
        }
    }

    /** A stain spanning two staff rules can generate an attack beside a split whole.
     * Require a broad closed upper rim in both images, detached debris above the
     * second patch and no independent shaft there. */
    static boolean stainedHold(byte[] gray, byte[] raw, int w, int h, int x, int y, int patch, float g) {
        if (g < 9 || g > 32 || !RasterEvidence.sameRaster(gray, raw) || gray == raw || gray.length != (long) w * h
                || x < 2*g || y < 3*g || y + 3*g >= h || patch + 2*g >= w
                || patch - x < 2.3f*g || patch - x > 5*g) return false;
        if (!closedUpperRim(gray, w, x, y, g) || !closedUpperRim(raw, w, x, y, g)) return false;
        boolean fleck = false;
        for (var c : PrintedTempoInk.scanCompleteComponents(gray, w, h,
                Math.round(patch - 1.35f*g), Math.round(patch + 1.35f*g),
                Math.round(y - 1.8f*g), y)) {
            if (c.width() >= .4f*g && c.width() <= 1.1f*g && c.height() >= .22f*g
                    && c.height() < .76f*g && c.area > .11f*g*g
                    && Math.abs((c.left+c.right)*.5f-patch) < .55f*g
                    && c.bottom < y - .15f*g && c.bottom > y - .9f*g) fleck = true;
        }
        if (!fleck) return false;
        int span = Math.round(g);
        for (int u = patch-span; u <= patch+span; u++) {
            int run = 0;
            for (int v = y - 2*span; v <= y + 2*span; v++) {
                run = (gray[v*w+u] & 255) < 155 ? run+1 : 0;
                if (run > 1.8f*g) return false;
            }
        }
        return true;
    }

    private static boolean closedUpperRim(byte[] ink, int w, int x, int y, float g) {
        int width = Math.round(.67f*g), radius = Math.round(.45f*g);
        for (int row = Math.round(y-.6f*g); row <= y-.08f*g; row++) {
            if ((ink[row*w+x-width]&255) >= 130 || (ink[row*w+x+width]&255) >= 130) continue;
            for (int col = x-radius; col <= x+radius; col++) {
                if ((ink[row*w+col]&255) < 132) continue;
                int up = row-1, down = row+1;
                while (up > y-g && (ink[up*w+col]&255) >= 100) up--;
                while (down < y+.23f*g && (ink[down*w+col]&255) >= 100) down++;
                if (up > y-g && down < y+.23f*g && down-up >= .18f*g) return true;
            }
        }
        return false;
    }

    private static boolean finiteQuarterRestContour(byte[] labels, byte[] ink, int width, Component glyph, float gap) {
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (w < gap * .65f || w > gap * 1.20f || h < gap * 2.6f || h > gap * 3.35f
                || glyph.area() < w * h * .39f) return false;
        int[] widest = new int[4], inkCount = new int[4], horizontalSum = new int[4];
        for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
            float phase = (y - glyph.minY() + .5f) / h;
            int band = phase <= .10f ? 0 : phase >= .20f && phase <= .39f ? 1
                    : phase >= .50f && phase <= .58f ? 2 : phase >= .63f && phase <= .80f ? 3 : -1;
            if (band < 0) continue;
            int row = y * width, hits = 0;
            for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
                if (labels[row + x] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (ink[row + x] & 255) >= 171) continue;
                hits++;
                horizontalSum[band] += x - glyph.minX();
            }
            inkCount[band] += hits;
            widest[band] = Math.max(widest[band], hits);
        }
        if (inkCount[0] < 3 || widest[0] > gap * .42f
                || inkCount[1] < gap * 2 || inkCount[3] < gap * 2
                || Math.min(widest[1], widest[3]) < gap * .63f
                || widest[2] > Math.min(widest[1], widest[3]) - gap * .19f) return false;
        return horizontalSum[1] / (float) inkCount[1] - horizontalSum[3] / (float) inkCount[3] > gap * .08f;
    }
}
