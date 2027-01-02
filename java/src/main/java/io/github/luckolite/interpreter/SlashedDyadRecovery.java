// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class SlashedDyadRecovery {
    private SlashedDyadRecovery() {}

    /**
     * Tremolo strokes cross both sides of a stem. A fragmented mask may join two strokes into a
     * plausible small head; the repeated short raw bands and the larger head owning that stem
     * distinguish them from a chord.
     */
    static void restoreSlashedDyads(List<DetectedNote> heads, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] ink, int w, int h) {
        ownDisplacedDownstems(heads, notes, ink, w, h);
        for (int i = 1; i + 3 < heads.size(); i++) {
            var upper = notes.get(i);
            if (upper.staffCount() != 1 || upper.beamCount() != 0 || upper.unbeamedDurationBeats() != 1
                    || upper.stemDirection() != 1 || upper.tupletDivisor() != 1 || upper.augmentationDots() != 0)
                continue;
            var prior = notes.get(i - 1);
            if (prior.measureIndex() != upper.measureIndex() || prior.stemDirection() != 1
                    || prior.beamCount() != 0 || prior.unbeamedDurationBeats() != 1
                    || NoteOrnament.tremoloBeams(prior.articulations()) != 1 || prior.tupletDivisor() != 1)
                continue;
            var next = notes.get(i + 1);
            if (next.measureIndex() != upper.measureIndex() || next.beamCount() != 1
                    || next.stemDirection() != -1 || Math.abs(next.staffStep() - upper.staffStep()) != 1) continue;
            float gap = heads.get(i).staffGap();
            var here = heads.get(i).head();
            var before = heads.get(i - 1).head();
            float offset = heads.get(i + 1).head().centerX() - here.centerX();
            if (offset < 1.3f*gap || offset > 2.5f*gap || here.centerX() - before.centerX() < 3*gap
                    || !StemStrokeEvidence.printedDot(labels, ink, w, h, Math.round(here.centerX()), Math.round(here.centerY()), gap)
                    || !StemStrokeEvidence.printedDot(labels, ink, w, h, Math.round(before.centerX()), Math.round(before.centerY()), gap))
                continue;
            notes.set(i - 1, prior.withBeamDotsAndStem(0, 1, 1, 1));
            notes.set(i, upper.withBeamDotsAndStem(0, 1, 1, 1));
        }
        for (int i = 0; i < heads.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 1 || n.stemDirection() != -1 || n.beamCount() > 1
                    || n.tupletDivisor() != 1 || n.augmentationDots() > 1 || n.unbeamedDurationBeats() > 1
                    || n.crossStaffBeam() || n.articulations() != 0 && n.articulations() != NoteOrnament.withTremolo(0, 1)) continue;
            var low = heads.get(i);
            float g = low.staffGap();
            int x = Math.round(low.head().centerX()), y = Math.round(low.head().centerY());
            if (!StemStrokeEvidence.printedDot(labels, ink, w, h, x, y, g)
                    || !StemStrokeEvidence.singleDownCut(ink, w, h, x, y, g)) continue;
            int mate = -1, melody = -1;
            for (int j = Math.max(0, i-4); j <= Math.min(i+4, heads.size()-1); j++) {
                if (i == j || Math.abs(heads.get(j).head().centerX() - x) > .23f * g) continue;
                var m = notes.get(j);
                if (m.measureIndex() != n.measureIndex() || m.staffCount() != 1 || m.tupletDivisor() != 1
                        || m.articulations() != 0 && m.articulations() != NoteOrnament.withTremolo(0, 1) || m.staffStep() <= n.staffStep()) continue;
                if (!StemStrokeEvidence.printedDot(labels, ink, w, h, x, Math.round(heads.get(j).head().centerY()), g))
                    continue;
                if (m.stemDirection() >= 0 && m.unbeamedDurationBeats() == 2 && m.augmentationDots() == 0)
                    melody = j;
                if (m.stemDirection() != -1 || m.beamCount() != n.beamCount()
                        || m.unbeamedDurationBeats() != n.unbeamedDurationBeats()
                        || m.augmentationDots() != n.augmentationDots()) continue;
                if (mate != -1) { mate = -1; break; }
                mate = j;
            }
            if (mate < 0) continue;
            int stroke = NoteOrnament.withTremolo(0, 1);
            notes.set(i, n.withBeamDotsAndStem(0, 1, -1, 1).withArticulations(stroke));
            notes.set(mate, notes.get(mate).withBeamDotsAndStem(0, 1, -1, 1).withArticulations(stroke));
            if (melody >= 0) notes.set(melody, notes.get(melody).withBeamDotsAndStem(0, 1, 1, 2));
        }
    }

    // A filled head cut by the page edge can be wider than twice its visible height.
    static boolean clippedChordHead(Component head, Staff staff, int height, List<Component> peers) {
        if (head.maxY() != height - 1 || staff.clipped == null) return false;
        float gap = staff.gap;
        float width = head.maxX() - head.minX() + 1, depth = height - head.minY();
        if (width < .9f * gap || width > 1.45f * gap || depth < .43f * gap
                || depth > .68f * gap || head.area() < .68f * width * depth) return false;
        for (var peer : peers) {
            float dy = head.centerY() - peer.centerY();
            if (dy > 1.2f * gap && dy < 2.8f * gap && Math.abs(head.centerX() - peer.centerX()) < .22f * gap
                    && peer.area() >= .48f * gap * gap && LedgerSpaceOwnership.plausibleHead(peer, gap)) return true;
        }
        return false;
    }

    private static void ownDisplacedDownstems(List<DetectedNote> heads, List<ScoreNoteEvent> notes,
            byte[] ink, int width, int height) {
        if (ink == null || ink.length != (long) width*height) return;
        for (int i=0; i+1<notes.size(); i++) {
            var low = notes.get(i);
            var high = notes.get(i+1);
            if (low.stemDirection()!=0 || high.stemDirection()!=-1 || low.beamCount()!=1 || high.beamCount()!=1
                    || low.positionInMeasure()!=high.positionInMeasure() || low.staffStep()+1!=high.staffStep()
                    || low.measureIndex()!=high.measureIndex() || low.staffIndex()!=high.staffIndex()
                    || low.staffCount()!=1 || high.staffCount()!=1 || low.augmentationDots()!=high.augmentationDots()
                    || low.visualSize()!=ScoreNoteEvent.VisualSize.FULL || low.visualSize()!=high.visualSize()
                    || ((low.articulations() | high.articulations()) & NoteOrnament.GRACE)!=0) continue;
            var a = heads.get(i).head();
            var b = heads.get(i+1).head();
            float gap = heads.get(i).staffGap();
            if (b.centerX()-a.centerX() < .9f*gap || b.centerX()-a.centerX() > 1.55f*gap
                    || Math.abs(b.minX()-a.maxX()) > .25f*gap || Math.abs(a.centerY()-b.centerY()-.5f*gap) > .2f*gap) continue;
            if (sharedDownstroke(ink,width,height,(a.maxX()+b.minX())/2,a.centerY(),b.centerY(),gap))
                notes.set(i,low.withStemDirection(-1));
        }
    }

    static boolean sharedDownstroke(byte[] ink, int w, int h, int x, float low, float high, float gap) {
        int len = Math.round(2*gap), start = Math.round(low+.62f*gap), prior = Math.round(high-.62f*gap);
        int radius = Math.round(.18f*gap);
        if (gap < 8 || prior-len < 0 || start+len>=h || x-radius<0 || x+radius>=w) return false;
        boolean shaft = false;
        for (int col=x-radius; col<=x+radius; col++) {
            int down=0, up=0;
            for (int dy=0; dy<len; dy++) {
                if ((ink[(start+dy)*w+col]&255)<160) down++;
                if ((ink[(prior-dy)*w+col]&255)<160) up++;
            }
            if (up>.55f*len) return false;
            if (down>=.91f*len) shaft=true;
        }
        return shaft;
    }
}
