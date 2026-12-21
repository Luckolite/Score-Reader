// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Complete silent bars veto a numbering-only pickup without guessing ambiguous contents. */
final class OpeningPickupContent {
    /** A verified paired header can precede a narrow, explicitly silent first bar. */
    static boolean provesPairedRestPickup(
            ScorePageInterpretation score, ScoreMeterChange ownedOpening, int physicalPage) {
        if (physicalPage != 0 || score.firstMeasureNumber() > 1 || score.measures().size() < 3
                || score.meterChanges().isEmpty()
                || score.notes().stream().anyMatch(note -> note.measureIndex() == 0)) return false;
        // A clean triple header has no note alias to reclaim. Require two complete
        // following bars before using the literal quarter rests as a pickup.
        boolean triple = ownedOpening == null;
        if (triple) {
            ScoreMeterChange header = null;
            for (var meter : score.meterChanges()) {
                if (meter.measureIndex() > 2) continue;
                if (header != null || meter.measureIndex() != 0
                        || meter.numerator() != 3 || meter.denominator() != 4) return false;
                header = meter;
            }
            if (header == null) return false;
        } else if (ownedOpening.measureIndex() != 0 || ownedOpening.numerator() != 6
                || ownedOpening.denominator() != 8 || !score.meterChanges().contains(ownedOpening))
            return false;
        double length = triple ? 1 : .5;
        var rests = score.rests().stream().filter(rest -> rest.measureIndex() == 0).limit(3).toList();
        if (rests.size() != 2) return false;
        var a = rests.get(0);
        var b = rests.get(1);
        if (a.staffCount() != 2 || b.staffCount() != 2 || Math.min(a.staffIndex(), b.staffIndex()) != 0
                || Math.max(a.staffIndex(), b.staffIndex()) != 1 || a.isFullMeasure() || b.isFullMeasure()
                || a.durationBeats() != length || b.durationBeats() != length
                || !Float.isFinite(a.positionInMeasure()) || !Float.isFinite(b.positionInMeasure())
                || a.positionInMeasure() < .35f || a.positionInMeasure() > .9f
                || b.positionInMeasure() < .35f || b.positionInMeasure() > .9f
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .06f) return false;
        var first = score.measures().get(0);
        float span = first.right() - first.left();
        float staffHeight = first.bottom() - first.top();
        if (!(span > 0 && staffHeight > 0)) return false;
        float right = first.right();
        for (int bar = 1; bar <= 2; bar++) {
            var next = score.measures().get(bar);
            if (next.left() <= right || span > (next.right() - next.left()) * .45f
                    || Math.abs(next.top() - first.top()) > staffHeight * .20f
                    || Math.abs(next.bottom() - first.bottom()) > staffHeight * .20f) return false;
            final int measure = bar;
            int staves = 0;
            for (var note : score.notes()) {
                if (note.measureIndex() == measure && note.staffCount() == 2
                        && note.staffIndex() >= 0 && note.staffIndex() <= 1
                        && note.kind() == ScoreNoteEvent.Kind.PITCHED
                        && (note.articulations() & NoteOrnament.GRACE) == 0) staves |= 1 << note.staffIndex();
            }
            if (staves != 3 || triple && !completeEighthBar(score, bar)) return false;
            right = next.right();
        }
        return true;
    }


    /** A short first bar containing one aligned unaccompanied attack in each
     * staff is an anacrusis when the printed meter and two following bars
     * establish a longer written clock. */
    static boolean provesPairedAttackPickup(ScorePageInterpretation score, int physicalPage) {
        if (physicalPage != 0 || score.firstMeasureNumber() > 1 || score.measures().size() < 3
                || score.meterChanges().isEmpty() || score.meterChanges().get(0).measureIndex() != 0
                || score.rests().stream().anyMatch(rest -> rest.measureIndex() == 0)) return false;
        var meter = score.meterChanges().get(0);
        if (meter.quarterBeats() < 2 || score.meterChanges().stream().anyMatch(m ->
                m.measureIndex() > 0 && m.measureIndex() <= 2)) return false;
        var opening = score.notes().stream().filter(note -> note.measureIndex() == 0).toList();
        if (opening.size() != 2) return false;
        var a = opening.get(0);
        var b = opening.get(1);
        if (a.staffCount() != 2 || b.staffCount() != 2 || a.staffIndex() == b.staffIndex()
                || a.staffIndex() < 0 || b.staffIndex() < 0 || a.staffIndex() > 1 || b.staffIndex() > 1
                || !isolatedEighth(a) || !isolatedEighth(b) || a.beamCount() != b.beamCount()
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .035f) return false;
        var first = score.measures().get(0);
        float span = first.right() - first.left(), height = first.bottom() - first.top();
        if (!(span > 0 && height > 0) || first.cadenceQuarterBeats() != 0) return false;
        for (int measure = 1; measure <= 2; measure++) {
            var region = score.measures().get(measure);
            if (span > .60f * (region.right() - region.left()) || region.cadenceQuarterBeats() != 0
                    || region.left() <= score.measures().get(measure - 1).right()
                    || Math.abs(region.top() - first.top()) > height * .15f
                    || Math.abs(region.bottom() - first.bottom()) > height * .15f) return false;
            final int bar = measure;
            for (int staff = 0; staff < 2; staff++) {
                final int lane = staff;
                var row = score.notes().stream().filter(n -> n.measureIndex() == bar && n.staffIndex() == lane
                        && n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                        && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !ScoreNoteTiming.grace(n))
                        .map(ScoreNoteEvent::positionInMeasure).sorted().toList();
                if (row.size() < 3 || row.get(0) > .25f || row.get(row.size() - 1) < .65f) return false;
                int attacks = 1;
                float last = row.get(0);
                for (float column : row) if (column - last > .04f) { attacks++; last = column; }
                if (attacks < 3) return false;
            }
        }
        return true;
    }

    private static boolean isolatedEighth(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() != 0 && !n.crossStaffBeam() && n.beamCount() == 1
                && n.unbeamedDurationBeats() == 0 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !ScoreNoteTiming.grace(n)
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.positionInMeasure() >= .35f && n.positionInMeasure() <= .85f;
    }

    private static boolean completeEighthBar(ScorePageInterpretation score, int bar) {
        // Count onset columns once even when both hands play together.
        var columns = new java.util.TreeSet<Float>();
        for (var note : score.notes()) {
            if (note.measureIndex() != bar) continue;
            float x = note.positionInMeasure();
            if (!(x >= 0 && x <= 1) || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.staffCount() != 2 || note.beamCount() != 1
                    || note.augmentationDots() != 0 || note.tupletDivisor() != 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
            columns.add(x);
        }
        float last = -1;
        int pulses = 0;
        for (float x : columns) {
            if (x - last < .04f) continue;
            if (last >= 0 && (x - last < .07f || x - last > .25f)) return false;
            pulses++;
            last = x;
        }
        return pulses == 6;
    }

    static boolean keepsNumberedPickup(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, List<ScoreMeterChange> meters) {
        if (notes == null || rests == null || meters == null) return true;
        int knownStaffCount = 0;
        for (var note : notes) {
            if (note == null || note.measureIndex() == 0) return true;
            knownStaffCount = Math.max(knownStaffCount, note.staffCount());
        }
        ScoreMeterChange opening = null;
        for (var meter : meters) {
            if (meter == null) return true;
            if (meter.measureIndex() != 0) continue;
            if (meter.numerator() <= 0 || meter.denominator() <= 0) return true;
            if (opening != null) return true;
            opening = meter;
        }
        if (opening == null) return true;
        double nominal = opening.numerator() * 4d / opening.denominator();
        if (!Double.isFinite(nominal) || nominal <= 0) return true;
        int count = 0;
        boolean[] present = null;
        for (var rest : rests) {
            if (rest == null) return true;
            knownStaffCount = Math.max(knownStaffCount, rest.staffCount());
            if (rest.measureIndex() != 0) continue;
            if (rest.staffCount() < 1
                    || rest.staffCount() > 16
                    || rest.staffIndex() < 0
                    || rest.staffIndex() >= rest.staffCount()
                    || !Float.isFinite(rest.positionInMeasure())
                    || rest.positionInMeasure() < 0
                    || rest.positionInMeasure() > 1
                    || !Float.isFinite(rest.pageY())
                    || rest.pageY() < 0
                    || rest.pageY() > 1
                    || !Float.isFinite(rest.pageHeight())
                    || rest.pageHeight() <= 0
                    || rest.pageHeight() > 1
                    || !Double.isFinite(rest.durationBeats())
                    || rest.durationBeats() <= 0) return true;
            if (present == null) {
                count = rest.staffCount();
                present = new boolean[count];
            }
            if (rest.staffCount() != count || present[rest.staffIndex()]) return true;
            if (!rest.isFullMeasure() && rest.durationBeats() != nominal) return true;
            present[rest.staffIndex()] = true;
        }
        if (present == null || knownStaffCount > count) return true;
        for (boolean lane : present) if (!lane) return true;
        return false;
    }
}
