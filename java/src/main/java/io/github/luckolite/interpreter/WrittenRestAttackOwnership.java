// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Determines whether a printed rest belongs to a separate attack. */
final class WrittenRestAttackOwnership {
    private WrittenRestAttackOwnership() {}

    /** A rest sharing a note's column belongs to another voice, even for quarter notes. */
    static boolean restIsSeparateAttack(ScoreRestEvent rest, ScoreNoteEvent note) {
        if (rest.isFullMeasure()) return false;
        return Math.abs(rest.positionInMeasure() - note.positionInMeasure()) > .018f;
    }

    /** An attack in the same beamed voice occupies its column, even beside another voice's rest. */
    static boolean restIsSeparateAttack(
            ScoreRestEvent rest,
            ScoreNoteEvent note,
            List<ScoreNoteEvent> notes,
            MeasureRegion region,
            byte[] gray,
            int width,
            int height,
            float gap) {
        if (!restIsSeparateAttack(rest, note)) return false;
        if (rest.durationBeats() == .5
                && concurrentLowerAttack(rest, notes, region, gray, width, height, gap)) return false;
        if (rest.durationBeats() < 1
                || rest.durationBeats() > 1.75
                || note.beamCount() < 1
                || note.beamCount() > 2
                || note.crossStaffBeam()
                || (note.articulations() & NoteOrnament.GRACE) != 0) return true;
        int direction = restVoiceDirection(note, region, gray, width, height, gap);
        if (direction == 0
                || !restAttachedBeam(note, notes, region, gray, width, height, gap, direction))
            return true;
        for (var other : notes) {
            if (other == note
                    || other.measureIndex() != note.measureIndex()
                    || other.staffIndex() != note.staffIndex()
                    || other.staffCount() != note.staffCount()
                    || other.beamCount() != note.beamCount()
                    || other.crossStaffBeam()
                    || (other.articulations() & NoteOrnament.GRACE) != 0
                    || Math.abs(other.positionInMeasure() - rest.positionInMeasure()) > .018f
                    || Math.abs(other.pageY() - rest.pageY()) * height <= gap * .65f) continue;
            if (restVoiceDirection(other, region, gray, width, height, gap) == direction
                    && restAttachedBeam(other, notes, region, gray, width, height, gap, direction))
                return false;
        }
        return true;
    }

    /** A raised rest beside a proved moving lower attack cannot add silence to the staff clock. */
    private static boolean concurrentLowerAttack(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            MeasureRegion region, byte[] gray, int width, int height, float gap) {
        float span = (region.right() - region.left()) * width;
        float restBottom = (rest.pageY() + rest.pageHeight() * .5f) * height;
        for (var other : notes) {
            if (other.measureIndex() != rest.measureIndex() || other.staffIndex() != rest.staffIndex()
                    || other.staffCount() != rest.staffCount() || other.kind() != ScoreNoteEvent.Kind.PITCHED
                    || other.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || other.beamCount() < 1 || other.beamCount() > 2 || other.crossStaffBeam()
                    || (other.articulations() & NoteOrnament.GRACE) != 0
                    || other.pageY() * height <= restBottom + 2.5f * gap
                    || Math.abs(other.positionInMeasure() - rest.positionInMeasure()) * span > .5f * gap)
                continue;
            if (ShortRestVoiceEvidence.movingVoiceBelow(gray, width, height, region, other, gap)) return true;
        }
        return false;
    }

    private static int restVoiceDirection(
            ScoreNoteEvent note,
            MeasureRegion region,
            byte[] gray,
            int width,
            int height,
            float gap) {
        if (note.stemDirection() != 0) return note.stemDirection();
        float x =
                (region.left() + note.positionInMeasure() * (region.right() - region.left()))
                        * width;
        return PrintedStemDirection.detect(gray, width, height, x, note.pageY() * height, gap);
    }

    private static boolean restAttachedBeam(
            ScoreNoteEvent note,
            List<ScoreNoteEvent> notes,
            MeasureRegion region,
            byte[] gray,
            int width,
            int height,
            float gap,
            int direction) {
        float x =
                (region.left() + note.positionInMeasure() * (region.right() - region.left()))
                        * width;
        for (var other : notes) {
            if (other == note
                    || other.measureIndex() != note.measureIndex()
                    || other.staffIndex() != note.staffIndex()
                    || other.staffCount() != note.staffCount()
                    || other.beamCount() != note.beamCount()
                    || other.crossStaffBeam()
                    || (other.articulations() & NoteOrnament.GRACE) != 0
                    || restVoiceDirection(other, region, gray, width, height, gap) != direction)
                continue;
            float ox =
                    (region.left() + other.positionInMeasure() * (region.right() - region.left()))
                            * width;
            if (Math.abs(ox - x) < gap * .8f || Math.abs(ox - x) > gap * 26) continue;
            if (PrintedTupletBeamOwner.connectedHeads(
                    gray,
                    width,
                    height,
                    Math.min(x, ox),
                    (x < ox ? note.pageY() : other.pageY()) * height,
                    Math.max(x, ox),
                    (x < ox ? other.pageY() : note.pageY()) * height,
                    gap,
                    direction)) return true;
        }
        return false;
    }

    static boolean restSharesStemVoice(
            float restY, float staffMiddle, float gap, int stemDirection) {
        if (stemDirection < 0 && restY > staffMiddle + gap * 1.25f) return false;
        if (stemDirection > 0 && restY < staffMiddle - gap * 1.25f) return false;
        return true;
    }

    // A rest can be printed just left of a held chord to clear the noteheads.
    // Transfer it only if the opposing beamed line independently fills the hold.
    static void splitOpeningSilence(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            java.util.function.IntUnaryOperator shaftDirection) {
        if (rests.isEmpty()) return;
        for (int i = 0; i < notes.size(); i++) {
            var hold = notes.get(i);
            if (hold.leadingRestBeats() <= 0 || !ScoreNoteTiming.hasIndependentSustain(hold)
                    || hold.positionInMeasure() > .25f || hold.augmentationDots() != 0) continue;
            int stem = shaftDirection.applyAsInt(i);
            if (stem == 0) continue;
            ScoreRestEvent evidence = null;
            for (var rest : rests) {
                if (rest.measureIndex() != hold.measureIndex() || rest.staffIndex() != hold.staffIndex()
                        || rest.staffCount() != hold.staffCount()) continue;
                if (evidence != null || rest.kind() != ScoreRestEvent.Kind.LITERAL
                        || rest.durationBeats() != hold.leadingRestBeats()
                        || rest.positionInMeasure() >= hold.positionInMeasure()
                        || hold.positionInMeasure() - rest.positionInMeasure() > .10f) {
                    evidence = null;
                    break;
                }
                evidence = rest;
            }
            if (evidence == null) continue;
            double sum = evidence.durationBeats();
            float start = -1, previous = -1;
            int columns = 0, beams = 0;
            boolean valid = true;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != hold.measureIndex() || n.staffIndex() != hold.staffIndex()
                        || n.staffCount() != hold.staffCount()) continue;
                boolean held = Math.abs(n.positionInMeasure() - hold.positionInMeasure()) <= .018f;
                if (n.crossStaffBeam() || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                        || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                        || (held ? n.unbeamedDurationBeats() != hold.unbeamedDurationBeats()
                                || n.beamCount() != 0 || n.leadingRestBeats() != hold.leadingRestBeats()
                            : n.beamCount() < 1 || n.beamCount() > 2 || n.leadingRestBeats() != 0
                                || n.positionInMeasure() <= hold.positionInMeasure())) {
                    valid = false;
                    break;
                }
                if (shaftDirection.applyAsInt(j) != (held ? stem : -stem)) {
                    valid = false;
                    break;
                }
                if (held) continue;
                if (start < 0) start = n.positionInMeasure();
                if (n.positionInMeasure() > previous + .018f) {
                    columns++;
                    previous = n.positionInMeasure();
                    beams = n.beamCount();
                    sum += beams == 1 ? .5 : .25;
                } else if (n.beamCount() != beams || n.positionInMeasure() < previous - .018f) {
                    valid = false;
                    break;
                }
            }
            if (!valid || columns < 2 || sum != hold.unbeamedDurationBeats()) continue;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != hold.measureIndex() || n.staffIndex() != hold.staffIndex()
                        || n.staffCount() != hold.staffCount()) continue;
                if (Math.abs(n.positionInMeasure() - hold.positionInMeasure()) <= .018f)
                    notes.set(j, n.withLeadingRest(0));
                else if (Math.abs(n.positionInMeasure() - start) <= .018f)
                    notes.set(j, n.withLeadingRest(hold.leadingRestBeats()));
            }
        }
    }
}
