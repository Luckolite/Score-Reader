// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Lyric text can cross unused staff lines within a bracketed vocal score.
 * Preserve every physical row. Refuse to discard events on any ruled voice. */
final class UnbarredText {
    private UnbarredText() {}

    private record Lane(int index, int count, int first, int end, float gap) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        if (rows == null || rows.size() < 8 || rows.size() > 48 || gray == null || labels == null
                || gray.length != (long) w * h || labels.length != gray.length
                || score.notes().size() > 2048 || score.measures().size() > 96) return score;
        var facts = score.clockContextSource();
        if (facts.partWords().size() < 2 || facts.partWords().size() > 512
                || facts.noteCount() != score.notes().size() || facts.restCount() != score.rests().size()) return score;
        var lanes = new ArrayList<Lane>();
        for (int i = 1; i + 1 < rows.size(); i++) {
            var row = rows.get(i);
            if (row.count() < 4 || row.index() <= 0 || row.index() + 1 >= row.count()
                    || rows.get(i - 1).index() != row.index() - 1 || rows.get(i + 1).index() != row.index() + 1
                    || rows.get(i - 1).count() != row.count() || rows.get(i + 1).count() != row.count()) continue;
            float center = .5f * (row.top() + row.bottom()) / h;
            int first = -1, end = 0;
            for (int m = 0; m < score.measures().size(); m++) {
                var bar = score.measures().get(m);
                if (center < bar.top() || center > bar.bottom()) continue;
                if (first < 0) first = m;
                end = m + 1;
            }
            if (first < 0 || end - first < 3 || end - first > 16) continue;
            float g = row.gap();
            int left = Math.round(w * score.measures().get(first).left());
            if (g < 7 || g > 32 || left < 6 * g || left + 2 * g >= w || row.top() < 0 || row.bottom() >= h) continue;
            int header = 0;
            for (int y = Math.round(row.top()); y < row.bottom(); y++)
                for (int x = left - Math.round(6 * g); x < left + g; x++)
                    if (labels[y * w + x] == 3) header++;
            if (header > .1f * g * g) continue;
            int links = 0;
            for (int m = first; m + 1 < end; m++) {
                int x = Math.round(.5f * w * (score.measures().get(m).right() + score.measures().get(m + 1).left()));
                if (cut(gray, w, h, x, row, .72f)) { links = 0; break; }
                if (cut(gray, w, h, x, rows.get(i - 1), .88f) && cut(gray, w, h, x, rows.get(i + 1), .88f)) links++;
            }
            if (links >= 2) lanes.add(new Lane(row.index(), row.count(), first, end, g));
        }
        if (lanes.size() < 2) return score;
        var beamed = new BitSet();
        var beams = score.beamSource().resolve();
        for (var group : beams.groups())
            for (var column : group.columns()) column.owners().forEach(beamed::set);
        for (var column : beams.detachedColumns()) column.owners().forEach(beamed::set);
        var drop = new BitSet();
        var rests = new BitSet();
        var transfers = new HashMap<Integer, ScoreNoteEvent>();
        for (var lane : lanes) {
            if (lanes.stream().noneMatch(l -> l.index == lane.index && l.count == lane.count
                    && l.first != lane.first)) continue;
            var indices = new ArrayList<Integer>();
            for (int i = 0; i < score.notes().size(); i++) {
                var n = score.notes().get(i);
                if (n.staffCount() == lane.count && n.staffIndex() == lane.index
                        && n.measureIndex() >= lane.first && n.measureIndex() < lane.end) indices.add(i);
            }
            if (indices.isEmpty() || indices.size() > 48 || indices.stream().anyMatch(beamed::get)) continue;
            if (indices.size() == 1) {
                int index = indices.get(0);
                var moved = ledger(score, index, w, h, gray, lane.gap);
                if (moved != null) transfers.put(index, moved);
                continue;
            }
            if (!allText(score, indices)) continue;
            for (int j : indices) drop.set(j);
            for (int i = 0; i < score.rests().size(); i++) {
                var r = score.rests().get(i);
                if (r.staffCount() == lane.count && r.staffIndex() == lane.index && r.measureIndex() >= lane.first
                        && r.measureIndex() < lane.end && !r.isFullMeasure() && !facts.ownsRest(i, r.measureIndex())
                        && word(score, r.measureIndex(), r.positionInMeasure(), r.pageY()) >= 0) rests.set(i);
            }
        }
        if (drop.isEmpty() && transfers.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            if (drop.get(i)) continue;
            edited.add(transfers.getOrDefault(i, score.notes().get(i)));
            owners.add(i);
        }
        var result = score.withNotes(edited, owners);
        var context = facts.withoutUnownedNotes(drop);
        if (!rests.isEmpty()) {
            var kept = new ArrayList<ScoreRestEvent>();
            for (int i = 0; i < score.rests().size(); i++) if (!rests.get(i)) kept.add(score.rests().get(i));
            result = result.withRests(kept);
            context = context.withoutRestAliases(rests);
        }
        return result.withClockContextSource(context);
    }

    static boolean cut(byte[] gray, int w, int h, int x, PlayingTechniqueDetector.Staff staff, float fraction) {
        int top = Math.round(staff.top()), bottom = Math.round(staff.bottom());
        if (top < 0 || bottom >= h || bottom <= top) return false;
        int reach = Math.round(2.2f * staff.gap());
        for (int at = Math.max(2, x - reach); at <= Math.min(w - 3, x + reach); at++) {
            int hits = 0;
            for (int y = top; y < bottom; y++) {
                for (int u = -2; u <= 2; u++) if ((gray[y * w + at + u] & 255) < 160) { hits++; break; }
            }
            if (hits >= fraction * (bottom - top)) return true;
        }
        return false;
    }

    private static int word(ScorePageInterpretation score, int m, float position, float y) {
        var bar = score.measures().get(m);
        float x = bar.left() + position * (bar.right() - bar.left());
        for (var word : score.clockContextSource().partWords()) {
            var b = word.bounds();
            if (b.left() <= x && x <= b.right() && b.top() <= y && y <= b.bottom()
                    && word.text().chars().filter(Character::isLetter).count() >= 3) return word.ordinal();
        }
        return -1;
    }

    private static boolean allText(ScorePageInterpretation score, List<Integer> owners) {
        var words = new HashSet<Integer>();
        var bars = new HashSet<Integer>();
        int stems = 0;
        for (int i : owners) {
            var n = score.notes().get(i);
            if (score.clockContextSource().ownsNote(i) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.tupletDivisor() != 1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.articulations() != 0 || n.augmentationDots() != 0 || n.crossStaffBeam()) return false;
            int word = word(score, n.measureIndex(), n.positionInMeasure(), n.pageY());
            if (word < 0) return false;
            if (n.stemDirection() != 0) stems++;
            words.add(word);
            bars.add(n.measureIndex());
        }
        return owners.size() >= 4 && stems * 5 < owners.size() && words.size() >= 2 && bars.size() >= 2;
    }

    private static ScoreNoteEvent ledger(ScorePageInterpretation score, int i, int w, int h, byte[] gray, float gap) {
        var n = score.notes().get(i);
        if (n.staffStep() > -3 || n.stemDirection() != 1 || n.crossStaffBeam() || n.boundaryTies() != 0
                || n.tiedFromPrevious() || n.articulations() != 0 || n.beamCount() != 0
                || score.clockContextSource().ownsNote(i)) return null;
        var bar = score.measures().get(n.measureIndex());
        float span = (bar.right() - bar.left()) * w;
        ScoreNoteEvent mate = null;
        for (var v : score.notes()) {
            if (v.measureIndex() != n.measureIndex() || v.staffIndex() != n.staffIndex() + 1
                    || v.staffCount() != n.staffCount() || v.staffStep() != 9
                    || Math.abs(v.positionInMeasure() - n.positionInMeasure()) * span > .42f * gap
                    || v.pageY() <= n.pageY()) continue;
            mate = v;
        }
        if (mate == null || !dash(gray, w, h, Math.round(bar.left() * w + n.positionInMeasure() * span),
                Math.round((n.pageY() + mate.pageY()) * h * .5f), gap)) return null;
        for (var other : score.notes()) {
            if (other.measureIndex() == n.measureIndex() && other.staffIndex() == mate.staffIndex()
                    && other.staffStep() == mate.staffStep() + 2
                    && Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span < gap) return null;
        }
        for (var witness : score.notes()) {
            if (witness.measureIndex() != n.measureIndex() || witness.staffIndex() != mate.staffIndex()
                    || witness.staffStep() != mate.staffStep() + 2 || witness.stemDirection() != n.stemDirection()
                    || Math.abs(witness.pageY() - n.pageY()) * h > .48f * gap
                    || Math.abs(witness.positionInMeasure() - n.positionInMeasure()) < .1f) continue;
            for (var v : score.notes()) {
                if (v.measureIndex() != n.measureIndex() || v.staffIndex() != mate.staffIndex()
                        || v.staffStep() != mate.staffStep() || Math.abs(v.pageY() - mate.pageY()) * h > .42f * gap
                        || Math.abs(v.positionInMeasure() - witness.positionInMeasure()) * span > .42f * gap) continue;
                return new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), witness.staffStep(), mate.staffIndex(),
                        n.staffCount(), n.pageY(), n.tiedFromPrevious(), n.augmentationDots(), n.beamCount(),
                        n.writtenAccidental(), n.unbeamedDurationBeats(), n.tupletDivisor(), n.followingRestBeats(),
                        n.articulations(), mate.clefBottomDiatonic(), n.crossStaffBeam(), n.leadingRestBeats(),
                        n.compactOpening(), n.octaveShift(), n.boundaryTies(), n.tupletNormalNotes(),
                        n.stemDirection(), n.kind(), n.visualSize(), n.harmonicSemitones(), n.openStringTouch());
            }
        }
        return null;
    }

    static boolean dash(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int rows = 0;
        int radius = Math.round(.9f * gap);
        for (int j = y - Math.round(.33f * gap); j <= y + .33f * gap; j++) {
            int mass = 0;
            for (int i = x - radius; i <= x + radius; i++) if ((ink[j * w + i] & 255) < 160) mass++;
            if (mass > 1.42f * gap) rows++;
        }
        return rows >= .12f * gap && rows <= .45f * gap;
    }
}
