// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.util.regex.Pattern;
import io.github.luckolite.interpreter.ExpressionColumns.Column;
import io.github.luckolite.interpreter.ExpressionColumns.PrintedBinding;
import static io.github.luckolite.interpreter.ExpressionColumns.*;
import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;

import static io.github.luckolite.interpreter.ScoreExpressionDetector.*;

/** Binds printed directions before resolving them on the page clock. */
final class PrintedExpressionRecognition {
    private PrintedExpressionRecognition() {}

    static ScorePageInterpretation recognize(
            ScorePageInterpretation input,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            int width,
            int height,
            Set<PlayingTechniqueDetector.Word> symbols) {
        var score = TempoChangeDetector.recoverAboveLedgerTempos(
                input, words, staffs, gray, width, height);
        var events = new ArrayList<>(score.expressiveEvents());
        for (var feel : ScoreRhythmicFeel.capture(score, words, staffs, width, height))
            if (events.stream().noneMatch(existing -> existing.eventId().equals(feel.eventId())))
                events.add(feel);
        var printedBindings = new HashSet<PrintedBinding>();
        for (var existing : events) {
            List<Evidence> printed;
            if (PROVES_BOW_CAPTIONS) {
                printed =
                        existing.evidence().stream().filter(ExpressionColumns::isColumnEvidence)
                                .toList();
            } else {
                printed = existing.evidence().stream()
                        .filter(e -> e.sourceId().equals(SOURCE) || e.sourceId().equals(SYMBOL))
                        .toList();
            }
            if (printed.isEmpty()) continue;
            var current = column(existing);
            if (current.isEmpty()) continue;
            String text = "";
            if (existing.kind() == Kind.UNRESOLVED_DIRECTION) {
                var readings = printed.stream().map(e -> bindingText(e.printedText())).distinct().toList();
                if (readings.size() != 1) continue;
                text = readings.get(0);
            }
            var binding = printedBinding(score, current.get(), existing.kind(), existing.strength(),
                    existing.qualifierText(), text);
            if (binding != null) printedBindings.add(binding);
        }
        for (var original : stringCaptionWords(words, gray, width, height)) {
            if (original.text().strip().equalsIgnoreCase("puna corda")
                    && crossingInitial(original, gray, width, height))
                original = new PlayingTechniqueDetector.Word("una corda", original.left(), original.top(),
                        original.right(), original.bottom(), original.admission());
            original = PrintedTempoExpressionEvidence.relativeWords(original, words, width, height);
            if (original == null) continue;
            // OCR may attach a dynamic after a full stop. Keep its own detector independent.
            if (original.text().regionMatches(true, 0, "rubato.", 0, 7)
                    && original.text().substring(7).matches("ppp?|fff?|m[pf]|[pf]"))
                original = new PlayingTechniqueDetector.Word(original.text().substring(0, 7),
                        original.left(), original.top(), original.right(), original.bottom(), original.admission());
            var technique = voiceTechnique(score, staffs, original, words, gray, width, height);
            if (technique != null) {
                if (events.stream().noneMatch(old -> old.eventId().equals(technique.eventId()))) events.add(technique);
                continue;
            }
            var coda = PrintedDirectionOwnership.codaCharacterCaption(score, original, staffs, gray, width, height);
            var candidate = coda == null ? original : coda.word();
            boolean shortBowCaption;
            boolean rehearsalTempo;
            PlayingTechniqueDetector.Word word;
            if (PROVES_BOW_CAPTIONS) {
                shortBowCaption = shortBowCaptionText(candidate.text()) != null;
                rehearsalTempo = ExpressiveDirectionText.rehearsalTempoLabel(candidate.text()) != null;
                var qualified = rehearsalTempo ? PrintedTempoExpressionEvidence.localizedRehearsalTempo(candidate, gray, width, height) : candidate;
                if (qualified == null) continue;
                word = shortBowCaption ? provedShortBowCaption(qualified, gray, width, height) : qualified;
                if (word == null) continue;
            } else {
                rehearsalTempo = ExpressiveDirectionText.rehearsalTempoLabel(candidate.text()) != null;
                word = rehearsalTempo ? PrintedTempoExpressionEvidence.localizedRehearsalTempo(candidate, gray, width, height) : candidate;
                if (word == null) continue;
            }
            boolean admitted = EnglishCharacterOcrContext.admitted(word);
            boolean stackedCharacter = !admitted
                    && EnglishCharacterOcrContext.stackedCharacter(word.text());
            boolean intensity = !admitted && EnglishCharacterOcrContext.intensity(word.text());
            if (!admitted && !stackedCharacter && !intensity) continue;
            if (coveredPedalWord(word, words) || coveredVibratoWord(word, words)
                    || PrintedTempoExpressionEvidence.contextualTempoCrop(word, words, width, height)
                    || PrintedTempoExpressionEvidence.coveredTempoWord(word, words) || PrintedTempoExpressionEvidence.clippedLentoInVerse(word, words)) continue;
            boolean dance = ExpressiveDirectionText.danceTempo(word.text());
            if (dance || ExpressiveDirectionText.abbreviatedExpression(word.text())) {
                // A dance style is a printed instruction, without a numeric tempo change.
                var boundary = PrintedTempoBoundary.tempoBarline(score, staffs, word, gray, width, height, dance);
                if (boundary == null || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) continue;
                var owner = boundary.staff();
                boolean below = word.top() * height >= owner.bottom();
                if (dance ? owner.index() != 0 || word.bottom() * height > owner.top()
                        : !below || (word.right() - word.left()) * width > 7 * owner.gap()) continue;
                String id = dance ? "printed-dance-tempo:" + boundary.measure()
                        : "printed-espressivo:" + boundary.measure() + ":" + owner.index();
                if (events.stream().noneMatch(e -> e.eventId().equals(id)))
                    events.add(new ScoreExpressiveEvent(
                            id, Kind.UNRESOLVED_DIRECTION, Optional.of(new ScoreAnchor(boundary.measure(), 0)),
                            Optional.empty(), dance ? Scope.SCORE : Scope.PART, owner.index(), owner.count(),
                            Optional.empty(), Strength.UNSPECIFIED, dance ? "" : "staff-text-below",
                            List.of(new Evidence(SOURCE, 0, word.left(), owner.index(), owner.count(),
                                    dance ? word.text() : word.text().strip().replace(':', '.')))));
                continue;
            }
            var caption = PrintedTempoCaption.from(word, score);
            String directionText = caption == null ? word.text() : caption.text();
            List<ExpressiveDirectionText.Direction> directions;
            ScoreRestEvent stringRest = null;
            boolean stringCaption = ExpressiveDirectionText.isStringCaption(directionText)
                    || ExpressiveDirectionText.pianoCaption(directionText);
            if (PROVES_BOW_CAPTIONS) {
                var parsed = shortBowCaption
                        ? List.of(new ExpressiveDirectionText.Direction(
                                Kind.UNRESOLVED_DIRECTION, Strength.UNSPECIFIED, word.text(), ""))
                        : ExpressiveDirectionText.parse(directionText);
                directions = shortBowCaption || parsed.isEmpty() ? parsed
                        : parsed.stream().filter(d -> KINDS.contains(d.kind())).toList();
            } else {
                directions =
                        ExpressiveDirectionText.parse(directionText).stream()
                                .filter(d -> KINDS.contains(d.kind()))
                                .toList();
            }

            if (stringCaption)
                directions = List.of(new ExpressiveDirectionText.Direction(
                        Kind.UNRESOLVED_DIRECTION, Strength.UNSPECIFIED,
                        ExpressiveDirectionText.stringCaptionText(directionText), ""));
            if (directions.isEmpty() && caption != null)
                directions =
                        List.of(
                                new ExpressiveDirectionText.Direction(
                                        Kind.UNRESOLVED_DIRECTION,
                                        Strength.UNSPECIFIED,
                                        caption.text(),
                                        ""));
            if (directions.isEmpty()) continue;
            boolean release =
                    directions.stream()
                            .allMatch(d -> d.kind() == Kind.BREATH || d.kind() == Kind.CAESURA);
            float x = word.left() * width;
            boolean bowCaption;
            BowCaptionStaff captionStaff;
            PlayingTechniqueDetector.Staff staff;
            if (PROVES_BOW_CAPTIONS) {
                bowCaption = shortBowCaption || ExpressiveDirectionText.isBowCaption(directionText);
                captionStaff = bowCaption
                        ? bowCaptionOwner(score, staffs, word, gray, width, height) : null;
                if (bowCaption && captionStaff == null) continue;
                staff =
                        bowCaption ? captionStaff.staff() : PrintedDirectionStaff.at(
                                staffs,
                                score.measures(),
                                score.notes(),
                                gray,
                                width,
                                height,
                                x,
                                word.top() * height,
                                word.bottom() * height);
            } else {
                staff =
                        PrintedDirectionStaff.at(
                                staffs,
                                score.measures(),
                                score.notes(),
                                gray,
                                width,
                                height,
                                x,
                                word.top() * height,
                                word.bottom() * height);
            }
            if (directions.size() == 1 && ScoreExpressionDetector.isAttackAccent(directions.get(0).kind())) {
                staff = closeLowerAccent(score, staffs, staff, word, words, gray, width, height);
                if (staff == null) staff = compactAttackStaff(score, staffs, word, words, gray, width, height);
            }
            boolean metric = directions.stream().allMatch(d -> d.kind() == Kind.METRIC_MODULATION);
            if (metric && staff == null)
                staff =
                        PrintedDirectionStaff.at(
                                staffs,
                                score.measures(),
                                score.notes(),
                                gray,
                                width,
                                height,
                                word.right() * width,
                                word.top() * height,
                                word.bottom() * height);
            if (metric && staff == null && symbols.contains(word)) {
                for (var candidateStaff : staffs) {
                    if (!PrintedExpressionGlyphs.metricStaffRails(candidateStaff, gray, width, height,
                            Math.round(x), Math.round(word.top() * height), Math.round(word.bottom() * height))
                            && !PrintedExpressionGlyphs.metricStaffRails(candidateStaff, gray, width, height,
                                    Math.round(word.right() * width), Math.round(word.top() * height),
                                    Math.round(word.bottom() * height))) continue;
                    if (staff != null) {
                        staff = null;
                        break;
                    }
                    staff = candidateStaff;
                }
            }
            if (staff == null && symbols.contains(word) && word.text().equals("caesura")) {
                int gx = Math.round((word.left() + word.right()) * width * .5f);
                for (var lane : staffs) {
                    if (!PrintedExpressionGlyphs.caesuraStaffRails(lane, gray, width, height, gx,
                            Math.round(word.top() * height), Math.round(word.bottom() * height))) continue;
                    if (staff != null) {
                        staff = null;
                        break;
                    }
                    staff = lane;
                }
            }

            if (stringCaption) {
                staff = stringCaptionStaff(score, staffs, word, gray, width, height);
                if (staff == null) continue;
                if (word.text().equalsIgnoreCase("slap"))
                    stringRest = PrintedRestDirection.stringCaptionRest(score, staff, word, gray, width, height);
                var d = directions.get(0);
                directions = List.of(new ExpressiveDirectionText.Direction(
                        d.kind(), d.strength(), d.printedText(), word.top() * height >= staff.bottom()
                                ? "staff-text-below" : "staff-text-above"));
            }
            if (coda != null) staff = coda.staff();
            if (staff == null && word.right() > word.left())
                staff =
                        PrintedDirectionWordStaff.find(
                                staffs, score.measures(), score.notes(), gray, width, height, word);
            if (staff == null && directions.stream().allMatch(d -> switch (d.kind()) {
                case RITARDANDO, RALLENTANDO, RITENUTO, ACCELERANDO, A_TEMPO, TEMPO_MARKING -> true;
                default -> false;
            })) {
                staff = PrintedDirectionWordStaff.nearTempoWord(
                        staffs, score.measures(), score.notes(), gray, width, height, word);
            }
            if (PROVES_LEDGER_TEMPO_CAPTIONS) {
                if (staff == null && directions.stream().allMatch(d -> d.kind() == Kind.RALLENTANDO))
                    staff = PrintedDirectionWordStaff.nearRestoration(words, staffs, score.measures(),
                            score.notes(), gray, width, height, word);
                if (staff != null && directions.stream().allMatch(d -> switch (d.kind()) {
                    case RITARDANDO, RALLENTANDO, RITENUTO, ACCELERANDO -> true;
                    default -> false;
                }))
                    staff = PrintedDirectionWordStaff.preferLedgerAttack(staff, staffs, score.measures(),
                            score.notes(), gray, width, height, word);
            }
            if (metric && staff != null && symbols.contains(word)) {
                int boundary = TerminalExpressionRelease.terminalMetricBoundary(score.measures(), staff, word, width, height);
                if (boundary < 0) boundary = PrintedDirectionOwnership.metricMeterOnset(score, staff, word, width, height);
                if (boundary >= 0) {
                    var direction = directions.get(0);
                    String id = "printed-metric-boundary:" + boundary;
                    if (events.stream().noneMatch(e -> e.eventId().equals(id))) {
                        events.add(new ScoreExpressiveEvent(
                                id, Kind.METRIC_MODULATION,
                                Optional.of(new ScoreAnchor(boundary, 0)), Optional.empty(),
                                Scope.SCORE, staff.index(), staff.count(), Optional.empty(),
                                direction.strength(), direction.qualifierText(),
                                List.of(new Evidence(SYMBOL, 0, word.left(), staff.index(),
                                        staff.count(), direction.printedText()))));
                    }
                    continue;
                }
            }
            boolean relative = directions.size() == 1
                    && ExpressiveDirectionText.relativeCaption(directions.get(0));
            if (relative && (gray == null || gray.length != (long) width * height || !ScoreDynamicsDetector.containsInk(word, gray, width, height))) continue;
            if (relative)
                staff = PrintedDirectionWordStaff.relativeCaptionStaff(score, staffs, word, gray, width, height);
            ScoreNoteEvent closest =
                    staff == null ? null : PrintedDirectionOwnership.closestDirectionNote(score, staff, width, height, x, x);

            if (stringCaption) {
                closest = stringRest == null ? stringCaptionNote(score, staff, word, width, height) : null;
                if (closest == null && stringRest == null) continue;
            }
            if (closest == null)
                closest = PrintedDirectionWordStaff.openingCharacter(score, staffs, gray, width, height, word);
            if (staff != null && directions.size() == 1
                    && ScoreExpressionDetector.isAttackAccent(directions.get(0).kind())) {
                var underMark = compactAttackOwner(score, staff, word, gray, width, height);
                if (underMark != null) closest = underMark;
            }
            boolean metricBoundary = false;
            if (metric && staff != null) {
                float center = (staff.top() + staff.bottom()) * .5f / height;
                int next = -1;
                float boundary = -1;
                int boundaryCount = 0;
                for (int i = 0; i < score.measures().size(); i++) {
                    var region = score.measures().get(i);
                    float bx = region.left() * width;
                    if (center < region.top() - staff.gap() / height
                            || center > region.bottom() + staff.gap() / height) continue;
                    if (bx > x && bx < word.right() * width) {
                        boundaryCount++;
                        if (bx > boundary) {
                            boundary = bx;
                            next = i;
                        }
                    }
                }
                if (boundaryCount > 1) continue;
                if (next >= 0) {
                    metricBoundary = true;
                    closest = null;
                    float first = Float.POSITIVE_INFINITY;
                    for (var note : score.notes())
                        if (!note.crossStaffBeam()
                                && note.measureIndex() == next
                                && note.staffIndex() == staff.index()
                                && note.staffCount() == staff.count()) {
                            var region = score.measures().get(next);
                            float nx =
                                    (region.left()
                                                    + note.positionInMeasure()
                                                            * (region.right() - region.left()))
                                            * width;
                            if (nx >= boundary && nx - boundary <= staff.gap() * 8 && nx < first) {
                                first = nx;
                                closest = note;
                            }
                        }
                }
            }
            if (PROVES_BOW_CAPTIONS) {
                if (bowCaption) closest = captionAttack(score, staff, width, height, x, word.right() * width);
            }
            if (metricBoundary && closest == null) continue;
            if (closest == null && staff != null && word.right() > word.left())
                closest =
                        PrintedDirectionOwnership.closestDirectionNote(score, staff, width, height, x, word.right() * width);
            if (PROVES_LEDGER_TEMPO_CAPTIONS) {
                if (closest == null && staff != null
                        && directions.stream().anyMatch(d -> ExpressiveDirectionText.changingTempo(d.kind()))
                        && ExpressiveDirectionText.parse(directionText).stream()
                                .anyMatch(d -> d.kind() == Kind.CRESCENDO || d.kind() == Kind.DIMINUENDO))
                    closest = sustainedCompoundTempoColumn(score, staff, word, gray, width, height);
            }
            if (word.text().strip().equalsIgnoreCase("delicately") && staff != null
                    && word.bottom() * height <= staff.top())
                closest = PrintedDirectionOwnership.closestDirectionNote(score, staff, width, height, x, word.right() * width);
            if (stackedCharacter && (closest == null
                    || !PrintedDirectionOwnership.ownsStackedCharacter(score, word, words, staff, closest, gray, width, height)))
                continue;
            if (intensity) {
                closest = null;
                for (var lane : staffs) {
                    var owner = PrintedDirectionOwnership.intensityOwner(score, word, lane, gray, width, height);
                    if (owner == null) continue;
                    if (closest != null) {
                        closest = null;
                        break;
                    }
                    closest = owner;
                    staff = lane;
                }
                if (closest == null) continue;
            }
            if (word.text().strip().matches("(?i)vib[.]?|vibrato")) {
                var above = PrintedDirectionOwnership.highVibratoOwner(score, word, staffs, gray, width, height);
                if (above != null) {
                    closest = above.note();
                    staff = above.staff();
                }
            }
            if (release && symbols.contains(word) && staff != null) {
                var terminal = TerminalExpressionRelease.terminalReleaseNote(score, staff, width, height, word);
                // Preserve an existing owner in this measure. A different measure's
                // nearby attack cannot own a proved terminal release inside this one.
                if (terminal != null
                        && (closest == null || closest.measureIndex() != terminal.measureIndex()))
                    closest = terminal;
            }
            var terminalRest =
                    release && symbols.contains(word) && staff != null
                            ? TerminalExpressionRelease.terminalReleaseRest(score, staff, width, height, word)
                            : null;
            // A proved terminal silent column owns the sign after it, not an earlier
            // sounding note or a closer attack in the following written measure.
            var pedalCaptionRest =
                    PrintedRestDirection.findPedalCaption(score, staffs, word, gray, width, height);
            if (terminalRest != null || pedalCaptionRest != null || stringRest != null) closest = null;
            var rest =
                    terminalRest != null
                            ? terminalRest
                            : pedalCaptionRest != null
                                    ? pedalCaptionRest
                                    : closest == null
                                            ? PrintedRestDirection.find(
                                                    score, staffs, word, gray, width, height)
                                            : null;
            if (stringRest != null) rest = stringRest;
            if (directions.stream().anyMatch(direction ->
                    direction.kind() == Kind.A_TEMPO || direction.kind() == Kind.RITENUTO
                            || direction.kind() == Kind.TEMPO_MARKING || direction.kind() == Kind.TEMPO_PRIMO)) {
                var restoration = ExpressiveDirectionText.restorationCaption(word.text());
                var sectional = ExpressiveDirectionText.sectionalTempoCaption(word.text());
                boolean tempoPrimo = word.text().strip().matches("(?i)^tempo\\s+(?:i|primo)[.!]?$");
                boolean absoluteTempo = sectional != null && sectional.kind() == Kind.TEMPO_MARKING;
                if (sectional != null || tempoPrimo || restoration != null && (closest == null && rest == null
                        || !word.text().strip().matches("(?i)^a\\s+tempo[.!]?$"))) {
                    var direction = tempoPrimo ? directions.get(0) : sectional != null ? sectional : restoration;
                    var boundary = relative && closest != null ? null
                            : PrintedTempoBoundary.tempoBarline(score, staffs, word, gray, width, height, absoluteTempo);
                    if (relative && closest == null && (boundary == null || boundary.rank() > 2.5f)) continue;
                    if (boundary == null && absoluteTempo && !relative && !rehearsalTempo)
                        boundary = PrintedTempoBoundary.paddedOpening(score, staffs, word, words, gray, width, height);
                    if (boundary != null && (!rehearsalTempo || PrintedTempoExpressionEvidence.startsSystem(score, boundary.measure()))) {
                        int measure = boundary.measure();
                        String id = (sectional == null ? "printed-tempo-restoration:"
                                : "printed-sectional-tempo:") + measure;
                        var owner = boundary.staff();
                        var event = new ScoreExpressiveEvent(
                                id, direction.kind(), Optional.of(new ScoreAnchor(measure, 0)), Optional.empty(),
                                Scope.SCORE, owner.index(), owner.count(), Optional.empty(), direction.strength(),
                                direction.qualifierText(), List.of(new Evidence(
                                        SOURCE, 0, word.left(), owner.index(), owner.count(), word.text())));
                        if (!direction.qualifierText().isEmpty())
                            events.removeIf(previous -> previous.eventId().equals(id)
                                    && previous.qualifierText().isEmpty());
                        if (events.stream().noneMatch(previous -> previous.eventId().equals(id)))
                            events.add(event);
                        continue;
                    }
                }
                if (rehearsalTempo) continue;
                if (absoluteTempo && !relative) {
                    // A mid-bar word can own a silent printed entry before the next attack.
                    rest = PrintedRestDirection.tempoRest(score, staffs, word, gray, width, height);
                    if (rest != null) {
                        closest = PrintedTempoExpressionEvidence.alignedTempoAttack(score, rest);
                        if (closest != null) rest = null;
                    }
                    else if (!PrintedTempoExpressionEvidence.localTempoNote(score, closest, staff, word, width, height)) continue;
                }
            }
            if (closest == null && rest == null) continue;
            if (caption != null
                    && (closest != null ? closest.measureIndex() : rest.measureIndex())
                            != caption.measureIndex()) continue;
            var anchor =
                    closest != null
                            ? new Column(
                                    closest.measureIndex(),
                                    closest.staffIndex(),
                                    closest.staffCount(),
                                    closest.positionInMeasure(),
                                    false)
                            : new Column(
                                    rest.measureIndex(),
                                    rest.staffIndex(),
                                    rest.staffCount(),
                                    rest.positionInMeasure(),
                                    true);
            String target =
                    target(
                            anchor.measure(),
                            anchor.staff(),
                            anchor.count(),
                            anchor.position(),
                            anchor.rest());
            for (var direction : directions) {
                boolean disputed = disputedAction(direction, word, words, symbols)
                        || (ScoreExpressionDetector.isAttackAccent(direction.kind())
                                && disputedAttackStaff(score, staffs, word, anchor, width, height));
                boolean disputedAttack = disputed && ScoreExpressionDetector.isAttackAccent(direction.kind());
                if (disputed)
                    direction = new ExpressiveDirectionText.Direction(
                            Kind.UNRESOLVED_DIRECTION, Strength.UNSPECIFIED, direction.printedText(), "");
                if (anchor.rest()
                        && !PrintedRestDirection.allows(direction.kind())
                        && !PrintedRestDirection.allowsPedalCaption(
                                direction.kind(), direction.printedText())
                        && !(stringRest != null && stringCaption)
                        && !(terminalRest != null
                                && (direction.kind() == Kind.BREATH
                                        || direction.kind() == Kind.CAESURA))) continue;
                String id =
                        "printed-expression:"
                                + direction.kind()
                                + ":"
                                + (anchor.rest() ? "rest:" : "")
                                + target.substring(
                                        anchor.rest() ? REST_TARGET.length() : TARGET.length());
                if (direction.kind() == Kind.UNRESOLVED_DIRECTION || relative)
                    id += ":word:" + direction.printedText().trim();
                String eventId = id;
                if (events.stream().anyMatch(e -> e.eventId().equals(eventId))) continue;
                if (!disputed && !anchor.rest() && staff != null && staff.count() == 1 && anchor.count() == 1
                        && direction.kind() == Kind.UNRESOLVED_DIRECTION && direction.qualifierText().isEmpty()
                        && !symbols.contains(word) && word.top() * height >= staff.bottom() + .25f * staff.gap()
                        && word.top() * height <= staff.bottom() + 7 * staff.gap()
                        && gray != null && ScoreDynamicsDetector.containsInk(word, gray, width, height))
                    direction = new ExpressiveDirectionText.Direction(direction.kind(), direction.strength(),
                            direction.printedText(), "printed-word-below");
                var binding = printedBinding(score, anchor, direction.kind(), direction.strength(),
                        direction.qualifierText(), direction.printedText());
                if (binding != null && !printedBindings.add(binding)) continue;
                events.add(
                        new ScoreExpressiveEvent(
                                id,
                                direction.kind(),
                                Optional.empty(),
                                Optional.empty(),
                                Scope.UNRESOLVED,
                                anchor.staff(),
                                anchor.count(),
                                // A contradictory attack is source evidence only, not a timed instruction.
                                disputedAttack ? Optional.empty() : Optional.of(target),
                                direction.strength(),
                                direction.qualifierText(),
                                PROVES_BOW_CAPTIONS
                                        ? expressionEvidence(word, captionStaff, symbols, height,
                                                anchor.staff(), anchor.count(), direction.printedText())
                                        : List.of(
                                                new Evidence(
                                                        symbols.contains(word) ? SYMBOL : SOURCE,
                                                        0,
                                                        word.left(),
                                                        anchor.staff(),
                                                        anchor.count(),
                                                        direction.printedText()))));
            }
        }
        var existingIds = new HashSet<String>();
        for (var event : events) existingIds.add(event.eventId());
        for (var chord : PrintedChordSymbols.capture(score, words, staffs, width, height))
            if (existingIds.add(chord.eventId())) events.add(chord);
        for (var label : PrintedStaffLabels.capture(score, words, staffs, width, height))
            if (existingIds.add(label.eventId())) events.add(label);
        PrintedMovementHeading.addOpeningOrdinal(events, staffs, gray, width, height);
        return PrintedTempoSpans.apply(
                ScoreExpressionDetector.resolve(score.withExpressiveEvents(events), Float.NaN),
                words,
                staffs,
                gray,
                width,
                height);
    }

    /** Above and below labels can explicitly distinguish the simultaneous bowed and plucked voices. */
    private static ScoreExpressiveEvent voiceTechnique(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int width, int height) {
        var lower = reservedLowerCaption(score.measures(), score.notes(), staffs, word, words, gray, width, height);
        if (lower != null) return lower;
        if (word.text().strip().matches("(?i)arco[.]?") && gray != null) {
            var below = printedReturn(score, staffs, word, gray, width, height);
            if (below != null) return below;
        }
        return voiceCaption(score.measures(), score.notes(), staffs, word, words,
                gray, width, height, false);
    }

    // A staff-wide return affects playback as before. Retain its side on the exact
    // downstem column so both writers can position the existing instruction.
    private static ScoreExpressiveEvent printedReturn(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            byte[] gray, int width, int height) {
        if (!ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        float x = (word.left() + .25f * (word.right() - word.left())) * width;
        float y = word.top() * height;
        ScoreNoteEvent owner = null;
        for (var change : score.techniqueChanges()) {
            if (change.technique() != ScoreTechniqueChange.ARCO || change.staffCount() != 1
                    || change.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(change.measureIndex());
            float nx = (bar.left() + change.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.count() != 1 || Math.abs(x - nx) > gap || y < staff.bottom() + .5f * gap
                        || y > staff.bottom() + 4.2f * gap || !PlayingTechniqueDetector.lowerArcoRun(
                                word, staff, score.notes(), bar, change.measureIndex(), width, height)) continue;
                for (var note : score.notes()) {
                    if (note.measureIndex() != change.measureIndex() || note.staffCount() != 1
                            || note.positionInMeasure() != change.positionInMeasure()
                            || note.stemDirection() >= 0 || note.beamCount() == 0) continue;
                    if (owner != null && owner != note) return null;
                    owner = note;
                }
            }
        }
        return owner == null ? null : techniqueCaption(owner, word, "arco", true);
    }

    // A second system can have ledger notes immediately under the same word.
    // Reserve it for the upper system only when both opposing instructions agree.
    static ScoreExpressiveEvent reservedLowerCaption(List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int width, int height) {
        String text = word.text().strip();
        if (text.equalsIgnoreCase("pizz.") || text.equalsIgnoreCase("pizz"))
            return isolatedPluck(measures, notes, staffs, word, gray, width, height);
        if (!text.equalsIgnoreCase("arco") && !text.equalsIgnoreCase("arco.")) return null;
        return voiceCaption(measures, notes, staffs, word, words, gray, width, height, true);
    }

    private static ScoreExpressiveEvent voiceCaption(List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int width, int height, boolean reverse) {
        if (gray == null || (!reverse && !ExpressiveDirectionText.isVoiceTechniqueCaption(word.text()))
                || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        boolean below = reverse || !word.text().strip().equalsIgnoreCase("arco");
        String caption = below && !reverse ? "pizz." : "arco";
        int direction = below ? -1 : 1;
        float x = (word.left() + (word.right() - word.left()) / 3) * width;
        float top = word.top() * height, bottom = word.bottom() * height;
        ScoreNoteEvent owner = null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!(gap > 0)) continue;
            float span = (word.right() - word.left()) * width;
            boolean wide = span > 5 * gap || bottom - top > 2.4f * gap;
            if (wide && (!below || span > 6 * gap || bottom - top > 3.75f * gap)) continue;
            var frame = PrintedDirectionStaff.local(staff, measures, notes,
                    gray, width, height, x);
            if (frame == null) continue;
            float clearance = below ? (top - frame.bottom()) / gap : (frame.top() - bottom) / gap;
            if (below ? clearance < .5f || clearance > 7 : clearance < 3.6f || clearance > 7.5f) continue;
            boolean extended = below && (reverse || wide || clearance > 4.3f);
            if (extended && !pairedUpper(words, frame, x, gray, width, height, reverse)) continue;
            var lane = notes.stream().filter(note -> note.staffIndex() == staff.index()
                    && note.staffCount() == staff.count() && !note.crossStaffBeam()
                    && note.kind() == ScoreNoteEvent.Kind.PITCHED
                    && (note.articulations() & NoteOrnament.GRACE) == 0
                    && note.pageY() * height >= frame.top() - 6 * gap
                    && note.pageY() * height <= frame.bottom() + 3 * gap).toList();
            ScoreNoteEvent candidate = null;
            float distance = .8f * gap;
            for (var note : lane) {
                if (note.stemDirection() != direction) continue;
                var bar = measures.get(note.measureIndex());
                float nx = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
                float delta = Math.abs(x - nx);
                if (delta > distance) continue;
                candidate = note;
                distance = delta;
            }
            if (candidate == null || !hasOpposedVoice(candidate, lane, measures, width, gap))
                continue;
            if (reverse) {
                var attack = candidate;
                var bar = measures.get(attack.measureIndex());
                if (lane.stream().noneMatch(n -> n.measureIndex() == attack.measureIndex()
                        && n.stemDirection() == 1 && n.staffStep() > attack.staffStep()
                        && Math.abs(n.positionInMeasure() - attack.positionInMeasure())
                                * (bar.right() - bar.left()) * width < .4f * gap)) continue;
            }
            if (extended) {
                float distanceToHead = top - candidate.pageY() * height;
                if (distanceToHead < 2 * gap || distanceToHead > 5 * gap || candidate.beamCount() == 0)
                    continue;
            }
            if (owner != null) return null;
            owner = candidate;
        }
        if (owner == null) return null;
        return techniqueCaption(owner, word, caption, below);
    }

    // A short lower interjection can sit much closer to the next system than
    // to its own staff. Require two independent shafts under a continuing run.
    private static ScoreExpressiveEvent isolatedPluck(List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            byte[] gray, int width, int height) {
        if (gray == null || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        float span = (word.right() - word.left()) * width;
        float x = word.left() * width + span / 3, top = word.top() * height;
        ScoreNoteEvent owner = null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() != 1 || !(gap > 0) || span < 2 * gap || span > 6.5f * gap
                    || (word.bottom() - word.top()) * height > 4.5f * gap
                    || Math.abs(top - staff.bottom()) > 9 * gap) continue;
            var frame = PrintedDirectionStaff.local(staff, measures, notes, gray, width, height, x);
            if (frame == null || top < frame.bottom() + 2 * gap || top > frame.bottom() + 7 * gap) continue;
            for (var first : notes) {
                if (first.staffCount() != 1 || first.stemDirection() != -1 || first.beamCount() < 1
                        || first.pageY() * height < frame.bottom()
                        || top - first.pageY() * height < 1.5f * gap
                        || top - first.pageY() * height > 5 * gap) continue;
                var bar = measures.get(first.measureIndex());
                float scale = (bar.right() - bar.left()) * width;
                if (Math.abs(bar.left() * width + first.positionInMeasure() * scale - x) > .65f * gap) continue;
                if (!isolatedPair(first, notes, scale, gap)) continue;
                if (owner != null) return null;
                owner = first;
            }
        }
        return owner == null ? null : techniqueCaption(owner, word, "pizz.", true);
    }

    static boolean isolatedPair(ScoreNoteEvent first, List<ScoreNoteEvent> notes, float scale, float gap) {
        ScoreNoteEvent other = null;
        for (var n : notes) {
            if (n.measureIndex() != first.measureIndex()) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1 || n.crossStaffBeam()
                    || n.beamCount() != 2 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE) != 0 || n.stemDirection() == 0) return false;
            if (n.stemDirection() == -1 && n != first) {
                float dx = (n.positionInMeasure() - first.positionInMeasure()) * scale;
                if (other != null || dx < gap || dx > 5 * gap || n.beamCount() < 1) return false;
                other = n;
            }
        }
        if (other == null || first.followingRestBeats() != 0 || !(other.followingRestBeats() > 0)
                || other.positionInMeasure() - first.positionInMeasure() < .025f) return false;
        boolean before = false, after = false, atFirst = false, atOther = false;
        for (var n : notes) {
            if (n.measureIndex() != first.measureIndex() || n.stemDirection() != 1) continue;
            if (n.beamCount() < 1 || n.staffStep() < Math.max(first.staffStep(), other.staffStep()) + 3)
                return false;
            float a = (n.positionInMeasure() - first.positionInMeasure()) * scale;
            float b = (n.positionInMeasure() - other.positionInMeasure()) * scale;
            if (a > .4f * gap && b < -.4f * gap) return false;
            before |= a < -gap;
            after |= b > gap;
            atFirst |= Math.abs(a) < .4f * gap;
            atOther |= Math.abs(b) < .4f * gap;
        }
        return before && after && atFirst && atOther;
    }

    private static ScoreExpressiveEvent techniqueCaption(ScoreNoteEvent owner, PlayingTechniqueDetector.Word word,
            String caption, boolean below) {
        String target = target(owner.measureIndex(), owner.staffIndex(), owner.staffCount(),
                owner.positionInMeasure(), false);
        return new ScoreExpressiveEvent("printed-voice-technique:" + target + ":" + caption,
                Kind.UNRESOLVED_DIRECTION, Optional.empty(), Optional.empty(), Scope.UNRESOLVED,
                owner.staffIndex(), owner.staffCount(), Optional.of(target), Strength.UNSPECIFIED,
                below ? "staff-text-below" : "staff-text-above",
                List.of(new Evidence(SOURCE, 0, word.left(), owner.staffIndex(), owner.staffCount(), caption)));
    }

    // A matched upper instruction can explain a distant lower caption, but
    // never authorize a technique switch for the whole staff.
    private static boolean pairedUpper(List<PlayingTechniqueDetector.Word> words,
            PlayingTechniqueDetector.Staff frame, float x, byte[] gray, int width, int height, boolean reverse) {
        float gap = frame.gap();
        for (var word : words) {
            float span = (word.right() - word.left()) * width;
            float clearance = frame.top() - word.bottom() * height;
            if (span >= 2 * gap && span <= 6 * gap && Math.abs(word.left() * width + span / 3 - x) <= gap
                    && clearance >= .3f * gap && clearance <= 5 * gap
                    && word.text().strip().matches(reverse ? "(?i)pizz[.]?" : "(?i)arco[.]?")
                    && ScoreDynamicsDetector.containsInk(word, gray, width, height)) return true;
        }
        return false;
    }

    private static boolean hasOpposedVoice(ScoreNoteEvent owner, List<ScoreNoteEvent> lane,
            List<MeasureRegion> measures, int width, float gap) {
        var bar = measures.get(owner.measureIndex());
        float span = (bar.right() - bar.left()) * width;
        return lane.stream().filter(note -> note.measureIndex() == owner.measureIndex()
                && note.stemDirection() == owner.stemDirection()
                && Math.abs(note.positionInMeasure() - owner.positionInMeasure()) * span <= 9 * gap)
                .anyMatch(note -> lane.stream().anyMatch(opposite -> opposite.measureIndex() == note.measureIndex()
                        && opposite.stemDirection() == -note.stemDirection()
                        && opposite.staffStep() != note.staffStep()
                        && Math.abs(opposite.positionInMeasure() - note.positionInMeasure()) * span < .4f * gap));
    }

    private static final class CaptionPatterns {
        private static final Pattern VIBRATO_WORD = Pattern.compile("(?i)vib\\.?|vibrato");
        private static final Pattern VIBRATO_PHRASE =
                Pattern.compile("(?i)(?:vib\\.?|vibrato)\\s*\\(abrupt\\s+cut[- ]off\\)");
    }

    // A compact accent between staves can cover an attack on either one.
    // Do not resolve an edge owner by vertical proximity when a note
    // on the other staff is more closely centered under the same ink.
    private static boolean disputedAttackStaff(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            Column anchor, int width, int height) {
        if (anchor.rest() || anchor.count() != 2 || anchor.measure() < 0
                || anchor.measure() >= score.measures().size()) return false;
        var bar = score.measures().get(anchor.measure());
        float top = word.top() * height, bottom = word.bottom() * height;
        float left = word.left() * width, right = word.right() * width;
        float scale = (bar.right() - bar.left()) * width;
        float center = (left + right) * .5f;
        float x = bar.left() * width + scale * anchor.position();
        for (int i = 1; i < staffs.size(); i++) {
            var upper = staffs.get(i - 1);
            var lower = staffs.get(i);
            if (upper.count() != 2 || lower.count() != 2 || upper.index() != 0 || lower.index() != 1)
                continue;
            float gap = Math.min(upper.gap(), lower.gap());
            float above = top - upper.bottom(), below = lower.top() - bottom;
            if (!(gap > 0 && above >= .75f * gap && below >= .75f * gap
                    && Math.max(above, below) <= 2.5f * gap && Math.abs(above - below) <= 1.25f * gap
                    && right > left && right - left <= 3.5f * gap
                    && Math.abs(x - center) > .45f * gap && x >= left - .25f * gap && x <= right + .25f * gap)) continue;
            for (var note : score.notes()) {
                if (note.measureIndex() != anchor.measure() || note.staffCount() != 2
                        || note.staffIndex() == anchor.staff() || note.crossStaffBeam()
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
                float peer = bar.left() * width + scale * note.positionInMeasure();
                if (peer >= left && peer <= right
                        && Math.abs(peer - center) + .1f * gap < Math.abs(x - center)) return true;
            }
        }
        return false;
    }

    // OCR may offer two readings of the same ink. Keep both literals for review before
    // event-ID deduplication can turn input order into an audible decision.
    private static boolean disputedAction(
            ExpressiveDirectionText.Direction direction, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, Set<PlayingTechniqueDetector.Word> symbols) {
        Kind kind = direction.kind();
        boolean metric = kind == Kind.METRIC_MODULATION;
        boolean attack = ScoreExpressionDetector.isAttackAccent(kind);
        if ((!metric && !attack && kind != Kind.PEDAL_DOWN && kind != Kind.PEDAL_UP)
                || symbols.contains(word)) return false;
        float width = word.right() - word.left(), height = word.bottom() - word.top();
        if (!(width > 0 && height > 0)) return false;
        for (var other : words) {
            if (other == word || other.text().equals(word.text())
                    || Math.min(word.right(), other.right()) - Math.max(word.left(), other.left())
                            < .8f * Math.max(width, other.right() - other.left())
                    || Math.min(word.bottom(), other.bottom()) - Math.max(word.top(), other.top())
                            < .8f * Math.max(height, other.bottom() - other.top())
                    || !EnglishCharacterOcrContext.admitted(other)) continue;
            if (metric) {
                var rival = MetricModulationText.parse(other.text());
                if (rival.isPresent() && !rival.get().encode().equals(direction.qualifierText()))
                    return true;
            } else if (attack) {
                // Coincident OCR boxes can bind to different staves after slight padding changes.
                // Compare the musical action so equivalent spellings such as fz and sfz still agree.
                for (var rival : ExpressiveDirectionText.parse(other.text()))
                    if (rival.kind() != kind && ScoreExpressionDetector.isAttackAccent(rival.kind())) return true;
            } else if (!coveredPedalWord(other, words)) {
                for (var rival : ExpressiveDirectionText.parse(other.text()))
                    if (rival.kind() == (kind == Kind.PEDAL_DOWN ? Kind.PEDAL_UP : Kind.PEDAL_DOWN))
                        return true;
            }
        }
        return false;
    }

    private static boolean coveredPedalWord(
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words) {
        String token = word.text().trim().toLowerCase(Locale.ROOT);
        if (CACHES_CAPTION_PATTERNS) {
            if (!token.equals("ped") && !token.equals("ped.") && !token.equals("pedale")) return false;
        } else {
            if (!token.matches("ped(?:ale|\\.?)")) return false;
        }
        float height = word.bottom() - word.top();
        if (!(height > 0) || !(word.right() > word.left())) return false;
        for (var other : words) {
            if (other == word || !(other.left() <= word.left() && other.right() >= word.right())
                    || !(other.right() - other.left() > word.right() - word.left())
                    || !EnglishCharacterOcrContext.admitted(other)) continue;
            float otherHeight = other.bottom() - other.top();
            float overlap =
                    Math.min(word.bottom(), other.bottom()) - Math.max(word.top(), other.top());
            if (otherHeight > 0
                    && overlap >= .8f * Math.min(height, otherHeight)
                    && ExpressiveDirectionText.qualifiedPedal(other.text())) return true;
        }
        return false;
    }

    private static boolean coveredVibratoWord(
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words) {
        if (CACHES_CAPTION_PATTERNS) {
            if (!CaptionPatterns.VIBRATO_WORD.matcher(word.text().strip()).matches()) return false;
        } else {
            if (!word.text().strip().matches("(?i)vib\\.?|vibrato")) return false;
        }
        float height = word.bottom() - word.top();
        if (!(height > 0) || !(word.right() > word.left())) return false;
        for (var other : words) {
            if (CACHES_CAPTION_PATTERNS) {
                if (!CaptionPatterns.VIBRATO_PHRASE.matcher(other.text().strip()).matches()
                        || word.left() < other.left() || word.right() > other.right()) continue;
            } else {
                if (!other.text().strip().matches("(?i)(?:vib\\.?|vibrato)\\s*\\(abrupt\\s+cut[- ]off\\)")
                        || word.left() < other.left() || word.right() > other.right()) continue;
            }
            float overlap = Math.min(word.bottom(), other.bottom()) - Math.max(word.top(), other.top());
            if (overlap >= .8f * height) return true;
        }
        return false;
    }

    /** A compound caption can be typeset under the middle of its already held note. */
    private static ScoreNoteEvent sustainedCompoundTempoColumn(
            ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        float gap = staff.gap();
        float clearance = word.top() * height - staff.bottom();
        float span = (word.right() - word.left()) * width;
        float wordHeight = (word.bottom() - word.top()) * height;
        if (!(clearance >= 0 && clearance <= gap * 2.4f
                && span >= gap * 2 && span <= gap * 12
                && wordHeight >= gap * .55f && wordHeight <= gap * 3.3f)) return null;
        float middle = (staff.top() + staff.bottom()) * .5f / height;
        int owningBar = -1;
        for (int i = 0; i < score.measures().size(); i++) {
            var bar = score.measures().get(i);
            if (middle < bar.top() || middle > bar.bottom()
                    || word.left() < bar.left() || word.right() > bar.right()) continue;
            if (owningBar >= 0) return null;
            owningBar = i;
        }
        if (owningBar < 1 || owningBar + 1 >= score.measures().size()) return null;
        var bar = score.measures().get(owningBar);
        ScoreNoteEvent owner = null;
        for (var note : score.notes()) {
            if (note.measureIndex() != owningBar || note.staffIndex() != staff.index()
                    || note.staffCount() != staff.count()) continue;
            if (owner != null || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || !note.tiedFromPrevious() || note.beamCount() != 0
                    || note.tupletDivisor() != 1 || note.unbeamedDurationBeats() < 2
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return null;
            float x = bar.left() + note.positionInMeasure() * (bar.right() - bar.left());
            float offset = (word.left() - x) * width;
            if (!(offset >= gap * 3 && offset <= gap * 6.5f)) return null;
            owner = note;
        }
        if (owner == null) return null;
        var right = PrintedDirectionStaff.local(staff, score.measures(), score.notes(), gray, width,
                height, word.right() * width);
        return right != null && Math.abs(right.bottom() - staff.bottom()) <= gap * .35f ? owner : null;
    }

    private static String shortBowCaptionText(String token) {
        if (ExpressiveDirectionText.isShortBowCaption(token)) return token;
        String text = token.strip();
        if (!text.endsWith("1")) return null;
        String prefix = text.substring(0, text.length() - 1).stripTrailing();
        return ExpressiveDirectionText.isShortBowCaption(prefix) ? prefix : null;
    }

    /** Padded OCR boxes can include a staff line or neighboring note below the caption. */
    private static PlayingTechniqueDetector.Word provedShortBowCaption(
            PlayingTechniqueDetector.Word word, byte[] ink, int width, int height) {
        String literal = shortBowCaptionText(word.text());
        if (literal == null) return null;
        var proof = provedShortBowCaption(word, literal, ink, width, height, 165);
        // The dark contour can separate a descender from a neighboring beam's antialias fringe.
        return proof != null ? proof : provedShortBowCaption(word, literal, ink, width, height, 135);
    }

    private static PlayingTechniqueDetector.Word provedShortBowCaption(
            PlayingTechniqueDetector.Word word, String literal, byte[] ink, int width, int height, int threshold) {
        if (ink == null || ink.length != (long) width * height) return null;
        int left = Math.round(word.left() * width), right = Math.round(word.right() * width);
        int top = Math.round(word.top() * height), bottom = Math.round(word.bottom() * height);
        int w = right - left + 1, h = bottom - top + 1;
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || w < 7 || h < 7 || (long) w * h > 15000) return null;
        var inkOwners = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, threshold);
        var glyphs = inkOwners.components().stream()
                .filter(c -> c.left > left && c.right < right && c.top > top && c.bottom < bottom && c.size() >= 5)
                .toList();
        int expectedLetters = literal.strip().equalsIgnoreCase("m.") ? 1 : 2;
        boolean mergedFingering = !literal.equals(word.text());
        PlayingTechniqueDetector.Word result = null;
        for (var dot : glyphs) {
            int dotWidth = dot.right - dot.left + 1, dotHeight = dot.bottom - dot.top + 1;
            if (dot.left < left + w * .38f || dotWidth < 2 || dotHeight < 2
                    || dotWidth > h * .23f || dotHeight > h * .23f
                    || dotWidth > dotHeight * 1.8f || dotHeight > dotWidth * 1.8f
                    || dot.size() < dotWidth * dotHeight * .55f) continue;
            var letters = glyphs.stream().filter(c -> c.right < dot.left
                    && c.bottom - c.top + 1 >= h * .29f
                    && c.right - c.left + 1 >= h * .11f
                    && c.top <= dot.top - .15f * h
                    && c.bottom >= dot.top - .09f * h && c.bottom <= dot.bottom + .39f * h).toList();
            if (letters.size() != expectedLetters) continue;
            int baseline = letters.stream().mapToInt(c -> c.bottom).min().orElseThrow();
            if (Math.abs((dot.top + dot.bottom) * .5f - baseline) > .11f * h) continue;
            int first = letters.stream().mapToInt(c -> c.left).min().orElseThrow();
            int lastLetter = letters.stream().mapToInt(c -> c.right).max().orElseThrow();
            int head = letters.stream().mapToInt(c -> c.top).min().orElseThrow();
            int foot = Math.max(dot.bottom, letters.stream().mapToInt(c -> c.bottom).max().orElseThrow());
            var trailing = glyphs.stream().filter(c -> c.left > dot.right
                    && c.top <= dot.top && c.bottom >= head && c.bottom - c.top >= .28f * h).toList();
            if (dot.left - lastLetter > .31f * h || dot.right - first < w * .35f
                    || (mergedFingering ? trailing.size() != 1
                            || !separateTrailingOne(ink, width, height, dot, trailing.get(0), h)
                            : !trailing.isEmpty())) continue;
            if (result != null) return null;
            result = new PlayingTechniqueDetector.Word(literal, first / (float) width, head / (float) height,
                    (dot.right + 1) / (float) width, (foot + 1) / (float) height, word.admission());
        }
        return result;
    }

    /** A combined OCR token only contributes the words if the following one has its own ink. */
    private static boolean separateTrailingOne(byte[] ink, int width, int height, RawNumeralComponents.Component dot,
            RawNumeralComponents.Component digit, int tokenHeight) {
        float gap = digit.left - dot.right;
        if (gap < tokenHeight * .10f || gap > tokenHeight * .60f
                || Math.abs(digit.bottom - dot.bottom) > tokenHeight * .18f) return false;
        if (UnnumberedTripletInk.isUnambiguousOne(ink, width, digit)) return true;
        var reading = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(),
                digit.left, digit.top, digit.right, digit.bottom, () -> {});
        return reading != null && reading.digit() == 1 && reading.best() >= .64f
                && reading.best() - reading.runner() >= .09f;
    }

    private static List<Evidence> expressionEvidence(PlayingTechniqueDetector.Word word,
            BowCaptionStaff caption, Set<PlayingTechniqueDetector.Word> symbols, int height,
            int staff, int count, String text) {
        var primary = new Evidence(symbols.contains(word) ? SYMBOL
                : caption != null && caption.ledgerSupported() ? LEDGER_CAPTION : SOURCE,
                0, word.left(), staff, count, text);
        if (caption == null || !"segue".equalsIgnoreCase(text)
                || word.top() * height < caption.staff().bottom() + .25f * caption.staff().gap())
            return List.of(primary);
        return List.of(primary, new Evidence("printed-expression-below-bow-caption",
                primary.pageIndex(), primary.visualX(), staff, count, text));
    }

    // A descending slur through the initial u can add a false p in OCR. Require
    // a thin diagonal extending beyond both text edges before dropping that letter.
    static boolean crossingInitial(PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height) return false;
        float h = (word.bottom() - word.top()) * height;
        float left = word.left() * width, top = word.top() * height;
        if (!(h >= 8 && h <= height / 8f && left >= h * .4f && left + h < width
                && top >= .4f * h && top + 1.4f * h < height)) return false;
        int hits = 0;
        for (int i = -3; i <= 13; i++) {
            int row = Math.round(top + i * h / 10) * width;
            int center = Math.round(left + (.44f - i * .042f) * h);
            int radius = Math.max(1, Math.round(.12f * h));
            int dark = 0;
            for (int x = center - radius; x <= center + radius; x++)
                if ((gray[row + x] & 255) < 185) dark++;
            if (dark > 0 && dark <= Math.ceil(.16f * h)) hits++;
            else if (i < 0 || i > 10) return false;
        }
        return hits >= 14;
    }

    private static PlayingTechniqueDetector.Staff stringCaptionStaff(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        if (gray == null || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        float left = word.left() * width, right = word.right() * width;
        float x = (left + right) * .5f;
        float y = (word.top() + word.bottom()) * .5f * height;
        String text = word.text().strip().toLowerCase(Locale.ROOT);
        PlayingTechniqueDetector.Staff owner = null;
        float best = Float.POSITIVE_INFINITY;
        boolean piano = ExpressiveDirectionText.pianoCaption(text);
        boolean pass = ExpressiveDirectionText.passBowing(text);
        for (var staff : staffs) {
            float gap = staff.gap();
            if (pass) {
                if (staff.count() != 1 || right - left < 6 * gap || right - left > 26 * gap
                        || (word.bottom() - word.top()) * height > 3.5f * gap
                        || word.bottom() * height > staff.top() && word.top() * height < staff.bottom())
                    continue;
            } else if (piano ? staff.count() != 2 || right - left < 3 * gap || right - left > 18 * gap
                    || (word.bottom() - word.top()) * height > 3 * gap
                    || word.bottom() * height > staff.top() && word.top() * height < staff.bottom()
                    : staff.count() < 3 || right - left > gap * (text.equals("port.") ? 10 : 6)) continue;
            if (gap < 6
                    || y < staff.top() - 8 * gap || y > staff.bottom() + 9 * gap) continue;
            var note = stringCaptionNote(score, staff, word, width, height);
            var rest = word.text().equalsIgnoreCase("slap")
                    ? PrintedRestDirection.stringCaptionRest(score, staff, word, gray, width, height) : null;
            if (rest != null && Math.abs(rest.pageY() * height - y) > 11 * gap) rest = null;
            if (rest == null && (note == null || Math.abs(note.pageY() * height - y) > 11 * gap)) continue;
            float distance = Math.abs(y - (staff.bottom() + staff.top()) * .5f) / gap;
            if ((text.equals("solo") || text.equals("tutti")) && y < staff.top()) distance += 4;
            if (distance >= best) continue;
            if (rest != null) {
                owner = staff;
                best = distance;
                continue;
            }
            var bar = score.measures().get(note.measureIndex());
            float attackX = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
            float center = text.equals("port.") ? left - gap
                    : piano || pass || text.equals("solo") || text.equals("tutti") ? attackX : x;
            // Two beam bands can obscure the upper rails around the caption's attack.
            int reach = text.equals("jeté") && note.beamCount() >= 2 ? 7 : 4;
            for (int sampleIndex = 0; sampleIndex <= 2 * reach; sampleIndex++) {
                int delta = sampleIndex % 2 == 0 ? -sampleIndex / 2 : (sampleIndex + 1) / 2;
                float sample = center + delta * gap;
                if (Math.abs(delta) > 4 && (sample < bar.left() * width || sample > bar.right() * width))
                    continue;
                var printed = PrintedDirectionStaff.local(
                        staff, score.measures(), score.notes(), gray, width, height, sample);
                if (printed == null) continue;
                owner = printed;
                best = distance;
                break;
            }
        }
        return owner;
    }

    private static ScoreNoteEvent stringCaptionNote(
            ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff,
            PlayingTechniqueDetector.Word word, int width, int height) {
        float left = word.left() * width, right = word.right() * width;
        float y = (word.top() + word.bottom()) * .5f * height;
        float gap = staff.gap();
        String text = ExpressiveDirectionText.stringCaptionText(word.text()).toLowerCase(Locale.ROOT);
        float center = left + (right - left) * (text.equals("jeté") ? .33f : .52f);
        if (text.equals("port.")) center = left - gap;
        boolean piano = ExpressiveDirectionText.pianoCaption(text);
        boolean pass = ExpressiveDirectionText.passBowing(text);
        if (piano || pass) center = left;
        ScoreNoteEvent best = null;
        float distance = Float.POSITIVE_INFINITY;
        for (var note : score.notes()) {
            if (note.staffIndex() != staff.index() || note.staffCount() != staff.count()
                    || note.crossStaffBeam() || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            var bar = score.measures().get(note.measureIndex());
            float staffCenter = (staff.top() + staff.bottom()) * .5f / height;
            if (staffCenter < bar.top() - gap / height || staffCenter > bar.bottom() + gap / height
                    || Math.abs(note.pageY() * height - y) > 11 * gap) continue;
            float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
            float horizontal = Math.abs(x - center);
            if ((piano || pass) && (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            boolean section = text.equals("solo") || text.equals("tutti");
            if (horizontal > gap * (section ? 5.4f : 2.1f)
                    || section && note.positionInMeasure() > .12f) continue;
            float rank = horizontal + Math.abs(note.pageY() * height - y) * .12f;
            if (rank < distance) {
                best = note;
                distance = rank;
            }
        }
        return best;
    }

    /** Keep a direction and a tightly printed dynamic independently bound. */
    private static List<PlayingTechniqueDetector.Word> stringCaptionWords(
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int width, int height) {
        var result = new ArrayList<>(words);
        if (gray == null || gray.length != (long) width * height) return result;
        for (var word : words) {
            String caption = ExpressiveDirectionText.compoundStringCaption(word.text());
            String[] tokens = word.text().strip().split("\\s+");
            boolean repeated = tokens.length > 1
                    && Arrays.stream(tokens).allMatch(token -> ExpressiveDirectionText.isStringCaption(token)
                        && ExpressiveDirectionText.stringCaptionText(token).equals("jeté"));
            if (caption == null && !repeated) continue;
            int left = Math.max(0, Math.round(word.left() * width));
            int right = Math.min(width, Math.round(word.right() * width));
            int top = Math.max(0, Math.round(word.top() * height));
            int bottom = Math.min(height, Math.round(word.bottom() * height));
            if (left >= right || top >= bottom || right - left > 60 * (bottom - top)) continue;
            var runs = new ArrayList<int[]>();
            int runStart = left;
            int lastInk = -1;
            int minimumSpace = Math.max(2, Math.round((bottom - top) * .125f));
            for (int x = left; x < right; x++) {
                boolean hasInk = false;
                for (int y = top; y < bottom && !hasInk; y++) hasInk = (gray[y * width + x] & 255) < 170;
                if (!hasInk) continue;
                if (lastInk < 0) runStart = x;
                else if (x - lastInk > minimumSpace) {
                    runs.add(new int[] {runStart, lastInk + 1});
                    runStart = x;
                }
                lastInk = x;
            }
            if (lastInk >= 0) runs.add(new int[] {runStart, lastInk + 1});
            runs.removeIf(run -> run[1] - run[0] < (bottom - top) * .32f);
            if (runs.size() != tokens.length) continue;
            for (int i = 0; i < (repeated ? tokens.length : 1); i++) {
                var range = runs.get(i);
                if (range[1] - range[0] < (bottom - top) * .65f) continue;
                result.add(new PlayingTechniqueDetector.Word(repeated ? tokens[i] : caption,
                        (float) range[0] / width, word.top(), (float) range[1] / width,
                        word.bottom(), word.admission()));
            }
        }
        return result;
    }

    private record BowCaptionStaff(PlayingTechniqueDetector.Staff staff, boolean ledgerSupported) {}

    private static BowCaptionStaff bowCaptionOwner(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        float x = word.left() * width, right = word.right() * width;
        float top = word.top() * height, bottom = word.bottom() * height;
        if (gray == null || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        BowCaptionStaff owner = null;
        float best = Float.POSITIVE_INFINITY;
        for (var staff : staffs) {
            float gap = staff.gap();
            float clearance = bottom <= staff.top() ? staff.top() - bottom
                    : top >= staff.bottom() ? top - staff.bottom() : -1;
            boolean shortCaption = ExpressiveDirectionText.isShortBowCaption(word.text());
            float minimumClearance = shortCaption ? .04f : .25f;
            if (gap < 6 || clearance < gap * minimumClearance
                    || top >= staff.bottom() && clearance > gap * 5
                    || bottom - top > gap * 3.5f || right - x > gap * 25) continue;
            var nearbyAttack = captionAttack(score, staff, width, height, x, right);
            if (bottom < staff.top() && nearbyAttack != null)
                nearbyAttack = upperCaptionHead(score, nearbyAttack, staff.gap(), width);
            if (shortCaption && top >= staff.bottom()
                    && (nearbyAttack == null || top - nearbyAttack.pageY() * height > gap * 5)) continue;
            boolean ledgerCaption = nearbyAttack != null && bottom < staff.top()
                    && staff.top() - nearbyAttack.pageY() * height >= gap * 2
                    && nearbyAttack.pageY() * height - bottom <= gap * 3;
            // A rising ledger-note run can bring the later heads close to a high caption.
            // Use them to establish the staff, while retaining the caption's leftmost attack.
            float ledgerDistance = !ledgerCaption && clearance > gap * 5 && nearbyAttack != null
                    && bottom < staff.top() ? ledgerCaptionDistance(score, staff, nearbyAttack,
                            width, height, x, right, bottom) : Float.POSITIVE_INFINITY;
            if (clearance > gap * 5 && !ledgerCaption && !Float.isFinite(ledgerDistance)) continue;
            ledgerCaption |= Float.isFinite(ledgerDistance);
            boolean directlyAbove = shortCaption && nearbyAttack != null && bottom < staff.top();
            if (directlyAbove) {
                var measure = score.measures().get(nearbyAttack.measureIndex());
                float noteX = (measure.left() + nearbyAttack.positionInMeasure()
                        * (measure.right() - measure.left())) * width;
                directlyAbove = noteX >= x && noteX <= right;
            }
            float firstSample = Float.NaN;
            PlayingTechniqueDetector.Staff proof = null;
            boolean verifiedPair = false;
            float[] samples = {0, 1, 2, 3, 4, 5, 6, 7, 8, -1, -2, .5f, 1.5f, 2.5f,
                    3.5f, 4.5f, 5.5f, 6.5f, 7.5f, -3, -3.5f, -4, -4.5f, -5,
                    8.5f, 9, 9.5f, 10, 10.5f, 11, 11.5f, 12, 12.5f, 13, 13.5f, 14, 14.5f, 15};
            for (float delta : samples) {
                if (!directlyAbove && (!ledgerCaption && (delta < -2 || delta > 8) || delta > 13)) break;
                float sample = x + gap * delta;
                var local = PrintedDirectionStaff.local(
                        staff, score.measures(), score.notes(), gray, width, height, sample);
                if (local == null) continue;
                if (proof == null) {
                    proof = local;
                    firstSample = sample;
                } else if (Math.abs(sample - firstSample) >= gap * .95f
                        && Math.abs(proof.bottom() - local.bottom()) <= gap * .3f
                        && Math.abs(proof.gap() - local.gap()) <= gap * .1f) {
                    var attack = captionAttack(score, proof, width, height, x, right);
                    if (attack == null) break;
                    if (bottom < proof.top()) attack = upperCaptionHead(score, attack, proof.gap(), width);
                    verifiedPair = true;
                    float distance = Math.min(clearance / gap, ledgerDistance);
                    if (bottom < proof.top() && attack.pageY() * height < proof.top()) {
                        var measure = score.measures().get(attack.measureIndex());
                        float attackX = (measure.left() + attack.positionInMeasure()
                                * (measure.right() - measure.left())) * width;
                        float headClearance = attack.pageY() * height - bottom;
                        // Ledger-line heads can carry a caption well above the top rule.
                        if (attackX >= x && attackX <= right
                                && headClearance >= gap * .25f && headClearance <= gap * 3)
                            distance = Math.min(distance, headClearance / gap);
                    }
                    if (distance <= 5 && distance < best) {
                        best = distance;
                        owner = new BowCaptionStaff(proof, Float.isFinite(ledgerDistance));
                    }
                    break;
                }
            }
            if (!verifiedPair && ledgerDistance < best) {
                var distant = surroundingCaptionStaff(score, staff, gray, width, height, x, right);
                if (distant != null) {
                    best = ledgerDistance;
                    owner = new BowCaptionStaff(distant, true);
                }
            }
            if (!verifiedPair && !shortCaption && "segue".equalsIgnoreCase(word.text().strip())
                    && top >= staff.bottom() && clearance <= gap * 1.5f
                    && nearbyAttack != null && clearance / gap < best) {
                var surrounding = surroundingCaptionStaff(score, staff, gray, width, height, x, right);
                if (surrounding != null) {
                    best = clearance / gap;
                    owner = new BowCaptionStaff(surrounding, false);
                }
            }
            if (!verifiedPair && directlyAbove && clearance / gap < best) {
                float headClearance = nearbyAttack.pageY() * height - bottom;
                if (headClearance >= gap * .25f && headClearance <= gap * 5) {
                    var distant = surroundingCaptionStaff(score, staff, gray, width, height, x, right);
                    if (distant != null) {
                        best = clearance / gap;
                        owner = new BowCaptionStaff(distant, false);
                    }
                }
            }
        }
        return owner;
    }

    private static float ledgerCaptionDistance(ScorePageInterpretation score,
            PlayingTechniqueDetector.Staff staff, ScoreNoteEvent first, int width, int height,
            float left, float right, float lowerEdge) {
        float gap = staff.gap();
        var measure = score.measures().get(first.measureIndex());
        float firstX = (measure.left() + first.positionInMeasure() * (measure.right() - measure.left())) * width;
        if (firstX < left || firstX > left + gap * 2.5f) return Float.POSITIVE_INFINITY;
        float distance = Float.POSITIVE_INFINITY;
        var supportColumns = new java.util.HashSet<Integer>();
        for (var note : score.notes()) {
            if (note.measureIndex() != first.measureIndex() || note.staffIndex() != staff.index()
                    || note.staffCount() != staff.count() || note.crossStaffBeam()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            float x = (measure.left() + note.positionInMeasure() * (measure.right() - measure.left())) * width;
            float y = note.pageY() * height;
            float clearance = y - lowerEdge;
            if (x <= firstX || x > right || staff.top() - y < gap * 2
                    || clearance < gap * .25f || clearance > gap * 3.3f) continue;
            supportColumns.add(Math.round(x));
            distance = Math.min(distance, clearance / gap);
        }
        return supportColumns.size() >= 2 ? distance : Float.POSITIVE_INFINITY;
    }

    /** Dense notes can obscure the rules around a caption; bracket its attack with agreeing staff ink. */
    private static PlayingTechniqueDetector.Staff surroundingCaptionStaff(
            ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff, byte[] gray,
            int width, int height, float x, float right) {
        float gap = staff.gap();
        PlayingTechniqueDetector.Staff left = null;
        for (float delta = 1; delta <= 35; delta += .5f) {
            left = PrintedDirectionStaff.local(staff, score.measures(), score.notes(), gray, width, height,
                    x - gap * delta);
            if (left != null) break;
        }
        if (left == null) return null;
        for (float delta = 1; delta <= 35; delta += .5f) {
            float sample = x + gap * delta;
            if (sample < right) continue;
            var other = PrintedDirectionStaff.local(staff, score.measures(), score.notes(), gray, width, height,
                    sample);
            if (other != null && Math.abs(left.bottom() - other.bottom()) <= gap * .30f
                    && Math.abs(left.gap() - other.gap()) <= gap * .10f)
                return new PlayingTechniqueDetector.Staff((left.top() + other.top()) * .5f,
                        (left.bottom() + other.bottom()) * .5f, (left.gap() + other.gap()) * .5f,
                        staff.index(), staff.count());
        }
        return null;
    }

    /** Height evidence for a caption above a chord belongs to that chord's upper head. */
    private static ScoreNoteEvent upperCaptionHead(
            ScorePageInterpretation score, ScoreNoteEvent attack, float gap, int width) {
        var region = score.measures().get(attack.measureIndex());
        float advance = (region.right() - region.left()) * width;
        var highest = attack;
        for (var member : score.notes()) {
            if (member.measureIndex() != attack.measureIndex() || member.staffIndex() != attack.staffIndex()
                    || member.staffCount() != attack.staffCount() || member.crossStaffBeam()
                    || member.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (member.articulations() & NoteOrnament.GRACE) != 0
                    || Math.abs(member.positionInMeasure() - attack.positionInMeasure()) * advance > .16f * gap)
                continue;
            if (member.pageY() < highest.pageY()) highest = member;
        }
        return highest;
    }

    private static ScoreNoteEvent captionAttack(
            ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff,
            int width, int height, float left, float right) {
        float center = (staff.top() + staff.bottom()) * .5f / height;
        ScoreNoteEvent first = null;
        float firstX = Float.POSITIVE_INFINITY;
        for (var note : score.notes()) {
            if (note.staffIndex() != staff.index() || note.staffCount() != staff.count()
                    || note.crossStaffBeam() || (note.articulations() & NoteOrnament.GRACE) != 0)
                continue;
            var measure = score.measures().get(note.measureIndex());
            if (center < measure.top() || center > measure.bottom()) continue;
            float x = (measure.left() + note.positionInMeasure()
                    * (measure.right() - measure.left())) * width;
            if (x >= left && x <= right && x < firstX) {
                firstX = x;
                first = note;
            }
        }
        return first != null ? first : PrintedDirectionOwnership.closestDirectionNote(score, staff, width, height, left, left);
    }

    // A short accent just above the lower staff can fall inside the general
    // text clearance after the top rule rounds to a pixel. Require a local
    // five-rule fit and a single attack under the word before using that staff.
    private static PlayingTechniqueDetector.Staff closeLowerAccent(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Staff current, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words,
            byte[] gray, int width, int height) {
        if (current != null && (current.index() != 0 || current.count() != 2)) return current;
        float top = word.top() * height, bottom = word.bottom() * height;
        float center = (word.left() + word.right()) * width * .5f;
        for (int i = 1; i < staffs.size(); i++) {
            var upper = staffs.get(i - 1);
            var lower = staffs.get(i);
            float gap = lower.gap();
            if (upper.count() != 2 || lower.count() != 2 || upper.index() != 0 || lower.index() != 1
                    || !(gap >= 6 && top - upper.bottom() >= 2 * upper.gap()
                            && bottom - top >= gap && bottom - top <= 3.75f * gap
                            && lower.top() - bottom >= .1f * gap && lower.top() - bottom <= .6f * gap))
                continue;
            var note = compactAttackOwner(score, lower, word, gray, width, height);
            if (note == null || hasNearbyWord(word, words, gap, width, height)) continue;
            var local = PrintedDirectionStaff.local(lower, score.measures(), score.notes(), gray, width, height, center);
            if (local == null)
                local = PrintedDirectionStaff.local(lower, score.measures(), score.notes(), gray, width, height, word.left() * width);
            if (local == null && gap < 8) {
                float floor = note.pageY() * height + note.staffStep() * gap * .5f;
                if (Math.abs(floor - lower.bottom()) <= .4f * gap
                        && FaintDirectionRails.compactRules(gray, width, height, center, floor, gap) != null)
                    local = lower;
            }
            if (local != null && local.top() - bottom >= .1f * local.gap()
                    && local.top() - bottom <= .6f * local.gap()) return local;
        }
        return current;
    }

    private static boolean hasNearbyWord(PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, float gap, int width, int height) {
        float top = word.top() * height, bottom = word.bottom() * height;
        for (var peer : words) {
            if (peer == word || peer.text().isBlank()) continue;
            if (word.text().equalsIgnoreCase(peer.text())
                    && Math.abs(peer.left() - word.left()) * width <= .5f * gap
                    && Math.abs(peer.right() - word.right()) * width <= .5f * gap
                    && Math.abs(peer.bottom() - word.bottom()) * height <= .5f * gap) continue;
            if (peer.top() * height < bottom && peer.bottom() * height > top
                    && peer.left() * width < word.right() * width + 3 * gap
                    && peer.right() * width > word.left() * width - 3 * gap) return true;
        }
        return false;
    }

    // A compact attack abbreviation must sit directly below one proved staff.
    // Do not reuse this narrower sampling range for general pitch or running text.
    private static PlayingTechniqueDetector.Staff compactAttackStaff(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words,
            byte[] gray, int width, int height) {
        float x = (word.left() + word.right()) * .5f * width;
        float top = word.top() * height, bottom = word.bottom() * height;
        PlayingTechniqueDetector.Staff owner = null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!(gap >= 6 && gap < 8 && top >= staff.bottom() + .35f * gap
                    && top <= staff.bottom() + 3 * gap && bottom - top >= gap
                    && bottom - top <= 3.75f * gap)) continue;
            var note = compactAttackOwner(score, staff, word, gray, width, height);
            if (note == null) continue;
            for (var other : staffs) {
                if (other == staff) continue;
                if (other.top() > staff.bottom() && other.top() - bottom < top - staff.bottom() + .35f * gap)
                    return null;
            }
            if (hasNearbyWord(word, words, gap, width, height)) return null;
            float floor = note.pageY() * height + note.staffStep() * gap * .5f;
            if (Math.abs(floor - staff.bottom()) > .4f * gap
                    || FaintDirectionRails.compactRules(gray, width, height, x, floor, gap) == null) continue;
            if (owner != null) return null;
            owner = staff;
        }
        return owner;
    }

    /** Prefer the only written attack under a compact printed accent over its padded OCR edge. */
    private static ScoreNoteEvent compactAttackOwner(
            ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        String literal = word.text().strip().toLowerCase(Locale.ROOT);
        if (!literal.equals("sf") && !literal.equals("sfz")
                && !literal.equals("sfp") && !literal.equals("fz")) return null;
        float left = word.left() * width, right = word.right() * width;
        float gap = staff.gap(), inset = gap * .08f;
        if (!(right > left && right - left <= gap * 3.5f)
                || gray == null || gray.length != (long) width * height
                || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        ScoreNoteEvent owner = null;
        float ownerX = 0;
        for (var note : score.notes()) {
            if (note.staffIndex() != staff.index() || note.staffCount() != staff.count()
                    || note.crossStaffBeam() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            var region = score.measures().get(note.measureIndex());
            if (center < region.top() - gap / height || center > region.bottom() + gap / height)
                continue;
            float x = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
            if (x < left + inset || x > right - inset) continue;
            if (owner == null) {
                owner = note;
                ownerX = x;
            } else if (note.measureIndex() != owner.measureIndex() || Math.abs(x - ownerX) > gap * .14f)
                return null;
        }
        return owner;
    }
}
