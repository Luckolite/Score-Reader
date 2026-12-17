// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** A moving piano voice may pass between staves while the other voice stays on its own stems. */
final class PianoVoiceHandoffs {
    private PianoVoiceHandoffs() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] gray, int w, int h) {
        if (raw == null || gray == null || raw == gray || w <= 0 || h <= 0
                || raw.length != (long) w * h || gray.length != raw.length) return score;
        var notes = score.notes();
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < score.rests().size(); i++) {
            var r = score.rests().get(i);
            if (r.staffCount() == 2 && r.measureIndex() >= 0 && r.measureIndex() < score.measures().size())
                rows.computeIfAbsent(r.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        rows.values().removeIf(ids -> ids.size() != 2);
        if (rows.isEmpty()) return score;
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            int m = notes.get(i).measureIndex();
            if (rows.containsKey(m)) lanes.computeIfAbsent(m, ignored -> new ArrayList<>()).add(i);
        }
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        var added = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var rests = new ArrayList<>(score.rests());
        var context = score.clockContextSource();
        for (var entry : lanes.entrySet()) {
            int m = entry.getKey();
            var bar = score.measures().get(m);
            float gap = (bar.bottom() - bar.top()) * h / 20;
            float span = w * (bar.right() - bar.left());
            if (!(gap >= 12 && gap <= 26 && span > 14 * gap) || bar.cadenceQuarterBeats() != 0
                    || m == 0 && score.openingPickup()) continue;
            var ids = entry.getValue();
            if (ids.stream().anyMatch(i -> !ordinary(notes.get(i)))) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bass = ids.stream().filter(i -> notes.get(i).staffIndex() == 1).toList();
            var upper = ids.stream().filter(i -> notes.get(i).staffIndex() == 0).toList();
            var pair = rows.get(m);
            pair.sort(Comparator.comparingDouble(i -> rests.get(i).positionInMeasure()));
            var first = rests.get(pair.get(0));
            var second = rests.get(pair.get(1));
            if (first.kind() != ScoreRestEvent.Kind.LITERAL || second.kind() != ScoreRestEvent.Kind.LITERAL
                    || first.durationBeats() != .25) continue;
            if (first.staffIndex() == 0 && second.staffIndex() == 1 && second.durationBeats() == .25) {
                openingOctave(score, bar, first, second, bass, upper, raw, gray, w, h, gap, span, edits, added);
            } else if (first.staffIndex() == 1 && second.staffIndex() == 1 && PrintedRestDotEvidence.eighthValue(second)
                    && !context.ownsRest(pair.get(1), m)) {
                arpeggio(score, bar, pair.get(1), bass, upper, raw, gray, w, h, gap, span, edits, removed, rests);
            }
        }
        if (edits.isEmpty()) return score;
        var result = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            if (removed.get(i)) continue;
            result.add(edits.getOrDefault(i, notes.get(i)));
            owners.add(i);
            if (added.containsKey(i)) {
                result.add(added.get(i));
                owners.add(-1);
            }
        }
        var clock = context.withoutNoteObservations(edits.keySet()).withoutUnownedNotes(removed);
        if (!added.isEmpty()) {
            int next = 0;
            var insertionOwners = new ArrayList<Integer>();
            for (int owner : owners) insertionOwners.add(owner < 0 ? -1 : next++);
            clock = clock.afterNoteInsertions(insertionOwners);
        }
        return score.withNotes(result, owners).withRests(rests).withClockContextSource(clock.withRestCount(rests.size()));
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED && !n.crossStaffBeam()
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !ScoreNoteTiming.grace(n)
                && n.tupletDivisor() == 1 && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static void openingOctave(ScorePageInterpretation score, MeasureRegion bar,
            ScoreRestEvent first, ScoreRestEvent second, List<Integer> bass, List<Integer> upper,
            byte[] raw, byte[] gray, int w, int h, float gap, float span,
            HashMap<Integer, ScoreNoteEvent> edits, HashMap<Integer, ScoreNoteEvent> added) {
        if (bass.size() != 12 || upper.size() != 7) return;
        var notes = score.notes();
        var lead = notes.get(bass.get(0));
        var octave = notes.get(bass.get(4));
        var entry = notes.get(upper.get(0));
        if (lead.positionInMeasure() > .12f || lead.stemDirection() != -1 || lead.tiedFromPrevious()
                || lead.articulations() != 0 || lead.boundaryTies() != 0
                || octave.diatonicPitchIdentity() - lead.diatonicPitchIdentity() != 7
                || octave.stemDirection() != -1 || octave.beamCount() != 0 || octave.unbeamedDurationBeats() != 1
                || octave.followingRestBeats() != .25 || entry.leadingRestBeats() != .25
                || Math.abs(first.positionInMeasure() - octave.positionInMeasure()) * span > .6f * gap
                || Math.abs(second.positionInMeasure() - notes.get(upper.get(3)).positionInMeasure()) * span > .6f * gap
                || score.clockContextSource().ownsNote(upper.get(0))) return;
        float step = (octave.positionInMeasure() - lead.positionInMeasure()) / 4;
        if (!(step * span > gap && step * span < 3 * gap)) return;
        for (int k = 0; k < 8; k++) {
            if (k == 4) continue;
            int id = k < 4 ? bass.get(k) : upper.get(k - 5);
            var n = notes.get(id);
            if (n.beamCount() != 2 && !(k == 3 && n.beamCount() == 1)
                    || k > 0 && n.stemDirection() != 1 || n.augmentationDots() != 0
                    || n.followingRestBeats() != 0 || k != 5 && n.leadingRestBeats() != 0
                    || Math.abs(n.positionInMeasure() - lead.positionInMeasure() - step * k) > .4f * step
                    || k < 4 && score.clockContextSource().ownsNote(id)) return;
        }
        for (int k = 3; k < 7; k++) {
            var n = notes.get(upper.get(k));
            var anchor = notes.get(upper.get(k < 5 ? 3 : 5));
            if (Math.abs(n.positionInMeasure() - anchor.positionInMeasure()) * span > .4f * gap
                    || ScoreNoteTiming.writtenDurationBeats(n) != (k < 5 ? 1.5 : .5)) return;
        }
        for (int k = 5; k < bass.size(); k++)
            if (notes.get(bass.get(k)).beamCount() != 2 || notes.get(bass.get(k)).augmentationDots() != 0) return;
        for (var plane : List.of(raw, gray)) {
            var down = OpposedSixteenthVoice.sourceStem(lead, bar, plane, w, h, gap, -1);
            var up = new PairedTremoloInk.Stem[4];
            for (int i = 0; i < 4; i++)
                up[i] = OpposedSixteenthVoice.sourceStem(notes.get(bass.get(i)), bar, plane, w, h, gap, 1);
            if (down == null || up[0] == null || up[0].x() - down.x() < .68f * gap
                    || up[0].x() - down.x() > 1.3f * gap || down.endY() - down.headY() > 4.5f * gap
                    || !OpposedSixteenthVoice.doubleRails(plane, w, h, gap, 1, up, 0, 3, 4, .4f, 130)) return;
        }
        edits.put(bass.get(0), lead.withStemDirection(1));
        edits.put(bass.get(3), notes.get(bass.get(3)).withBeamCount(2));
        added.put(bass.get(0), lead.withBeamAndStem(0, -1, 1));
        // No quarter rest is printed above the bass run. Preserve the silence only in the voice clock.
        edits.put(upper.get(0), entry.withLeadingRest(1.25f));
    }

    private static void arpeggio(ScorePageInterpretation score, MeasureRegion bar, int restIndex,
            List<Integer> bass, List<Integer> upper, byte[] raw, byte[] gray, int w, int h, float gap, float span,
            HashMap<Integer, ScoreNoteEvent> edits, BitSet removed, List<ScoreRestEvent> rests) {
        if (bass.size() < 8 || bass.size() > 12 || upper.size() < 5) return;
        var notes = score.notes();
        var context = score.clockContextSource();
        int tail = bass.size() - 1;
        var corner = notes.get(bass.get(3));
        var eighth = notes.get(bass.get(4));
        var hook = notes.get(bass.get(tail));
        var chord = notes.get(bass.get(5));
        var rest = rests.get(restIndex);
        if (corner.beamCount() != 1 || corner.stemDirection() != 0 || eighth.beamCount() != 1
                || eighth.followingRestBeats() != rest.durationBeats() || hook.stemDirection() != 1 || hook.beamCount() != 0
                || hook.unbeamedDurationBeats() != 1 || hook.positionInMeasure() < .65f
                || rest.positionInMeasure() <= eighth.positionInMeasure()
                || rest.positionInMeasure() >= chord.positionInMeasure()
                || notes.get(bass.get(0)).leadingRestBeats() != .25
                || PianoHookAndBeamAliases.anchoredHook(score, bass.get(3))
                || PianoHookAndBeamAliases.anchoredHook(score, bass.get(tail))) return;
        for (int k = 0; k <= tail; k++) {
            var n = notes.get(bass.get(k));
            if (context.ownsNote(bass.get(k)) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.augmentationDots() != 0 || k > 0 && n.leadingRestBeats() != 0
                    || k != 4 && n.followingRestBeats() != 0
                    || k < 3 && (n.stemDirection() != 1 || n.beamCount() != 2)
                    || k >= 5 && k < tail && (n.stemDirection() != -1 || n.beamCount() != 0
                            || n.unbeamedDurationBeats() != 1
                            || (n.positionInMeasure() - chord.positionInMeasure()) * span > .4f * gap)) return;
        }
        int count = 0;
        var opening = notes.get(upper.get(0));
        while (count < upper.size()) {
            int id = upper.get(count);
            var n = notes.get(id);
            if ((n.positionInMeasure() - opening.positionInMeasure()) * span > .45f * gap) break;
            if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.beamCount() != 1
                    || n.stemDirection() != -1 || n.followingRestBeats() != 0 || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || context.ownsNote(id)) return;
            count++;
        }
        if (count < 2 || count == upper.size()) return;
        var next = notes.get(upper.get(count));
        if (next.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                || Math.abs(next.positionInMeasure() - eighth.positionInMeasure()) * span > .6f * gap) return;
        float left = bar.left() * w;
        int hx = Math.round(left + hook.positionInMeasure() * span), hy = Math.round(hook.pageY() * h);
        int cx = Math.round(left + corner.positionInMeasure() * span), cy = Math.round(corner.pageY() * h);
        if (hx < 2 * gap || hx + 2 * gap >= w || hy < 3 * gap || hy + gap >= h
                || cx < 2 * gap || cx + gap >= w || cy < gap || cy + gap >= h) return;
        for (var plane : List.of(raw, gray)) {
            if (!arpeggioStroke(plane, w, h, left + chord.positionInMeasure() * span,
                    rest.pageY() * h, gap)) return;
            var up = new PairedTremoloInk.Stem[3];
            for (int k = 0; k < 3; k++) up[k] = OpposedSixteenthVoice.sourceStem(
                    notes.get(bass.get(k)), bar, plane, w, h, gap * 1.17f, 1);
            if (!OpposedSixteenthVoice.doubleRails(plane, w, h, gap, 1, up, 0, 2, 2, .48f, 125)
                    || Math.abs(up[2].x() - cx) > gap * .28f || cy < up[2].endY()
                    || cy - up[2].endY() > .5f * gap || !quarter(plane, w, hx, hy, gap)) return;
        }
        float y = opening.pageY() * h + (opening.staffStep() - 4) * gap * .5f;
        int flag = findFlag(raw, gray, w, h, left + span * opening.positionInMeasure(),
                left + span * next.positionInMeasure(), y, gap);
        if (flag < 0 || findFlag(raw, gray, w, h, left + span * eighth.positionInMeasure(),
                left + span * chord.positionInMeasure(), rest.pageY() * h, gap) < 0) return;
        removed.set(bass.get(3));
        removed.set(bass.get(tail));
        edits.put(bass.get(4), eighth.withFollowingRest(.5f));
        for (int i = 5; i < tail; i++) edits.put(bass.get(i), notes.get(bass.get(i)).withFollowingRest(1));
        for (int i = 0; i < count; i++) edits.put(upper.get(i), notes.get(upper.get(i)).withFollowingRest(.5f));
        rests.set(restIndex, new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                rest.pageHeight(), 1, 2, .5));
        rests.add(new ScoreRestEvent(hook.measureIndex(), hook.positionInMeasure(), (hy - gap) / h,
                2.5f * gap / h, 1, 2, 1));
        rests.add(new ScoreRestEvent(opening.measureIndex(), (flag + gap * .25f - left) / span, y / h,
                1.8f * gap / h, 0, 2, .5));
    }

    // The supposed dot belongs to an uninterrupted wavy stroke beside the chord.
    private static boolean arpeggioStroke(byte[] ink, int w, int h, float x, float y, float g) {
        int mid = Math.round(x - 1.23f * g), r = Math.round(.26f * g);
        int top = Math.round(y - 2 * g), bottom = Math.round(y + 1.65f * g);
        if (mid < r || mid + r >= w || top < 0 || bottom >= h || bottom <= top) return false;
        int present = 0, west = 0, east = 0;
        for (int i = top; i <= bottom; i++) {
            int p = i * w + mid;
            if (band(ink, p, r) > 0) present++;
            if ((ink[p - r] & 255) < 145) west++;
            if ((ink[p + r] & 255) < 145) east++;
        }
        return present > .92f * (bottom - top) && west > .3f * g && east > .3f * g;
    }

    private static int band(byte[] ink, int p, int radius) {
        int dark = 0;
        for (int dx = -radius; dx <= radius; dx++) if ((ink[p + dx] & 255) < 145) dark++;
        return dark;
    }

    /** The lower fork sits immediately above a rule, so sample the waist and both toes separately. */
    private static boolean quarter(byte[] ink, int w, int x, int y, float g) {
        int p = y * w + x, mid = p + Math.round(.25f * g), radius = Math.round(.72f * g);
        int tip = band(ink, mid - Math.round(1.91f * g) * w, radius);
        int body = band(ink, mid - Math.round(1.25f * g) * w, radius);
        int waist = band(ink, mid - Math.round(.57f * g) * w, radius);
        int fork = p + Math.round(.12f * g) * w;
        return tip > 0 && tip < .38f * g && body >= .45f * g && body <= .86f * g
                && waist > 0 && waist < .35f * g && band(ink, mid, radius) > .75f * g
                && (ink[fork] & 255) < 145 && (ink[fork + Math.round(.65f * g)] & 255) < 150
                && (ink[fork + Math.round(.32f * g)] & 255) > 150
                && band(ink, mid + Math.round(.55f * g) * w, radius) < .15f * g;
    }

    private static int findFlag(byte[] raw, byte[] gray, int w, int h, float a, float b, float line, float g) {
        if (!(a > g && b + g < w && b - a <= 10 * g && line > 2 * g && line + g < h)) return -1;
        for (int x = Math.round(a + .32f * (b - a)); x <= a + .63f * (b - a); x++)
            for (int y = Math.round(line - .85f * g); y <= line - .25f * g; y++)
                if (flag(raw, w, x, y, g) && flag(gray, w, x, y, g)) return x;
        return -1;
    }

    private static boolean flag(byte[] ink, int w, int x, int y, float g) {
        int p = y * w + x, radius = Math.round(.38f * g);
        int head = band(ink, p, radius);
        if (head < .43f * g || head > .72f * g || (ink[p - radius] & 255) < 150
                || (ink[p + radius] & 255) < 150 || (ink[p] & 255) > 125) return false;
        int stem = p + Math.round(.68f * g);
        return band(ink, stem, Math.round(.15f * g)) >= 2
                && band(ink, p + Math.round(.23f * g) * w + radius, radius) >= .42f * g
                && band(ink, p + Math.round(.41f * g) * w, radius) < .42f * g;
    }
}
