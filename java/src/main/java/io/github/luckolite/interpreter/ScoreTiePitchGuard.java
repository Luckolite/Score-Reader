// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Keeps a decoded tie only when its earlier same-pitch note is present. */
final class ScoreTiePitchGuard {
    private static final int[] SHARP_ORDER = {3, 0, 4, 1, 5, 2, 6};
    private static final int[] FLAT_ORDER = {6, 2, 5, 1, 4, 0, 3};
    private static final int[] LETTER_SEMITONES = {0, 2, 4, 5, 7, 9, 11};

    private ScoreTiePitchGuard() {}

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys) {
        return apply(notes, keys, false, true);
    }

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys,
            List<MixedStaffBrace.SystemPair> braces) {
        return apply(notes, keys, false, true, braces);
    }

    /** Resolve a held alteration or an evidenced contradiction after pages are assembled.
     * Do not rerun page-local absence checks or infer C major for an unknown key. */
    static List<ScoreNoteEvent> recheckWithKeyContext(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys) {
        return apply(notes, keys, true, false);
    }

    /** Caller-supplied inherited key is evaluation context, not a new printed mark.
     * Explicit page changes override it, including a signature at the opening. */
    static ScorePageInterpretation withInitialKeyContext(
            ScorePageInterpretation score, int fifths) {
        var keys = new ArrayList<ScoreKeyChange>();
        keys.add(new ScoreKeyChange(0, fifths));
        keys.addAll(score.keyChanges());
        var notes = apply(score.notes(), keys, true, true);
        if (notes == score.notes()) return score;
        return new ScorePageInterpretation(
                        score.measures(),
                        notes,
                        score.firstMeasureNumber(),
                        score.keyChanges(),
                        score.tempoChanges(),
                        score.meterChanges(),
                        score.rests(),
                        score.techniqueChanges(),
                        score.dynamicChanges(),
                        score.playbackDirections(),
                        score.expressiveEvents(),
                        score.slurSource(),
                        score.openingPickup(),
                        score.tremoloSource()).withBeamSource(score.beamSource())
                .carryMultiRestGroupsFrom(score)
                .withClockContextSource(score.clockContextSource());
    }

    private static List<ScoreNoteEvent> apply(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, boolean contextOnly, boolean pageLocal) {
        return apply(notes, keys, contextOnly, pageLocal, List.of());
    }

    private static List<ScoreNoteEvent> apply(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, boolean contextOnly, boolean pageLocal,
            List<MixedStaffBrace.SystemPair> braces) {
        List<ScoreNoteEvent> result = contextOnly ? null : new ArrayList<>(notes);
        boolean carried = false;
        PitchCache pitches = null;
        boolean mayCarry = false;
        for (int i = 0; i < notes.size(); i++) {
            ScoreNoteEvent current = notes.get(i);
            if (current.kind() != ScoreNoteEvent.Kind.PITCHED || !current.tiedFromPrevious())
                continue;
            if (pitches == null) {
                pitches = new PitchCache(keys, notes.size());
                // Page-local accidental state already handles ordinary ties in a fixed key.
                if (keys != null) for (var key : keys)
                    if (key.measureIndex() > 0) {
                        mayCarry = true;
                        break;
                    }
            }
            if ((current.boundaryTies() & 3) != 0) mayCarry = true;
            var active = result == null ? notes : result;
            int accidental = mayCarry ? heldAccidental(active, i, pitches, braces) : Integer.MIN_VALUE;
            if (accidental != Integer.MIN_VALUE) {
                if (accidental != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    if (result == null) result = new ArrayList<>(notes);
                    carried = true;
                    result.set(i, current.withWrittenAccidental(accidental));
                    pitches.invalidate(i);
                }
                continue;
            }
            boolean changed = explicitPitchChange(active, i, pitches, braces);
            if (contextOnly && !changed) continue;
            if (current.measureIndex() == 0 && !changed) continue;
            int pitch = pitches.get(i, current);
            if (pitch == Integer.MIN_VALUE && !changed) continue;
            boolean prior = false;
            for (int j = i - 1; !changed && pitch != Integer.MIN_VALUE && j >= 0; j--) {
                ScoreNoteEvent earlier = active.get(j);
                if (current.measureIndex() - earlier.measureIndex() > 1) break;
                if (earlier.kind() != ScoreNoteEvent.Kind.PITCHED
                        || !sameContinuingStaff(earlier, current)
                                && !MixedStaffBrace.continues(braces, earlier, current)) continue;
                if (earlier.measureIndex() == current.measureIndex()
                        && earlier.positionInMeasure() >= current.positionInMeasure() - .018f)
                    continue;
                if (pitches.get(j, earlier) == pitch) {
                    prior = true;
                    break;
                }
            }
            if (prior) continue;
            if (result == null) result = new ArrayList<>(notes);
            result.set(i, current.withoutIncomingTie());
        }
        if (pageLocal && carried) {
            // Use the local pitch for comparisons, then restore the unmarked source.
            // Assembly must be free to replace it when the preceding page arrives.
            BitSet pending = pendingOpening(notes);
            if (pending != null)
                for (int i = pending.nextSetBit(0); i >= 0; i = pending.nextSetBit(i + 1))
                    result.set(i, notes.get(i));
        }
        return result == null ? notes : result;
    }

    /** Only unmarked ties from an unresolved page edge use the opening key provisionally.
     * Follow each link once. A printed sign, reattack or ambiguous voice ends that chain. */
    static BitSet pendingOpening(List<ScoreNoteEvent> notes) {
        BitSet pending = null;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (pending == null && note.measureIndex() > 0) break;
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (note.measureIndex() == 0 && !note.tiedFromPrevious()
                    && (note.boundaryTies() & 3) != 0 && ordinary(note)) {
                if (pending == null) pending = new BitSet();
                pending.set(i);
            } else if (pending != null && note.tiedFromPrevious()) {
                int source = heldSource(notes, i);
                if (source >= 0 && pending.get(source)) pending.set(i);
            }
        }
        return pending;
    }

    /**
     * Resolve only an existing tie between adjacent, unambiguous attacks of the
     * same written register. A key change cannot retune a held note. A missing
     * opening key defers that decision to document assembly.
     */
    private static int heldAccidental(List<ScoreNoteEvent> notes, int i, PitchCache pitches,
            List<MixedStaffBrace.SystemPair> braces) {
        int source = heldSource(notes, i, braces);
        if (source < 0) return Integer.MIN_VALUE;
        var earlier = notes.get(source);
        var current = notes.get(i);
        int register = current.diatonicPitchIdentity() + 7 * current.octaveShift();
        int natural = writtenMidi(register, ScoreNoteEvent.ACCIDENTAL_NATURAL, 0);
        int before = earlier.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                ? pitches.get(source, earlier)
                : natural + ScoreNoteEvent.accidentalSemitones(earlier.writtenAccidental());
        if (before == Integer.MIN_VALUE) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (current.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
            return Integer.MIN_VALUE; // a printed target must pass the contradiction check
        if (before == pitches.get(i, current)) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int alter = before - natural;
        return alter == 2 ? ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP : alter;
    }

    /** A release can itself be tied to the first head of the page. */
    static ScoreNoteEvent heldOrigin(List<ScoreNoteEvent> notes, int index, int firstBar) {
        while (notes.get(index).tiedFromPrevious()
                && notes.get(index).writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            int prior = heldSource(notes, index);
            if (prior < 0 || notes.get(prior).measureIndex() < firstBar) break;
            index = prior;
        }
        return notes.get(index);
    }

    private static int heldSource(List<ScoreNoteEvent> notes, int i) {
        return heldSource(notes, i, List.of());
    }

    private static int heldSource(List<ScoreNoteEvent> notes, int i, List<MixedStaffBrace.SystemPair> braces) {
        var current = notes.get(i);
        if (current.leadingRestBeats() > 0 || (current.boundaryTies() & 3) != 0
                || !ordinary(current)) return -1;
        int register = current.diatonicPitchIdentity() + 7 * current.octaveShift();
        int source = -1, column = -1;
        for (int j = i - 1; j >= 0; j--) {
            var n = notes.get(j);
            int bars = current.measureIndex() - n.measureIndex();
            if (bars > 1 || bars < 0) break;
            boolean hand = MixedStaffBrace.continues(braces, n, current);
            if (!hand && n.staffIndex() != current.staffIndex()) continue;
            if (!hand && n.staffCount() != current.staffCount()) {
                if (MixedStaffBrace.provesTransition(braces, n, current)) continue;
                return -1;
            }
            if (column >= 0 && !sameColumn(n, notes.get(column))) break;
            // An unpitched attack still occupies its column, but cannot own a written tie.
            boolean matching = n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && n.diatonicPitchIdentity() + 7 * n.octaveShift() == register;
            if (column < 0 && sameColumn(n, current)) {
                if (matching) return -1;
                continue;
            }
            if (bars == 0 && n.positionInMeasure() >= current.positionInMeasure()) return -1;
            if (column < 0) column = j;
            if (!matching) continue;
            if (source >= 0) return -1;
            source = j;
        }
        if (source < 0) return -1;
        var earlier = notes.get(source);
        if (!ordinary(earlier) || earlier.followingRestBeats() > 0
                || earlier.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && !earlier.tiedFromPrevious()) return -1;
        for (int j = i + 1; j < notes.size() && sameColumn(notes.get(j), current); j++) {
            var n = notes.get(j);
            if (n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffIndex() == current.staffIndex()
                    && n.diatonicPitchIdentity() + 7 * n.octaveShift() == register)
                return -1;
        }
        return source;
    }

    private static boolean ordinary(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && note.harmonicSemitones() == 0 && note.openStringTouch() == null
                && note.articulations() == 0 && !note.crossStaffBeam()
                && (note.boundaryTies() & 16) == 0;
    }

    private static boolean sameColumn(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex()
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .018f;
    }

    /** Two different printed accidentals on one staff position cannot form a tie.
     * An inherited accidental is compared only with known key and clef evidence. */
    private static boolean explicitPitchChange(
            List<ScoreNoteEvent> notes, int index, PitchCache pitches, List<MixedStaffBrace.SystemPair> braces) {
        ScoreNoteEvent current = notes.get(index);
        if (current.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        int register = current.diatonicPitchIdentity() + 7 * current.octaveShift();
        for (int j = index - 1; j >= 0; j--) {
            ScoreNoteEvent earlier = notes.get(j);
            if (current.measureIndex() - earlier.measureIndex() > 1) break;
            if (earlier.kind() != ScoreNoteEvent.Kind.PITCHED
                    || !sameContinuingStaff(earlier, current) && !MixedStaffBrace.continues(braces, earlier, current)
                    || earlier.diatonicPitchIdentity() + 7 * earlier.octaveShift() != register
                    || earlier.harmonicSemitones() != current.harmonicSemitones()) continue;
            if (earlier.measureIndex() == current.measureIndex()
                    && earlier.positionInMeasure() >= current.positionInMeasure() - .018f) continue;
            if (earlier.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                return earlier.writtenAccidental() != current.writtenAccidental();
            int prior = pitches.get(j, earlier), pitch = pitches.get(index, current);
            return prior != Integer.MIN_VALUE && pitch != Integer.MIN_VALUE && prior != pitch;
        }
        return false;
    }

    /** A hidden lower staff does not change the identity of the continuing top staff.
     * Only adjacent systems with the same explicit clef qualify; recognition still
     * requires matching pitches and returning arcs at both printed endpoints. */
    static boolean sameContinuingStaff(ScoreNoteEvent earlier, ScoreNoteEvent current) {
        if (earlier.staffIndex() != current.staffIndex()) return false;
        if (earlier.staffCount() == current.staffCount()) return true;
        return earlier.staffIndex() == 0
                && Math.min(earlier.staffCount(), current.staffCount()) == 1
                && Math.max(earlier.staffCount(), current.staffCount()) == 2
                && current.measureIndex() == earlier.measureIndex() + 1
                && current.pageY() - earlier.pageY() > .04f
                && current.positionInMeasure() < .58f
                && earlier.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && earlier.clefBottomDiatonic() == current.clefBottomDiatonic();
    }

    /** Invocation-local memo. Invalidate a head when its written alteration is resolved. */
    private static final class PitchCache {
        private final List<ScoreKeyChange> keys;
        private final int size;
        private int[] values;
        private boolean[] computed;

        PitchCache(List<ScoreKeyChange> keys, int size) {
            this.keys = keys;
            this.size = size;
        }

        void invalidate(int index) {
            if (computed != null) computed[index] = false;
        }

        int get(int index, ScoreNoteEvent note) {
            if (computed != null && computed[index]) return values[index];
            int pitch = midi(note, keys);
            if (computed == null) {
                values = new int[size];
                computed = new boolean[size];
            }
            values[index] = pitch;
            computed[index] = true;
            return pitch;
        }
    }

    /** Latest effective bar wins. Preserve source order for declarations on the same bar. */
    static int keyAt(int bar, List<ScoreKeyChange> keys) {
        int latest = -1, fifths = Integer.MIN_VALUE;
        for (var key : keys) {
            if (key.measureIndex() < latest || key.measureIndex() > bar) continue;
            latest = key.measureIndex();
            fifths = key.fifths();
        }
        return fifths;
    }

    static int midi(ScoreNoteEvent note, List<ScoreKeyChange> keys) {
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN)
            return Integer.MIN_VALUE;
        int fifths = keyAt(note.measureIndex(), keys);
        if (fifths == Integer.MIN_VALUE) return Integer.MIN_VALUE;
        return writtenMidi(note.diatonicPitchIdentity(), note.writtenAccidental(), fifths)
                + 12 * note.octaveShift() + note.harmonicSemitones();
    }

    static int writtenMidi(int diatonic, int accidental, int fifths) {
        int letter = Math.floorMod(diatonic, 7), octave = Math.floorDiv(diatonic, 7);
        if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            accidental = 0;
            int[] order = fifths >= 0 ? SHARP_ORDER : FLAT_ORDER;
            for (int k = 0; k < Math.abs(fifths); k++)
                if (order[k] == letter) accidental = fifths > 0 ? 1 : -1;
        }
        return (octave + 1) * 12
                + LETTER_SEMITONES[letter]
                + ScoreNoteEvent.accidentalSemitones(accidental);
    }
}
