// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Complete silent bars veto a numbering-only pickup without guessing ambiguous contents. */
final class OpeningPickupContent {
    // Three independent eighth attacks on each of two staves and a literal
    // eighth plus quarter rest on the third prove the same shortened clock.
    private static boolean alignedThreeEighths(ScorePageInterpretation score) {
        if (score.measures().size() < 3 || score.meterChanges().isEmpty()
                || !score.meterChanges().get(0).equals(new ScoreMeterChange(0, 2, 4))) return false;
        var first = score.measures().get(0);
        var next = score.measures().get(1);
        float width = first.right() - first.left();
        if (first.cadenceQuarterBeats() != 0 || !WrittenThreeBeatSpans.sameRow(first, next)
                || !(width > 0 && width < .85f * (next.right() - next.left()))) return false;
        var gaps = score.rests().stream().filter(r -> r.measureIndex() == 0)
                .sorted(java.util.Comparator.comparingDouble(ScoreRestEvent::positionInMeasure)).toList();
        if (gaps.size() != 2 || gaps.get(0).durationBeats() != .5 || gaps.get(1).durationBeats() != 1) return false;
        int silent = gaps.get(0).staffIndex();
        for (var rest : gaps)
            if (rest.staffCount() != 3 || rest.staffIndex() != silent || silent < 0 || silent >= 3
                    || rest.kind() != ScoreRestEvent.Kind.LITERAL) return false;
        var notes = score.notes().stream().filter(n -> n.measureIndex() == 0)
                .sorted(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        if (notes.size() != 6) return false;
        for (int i = 0; i < 6; i++) {
            var n = notes.get(i);
            if (n.staffCount() != 3 || n.staffIndex() < 0 || n.staffIndex() >= 3 || n.staffIndex() == silent
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.beamCount() != 1 || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || (n.boundaryTies() & 12) != 0 || ScoreNoteTiming.grace(n)) return false;
            float x = n.positionInMeasure();
            if (i < 4 && Math.abs(x - gaps.get(i / 2).positionInMeasure()) > .04f) return false;
            if (i % 2 == 1 && (n.staffIndex() == notes.get(i - 1).staffIndex()
                    || x - notes.get(i - 1).positionInMeasure() > .03f)) return false;
            if (i >= 2 && x - notes.get(i - 2).positionInMeasure() < .15f) return false;
        }
        return ScoreOpeningDuration.provedQuarterBeats(score.withOpeningPickup(true), 2, 0) == 1.5;
    }


    // A short pickup can have one attack or one eighth rest in each part.
    // A missed flag needs both the matching duration in every other part and a printed hook.
    private static ScorePageInterpretation ensemblePickup(ScorePageInterpretation score,
            byte[] ink, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || count > 16 || score.measures().size() < 3 || score.meterChanges().isEmpty()
                || score.meterChanges().get(0).measureIndex() != 0 || score.meterChanges().get(0).quarterBeats() < 2)
            return score;
        var bar = score.measures().get(0);
        var next = score.measures().get(1);
        float span = bar.right() - bar.left();
        if (bar.cadenceQuarterBeats() != 0 || !WrittenThreeBeatSpans.sameRow(bar, next)
                || span <= 0 || span > .48f * (next.right() - next.left())) return score;
        boolean[] seen = new boolean[count];
        float left = 1, right = 0;
        int rests = 0, eighths = 0, repair = -1;
        for (var rest : score.rests()) {
            if (rest.measureIndex() != 0) continue;
            int i = rest.staffIndex();
            if (rest.staffCount() != count || i < 0 || i >= count || seen[i]
                    || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5) return score;
            left = Math.min(left, rest.positionInMeasure());
            right = Math.max(right, rest.positionInMeasure());
            seen[i] = true;
            rests++;
        }
        if (rests == 0) return score;
        for (int j = 0; j < score.notes().size(); j++) {
            var n = score.notes().get(j);
            if (n.measureIndex() != 0) continue;
            int i = n.staffIndex();
            if (n.staffCount() != count || i < 0 || i >= count || seen[i] || n.tiedFromPrevious()
                    || (n.boundaryTies() & ~3) != 0 || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.stemDirection() == 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n)) return score;
            left = Math.min(left, n.positionInMeasure());
            right = Math.max(right, n.positionInMeasure());
            seen[i] = true;
            if (n.beamCount() == 1) eighths++;
            else if (repair == -1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.stemDirection() < 0 && !score.clockContextSource().ownsNote(j)) repair = j;
            else return score;
        }
        if (left < .2f || right > .85f || right - left > .1f) return score;
        int empty = -1;
        for (int i = 0; i < count; i++) if (!seen[i]) {
            if (empty >= 0) return score;
            empty = i;
        }
        if (empty < 0) {
            if (eighths == 0) return score;
        } else {
            // A missed head must not turn an eighth pickup into a full bar.
            // Check the empty staff independently and retain only recognized
            // notes; the two rests and the surviving attack set the column.
            if (count < 4 || rests < 2 || eighths == 0 && repair < 0) return score;
            var line = staffs.get(empty);
            float x = w * (bar.left() + span * (left + right) * .5f);
            if (line.index() != empty || line.count() != count || !(line.gap() >= 10 && line.gap() <= 32)
                    || !missingEighth(ink, raw, w, h, x, line)) return score;
        }
        var notes = new java.util.ArrayList<>(score.notes());
        if (repair >= 0) {
            var note = score.notes().get(repair);
            var staff = staffs.get(note.staffIndex());
            float gap = staff.gap();
            int x = Math.round(w * (bar.left() + span * note.positionInMeasure()));
            int y = Math.round(h * note.pageY());
            if (staff.index() != note.staffIndex() || staff.count() != count
                    || !downHook(ink, w, h, x, y, gap) || !downHook(raw, w, h, x, y, gap)) return score;
            notes.set(repair, note.withBeamAndStem(1, -1, 0));
        }
        return completePickup(score, notes);
    }

    private static ScorePageInterpretation completePickup(ScorePageInterpretation score, List<ScoreNoteEvent> notes) {
        // Incoming tie shoulders cannot link to a prior page at the document opening.
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == 0 && n.boundaryTies() != 0) notes.set(i, n.withBoundaryTies(0));
        }
        return score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withOpeningPickup(true).withClockContextSource(score.clockContextSource());
    }

    private static boolean missingEighth(byte[] g, byte[] raw, int w, int h, float x,
            PlayingTechniqueDetector.Staff line) {
        float gap = line.gap();
        int delta = Math.round(gap * .35f), center = Math.round(x);
        int found = -1;
        for (int step = 0; step <= 8; step++) {
            int y = Math.round(line.bottom() - .5f * step * gap);
            for (int u = center - delta; u <= center + delta; u++) {
                if (!downHook(g,w,h,u,y,gap) || !downHook(raw,w,h,u,y,gap)
                        || !filled(g,w,u,y,gap) || !filled(raw,w,u,y,gap)) continue;
                if (found >= 0) return false;
                found = step;
                break;
            }
        }
        return found >= 0;
    }

    private static boolean filled(byte[] g, int w, int x, int y, float gap) {
        if (y < gap) return false;
        int dark = 0;
        for (int i = -2; i <= 2; i++)
            for (int j = -2; j <= 2; j++)
                if ((g[(y + Math.round(.15f * j * gap)) * w + x + Math.round(.2f * i * gap)] & 255) < 150)
                    dark++;
        return dark >= 22;
    }

    static boolean downHook(byte[] ink, int w, int h, int x, int y, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 8 && gap <= 36)
                || x < gap || x + gap >= w || y < 0 || y + 3 * gap >= h) return false;
        int stem = 0, tip = 0, bend = 0, root = 0;
        for (int j = Math.round(gap); j <= 3 * gap; j++) {
            int row = (y + j) * w + x;
            if ((ink[row + Math.round(.9f * gap)] & 255) < 150) continue;
            boolean shaft = false, curve = false;
            for (int k = Math.round(.45f * gap); k <= .8f * gap; k++)
                if ((ink[row - k] & 255) < 150) shaft = true;
            if (!shaft) continue;
            stem++;
            float offset = j < 1.8f * gap ? .45f : j < 2.4f * gap ? .1f : -.32f;
            int center = row + Math.round(offset * gap);
            for (int k = -Math.round(.17f * gap); k <= Math.round(.17f * gap); k++)
                if ((ink[center + k] & 255) < 150) curve = true;
            if (!curve) continue;
            if (j < 1.8f * gap) tip++;
            else if (j < 2.4f * gap) bend++;
            else root++;
        }
        return stem >= 1.2f * gap && tip >= .25f * gap && bend >= .16f * gap && root >= .25f * gap;
    }

    // A short first bar can hold a single chord against an equal span of rests.
    // Keep its members on one attack even when the head centers are staggered.
    static ScorePageInterpretation pairedChord(ScorePageInterpretation score, int page, byte[] ink, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (page == 0 && !score.openingPickup() && score.firstMeasureNumber() <= 1 && staffs.size() >= 3)
            return alignedThreeEighths(score) ? completePickup(score, new java.util.ArrayList<>(score.notes()))
                    : ensemblePickup(score, ink, raw, w, h, staffs);
        if (page != 0 || score.openingPickup() || score.firstMeasureNumber() > 1 || staffs.size() != 2
                || score.measures().size() < 3 || score.rests().isEmpty()) return score;
        var bar = score.measures().get(0);
        var next = score.measures().get(1);
        if (bar.cadenceQuarterBeats() != 0 || !WrittenThreeBeatSpans.sameRow(bar, next)
                || bar.right() - bar.left() > .55f * (next.right() - next.left())) return score;
        var opening = score.notes().stream().filter(n -> n.measureIndex() == 0).limit(7).toList();
        if (opening.size() < 2 || opening.size() > 6) return score;
        var first = opening.get(0);
        double d = ScoreNoteTiming.writtenDurationBeats(first);
        float x = first.positionInMeasure();
        if (first.staffIndex() < 0 || first.staffIndex() > 1 || first.stemDirection() == 0
                || x < .35f || x > .85f || d != .5 && d != 1.5) return score;
        var meter = score.meterChanges().stream().filter(m -> m.measureIndex() == 0).findFirst().orElse(null);
        if (meter == null || d > meter.quarterBeats() / 2) return score;
        for (var n : opening) {
            if (n.staffCount() != 2 || n.staffIndex() != first.staffIndex() || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != first.stemDirection() || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || (n.boundaryTies() & ~3) != 0 || ScoreNoteTiming.grace(n)
                    || Math.abs(n.positionInMeasure() - x) > .025f || ScoreNoteTiming.writtenDurationBeats(n) != d)
                return score;
        }
        var rests = score.rests().stream().filter(r -> r.measureIndex() == 0).limit(3).toList();
        if (rests.size() != (d == .5 ? 1 : 2)) return score;
        ScoreRestEvent peer = null, outside = null;
        for (var r : rests) {
            if (r.staffCount() != 2 || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != .5)
                return score;
            if (r.staffIndex() == 1 - first.staffIndex()) peer = r;
            else outside = r;
        }
        if (peer == null) return score;
        if (d == .5) {
            if (Math.abs(peer.positionInMeasure() - x) > .035f) return score;
        } else {
            if (outside == null || outside.positionInMeasure() > .12f || outside.pageY() <= bar.bottom()
                    || peer.positionInMeasure() < x + .2f || first.staffIndex() != 1 || meter.denominator() != 8
                    || ink == null || raw == null || ink.length != (long) w * h || raw.length != ink.length) return score;
            int index = score.rests().indexOf(outside);
            var source = score.clockContextSource();
            if (index >= source.restCount() || source.ownsRest(index, 0)) return score;
            var staff = staffs.get(0);
            int cx = Math.round(w * (bar.left() + (bar.right() - bar.left()) * x));
            if (!(staff.gap() >= 10 && staff.gap() <= 32)) return score;
            int tolerance = Math.round(.15f * staff.gap());
            float top = Float.NaN;
            for (int i = -tolerance; i <= tolerance; i++) {
                float edge = staff.top() + i;
                if (quarter(ink, w, h, cx, edge, staff.gap()) && quarter(raw, w, h, cx, edge, staff.gap()))
                    top = edge;
            }
            if (!Float.isFinite(top)) return score;
            var replacement = new java.util.ArrayList<>(score.rests());
            replacement.remove(index);
            replacement.add(new ScoreRestEvent(0, x, (top + 1.5f * staff.gap()) / h,
                    3 * staff.gap() / h, 0, 2, 1));
            var removed = new java.util.BitSet();
            removed.set(index);

            score = score.withRests(replacement).withClockContextSource(
                    source.withoutRestAliases(removed).withRestCount(replacement.size()));
        }
        var notes = new java.util.ArrayList<>(score.notes());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == 0) notes.set(i, n.withPositionInMeasure(x).withBoundaryTies(0));
        }
        return score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withOpeningPickup(true).withClockContextSource(score.clockContextSource());
    }

    // Sample between the staff lines. A thin entry expands twice, first at the
    // diagonal and then at the lower hook, and the tip curls back to the left.
    private static boolean quarter(byte[] g, int w, int h, int x, float top, float gap) {

        if (x < gap + 1 || x + gap + 1 >= w) return false;
        float[] centers = new float[5];
        int k = 0;
        for (float level : new float[]{.45f, 1.28f, 1.75f, 2.37f, 2.77f}) {
            int y = Math.round(top + level * gap);
            if (y < 1 || y + 1 >= h) return false;
            int count = 0, sum = 0;
            for (int line = y - 1; line <= y + 1; line++) {
                for (int dx = -Math.round(gap); dx <= gap; dx++) if ((g[line * w + x + dx] & 255) < 155) {
                    count++;
                    sum += dx;
                }
            }
            float width = count / (3 * gap);
            if (k == 1 || k == 3) {
                if (width < .44f || width > 1.1f) return false;
            } else if (width < .07f || width > .45f) return false;
            centers[k++] = sum / (count * gap);
        }
        return centers[0] > centers[1] + .06f && centers[2] > centers[3] && centers[4] < centers[3] - .06f;
    }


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
