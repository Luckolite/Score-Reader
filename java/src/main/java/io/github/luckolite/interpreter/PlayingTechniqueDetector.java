// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

final class PlayingTechniqueDetector {
    record Staff(float top, float bottom, float gap, int index, int count) {}

    private record MeasureStaff(int measure, int staff) {}

    enum WordAdmission {
        UNCLASSIFIED,
        CONTEXT_QUALIFIED,
        FP_GLYPH_QUALIFIED
    }

    record Word(
            String text,
            float left,
            float top,
            float right,
            float bottom,
            WordAdmission admission) {
        Word(String text, float left, float top, float right, float bottom) {
            this(text, left, top, right, bottom, WordAdmission.UNCLASSIFIED);
        }

        Word {
            java.util.Objects.requireNonNull(admission);
        }
    }

    private static final Pattern TOKEN_PUNCTUATION = Pattern.compile("^[.,:;]+|[.,:;]+$");
    private static final Pattern TOKEN_SPACE = Pattern.compile("\\s+");
    private static final Pattern DYNAMIC_TOKEN = Pattern.compile("ppp|pp|p|mp|mf|fff|ff|f");

    private PlayingTechniqueDetector() {}

    static boolean isDynamicToken(String text) {
        return DYNAMIC_TOKEN.matcher(text).matches();
    }

    static int technique(String word) {
        if (word == null) return -1;
        String text = word.trim().toLowerCase(Locale.ROOT);
        if (isAsciiToken(text)) {
            int left = 0, right = text.length();
            while (left < right && isTokenPunctuation(text.charAt(left))) left++;
            while (right > left && isTokenPunctuation(text.charAt(right - 1))) right--;
            return singleTechnique(text.substring(left, right));
        }
        String clean = TOKEN_PUNCTUATION.matcher(text).replaceAll("");
        // A dynamic and an expression can share one OCR line. Accept only a
        // complete two-token direction, never arbitrary prose or negation.
        String[] phrase = TOKEN_SPACE.split(clean);
        if (phrase.length == 2 && isDynamicToken(phrase[0]))
            clean = TOKEN_PUNCTUATION.matcher(phrase[1]).replaceAll("");
        if (phrase.length == 2) {
            int mode = singleTechnique(TOKEN_PUNCTUATION.matcher(phrase[0]).replaceAll(""));
            String qualifier = TOKEN_PUNCTUATION.matcher(phrase[1]).replaceAll("");
            if ((mode == ScoreTechniqueChange.ARCO || mode == ScoreTechniqueChange.PIZZICATO)
                    && singleTechnique(qualifier) < 0) {
                var directions = ExpressiveDirectionText.parse(qualifier);
                if (directions.size() == 1
                        && directions.get(0).kind()
                                == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                        && directions.get(0).qualifierText().isEmpty()) return mode;
            }
        }
        return singleTechnique(clean);
    }

    private static boolean isAsciiToken(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= ' ' || c >= 127) return false;
        }
        return true;
    }

    private static boolean isTokenPunctuation(char c) {
        return c == '.' || c == ',' || c == ':' || c == ';';
    }

    private static int singleTechnique(String clean) {
        return switch (clean) {
            case "pizz", "pizzicato" -> ScoreTechniqueChange.PIZZICATO;
            case "arco" -> ScoreTechniqueChange.ARCO;
            case "cantabile" -> ScoreTechniqueChange.CANTABILE;
            case "sostenuto" -> ScoreTechniqueChange.SOSTENUTO;
            case "marcato" -> ScoreTechniqueChange.MARCATO;
            case "ordinario", "ord" -> ScoreTechniqueChange.ORDINARIO;
            default -> -1;
        };
    }

    static List<ScoreTechniqueChange> detectWithBows(
            List<Word> words,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            byte[] labels,
            byte[] gray,
            int width,
            int height) {
        return detectWithBows(words, staffs, measures, notes, labels, gray, width, height, gray);
    }

    static List<ScoreTechniqueChange> detectWithBows(
            List<Word> words, List<Staff> staffs, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] gray, int width, int height, byte[] original) {
        var staffWords = PrintedArcoWord.recover(words, gray, width, height);
        if (gray != null && !notes.isEmpty() && !staffWords.isEmpty())
            staffWords = staffWords.stream().filter(word -> PrintedExpressionRecognition.reservedLowerCaption(
                    measures, notes, staffs, word, words, gray, width, height) == null || !words.contains(word)).toList();
        List<ScoreTechniqueChange> result =
                new ArrayList<>(detect(staffWords, staffs, measures, notes, width, height));
        result.addAll(
                BowDirectionDetector.detect(labels, gray, width, height, staffs, measures, notes, words, original));
        result.sort(
                Comparator.comparingInt(ScoreTechniqueChange::measureIndex)
                        .thenComparingDouble(ScoreTechniqueChange::positionInMeasure)
                        .thenComparingInt(ScoreTechniqueChange::staffIndex));
        return List.copyOf(result);
    }

    static List<ScoreTechniqueChange> detect(
            List<Word> words,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            int width,
            int height) {
        if (words.isEmpty()) return List.of();
        List<ScoreTechniqueChange> result = new ArrayList<>();
        // A single caption or a small note list is cheaper to scan directly.
        boolean index = words.size() > 1 && notes.size() >= 48;
        List<ScoreTechniqueChange> ordinaryChanges = null;
        List<TechniqueTextRegions.Region> localRegions = null;
        Map<MeasureStaff, List<ScoreNoteEvent>> notesByStaff = null;
        Map<Staff, List<Integer>> measuresByStaff = null;
        Map<MeasureStaff, List<ScoreTechniqueChange>> changesByStaff = null;
        for (Word word : words) {
            int technique = technique(word.text);
            if (technique < 0) continue;
            if (localRegions == null)
                localRegions = TechniqueTextRegions.above(staffs, measures, notes, width, height);
            float x = word.left * width;
            float top = word.top * height, bottom = word.bottom * height;
            Staff owner = null;
            float best = Float.MAX_VALUE, second = Float.MAX_VALUE;
            boolean ownerBelow = false, distantPizzicato = false, distantArco = false;
            boolean shortPizzicato = technique == ScoreTechniqueChange.PIZZICATO
                    && word.text.strip().matches("(?i)pizz[.]?");
            for (Staff staff : staffs) {
                var frame = TechniqueTextRegions.local(staff, x, localRegions);
                float above = (frame.top - bottom) / staff.gap;
                float below = (top - frame.bottom) / staff.gap;
                // Some engraved pizzicato captions sit above the regular direction band
                // to clear stems or other text. The wider band needs a nearby written head.
                boolean outerPizzicato = shortPizzicato && above > 4.2f && above <= 4.6f
                        && (word.right - word.left) * width <= staff.gap * 4.5f
                        && bottom - top <= staff.gap * 2.5f;
                boolean raisedArco = technique == ScoreTechniqueChange.ARCO && above > 4.2f
                        && above <= 9f && staff.count == 1
                        && (word.right - word.left) * width >= 2 * staff.gap
                        && (word.right - word.left) * width <= 6 * staff.gap
                        && bottom - top >= staff.gap && bottom - top <= 3 * staff.gap;
                boolean upper = above >= -.6f && (above <= 4.2f || outerPizzicato || raisedArco);
                // OCR boxes and the row-wide staff frame can differ by half a gap.
                // Require the expression to extend beyond the bottom rule too.
                boolean lowerArco = technique == ScoreTechniqueChange.ARCO && staff.count == 1
                        && word.text.strip().matches("(?i)arco[.]?") && below >= .5f
                        && (word.right - word.left) * width >= 2 * staff.gap
                        && (word.right - word.left) * width <= 6 * staff.gap
                        && bottom - top >= staff.gap && bottom - top <= 3 * staff.gap;
                boolean lower =
                        (technique >= ScoreTechniqueChange.CANTABILE || lowerArco)
                                && below >= -.6f
                                && below <= 4.2f
                                && bottom >= frame.bottom + staff.gap * .5f;
                if (!upper && !lower) continue;
                boolean isBelow = lower && (!upper || Math.abs(below) < Math.abs(above));
                float distance = isBelow ? Math.abs(below) : Math.abs(above);
                if (distance < best) {
                    second = best;
                    best = distance;
                    owner = staff;
                    ownerBelow = isBelow;
                    distantPizzicato = outerPizzicato;
                    distantArco = raisedArco;
                } else second = Math.min(second, distance);
            }
            // A below-staff expression must have an unambiguous nearest lane.
            // Keep the established above-staff attachment behavior otherwise.
            if (owner == null || (ownerBelow || distantPizzicato || distantArco) && second-best < .6f) {
                if (technique == ScoreTechniqueChange.CANTABILE) {
                    var raised = elevatedCantabile(word,staffs,localRegions,measures,notes,width,height);
                    if (raised != null && !result.contains(raised)) {
                        result.add(raised);
                        if (TechniqueOwnershipPolicy.RAISED_CANTABILE_COUNTS_AS_TEXT && index) {
                            if (changesByStaff == null) changesByStaff = new HashMap<>();
                            var key = new MeasureStaff(raised.measureIndex(), raised.staffIndex());
                            changesByStaff.computeIfAbsent(key, ignored -> new ArrayList<>()).add(raised);
                        }
                    }
                }
                continue;
            }
            int measure = -1;
            float closest = Float.MAX_VALUE;
            float horizontalGap = owner.gap / width;
            List<Integer> staffMeasures = null;
            if (index) {
                if (measuresByStaff == null) measuresByStaff = new HashMap<>();
                staffMeasures = measuresByStaff.computeIfAbsent(
                        owner, staff -> measuresForStaff(staff, measures, height));
            }
            float center = (owner.top + owner.bottom) * .5f / height;
            float verticalGap = owner.gap / height;
            int limit = staffMeasures == null ? measures.size() : staffMeasures.size();
            for (int i = 0; i < limit; i++) {
                int m = staffMeasures == null ? i : staffMeasures.get(i);
                var region = measures.get(m);
                if (staffMeasures == null
                        && (center < region.top() - verticalGap
                                || center > region.bottom() + verticalGap)) continue;
                if (word.left > region.right() + horizontalGap * .5f) continue;
                float distance = Math.max(0, region.left() - word.left);
                if (distance < closest) {
                    closest = distance;
                    measure = m;
                }
            }
            if (measure < 0 || closest > horizontalGap * 5) continue;
            boolean lowReturn = ownerBelow && technique == ScoreTechniqueChange.ARCO;
            if (!lowReturn && !distantPizzicato && !distantArco && (technique == ScoreTechniqueChange.PIZZICATO || technique == ScoreTechniqueChange.ARCO)
                    && overBarline(word, owner, words, staffs, measures, notes, measure, width, height))
                measure++;
            var region = measures.get(measure);
            float position =
                    Math.max(
                            0,
                            Math.min(
                                    1,
                                    (word.left - region.left())
                                            / (region.right() - region.left())));
            // Engravers center labels slightly to the right of the first affected head.
            // Snap to that head only within one staff gap; otherwise retain the printed slot.
            float nearest = horizontalGap / (region.right() - region.left());
            if (distantPizzicato) nearest *= .65f;
            boolean snapped = false;
            float printedPosition = distantArco || lowReturn
                    ? position + (word.right - word.left) / (4 * (region.right() - region.left()))
                    : distantPizzicato
                    ? position + (word.right - word.left) / (3 * (region.right() - region.left()))
                    : position;
            if (index && notesByStaff == null) {
                notesByStaff = new HashMap<>();
                for (var note : notes) {
                    var key = new MeasureStaff(note.measureIndex(), note.staffIndex());
                    notesByStaff.computeIfAbsent(key, ignored -> new ArrayList<>()).add(note);
                }
            }
            var key = index ? new MeasureStaff(measure, owner.index) : null;
            var measureNotes = index ? notesByStaff.getOrDefault(key, List.of()) : notes;
            if (lowReturn && !lowerArcoRun(word, owner, measureNotes, region, measure, width, height)) continue;
            Staff ledgerFrame = distantArco ? TechniqueTextRegions.local(owner, x, localRegions) : null;
            for (var note : measureNotes) {
                if (!index && (note.measureIndex() != measure || note.staffIndex() != owner.index))
                    continue;
                if (lowReturn && note.stemDirection() >= 0) continue;
                if (ledgerFrame != null && !clearsLedgerHead(word, ledgerFrame, note, height)) continue;
                float d = Math.abs(note.positionInMeasure() - printedPosition);
                if (d <= nearest) {
                    nearest = d;
                    position = note.positionInMeasure();
                    snapped = true;
                }
            }
            if ((distantPizzicato || distantArco || lowReturn) && !snapped) continue;
            var change =
                    new ScoreTechniqueChange(
                            measure, position, owner.index, owner.count, technique);
            boolean duplicate = false;
            List<ScoreTechniqueChange> localChanges;
            if (index) {
                if (changesByStaff == null) changesByStaff = new HashMap<>();
                localChanges = changesByStaff.computeIfAbsent(key, ignored -> new ArrayList<>());
            } else if (TechniqueOwnershipPolicy.RAISED_CANTABILE_COUNTS_AS_TEXT) {
                localChanges = result;
            } else {
                if (ordinaryChanges == null) ordinaryChanges = new ArrayList<>();
                localChanges = ordinaryChanges;
            }
            for (var prior : localChanges) {
                if ((index || prior.measureIndex() == measure && prior.staffIndex() == owner.index)
                        && prior.technique() == technique
                        && Math.abs(prior.positionInMeasure() - position) < .03f) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                if (localChanges != result) localChanges.add(change);
                result.add(change);
            }
        }
        result.sort(
                Comparator.comparingInt(ScoreTechniqueChange::measureIndex)
                        .thenComparingDouble(ScoreTechniqueChange::positionInMeasure)
                        .thenComparingInt(ScoreTechniqueChange::staffIndex));
        return List.copyOf(result);
    }

    // High ledger notes push arco above the ordinary text band. Check the same
    // pitched head that will own the change, including its local rule projection.
    private static boolean clearsLedgerHead(Word word, Staff frame, ScoreNoteEvent note, int height) {
        float gap = frame.gap;
        float y = note.pageY() * height;
        float clearance = y - word.bottom * height;
        return note.staffCount() == 1 && note.staffStep() >= 12 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && clearance >= .35f * gap && clearance <= 4 * gap
                && Math.abs(frame.bottom - note.staffStep() * gap * .5f - y) <= gap;
    }

    // When a second staff is close, a caption between systems can belong to
    // either. Only recover a lower arco at the start of a beamed downstem run.
    private static boolean lowerArcoRun(Word word, Staff row, List<ScoreNoteEvent> notes,
            MeasureRegion bar, int measure, int width, int height) {
        float gap = row.gap;
        float span = (bar.right() - bar.left()) * width;
        float target = (word.left - bar.left() + (word.right - word.left) * .25f) * width;
        float last = 0;
        int count = 0;
        for (var note : notes) {
            if (note.measureIndex() != measure || note.staffCount() != 1) continue;
            float x = note.positionInMeasure() * span;
            if (x < target - gap) {
                if (note.stemDirection() < 0 && note.beamCount() > 0 && target - x < 2.75f * gap)
                    return false;
                continue;
            }
            if (note.stemDirection() >= 0) {
                if (x > target + gap) return false;
                continue;
            }
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() == 0) return false;
            if (count == 0) {
                float clearance = (word.top - note.pageY()) * height;
                if (x > target + gap || clearance < 2 * gap || clearance > 7 * gap) return false;
            } else if (x - last < gap || x - last > 4 * gap) return false;
            last = x;
            if (++count == 3) return true;
        }
        return false;
    }

    private static List<Integer> measuresForStaff(Staff staff, List<MeasureRegion> measures, int height) {
        float center = (staff.top + staff.bottom) * .5f / height;
        float gap = staff.gap / height;
        var result = new ArrayList<Integer>();
        for (int m = 0; m < measures.size(); m++) {
            var region = measures.get(m);
            if (center < region.top() - gap || center > region.bottom() + gap) continue;
            result.add(m);
        }
        return result;
    }

    private static ScoreTechniqueChange elevatedCantabile(Word word,List<Staff> staffs,
            List<TechniqueTextRegions.Region> localRegions,List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,int width,int height) {
        if (!word.text().strip().equalsIgnoreCase("cantabile")) return null;
        float left = word.left() * width;
        ScoreTechniqueChange accepted = null;
        for (var staff : staffs) {
            var frame = TechniqueTextRegions.local(staff,left,localRegions);
            float gap = staff.gap(), above = (frame.top()-word.bottom()*height)/gap;
            if (gap < 8 || gap > 28 || above <= 4.2f || above > 6.3f
                    || (word.right()-word.left())*width < 5*gap
                    || (word.right()-word.left())*width > 13*gap) continue;
            float center = (staff.top()+staff.bottom())*.5f/height;
            for (int m = 0; m < measures.size(); m++) {
                var bar = measures.get(m);
                if (center < bar.top() || center > bar.bottom() || Math.abs(bar.left()*width-left) > gap)
                    continue;
                ScoreNoteEvent first = null;
                for (var note : notes)
                    if (note.measureIndex()==m && note.staffIndex()==staff.index()
                            && note.staffCount()==staff.count() && note.kind()==ScoreNoteEvent.Kind.PITCHED
                            && note.visualSize()==ScoreNoteEvent.VisualSize.FULL
                            && (first==null || note.positionInMeasure()<first.positionInMeasure())) first=note;
                if (first==null || first.tiedFromPrevious() || first.positionInMeasure()>.35f
                        || first.pageY()*height > frame.top()+gap*.45f) continue;
                float head = (bar.left()+first.positionInMeasure()*(bar.right()-bar.left()))*width;
                if (head < left-gap*.45f || head > left+gap*2.6f) continue;
                if (accepted != null) return null;
                accepted = new ScoreTechniqueChange(m,first.positionInMeasure(),staff.index(),
                        staff.count(),ScoreTechniqueChange.CANTABILE);
            }
        }
        return accepted;
    }

    // A repeated mode printed over a barline can begin to the left of the
    // first affected attack. Require that attack under the word and a matching
    // caption above another part. Keep captions that could own a prior note.
    private static boolean overBarline(Word word, Staff owner, List<Word> words, List<Staff> staffs,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, int measure, int width, int height) {
        if (measure+1 >= measures.size() || owner.count < 3 || owner.count > 8
                || words.size() > 512 || staffs.size() > 64 || notes.size() > 2048 || width <= 0 || height <= 0) return false;
        var before = measures.get(measure);
        var after = measures.get(measure+1);
        float gap = owner.gap / width;
        if (!word.text.strip().matches("(?i)(?:pizz(?:icato)?|arco)[.]?")
                || !(owner.gap >= 8 && owner.gap <= 32) || after.left() < before.right()
                || after.left()-before.right() > 2*gap || word.left < before.right()-1.5f*gap
                || word.left > after.left() || word.right <= after.left()
                || word.right-word.left < 2*gap || word.right-word.left > 9*gap
                || (owner.top+owner.bottom)*.5f/height < after.top()
                || (owner.top+owner.bottom)*.5f/height > after.bottom()) return false;
        float first = Float.POSITIVE_INFINITY;
        boolean prior = false;
        for (var n : notes) {
            if (n.staffIndex() != owner.index || n.staffCount() != owner.count) continue;
            if (n.measureIndex() == measure) {
                prior = true;
                if (before.left()+n.positionInMeasure()*(before.right()-before.left())+gap >= word.left)
                    return false;
            } else if (n.measureIndex() == measure+1) {
                float x = after.left()+n.positionInMeasure()*(after.right()-after.left());
                if (x <= word.right && (n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED))
                    return false;
                first = Math.min(first,x);
            }
        }
        if (!prior || first > word.right || first-after.left() > 4*gap) return false;
        for (var peer : words) {
            if (peer == word || Math.abs(peer.left-word.left) > 2*gap
                    || Math.abs(peer.right-word.right) > 2.5f*gap || peer.right < first
                    || !peer.text.strip().equalsIgnoreCase(word.text.strip())) continue;
            for (var row : staffs) {
                if (row.index == owner.index || row.count != owner.count
                        || Math.abs(row.top-owner.top) < 4*owner.gap) continue;
                float center = (row.top + row.bottom)*.5f/height;
                if (center < before.top() || center > before.bottom()
                        || center < after.top() || center > after.bottom()) continue;
                float clearance = row.top - peer.bottom*height;
                if (clearance >= -.6f*row.gap && clearance <= 4.2f*row.gap) return true;
            }
        }
        return false;
    }

}
