// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A sustained cross-staff chord and a separate bass voice can survive as stems with open outlines. */
final class HollowStemPairs {
    private HollowStemPairs() {}
    private record Head(int staff, int step, int y) {}
    record Grid(float bottom, float gap) {}

    static ScorePageInterpretation restore(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var recovered = apply(score, source, width, height, staffs);
        if (recovered == score) return score;
        var corrected = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (var n : recovered.notes()) {
            if (n.staffIndex() != 0 || n.unbeamedDurationBeats() != 2) continue;
            var bar = score.measures().get(n.measureIndex());
            int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width);
            var staff = staffs.get(0);
            if (x < 4 * staff.gap() || x + 4 * staff.gap() >= width) continue;
            var grid = locate(source, width, height, x, staff);
            if (grid != null) corrected.add(new PlayingTechniqueDetector.Staff(
                    grid.bottom - 4 * grid.gap, grid.bottom, grid.gap, 0, 2));
        }
        corrected.addAll(staffs);
        return PrintedBarlineTies.apply(recovered, gray, source, width, height, corrected);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 2 || staffs.get(0).index() != 0 || staffs.get(1).index() != 1
                || score.measures().size() < 2 || score.measures().size() > 128 || score.notes().size() > 1024
                || width <= 0 || height <= 0 || gray == null || gray.length != (long)width * height
                || width < 2L * height || score.meterChanges().size() != 1
                || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).quarterBeats() != 2) return score;
        var notes = score.notes();
        int count = score.measures().size();
        int[] owner = new int[count];
        java.util.Arrays.fill(owner, -1);
        boolean treble = false, bass = false;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int m = n.measureIndex();
            if (m < 0 || m >= count || n.staffCount() != 2) return score;
            if (n.staffIndex() == 0 && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE) treble = true;
            else if (n.staffIndex() == 1 && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS) bass = true;
            else return score;
            owner[m] = owner[m] == -1 && n.staffIndex() == 1 && n.beamCount() == 0
                    && n.augmentationDots() == 0 && n.articulations() == 0 && !n.tiedFromPrevious()
                    && n.boundaryTies() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && !n.crossStaffBeam() && n.octaveShift() == 0 && n.tupletDivisor() == 1
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && n.harmonicSemitones() == 0 && n.openStringTouch() == null && !ScoreNoteTiming.grace(n)
                    && n.positionInMeasure() < .4f ? i : -2;
        }
        if (!treble || !bass) return score;
        for (var r : score.rests()) if (r.measureIndex() >= 0 && r.measureIndex() < count) owner[r.measureIndex()] = -2;
        var partial = continuedPair(score, gray, width, height, staffs);
        if (partial != score) return partial;
        var replacements = new java.util.HashMap<Integer, List<Head>>();
        for (int i = 1; i < count; i++) {
            if (owner[i - 1] < 0 || owner[i] < 0
                    || !WrittenThreeBeatSpans.sameRow(score.measures().get(i - 1), score.measures().get(i))) continue;
            var a = read(score, owner[i - 1], gray, width, height, staffs);
            var b = read(score, owner[i], gray, width, height, staffs);
            if (a == null || b == null || a.size() != b.size()) continue;
            boolean agree = true;
            for (int k = 0; k < a.size(); k++) {
                if (a.get(k).staff != b.get(k).staff || a.get(k).step != b.get(k).step) agree = false;
            }
            if (agree) {
                replacements.put(owner[i - 1], a);
                replacements.put(owner[i], b);
            }
        }
        if (replacements.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var heads = replacements.get(i);
            var n = notes.get(i);
            if (heads == null) {
                edited.add(n);
                owners.add(i);
                continue;
            }
            for (int j = 0; j < heads.size(); j++) {
                var h = heads.get(j);
                edited.add(new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), h.step, h.staff, 2,
                        (float) h.y / height, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                        .withStemDirection(j < heads.size() - 2 ? 1 : -1)
                        .withClef(h.staff == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS));
                owners.add(-1);
            }
        }
        return score.withNotes(edited, owners)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    // An intact half on each staff can leave just a tied fragment on the next system column.
    // Keep both original owners and require both sets of outlines and shafts.
    private static ScorePageInterpretation continuedPair(ScorePageInterpretation score, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=score.notes();
        float gap=staffs.get(0).gap();
        if (!(gap>=12 && gap<=32)) return score;
        for (int k=2;k<notes.size();k++) {
            var tail=notes.get(k);
            if (!tail.tiedFromPrevious() || tail.staffIndex()!=1 || tail.stemDirection()!=0
                    || tail.unbeamedDurationBeats()!=1 || !plain(tail)) continue;
            int m=tail.measureIndex();
            if (m<=0 || m>=score.measures().size() || k+1<notes.size() && notes.get(k+1).measureIndex()==m
                    || k>2 && notes.get(k-3).measureIndex()==m-1
                    || score.rests().stream().anyMatch(r -> r.measureIndex()==m || r.measureIndex()==m-1)) continue;
            int u=notes.get(k-1).staffIndex()==0?k-1:k-2, b=2*k-3-u;
            var upper=notes.get(u);
            var bass=notes.get(b);
            if (upper.measureIndex()!=m-1 || bass.measureIndex()!=m-1 || upper.staffIndex()!=0 || bass.staffIndex()!=1
                    || upper.stemDirection()!=1 || bass.stemDirection()!=1 || !plain(upper) || !plain(bass)
                    || bass.staffStep()!=tail.staffStep() || bass.tiedFromPrevious() || upper.tiedFromPrevious()
                    || bass.unbeamedDurationBeats()!=2 || upper.unbeamedDurationBeats()!=2
                    || score.clockContextSource().ownsNote(u) || score.clockContextSource().ownsNote(b)
                    || score.clockContextSource().ownsNote(k)) continue;
            var a=score.measures().get(m-1); var z=score.measures().get(m);
            if (!WrittenThreeBeatSpans.sameRow(a,z)
                    || Math.abs(upper.positionInMeasure()-bass.positionInMeasure())*(a.right()-a.left())*w>.4f*gap) continue;
            var first=read(score,b,ink,w,h,staffs);
            if (first==null || first.get(0).step!=upper.staffStep() || first.get(1).step!=bass.staffStep()
                    || Math.abs(first.get(0).y-upper.pageY()*h)>.35f*gap
                    || Math.abs(first.get(1).y-bass.pageY()*h)>.35f*gap) continue;
            int center=Math.round((z.left()+tail.positionInMeasure()*(z.right()-z.left()))*w);
            for (int j=0;j<=Math.round(.42f*gap)*2;j++) {
                int x=center+(j%2==0?j/2:-(j+1)/2);
                var next=readAt(z,x,ink,w,h,staffs);
                if (next==null || next.size()!=first.size() || Math.abs(next.get(1).y-tail.pageY()*h)>.35f*gap) continue;
                boolean same=true;
                for(int t=0;t<first.size();t++) if(next.get(t).step!=first.get(t).step || next.get(t).staff!=first.get(t).staff) same=false;
                if (!same) continue;
                var result=new ArrayList<ScoreNoteEvent>();
                var owners=new ArrayList<Integer>();
                for(int i=0;i<notes.size();i++) {
                    if(i<k-2 || i>k) { result.add(notes.get(i)); owners.add(i); continue; }
                    if(i==k-1) continue;
                    var heads=i==k?next:first;
                    float pos=i==k?(x/(float)w-z.left())/(z.right()-z.left()):bass.positionInMeasure();
                    for(int t=0;t<heads.size();t++){
                        var head=heads.get(t);
                        result.add(new ScoreNoteEvent(i==k?m:m-1,pos,head.step,head.staff,2,head.y/(float)h,
                                i==k && t==1,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2)
                                .withStemDirection(t<heads.size()-2?1:-1)
                                .withClef(head.staff==0?ScoreNoteEvent.CLEF_TREBLE:ScoreNoteEvent.CLEF_BASS));
                        owners.add(t==1?(i==k?k:b):i!=k && t==0?u:-1);
                    }
                }
                return score.withNotes(result,owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
            }
        }
        return score;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.positionInMeasure()<.4f && n.beamCount()==0 && n.augmentationDots()==0 && n.articulations()==0
                && n.boundaryTies()==0 && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !n.crossStaffBeam() && n.octaveShift()==0 && n.tupletDivisor()==1
                && n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.harmonicSemitones()==0 && n.openStringTouch()==null && n.leadingRestBeats()==0
                && n.followingRestBeats()==0;
    }

    private static List<Head> read(ScorePageInterpretation score, int owner, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var n = score.notes().get(owner);
        var bar = score.measures().get(n.measureIndex());
        int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width);
        return readAt(bar,x,gray,width,height,staffs);
    }
    private static List<Head> readAt(MeasureRegion bar,int x,byte[] gray,int width,int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        float gap = staffs.get(0).gap();
        if (bar.cadenceQuarterBeats() != 0 || !Float.isFinite(gap) || gap < 12 || gap > 32 || x < 4 * gap || x + 4 * gap >= width) return null;
        var heads = new ArrayList<Head>();
        for (var staff : staffs) {
            float g = staff.gap();
            if (!Float.isFinite(g) || x < 4 * g || x + 4 * g >= width || staff.count() != 2 || Math.abs(g - gap) > gap * .35f) return null;
            var grid = locate(gray, width, height, x, staff);
            if (grid == null) return null;
            float bottom = grid.bottom;
            g = grid.gap;
            // Only a peak isolated from both adjacent staff positions can identify a head.
            int[] votes = new int[19];
            for (int step = 11; step >= -5; step--) {
                int y = Math.round(bottom - step * g / 2);
                if (y < g + 1 || y + g + 1 >= height) continue;
                votes[step + 6] = open(gray, width, x, y, g);
            }
            for (int step = 11; step >= -5; step--) {
                int value = votes[step + 6];
                if (value == 0 || value < votes[step + 5] || value < votes[step + 7]) continue;
                if (value == votes[step + 5] || value == votes[step + 7]) return null;
                heads.add(new Head(staff.index(), step, Math.round(bottom - step * g / 2)));
            }
            if (staff.index() == 0 && heads.size() != 1) return null;
        }
        int k = heads.size();
        if (k < 4 || k > 7 || heads.get(k - 2).step - heads.get(k - 1).step != 7) return null;
        if (!shaft(gray, width, x, gap, 1, heads.get(0).y, heads.get(k - 3).y)
                || !shaft(gray, width, x, gap, -1, heads.get(k - 2).y, heads.get(k - 1).y)) return null;
        return heads;
    }

    private static Grid locate(byte[] g, int w, int h, int x, PlayingTechniqueDetector.Staff staff) {
        return locate(g, w, h, x, staff, 2.3f);
    }

    static Grid locate(byte[] g, int w, int h, int x, PlayingTechniqueDetector.Staff staff, float support) {
        // Refit the local line grid. A displaced staff changes every note in a stack.
        float gap = staff.gap();
        var lines = new ArrayList<Float>();
        int first = -1;
        for (int y = Math.max(0, Math.round(staff.top() - 1.4f * gap));
                y < h && y <= staff.bottom() + 1.8f * gap; y++) {
            int ink = 0;
            for (int i = Math.round(1.3f * gap); i < 3.3f * gap; i++) {
                if ((g[y * w + x + i] & 255) < 155) ink++;
                if ((g[y * w + x - i] & 255) < 155) ink++;
            }
            if (ink > support * gap) {
                if (first < 0) first = y;
            } else if (first >= 0) {
                lines.add((first + y - 1) * .5f);
                first = -1;
            }
        }
        if (lines.size() != 5) return null;
        float spacing = (lines.get(4) - lines.get(0)) * .25f;
        if (Math.abs(spacing - gap) > .25f * gap) return null;
        for (int i = 1; i < 4; i++)
            if (Math.abs(lines.get(i) - lines.get(0) - i * spacing) > .15f * spacing) return null;
        return new Grid(lines.get(4), spacing);
    }

    static boolean shaft(byte[] g, int w, int x, float gap, int sign, int start, int end) {
        if (end - start < 2 * gap) return false;
        for (int d = Math.round(.4f * gap); d <= gap * .77f; d++) {
            int ink = 0;
            for (int y = start; y < end; y++) {
                int at = y * w + x + d * sign;
                if (Math.min(g[at] & 255, Math.min(g[at - 1] & 255,g[at + 1] & 255)) < 155) ink++;
            }
            if (ink >= (end - start) * .8f) return true;
        }
        return false;
    }

    static int open(byte[] g, int w, int x, int y, float gap) {
        // Compare the two oblique rims against the open center. Allow both
        // near-parallel and rounded outlines and a small registration error.
        int best = 0;
        for (int contour = 0; contour < 2; contour++) for (int dx = -Math.round(gap * .20f); dx <= gap * .20f; dx++) {
            for (int dy = -Math.round(gap * .18f); dy <= gap * .18f; dy++) {
                int rim = 0, center = 0;
                for (int u = -4; u <= 4; u++) {
                    int col = x + dx + Math.round(u * gap / 10);
                    for (int side = -1; side <= 1; side += 2) {
                        float rimY = contour == 0 ? 4.2f : 4f - .06f * u * u;
                        int outer = y + dy + Math.round((rimY * side - .63f * u) * gap / 10);
                        int inner = y + dy + Math.round((.65f * side - .63f * u) * gap / 10);
                        if ((g[outer * w + col] & 255) < 155) rim++;
                        if ((g[inner * w + col] & 255) < 155) center++;
                    }
                }
                if (rim >= 14 && rim - center >= 10) best = Math.max(best, rim - center);
            }
        }
        return best;
    }
}
