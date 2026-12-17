// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Reads detached above-staff digits where written beams or an established bow fix their owner. */
final class UpperFingeringRecovery {
    private UpperFingeringRecovery() {}

    record Glyph(int digit, int left, int top, int right, int bottom) {}
    record Proof(int owner, Glyph glyph) {}

    static List<PrintedFingeringDigits.Mark> capture(ScorePageInterpretation score,
            byte[] raw, byte[] gray, int width, int height) {
        return proofs(score, raw, gray, width, height).stream()
                .map(p -> new PrintedFingeringDigits.Mark(
                        p.owner(), p.glyph().digit(), PrintedFingeringDigits.Placement.ABOVE))
                .toList();
    }

    static List<Proof> proofs(ScorePageInterpretation score, byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        if (raw == null || gray == null || raw == gray || raw.length != (long) width * height
                || raw.length != gray.length || notes.size() > 2048) return List.of();
        var out = new ArrayList<Proof>();
        for (int first = 0; first < notes.size();) {
            int measure = notes.get(first).measureIndex(), end = first + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == measure) end++;
            var row = notes.subList(first, end);
            if (measure >= 0 && measure < score.measures().size()) {
                var bar = score.measures().get(measure);
                float gap = (bar.bottom() - bar.top()) * height / 8.2f;
                if (gap >= 11 && gap <= 24) {
                    if (descendingPairs(row)) {
                        for (int slot : new int[]{5, 9, 13}) {
                            var n = row.get(slot);
                            float lo = n.stemDirection() > 0 ? 4.45f : .93f;
                            float hi = n.stemDirection() > 0 ? 5.35f : 1.65f;
                            retain(out, first + slot, n, bar, gap, lo, hi, 2, raw, gray, width, height);
                        }
                    } else if (ascendingTriplets(row)) {
                        var n = row.get(0);
                        boolean downBow = n.stemDirection() > 0 && score.techniqueChanges().stream().anyMatch(t ->
                                t.measureIndex() == n.measureIndex() && t.positionInMeasure() == n.positionInMeasure()
                                && t.staffIndex() == n.staffIndex() && t.technique() == ScoreTechniqueChange.DOWN_BOW
                                && t.placement() == ScoreTechniqueChange.BowPlacement.ABOVE);
                        if (downBow) retain(out, first, n, bar, gap, 5.9f, 6.8f, 2, raw, gray, width, height);
                        for (int slot = 0; slot < row.size(); slot++) {
                            var head = row.get(slot);
                            if (head.stemDirection() < 0) retain(out, first + slot, head, bar, gap,
                                    .72f, 2.25f, 0, raw, gray, width, height);
                        }
                    }
                }
            }
            first = end;
        }
        return List.copyOf(out);
    }

    private static boolean descendingPairs(List<ScoreNoteEvent> row) {
        if (row.size() != 16) return false;
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (!eligible(n) || n.tupletDivisor() != 1
                    || n.beamCount() < 2 || n.beamCount() > 3
                    || n.augmentationDots() != (i % 2 == 0 ? 1 : 0)
                    || i > 0 && n.staffStep() - row.get(i-1).staffStep() != (i % 2 == 0 ? 1 : -2))
                return false;
        }
        return true;
    }

    private static boolean ascendingTriplets(List<ScoreNoteEvent> row) {
        if (row.size() != 12) return false;
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (!eligible(n) || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2
                    || n.beamCount() != (i % 3 == 1 ? 2 : 1)
                    || n.augmentationDots() != (i % 3 == 0 ? 1 : 0)
                    || i > 0 && n.staffStep() - row.get(i-1).staffStep() != 1
                            && (i < 10 || n.staffStep() - row.get(i-1).staffStep() != -1)) return false;
        }
        return true;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.staffCount() == 1 && !n.crossStaffBeam() && n.stemDirection() != 0
                && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static void retain(List<Proof> proofs, int owner, ScoreNoteEvent n, MeasureRegion bar,
            float gap, float lo, float hi, int target, byte[] raw, byte[] gray, int width, int height) {
        float x=FingeringStaffRuleEvidence.fingeringHeadX(bar,n,width), y=n.pageY()*height;
        var a = read(raw, width, height, x, y, gap, lo, hi, target);
        if (a == null) return;
        var b = read(gray, width, height, x, y, gap, lo, hi, target);
        if (b != null && a.digit == b.digit && Math.abs(a.left-b.left) <= 1 && Math.abs(a.right-b.right) <= 1
                && Math.abs(a.top-b.top) <= 1 && Math.abs(a.bottom-b.bottom) <= 1) proofs.add(new Proof(owner, a));
    }

    private static Glyph read(byte[] ink, int width, int height, float x, float y,
            float gap, float lo, float hi, int target) {
        int l=Math.round(x-.82f*gap), r=Math.round(x+.82f*gap);
        int t=Math.round(y-(hi+1.60f)*gap), b=Math.round(y-(lo-.12f)*gap);
        if (l<0 || r>=width || t<0 || b>=height) return null;
        Glyph found=null;
        var known = new BitSet();
        for (var c : RawNumeralComponents.captureLongWindow(ink,width,height,l,t,r,b,165).components()) {
            int cw=c.right-c.left+1, ch=c.bottom-c.top+1;
            if (c.left<=l || c.right>=r || c.top<=t || c.bottom>=b
                    || cw < gap*.56f || cw > gap*1.13f || ch < gap*.97f || ch > gap*1.43f
                    || c.size() < cw*ch*.38f || Math.abs((c.left+c.right)*.5f-x) > gap*.27f
                    || y-c.bottom < lo*gap || y-c.bottom > hi*gap) continue;
            var fit=JoinedDigitTemplates.inspect(ink,width,height,known,c.left,c.top,c.right,c.bottom,()->{});
            if (fit==null) continue;
            int digit=fit.digit();
            if (target==2) {
                if (fit.scores()[2]!=fit.best() || fit.best() < .60f || fit.best()-fit.runner() < .027f) continue;
                digit=2;
            } else if (digit!=1 && digit!=4 && digit!=3) {
                if (!FingeringThreeInk.proves(ink,width,known,c.left,c.top,c.right,c.bottom,fit)
                        || !FingeringThreeInk.opening(ink,width,known,c.left,c.top,cw,ch,.54f,.84f)) continue;
                digit=3;
            }
            if (found!=null) return null;
            found=new Glyph(digit,c.left,c.top,c.right,c.bottom);
        }
        return found;
    }
}
