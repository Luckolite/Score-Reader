// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Locates an independent pair of source staves in a gap before an already read system. */
final class GapStaffSystemReview {
    private GapStaffSystemReview() {}

    record Plan(int before, int system, List<Integer> clefs, StaffRosterReview.Evidence evidence,
            List<StaffRosterReview.Crop> crops, int sourceTop, int sourceBottom, Tone tone, boolean projectedRails) {}

    static Plan plan(ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height) {
        if (width < 1024 || score.measures().isEmpty() || (long) width * height != gray.length
                || labels.length != gray.length) return null;
        var systems = SystemStaffRosterReview.systems(score.measures());
        var clefs = new int[systems.size()][2];
        for (int i = 0; i < systems.size(); i++)
            clefs[i] = pairedClefs(score, systems.get(i));
        Plan proposal = null;
        for (int i = 0; i < systems.size(); i++) {
            if (clefs[i] == null || i > 0 && !Arrays.equals(clefs[i - 1], clefs[i])) continue;
            var next = systems.get(i);
            if (next.first() == 0 && (score.firstMeasureNumber() > 0 || score.openingPickup())) continue;
            int top = i == 0 ? 0 : Math.round(systems.get(i - 1).bottom() * height) + 9;
            int bottom = Math.round(next.top() * height) - 9;
            if (top < 0 || bottom > height || bottom - top < 32) continue;
            var candidate = candidate(labels, gray, width, top, bottom, next.first(), i, clefs[i]);
            if (candidate != null) {
                if (proposal != null) return null;
                proposal = candidate;
            }
        }
        return proposal;
    }

    private static int[] pairedClefs(ScorePageInterpretation score, SystemStaffRosterReview.Bars bars) {
        int unknown = ScoreNoteEvent.CLEF_UNKNOWN;
        int[] clefs = { unknown, unknown };
        for (var note : score.notes()) {
            if (!bars.contains(note.measureIndex())) continue;
            int lane = note.staffIndex(), clef = note.clefBottomDiatonic();
            if (note.staffCount() != 2 || lane < 0 || lane >= 2 || clef == unknown
                    || clefs[lane] != unknown && clefs[lane] != clef) return null;
            clefs[lane] = clef;
        }
        return clefs[0] == unknown || clefs[1] == unknown ? null : clefs;
    }

    private static Plan candidate(byte[] labels, byte[] gray, int width,
            int from, int to, int before, int system, int[] clefs) {
        int start = from * width, end = to * width;
        if (!enoughStaffLabels(labels, start, end)) return null;
        var local = Arrays.copyOfRange(gray, start, end);
        var semantics = Arrays.copyOfRange(labels, start, end);
        var source = StaffRosterReview.find(semantics, local, width, to - from);
        Tone tone = null;
        if (source == null) {
            tone = Tone.measure(semantics, local, 0, local.length);
            if (tone != null) {
                tone.apply(local, 0, local.length);
                source = StaffRosterReview.find(semantics, local, width, to - from);
            }
        }
        boolean projectedRails = source == null;
        if (projectedRails) source = tiltedSource(semantics, local, width, to - from);
        if (source == null) return null;
        var upper = shifted(source.upper(), from);
        var lower = shifted(source.lower(), from);
        float gap = Math.max(upper.gap(), lower.gap());
        var evidence = new StaffRosterReview.Evidence(upper, lower, source.left(), source.right());
        int top = Math.max(from, Math.round(upper.top() - gap * 4));
        int bottom = Math.min(to, Math.round(lower.bottom() + gap * 4));
        var first = StaffRosterReview.Crop.system(evidence.right(), 1280, top, bottom);
        var check = StaffRosterReview.Crop.system(Math.min(width, evidence.right() + 24), 1536,
                Math.max(from, top - 6), Math.min(to, bottom + 6));
        if (first.height() < 1 || check.height() < 1 || first.pixels() + check.pixels() > 20_000_000) return null;
        return new Plan(before, system, List.of(clefs[0], clefs[1]), evidence, List.of(first, check), from, to, tone, projectedRails);
    }

    // Fit the two rails in a shared sloped frame. Map their centers back to the
    // original source before requesting unmodified crops or validating attacks.
    private static StaffRosterReview.Evidence tiltedSource(byte[] labels, byte[] gray, int width, int height) {
        float slope = StaffLabelProjection.estimateCroppedRoll(labels, width, height);
        if (Math.abs(slope) < .008f || Math.abs(slope) > .025f) return null;
        var levelLabels = new byte[labels.length];
        var levelGray = new byte[gray.length];
        Arrays.fill(levelGray, (byte) 255);
        for (int x = 0; x < width; x++) {
            int dy = Math.round(slope * (x - width * .5f));
            for (int y = Math.max(0, -dy); y < Math.min(height, height - dy); y++) {
                int at = y * width + x, from = (y + dy) * width + x;
                levelLabels[at] = labels[from];
                levelGray[at] = gray[from];
            }
        }
        var source = StaffRosterReview.find(levelLabels, levelGray, width, height);
        if (source == null || Math.abs(slope) * (source.right() - source.left())
                > Math.min(source.upper().gap(), source.lower().gap())) return null;
        int shift = Math.round(slope * ((source.left() + source.right()) * .5f - width * .5f));
        return new StaffRosterReview.Evidence(shifted(source.upper(), shift), shifted(source.lower(), shift),
                source.left(), source.right());
    }

    private static boolean enoughStaffLabels(byte[] labels, int start, int end) {
        // The staff fitter requires three supported staff pixels in each of at least 96 columns.
        int count = 0;
        for (int at = start; at < end; at++)
            if (labels[at] == OmrMeasurePostProcessor.STAFF && ++count >= 3 * 96) return true;
        return false;
    }

    // Two crops share one inherited key. When reading geometry required a
    // fallback, do not treat their pitch agreement as independent key evidence.
    static boolean agreedInheritedPitch(ScorePageInterpretation primary, ScorePageInterpretation local,
            Plan plan, int initialKey) {
        int current = initialKey, previous = initialKey;
        for (var change : primary.keyChanges()) {
            if (change.measureIndex() >= plan.before()) break;
            if (change.fifths() != current) {
                previous = current;
                current = change.fifths();
            }
        }
        if (current == previous) return true;
        if (current < -7 || current > 7 || previous < -7 || previous > 7) return false;
        for (var note : local.notes()) {
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            int clef = plan.clefs().get(note.staffIndex());
            int position = clef + note.staffStep();
            if (ScoreTiePitchGuard.writtenMidi(position, note.writtenAccidental(), current)
                    != ScoreTiePitchGuard.writtenMidi(position, note.writtenAccidental(), previous)) return false;
        }
        return true;
    }

    private static StaffRosterReview.Rail shifted(StaffRosterReview.Rail r, int y) {
        return new StaffRosterReview.Rail(r.top() + y, r.bottom() + y, r.gap());
    }

    static ScorePageInterpretation recover(ScorePageInterpretation original, ScorePageInterpretation a,
            ScorePageInterpretation b, Plan plan, byte[] labels, byte[] gray, int width, int height) {
        if (!TrailingStaffSystemReview.simpleTail(a) || !TrailingStaffSystemReview.simpleTail(b)) return original;
        var first = plan.crops().get(0);
        var second = plan.crops().get(1);
        int[] clefs = { plan.clefs().get(0), plan.clefs().get(1) };
        if (!StaffRosterReview.corroboratesComplete(a, first, b, second, plan.evidence(),
                labels, gray, width, height, 1, clefs)) {
            // Rails can pass on faint ink when the same source misses the
            // stricter barline and notehead checks. Calibrate the proof region
            // without changing either crop or its decoded score.
            int start = plan.sourceTop() * width, end = plan.sourceBottom() * width;
            var tone = plan.tone() != null ? plan.tone() : Tone.measure(labels, gray, start, end);
            if (tone == null) return original;
            byte[] proof = gray.clone();
            tone.apply(proof, start, end);
            if (!StaffRosterReview.corroboratesComplete(a, first, b, second, plan.evidence(),
                    labels, proof, width, height, 1, clefs)) return original;
        }
        var bars = new ArrayList<MeasureRegion>();
        for (var bar : a.measures())
            bars.add(new MeasureRegion(first.sourceX(bar.left()) / width, first.sourceX(bar.right()) / width,
                    first.sourceY(bar.top(), height) / height, first.sourceY(bar.bottom(), height) / height,
                    bar.cadenceQuarterBeats()));
        var notes = a.notes().stream().map(n -> StaffRosterReview.rehome(n, plan.before() + n.measureIndex(),
                n.staffIndex(), n.positionInMeasure(), first.sourceY(n.pageY(), height) / height)).toList();
        return ScoreMeasureInsertion.insert(original, plan.before(), plan.system(), bars, notes);
    }

    record CropScores(ScorePageInterpretation first, ScorePageInterpretation second) {}

    /**
     * An unresolved opening head on bare staff ink can appear at just one crop scale.
     * Recheck the crop without that alias, then require ordinary paired agreement.
     */
    static CropScores rejectOpeningAlias(ScorePageInterpretation a, ScorePageInterpretation b,
            Plan plan, byte[] labels, byte[] gray, int width, int height) {
        int delta = a.notes().size() - b.notes().size();
        var scores = new CropScores(a, b);
        if (Math.abs(delta) != 1 || a.measures().isEmpty() || a.measures().size() != b.measures().size()
                || !TrailingStaffSystemReview.simpleTail(a) || !TrailingStaffSystemReview.simpleTail(b))
            return scores;
        var larger = delta > 0 ? a : b;
        var smaller = delta > 0 ? b : a;
        var candidateCrop = plan.crops().get(delta > 0 ? 0 : 1);
        var otherCrop = plan.crops().get(delta > 0 ? 1 : 0);
        int rejected = -1;
        for (int i = 0; i < larger.notes().size(); i++) {
            var note = larger.notes().get(i);
            if (note.measureIndex() != 0 || note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1
                    || note.stemDirection() != 0 || note.unbeamedDurationBeats() != 0
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.tupletDivisor() != 1
                    || note.openStringTouch() != null || note.crossStaffBeam()
                    || larger.clockContextSource().ownsNote(i)) continue;
            int staff = note.staffIndex();
            var rail = staff == 0 ? plan.evidence().upper() : plan.evidence().lower();
            float x = sourceX(larger, candidateCrop, note);
            float y = candidateCrop.sourceY(note.pageY(), height);
            float firstX = Float.POSITIVE_INFINITY;
            for (var other : smaller.notes()) {
                if (other.measureIndex() == 0 && other.staffIndex() == staff)
                    firstX = Math.min(firstX, sourceX(smaller, otherCrop, other));
            }
            float separation = firstX - x;
            if (separation < .5f * rail.gap() || separation > 3 * rail.gap()
                    || plan.evidence().owner(y) != staff
                    || !bareStaffRule(labels, gray, width, height, x, y, rail)) continue;
            if (rejected >= 0) return scores;
            rejected = i;
        }
        if (rejected < 0) return scores;
        var notes = new ArrayList<>(larger.notes());
        notes.remove(rejected);
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < larger.notes().size(); i++) if (i != rejected) owners.add(i);
        var removed = new java.util.BitSet();
        removed.set(rejected);
        var edited = larger.withNotes(List.copyOf(notes), owners)
                .withClockContextSource(larger.clockContextSource().withoutUnownedNotes(removed));
        return delta > 0 ? new CropScores(edited, b) : new CropScores(a, edited);
    }

    private static float sourceX(ScorePageInterpretation score, StaffRosterReview.Crop crop, ScoreNoteEvent note) {
        var bar = score.measures().get(note.measureIndex());
        return crop.sourceX(bar.left() + (bar.right() - bar.left()) * note.positionInMeasure());
    }

    static boolean bareStaffRule(byte[] labels, byte[] gray, int w, int h, float x, float y,
            StaffRosterReview.Rail rail) {
        float gap = rail.gap();
        int staffLine = Math.round((y - rail.top()) / gap);
        if (staffLine < 0 || staffLine > 4 || gap < 4) return false;
        float rule = rail.top() + staffLine * gap;
        if (Math.abs(rule - y) > .22f * gap) return false;
        int dx = Math.round(.7f * gap), dy = Math.max(2, Math.round(.48f * gap));
        int left = Math.round(x) - dx, right = left + 2 * dx;
        int top = Math.round(y) - dy, bottom = top + 2 * dy;
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        // A rail is accepted only when it spans the entire window and the surrounding
        // paper contains no additional stroke, even a pale one. Missing labels alone
        // are insufficient evidence to discard a note.
        int printedRow = -1;
        for (int row = top; row <= bottom; row++) {
            int dark = 0;
            for (int at = row * w + left; at <= row * w + right; at++) {
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if ((gray[at] & 255) < 235) dark++;
            }
            if (dark == 0) continue;
            if (printedRow >= 0 || Math.abs(row - rule) > .25f * gap || dark != right - left + 1)
                return false;
            printedRow = row;
        }
        return printedRow >= 0;
    }

    /** Relative contrast uses the original mask to sample ink, and never modifies the model input. */
    record Tone(int ink, int paper) {
        static Tone measure(byte[] labels, byte[] gray, int start, int end) {
            int[] ink = new int[256];
            int[] paper = new int[256];
            int inkCount = 0;
            for (int i = start; i < end; i++) {
                int value = gray[i] & 255;
                paper[value]++;
                if (labels[i] == OmrMeasurePostProcessor.STAFF || labels[i] == OmrMeasurePostProcessor.NOTEHEAD) {
                    ink[value]++;
                    inkCount++;
                }
            }
            if (inkCount < 100) return null;
            int dark = quantile(ink, inkCount / 8);
            int light = quantile(paper, (int) ((end - start) * .9));
            return dark >= 95 && light - dark >= 48 ? new Tone(dark, light) : null;
        }

        private static int quantile(int[] histogram, int at) {
            for (int i = 0; i < histogram.length; i++) {
                at -= histogram[i];
                if (at < 0) return i;
            }
            return 255;
        }

        void apply(byte[] raster, int first, int end) {
            var table = new byte[256];
            for (int i = 0; i < table.length; i++)
                table[i] = (byte) Math.max(0, Math.min(255, 25 + (i - ink) * 220 / (paper - ink)));
            for (int i = first; i < end; i++) raster[i] = table[raster[i] & 255];
        }
    }
}
