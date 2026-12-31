// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Recover independently flagged closing attacks in opposed compound voices. */
final class CompoundClosingVoices {
    private CompoundClosingVoices() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        score = belowSustain(score, inherited, gray, raw, w, h, rows);
        score = SlashedStemMarks.markedWholeTones(score, raw, gray, w, h, rows);
        if (gray == null || raw == null || gray == raw || gray.length != (long) w * h
                || raw.length != gray.length || rows.size() < 3 || score.rests().size() < 2
                || score.notes().size() > 4096) return score;
        var notes = score.notes();
        int pianoTop = MixedStaffBrace.independentBassLimit(rows, score, raw, gray, w, h);
        var context = score.clockContextSource();
        var blocked = new BitSet();
        var beams = score.beamSource().resolve();
        for (var group : beams.groups()) for (var col : group.columns()) col.owners().forEach(blocked::set);
        for (var col : beams.detachedColumns()) col.owners().forEach(blocked::set);
        var restored = new HashMap<Integer, ScoreNoteEvent>();
        for (var rest : score.rests()) {
            int bar = rest.measureIndex();
            if (bar < 0 || bar >= score.measures().size() || (bar == 0 && score.openingPickup())
                    || rest.staffCount() < 3 || rest.durationBeats() != .5
                    || rest.positionInMeasure() < .55f || rest.positionInMeasure() > .8f) continue;
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= bar) meter = change;
            var bounds = score.measures().get(bar);
            if (meter == null || meter.numerator() != 6 || meter.denominator() != 8
                    || bounds.cadenceQuarterBeats() != 0) continue;
            var frame = rows.stream().filter(r -> r.index() == rest.staffIndex() && r.count() == rest.staffCount()
                    && r.top() >= bounds.top() * h && r.bottom() <= bounds.bottom() * h).findFirst().orElse(null);
            if (frame == null || frame.gap() < 9 || frame.gap() > 24) continue;
            var lane = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == bar && n.staffIndex() == rest.staffIndex() && n.staffCount() == rest.staffCount())
                    lane.add(i);
            }
            if (lane.size() < 4 || lane.size() > 12) continue;
            int last = lane.stream().max(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()))
                    .orElse(-1);
            var n = notes.get(last);
            if (!plain(n, pianoTop) || blocked.get(last) || context.ownsNote(last)
                    || n.positionInMeasure() < .78f || n.positionInMeasure() - rest.positionInMeasure() < .08f)
                continue;
            float left = bounds.left() * w, span = (bounds.right() - bounds.left()) * w;
            float g = frame.gap(), aperture = Math.max(.026f, 1.25f * g / span);
            if (lane.stream().anyMatch(i -> i != last && n.positionInMeasure() - notes.get(i).positionInMeasure() < aperture)
                    || lane.stream().noneMatch(i -> notes.get(i).positionInMeasure() < rest.positionInMeasure() - .10f))
                continue;
            int x = Math.round(left + span * n.positionInMeasure()), y = Math.round(h * n.pageY());
            var a = new LoopedDownFlags.Ink(gray, w, h, g);
            var b = new LoopedDownFlags.Ink(raw, w, h, g);
            if (sharedEnding(a, x, y) && sharedEnding(b, x, y)) {
                restored.put(last, n.withBeamAndStem(1, -n.stemDirection(), 0));
            } else if (n.stemDirection() == 1 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.staffStep() >= 2 && n.octaveShift() == 0
                    && separateLowerEnding(a, x, y) && separateLowerEnding(b, x, y)) {
                int lowerY = y + a.dx(1);
                var lower = new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep() - 2,
                        n.staffIndex(), n.staffCount(), lowerY / (float) h, false)
                        .withBeamAndStem(1, -1, 0).withClef(n.clefBottomDiatonic());
                restored.put(last, lower);
            }
        }
        if (restored.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            edited.add(notes.get(i));
            owners.add(i);
            var second = restored.get(i);
            if (second == null) continue;
            edited.add(second);
            owners.add(-1);
        }
        return score.withNotes(edited, owners).withClockContextSource(context.afterNoteInsertions(owners));
    }

    private static boolean plain(ScoreNoteEvent n, int pianoTop) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.staffIndex() < pianoTop)
                && n.tupletDivisor() == 1
                && n.beamCount() == 1 && n.augmentationDots() == 0 && n.unbeamedDurationBeats() == 0
                && Math.abs(n.stemDirection()) == 1 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.articulations() == 0;
    }

    private static boolean sharedEnding(LoopedDownFlags.Ink ink, int x, int y) {
        return OpposedCompoundAttacks.attachedFlags(ink, x, y, -1) == 1
                && OpposedCompoundAttacks.attachedFlags(ink, x, y, 1) == 1
                && body(ink, x, y)
                && !body(ink, x, y - ink.dx(1)) && !body(ink, x, y + ink.dx(1));
    }

    private static boolean separateLowerEnding(LoopedDownFlags.Ink ink, int x, int y) {
        int lower = y + ink.dx(1);
        return OpposedCompoundAttacks.attachedFlags(ink, x, y, -1) == 1
                && OpposedCompoundAttacks.attachedFlags(ink, x, lower, 1) == 1
                && body(ink, x, y) && body(ink, x, lower)
                && !body(ink, x, y + ink.dx(.55))
                && !body(ink, x, lower + ink.dx(.64)) && !possibleAccidental(ink, x, lower);
    }
    // A newly admitted pitch cannot inherit the original head's accidental.
    private static boolean possibleAccidental(LoopedDownFlags.Ink ink, int x, int y) {
        int radius = ink.dx(.6);
        for (int u = x - ink.dx(2.6); u <= x - ink.dx(.82); u++) {
            int hits = 0;
            for (int v = y - radius; v <= y + radius; v++) if (ink.band(v, u - 1, u + 1, 130) > 0) hits++;
            if (hits >= .65 * (2 * radius + 1)) return true;
        }
        return false;
    }

    // One compact body has several rows of dark lateral ink beyond the thin shaft.
    // Ignore rows whose ink extends through the surrounding staff.
    private static boolean body(LoopedDownFlags.Ink ink, int x, int y) {
        int accepted = 0;
        for (int v = y - ink.dx(.26); v <= y + ink.dx(.26); v++) {
            if (ink.band(v, x - ink.dx(1.6), x + ink.dx(1.6), 132) >= ink.dx(2.1)) continue;
            if (ink.band(v, x - ink.dx(.66), x + ink.dx(.68), 104) >= ink.dx(.54)) accepted++;
        }
        return accepted >= ink.dx(.23);
    }

    // A stemless held chord can leave the moving voice and its rests entirely
    // below the five lines. Only accept a complete independent written bar.
    static ScorePageInterpretation belowSustain(ScorePageInterpretation page, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        if (gray == null || raw == null || gray.length != (long) w*h || gray.length != raw.length
                || page.notes().size() > 4096 || rows.isEmpty()) return page;
        var bars = new java.util.TreeSet<Integer>();
        for (var n : page.notes()) if (held(n) || upperQuarter(n)) bars.add(n.measureIndex());
        if (bars.isEmpty()) return page;
        for (var r : page.rests()) bars.remove(r.measureIndex());
        var changed = new java.util.HashSet<Integer>();
        var indices = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < page.notes().size(); i++) {
            int m = page.notes().get(i).measureIndex();
            if (bars.contains(m)) indices.computeIfAbsent(m, k -> new ArrayList<>()).add(i);
        }
        var edited = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        for (int bar : bars) {
            if (bar < 0 || bar >= page.measures().size() || bar == 0 && page.openingPickup()) continue;
            var meter = inherited;
            for (var change : page.meterChanges()) if (change.measureIndex() <= bar) meter = change;
            if (meter == null || meter.numerator() != 12 || meter.denominator() != 8) continue;
            var box = page.measures().get(bar);
            if (box.cadenceQuarterBeats() != 0) continue;
            var row = rows.stream().filter(s -> s.count() == 1 && s.top() >= box.top()*h
                    && s.bottom() <= box.bottom()*h).findFirst().orElse(null);
            if (row == null || !(row.gap() >= 8 && row.gap() <= 32)) continue;
            if (innerRest(edited, indices.get(bar), rests, box, row, gray, raw, w, h, bar)) continue;
            var moving = new ArrayList<Integer>();
            boolean valid = true;
            for (int i : indices.get(bar)) {
                var n = edited.get(i);
                if (n.measureIndex() != bar || held(n)) continue;
                if (!lowerAttack(n) || n.followingRestBeats() != 0) { valid = false; break; }
                moving.add(i);
            }
            if (!valid) {
                if (SlashedStemMarks.upperPause(edited, indices.get(bar), rests, box, row, gray, raw, w, h, bar))
                    continue;
                aboveSustain(edited, rests, changed, indices.get(bar), bar, box, row, gray, raw, w, h);
                continue;
            }
            if (moving.isEmpty() || moving.size() > 10) continue;
            moving.sort(java.util.Comparator.comparingDouble(i -> edited.get(i).positionInMeasure()));
            var a = lowerRests(gray, w, h, box, row, bar);
            if (a.isEmpty()) continue;
            var other = lowerRests(raw, w, h, box, row, bar);
            if (a.size() != other.size()) continue;
            for (int i = 0; i < a.size(); i++) {
                var one = a.get(i);
                var two = other.get(i);
                if (one.durationBeats() != two.durationBeats()
                        || Math.abs(one.positionInMeasure()-two.positionInMeasure())*(box.right()-box.left())*w > .3f*row.gap()
                        || Math.abs(one.pageY()-two.pageY())*h > .3f*row.gap()) valid = false;
            }
            if (!valid) continue;
            double total = 0;
            for (int i : moving) total += lowerValue(edited.get(i));
            for (var rest : a) total += rest.durationBeats();
            if (total != 6) continue;
            var candidate = new ArrayList<ScoreNoteEvent>();
            int r = 0;
            for (int i = 0; i < moving.size(); i++) {
                var n = edited.get(moving.get(i));
                float next = i+1 < moving.size() ? edited.get(moving.get(i+1)).positionInMeasure() : 1;
                float pause = 0;
                if (next - n.positionInMeasure() < .025f) valid = false;
                while (r < a.size() && a.get(r).positionInMeasure() < next) {
                    var rest = a.get(r++);
                    if (rest.positionInMeasure() - n.positionInMeasure() < .035f
                            || next - rest.positionInMeasure() < .025f) valid = false;
                    pause += rest.durationBeats();
                }
                candidate.add(pause == 0 ? n : n.withFollowingRest(pause));
            }
            if (!valid || r != a.size()) continue;
            var complete = new ArrayList<>(candidate);
            for (int i : indices.get(bar)) if (held(edited.get(i))) complete.add(edited.get(i));
            if (!Double.isFinite(lowerOnset(candidate.get(0),complete))) continue;
            for (int i = 0; i < moving.size(); i++) edited.set(moving.get(i), candidate.get(i));
            rests.addAll(a);
        }
        if (rests.size() == page.rests().size()) return page;
        return page.withRestTiming(edited, page.rests()).withRests(rests)
                .withClockContextSource(page.clockContextSource().withoutNoteObservations(changed).withRestCount(rests.size()));
    }

    // A ledger through an open head can black out its center. Require both
    // lobes off the rail, a stemless partner and the independent upper rests.
    private static void aboveSustain(ArrayList<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            java.util.Set<Integer> changed, List<Integer> indices, int bar, MeasureRegion box, PlayingTechniqueDetector.Staff row,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw) return;
        int first = -1, low = -1, attack = -1, count = 0;
        for (int i : indices) {
            var n = notes.get(i);
            if (++count > 12 || n.staffCount()!=1 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.tupletDivisor()!=1 || n.crossStaffBeam() || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious()) return;
            if (held(n)) first = i;
            else if (n.stemDirection()==0 && n.staffStep()<=-2 && n.staffStep()%2==0
                    && n.beamCount()==0 && n.augmentationDots()==1 && n.unbeamedDurationBeats()==1) {
                if (low>=0) return;
                low = i;
            } else if (n.stemDirection()==1 && n.staffStep()>=4 && n.positionInMeasure()>.4f) {
                if (attack<0) attack = i;
            } else return;
        }
        if (first<0 || low<0 || attack<0) return;
        var anchor = notes.get(first);
        var ledger = notes.get(low);
        float g = row.gap(), span = (box.right()-box.left())*w;
        int x = Math.round(box.left()*w + span*ledger.positionInMeasure());
        int y = Math.round(ledger.pageY()*h);
        if (Math.abs(anchor.positionInMeasure()-ledger.positionInMeasure())*span>.33f*g
                || Math.abs(y-row.bottom()+ledger.staffStep()*.5f*g)>.32f*g
                || !openLedger(gray,w,h,x,y,g) || !openLedger(raw,w,h,x,y,g)) return;
        var a = restsInStrip(gray,w,h,box,row,bar,true,false);
        var b = restsInStrip(raw,w,h,box,row,bar,true,false);
        if (a.size()!=2 || b.size()!=2 || Math.abs(a.get(0).positionInMeasure()-anchor.positionInMeasure())*span>g)
            return;
        for (int i=0; i<a.size(); i++) {
            var r = a.get(i);
            if (r.durationBeats()!=(i==0 ? 3 : 1.5) || b.get(i).durationBeats()!=r.durationBeats()
                    || Math.abs(r.positionInMeasure()-b.get(i).positionInMeasure())*span>.3f*g
                    || notes.get(attack).positionInMeasure()-r.positionInMeasure()<.04f) return;
        }
        var candidate = new ArrayList<ScoreNoteEvent>();
        var open = ledger.withBeamDotsAndStem(0,1,0,4);
        var entry = notes.get(attack).withLeadingRest(4.5f);
        for (int i : indices)
            candidate.add(i==low ? open : i==attack ? entry : notes.get(i));
        if (!Double.isFinite(upperOnset(entry,candidate))) return;
        notes.set(low,open);
        notes.set(attack,entry);
        int cx = Math.round(box.left()*w + span*anchor.positionInMeasure());
        int cy = Math.round(anchor.pageY()*h);
        if (count == 4 && anchor.articulations() == 0 && ledger.articulations() == 0
                && slashAbove(gray,w,h,cx,cy,g) && slashAbove(raw,w,h,cx,cy,g)) {
            int single = NoteOrnament.withTremolo(0,1);
            notes.set(first,anchor.withArticulations(single));
            notes.set(low,open.withArticulations(single));
        }
        changed.add(low);
        rests.addAll(a);
    }

    // A detached single rising stroke has clear corners on the other diagonal.
    static boolean slashAbove(byte[] pixels, int w, int h, int x, int y, float g) {
        if (x<g || x+g>=w || y<4*g || y>=h) return false;
        int side = Math.round(.36f*g), rise = Math.round(.19f*g), pad = Math.round(.50f*g);
        for (int distance = Math.round(1.7f*g); distance<=2.7f*g; distance++) {
            int p = (y-distance)*w+x;
            int left = p+rise*w-side, right = p-rise*w+side;
            if ((pixels[p]&255)<120 && (pixels[left]&255)<110 && (pixels[right]&255)<110
                    && (pixels[left-pad*w]&255)>165 && (pixels[right+pad*w]&255)>165
                    && (pixels[p-Math.round(.95f*g)]&255)>160 && (pixels[p+Math.round(.95f*g)]&255)>160)
                return true;
        }
        return false;
    }

    static boolean openLedger(byte[] ink, int w, int h, int x, int y, float g) {
        if (x<g || x+g>=w || y<g || y+g>=h) return false;
        int side = Math.round(.56f*g);
        for (int direction : new int[]{-1,1}) {
            boolean seen = false;
            for (int dy=Math.round(.17f*g); dy<=.4f*g; dy++) {
                int p = (y+dy*direction)*w+x;
                int center = 0;
                for (int dx=-2; dx<=2; dx++) center = Math.max(center, ink[p+dx]&255);
                int rim = Math.max(ink[p-side]&255,ink[p+side]&255);
                if (rim<132 && center>rim+50) seen = true;
            }
            if (!seen) return false;
        }
        return true;
    }

    static double upperOnset(ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        if (notes.size()<3 || notes.size()>12) return Double.NaN;
        int sustained = 0;
        double beat = 0, onset = Double.NaN;
        float previous = 0;
        for (var n : notes) {
            if (held(n)) {
                sustained++;
                continue;
            }
            if (n.staffCount()!=1 || n.stemDirection()!=1 || n.tupletDivisor()!=1 || n.followingRestBeats()!=0
                    || n.staffStep()<4 || n.positionInMeasure()-previous<.035f || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats()!=(previous==0 ? 4.5f : 0)) return Double.NaN;
            previous = n.positionInMeasure();
            beat += n.leadingRestBeats();
            if (n==target) onset = beat;
            beat += ScoreNoteTiming.writtenDurationBeats(n);
        }
        return sustained>=2 && beat==6 ? onset : Double.NaN;
    }

    private static boolean upperQuarter(ScoreNoteEvent n) {
        return n.staffCount()==1 && n.stemDirection()==1 && n.staffStep()>=3 && n.beamCount()==0
                && n.unbeamedDurationBeats()==1 && n.augmentationDots()==1 && n.tupletDivisor()==1;
    }

    // A continuous lower beam sequence can mask silence above. Its printed
    // attacks locate the missing upper pulse independently of justification.
    private static boolean innerRest(List<ScoreNoteEvent> notes, List<Integer> ids, List<ScoreRestEvent> rests,
            MeasureRegion box, PlayingTechniqueDetector.Staff row, byte[] gray, byte[] raw, int w, int h, int bar) {
        if (ids.size()<14 || ids.size()>32 || gray==raw) return false;
        float[] lower = new float[12];
        float g = row.gap(), span = (box.right()-box.left())*w;
        int count = 0;
        for (int i:ids) {
            var n = notes.get(i);
            if (n.staffCount()!=1 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.tupletDivisor()!=1 || n.crossStaffBeam()) return false;
            if (upperQuarter(n)) continue;
            if (n.stemDirection()>0 || n.beamCount()!=1 || n.augmentationDots()!=0 || n.staffStep()>2) return false;
            if (count>0 && Math.abs(n.positionInMeasure()-lower[count-1])*span<.4f*g) continue;
            if (count==12 || count>0 && n.positionInMeasure()<=lower[count-1]) return false;
            lower[count++] = n.positionInMeasure();
        }
        if (count!=12) return false;
        int pulses = 0;
        for (int i:ids) {
            var n = notes.get(i);
            if (!upperQuarter(n)) continue;
            int before = pulses;
            for (int j=0;j<4;j++) if (Math.abs(n.positionInMeasure()-lower[j*3])*span<.5f*g) pulses |= 1<<j;
            if (before==pulses) return false;
        }
        if ((pulses&9)!=9 || pulses==15) return false;
        var a = restsInStrip(gray,w,h,box,row,bar,true,true);
        var b = restsInStrip(raw,w,h,box,row,bar,true,true);
        if (a.size()!=1 || b.size()!=1) return false;
        var rest = a.get(0);
        int missing = (pulses&2)==0 ? 3 : 6;
        if (rest.durationBeats() != (pulses==9 ? 3 : 1.5)
                || rest.durationBeats()!=b.get(0).durationBeats()
                || Math.abs(rest.positionInMeasure()-b.get(0).positionInMeasure())*span>.3f*g
                || Math.abs(rest.positionInMeasure()-lower[missing])*span>.65f*g) return false;
        rests.add(rest);
        return true;
    }

    private static boolean held(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.stemDirection() == 0 && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 4 && n.augmentationDots() == 1
                && n.positionInMeasure() < .25f && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.tupletDivisor() == 1 && n.kind() == ScoreNoteEvent.Kind.PITCHED;
    }

    private static double lowerValue(ScoreNoteEvent n) {
        return n.beamCount() == 1 ? .5 : 1.5;
    }

    private static boolean lowerAttack(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.stemDirection() < 0
                && (n.beamCount() == 1 && n.staffStep() <= 1 && n.augmentationDots() == 0
                    || n.beamCount() == 0 && n.staffStep() <= 2 && n.augmentationDots() == 1
                        && n.unbeamedDurationBeats() == 1) && n.leadingRestBeats() == 0
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    static double lowerOnset(ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        if (!lowerAttack(target)) return Double.NaN;
        double total = 0, onset = 0;
        float first = 1, anchor = 1;
        ScoreNoteEvent opening = null, sustained = null;
        boolean silence = false;
        for (var n : notes) {
            if (held(n)) {
                if (n.positionInMeasure() < anchor) {
                    anchor = n.positionInMeasure();
                    sustained = n;
                }
                continue;
            }
            if (!lowerAttack(n)) return Double.NaN;
            if (n.positionInMeasure() < first) {
                first = n.positionInMeasure();
                opening = n;
            }
            if (n != target && Math.abs(n.positionInMeasure() - target.positionInMeasure()) < .025f)
                return Double.NaN;
            silence |= n.followingRestBeats() > 0;
            double span = lowerValue(n) + n.followingRestBeats();
            if (n.positionInMeasure() < target.positionInMeasure()) onset += span;
            total += span;
        }
        if (!silence || total != 6 || sustained == null || opening == null) return Double.NaN;
        // A downstem at the same pitch can be printed to the right of a hollow
        // whole head. Require its own dotted value and the intervening rest.
        boolean displaced = opening.staffStep() == sustained.staffStep() && lowerValue(opening) == 1.5
                && opening.followingRestBeats() == 3 && first > anchor && first-anchor < .13f;
        return displaced || Math.abs(first-anchor) < .035f ? onset : Double.NaN;
    }

    // Project only the strip under this bar. A quarter has two changes of
    // direction and a hooked foot. A hanging block needs its own ledger.
    static List<ScoreRestEvent> lowerRests(byte[] pixels, int w, int h, MeasureRegion box,
            PlayingTechniqueDetector.Staff row, int bar) {
        return restsInStrip(pixels, w, h, box, row, bar, false, false);
    }

    private static List<ScoreRestEvent> restsInStrip(byte[] pixels, int w, int h, MeasureRegion box,
            PlayingTechniqueDetector.Staff row, int bar, boolean above, boolean onStaff) {
        float g = row.gap(), base = above ? row.top() : row.bottom();
        float start = box.left()*w, span = (box.right()-box.left())*w;
        int top = Math.round(base + (onStaff ? -1.9f : above ? -3.2f : .3f)*g);
        int end = Math.round(base + (onStaff ? 1.36f : above ? .45f : 3.4f)*g);
        int first = Math.round(start), last = Math.round(start + span);
        if (first < 0 || last > w || top < 0 || end >= h || !(span > 4*g)) return List.of();
        var result = new ArrayList<ScoreRestEvent>();
        int left = first, lo = end, hi = top;
        int lastRest = -1;
        for (int x = first; x <= last; x++) {
            boolean dark = false;
            if (x < last) for (int y = top; y <= end; y++) {
                if ((pixels[y*w+x]&255) >= 144) continue;
                dark = true;
                lo = Math.min(y, lo);
                hi = Math.max(y, hi);
            }
            if (dark) continue;
            int width = x-left, height = hi-lo+1;
            double beats = 0;
            if (width >= .75f*g && width <= 1.45f*g && height >= 1.95f*g && height <= 2.95f*g
                    && lo > top && hi < end) {
                double[] centers = new double[height];
                int widest = 0;
                for (int y = lo; y <= hi; y++) {
                    int hits = 0, sum = 0;
                    for (int u = left; u < x; u++) if ((pixels[y*w+u]&255) < 144) {
                        sum += u-left;
                        hits++;
                    }
                    widest = Math.max(widest,hits);
                    centers[y-lo] = (double) sum / hits;
                }
                if (widest >= .54f*g && quarterTurns(centers,g)) beats = 1;
            } else if (onStaff && width >= 1.25f*g && width <= 1.9f*g && height >= .48f*g
                    && height <= .83f*g && Math.abs(hi-base)<.17f*g) {
                int hits = 0;
                for (int y=lo; y<=hi; y++) for (int u=left; u<x; u++)
                    if ((pixels[y*w+u]&255)<144) hits++;
                if (hits>=.75f*width*height) beats = 2;
            } else if (width >= 1.8f*g && width <= 3.1f*g && height >= .58f*g && height <= 1.15f*g) {
                // A half rest sits on a rail, while a whole rest hangs below it.
                int upper = 0, lower = 0, middle = 0;
                for (int y = lo; y <= hi; y++) {
                    int hits = 0;
                    for (int u = left; u < x; u++) if ((pixels[y*w+u]&255) < 144) hits++;
                    if (y-lo < height*.4) upper = Math.max(upper,hits);
                    else if (y-lo >= height*.6) lower = Math.max(lower,hits);
                    if (hits >= .48f*width) middle++;
                }
                if (middle >= .65f*height) {
                    if (upper >= .9f*width && lower < .84f*width && Math.abs(lo-base-g) < .34f*g) beats = 4;
                    if (lower >= .9f*width && upper < .84f*width
                            && Math.abs(hi-base-Math.round((hi-base)/g)*g) < .25f*g) beats = 2;
                }
            } else if (lastRest >= 0 && left-lastRest <= 1.4f*g && left-lastRest >= .15f*g
                    && width >= .26f*g && width <= .66f*g && height >= .25f*g && height <= .65f*g
                    && Math.abs(width-height) < .24f*g) {
                var prior = result.get(result.size()-1);
                int hits = 0;
                for (int y = lo; y <= hi; y++) for (int u = left; u < x; u++)
                    if ((pixels[y*w+u]&255) < 144) hits++;
                if ((prior.durationBeats() == 1 || prior.durationBeats() == 2)
                        && hits > width*height*.5 && Math.abs((hi+lo)*.5f-prior.pageY()*h) <= .44f*g)
                    result.set(result.size()-1,new ScoreRestEvent(bar,prior.positionInMeasure(),
                            prior.pageY(),prior.pageHeight(),0,1,prior.durationBeats()*1.5));
            }
            if (width > 0) lastRest = -1;
            if (beats > 0) {
                result.add(new ScoreRestEvent(bar, ((left+x-1)*.5f-start)/span,
                        (lo+hi)*.5f/h, (float)height/h, 0, 1, beats));
                lastRest = x;
            }
            left = x+1;
            lo = end;
            hi = top;
        }
        return result;
    }

    static boolean quarterTurns(double[] center, float gap) {
        int h = center.length;
        double peak = 0, valley = gap*2, hook = 0;
        for (int i = 0; i < h; i++) {
            if (!Double.isFinite(center[i])) return false;
            if (i >= h*.15 && i <= h*.4) peak = Math.max(peak,center[i]);
            if (i >= h*.45 && i <= h*.63) valley = Math.min(valley,center[i]);
            if (i >= h*.58 && i <= h*.8) hook = Math.max(hook,center[i]);
        }
        return peak-Math.min(center[0],center[1]) >= gap*.10 && peak-valley >= gap*.27
                && hook-valley >= gap*.045 && hook-center[h-2] >= gap*.14;
    }
}
