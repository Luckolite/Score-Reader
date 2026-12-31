// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;

/** Text semantics only: no guessed BPM, duration, staff ownership or engraving-to-beat conversion. */
public final class ExpressiveDirectionText {
    public record Direction(
            Kind kind, Strength strength, String printedText, String qualifierText) {}

    private record Rule(Kind kind, Pattern pattern) {}

    private static Rule rule(Kind kind, String expression) {
        return new Rule(kind, Pattern.compile("(?<![a-z])(?:" + expression + ")(?![a-z])"));
    }

    private static final Rule PEDAL_RING =
            rule(Kind.UNRESOLVED_DIRECTION, "^\\s*let\\s+(?:the\\s+)?pedal\\s+ring[.!]?\\s*$");
    private static final String PEDAL = "ped(?:ale?|\\.?)";
    private static final Rule PEDAL_RELEASE =
            rule(Kind.PEDAL_UP, "(?:(?:senza|non(?:\\s+usare)?)\\s+(?:il\\s+)?"
                    + "|(?:no|not|without|release)\\s+(?:the\\s+)?)" + PEDAL
                    + "|" + PEDAL + "\\s+(?:no|off|up)");
    // A different pedal, partial stroke or negated instruction has no safe damper action.
    private static final Rule OTHER_PEDAL =
            rule(Kind.UNRESOLVED_DIRECTION,
                    "(?:mezzo|half|½|1/2|sost\\.?|sostenuto)[\\s-]*" + PEDAL
                            + "|(?:not|non|never|don['’]t)\\s+(?:release|senza|with|con|without)"
                            + "\\s+(?:(?:the|il)\\s+)?" + PEDAL
                            + "|" + PEDAL + "\\s+tonale");
    private static final Rule WITH_PEDAL = rule(Kind.PEDAL_DOWN, "(?:con|with)\\s+pedal");

    static boolean qualifiedPedal(String printed) {
        String text = normalized(printed).strip();
        return PEDAL_RELEASE.pattern().matcher(text).find()
                || OTHER_PEDAL.pattern().matcher(text).find()
                || PEDAL_WITH_LABEL.matcher(text).matches();
    }

    private static final Pattern PEDAL_WITH_LABEL =
            Pattern.compile("(?:con|with)\\s+" + PEDAL + "[.!]?");

    private static final Rule OPENING_CHARACTER =
            rule(Kind.UNRESOLVED_DIRECTION, "^\\s*stately[.!]?\\s*$");
    private static final Pattern PROGRESSION = Pattern.compile("\\b(?:a\\s+)?poco\\s+a\\s+poco\\b");
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern LEADING_STRENGTH = Pattern.compile("\\b(poco|molto)\\s*$");
    private static final Pattern TRAILING_STRENGTH = Pattern.compile("^\\s*(poco|molto)\\b");
    private static final String NEGATION_WORD = "(?:no|non|not|senza|without)";
    private static final String TEMPO_MODIFIER =
            "(?:(?:a\\s+)?poco\\s+a\\s+poco|poco|molto|sempre)";
    private static final Pattern TEMPO_CROP_MODIFIER = Pattern.compile(TEMPO_MODIFIER);
    private static final Pattern NEGATION_PREFIX =
            Pattern.compile("\\b" + NEGATION_WORD + "\\s+(?:" + TEMPO_MODIFIER + "\\s+)*$");
    private static final Pattern BARE_NEGATION_QUALIFIER =
            Pattern.compile(
                    "\\s*" + NEGATION_WORD + "(?:\\s+" + TEMPO_MODIFIER + ")*[\\s.,;:()!]*");
    private static final String BOW_CAPTION = "^\\s*(?:segue|(?:(?:m|sp|fr|g\\.\\s*b|h\\.\\s*b)\\.?\\s+)?(?:staccato(?:\\s+volant)?|portato|spiccato|detache|martele))[.!]?\\s*$";
    private static final Pattern DANCE_TEMPO = Pattern.compile(
            "tempo\\s+(?:di|de)\\s+(?:valse|valzer|marcia|minuetto|mazurka|polka|gavotta)"
                    + "(?:,?\\s+(?:ma\\s+)?non\\s+troppo(?:\\s+(?:vivo|vivace|mosso))?)?[.!]?");

    static boolean danceTempo(String text) {
        return text.stripLeading().regionMatches(true, 0, "tempo", 0, 5)
                && DANCE_TEMPO.matcher(normalized(text).strip()).matches();
    }

    static boolean abbreviatedExpression(String text) {
        String label = text.strip();
        return label.equalsIgnoreCase("espr.") || label.equalsIgnoreCase("espr:");
    }

    private static final Pattern PIANO_CAPTION =
            Pattern.compile("(?:una\\s+corda|tre\\s+corde|mezza\\s+voce|poco\\s+espress(?:ivo)?)\\.?");

    static boolean pianoCaption(String text) {
        return text != null && PIANO_CAPTION.matcher(text.strip().toLowerCase(Locale.ROOT)).matches();
    }

    private static final Pattern STRING_CAPTION =
            Pattern.compile("\\s*(?:jet[e�]|slap|port\\.|solo|tutti)\\s*");
    private static final Pattern STRING_CAPTION_WITH_DYNAMICS =
            Pattern.compile("^\\s*(slap|solo)\\s+(?:ppp|pp|p|mp|mf|f|ff|fff)\\s*$");
    private static final Pattern BOW_CAPTION_PATTERN = Pattern.compile(BOW_CAPTION);
    private static final String SHORT_BOW_CAPTION = "^\\s*(?:sp\\.|fr\\.|m\\.|[gh]\\.\\s*b\\.)\\s*$";
    private static final Pattern SHORT_BOW_CAPTION_PATTERN = Pattern.compile(SHORT_BOW_CAPTION);
    static final String FASTER_RESTORATION = "ma piu mosso";
    static final String SECTION_SLOWER = "slower";
    static final String SECTION_MOSSO = "mosso";
    static final String SECTION_QUICKLY = "quickly";
    private static final Pattern MODERATED_ALLEGRO = Pattern.compile("alle[gq]ro n[oe]n molto");
    private static final Pattern TEMPO_PART_CAPTION = Pattern.compile(
            "([a-z]+) (?:solo|soto|tutti|iutti)");
    private static final Pattern REHEARSAL_TEMPO_CAPTION = Pattern.compile(
            "^[A-Z] +([A-Z][a-z]+) +[A-Z][a-z].*$");
    private static final Set<String> TEMPO_MARKINGS = Set.of(
            "adagiosissimo", "molto adagio", "largo", "lento", "adagio", "andante",
            "animato", "andante con duolo", "moderato", "allegro moderato", "allegro", "presto", "prestissimo");
    // A relative caption does not specify a metronome value or restore a prior tempo.
    // In particular, a detached "mosso" can follow either più or meno.
    private static final Pattern RELATIVE_CAPTION = Pattern.compile(
            "(?:(?:poco(?: a poco)? )?(?:piu|meno) (?:mosso|lento)|poco meno|mosso|rubato)");
    private static final Pattern TRAILING_CAPTION_PUNCTUATION = Pattern.compile("[.!]$");
    private static final Pattern RESTORATION_CAPTION = Pattern.compile(
            "(?:(?:ppp|pp|p|mp|mf|f|ff|fff)\\s+)?a\\s*tempo"
                    + "(\\s+ma\\s+pi[u�]\\s+mosso)?[.!]?");


    private static final List<Rule> RULES =
            List.of(
                    rule(Kind.RITARDANDO, "ritardando|ritard\\.?|rit\\.?"),
                    rule(Kind.RALLENTANDO, "rall[ea]ntando|rallent\\.?|rall\\.?"),
                    rule(Kind.RITENUTO, "ritenuto|riten\\.?|rite\\.?"),
                    rule(Kind.ACCELERANDO, "accelerando|accel\\.?|gradually\\s+faster"),
                    rule(Kind.A_TEMPO, "a\\s+tempo"),
                    rule(Kind.TEMPO_PRIMO, "tempo\\s+(?:primo|i)"),
                    rule(Kind.SAME_TEMPO, "l\\s*['’]?\\s*istesso\\s+tempo|istesso\\s+tempo"),
                    rule(Kind.CRESCENDO, "crescendo|cresc\\.?"),
                    rule(Kind.DIMINUENDO, "diminuendo|dimin\\.?|dim\\.?|decrescendo|decresc\\.?"),
                    rule(Kind.SFORZANDO_PIANO, "sfp"),
                    rule(Kind.SFORZATO, "sfz|sforzato|^\\s*fz\\s*$"),
                    rule(Kind.SFORZANDO, "sf|sforzando"),
                    rule(Kind.BREATH, "breath(?:\\s+mark)?"),
                    rule(Kind.CAESURA, "caesura"),
                    rule(Kind.PEDAL_DOWN, "ped\\.?|pedale"),
                    WITH_PEDAL,
                    OTHER_PEDAL,
                    PEDAL_RELEASE,
                    PEDAL_RING,
                    rule(Kind.UNRESOLVED_DIRECTION, BOW_CAPTION),
                    OPENING_CHARACTER,
                    rule(Kind.UNRESOLVED_DIRECTION, "^\\s*espress[.!]?\\s*$"),
                    rule(Kind.UNRESOLVED_DIRECTION,
                            "^\\s*(?:" + EnglishCharacterOcrContext.INTENSITY + ")[.!]?\\s*$"),
                    rule(
                            Kind.UNRESOLVED_DIRECTION,
                            "stringendo(?:\\s+sempre)?|(?:molto\\s+)?piu\\s+vivo"
                                    + "|^\\s*(?:[mpf]{1,3}\\s+)?faster\\s*[-.!]*\\s*$"
                                    + "|scherzando|agitato|festoso|espressivo|dolce(?:\\s+e\\s+cantabile)?"
                                    + "|cantabile|con\\s+(?:brio|fuoco|anima)|tranquillo|grazioso"
                                    + "|sostenut[oaie](?=[.!]?\\s*$)"
                                    + "|^\\s*(?:vib\\.?|vibrato)(?:\\s*\\(abrupt\\s+cut[- ]off\\))?\\s*$"
                                    + "|^\\s*(?:(?:ppp|pp|p|mp|mf|fff|ff|f)\\s+)?"
                                    + "(?:(?:molto|poco|sempre)\\s+)?legato[.!]?\\s*$"
                                    // English character directions need the complete OCR line;
                                    // never a prose substring.
                                    + "|^\\s*(?:ad\\s+libitum|with\\s+power|delicately|sweetly|flowing|triumphantly|ethereal|with\\s+(?:driving\\s+intensity|liberation)|like\\s+an\\s+echo)[.!]?\\s*$"
                                    + "|giocoso|maestoso|appassionato|leggi?ero|free\\s+time|^\\s*(?:freely|gently)(?:\\s*(?:,|and)\\s*(?:freely|gently))*[.!]?\\s*$"));

    private ExpressiveDirectionText() {}

    static boolean openingCharacterCaption(String text) {
        return text != null && OPENING_CHARACTER.pattern().matcher(text.toLowerCase(Locale.ROOT)).matches();
    }

    /** Keep staff-strip direction reads for expressive binding as well as articulation. */
    static void appendStaffStripWords(List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Word> acquired) {
        for (var word : acquired)
            if (staffStripDirection(word) && !words.contains(word)) words.add(word);
    }

    static boolean staffStripDirection(PlayingTechniqueDetector.Word word) {
        return EnglishCharacterOcrContext.admitted(word) && !parse(word.text()).isEmpty();
    }


    // Keep the pass qualifier on the printed instruction, never latch a global technique.
    private static final Pattern PASS_BOWING = Pattern.compile(
            "(?:1st|2nd|first|second)\\s+time\\s+sul\\s+(?:ponticello|tasto)\\.?",
            Pattern.CASE_INSENSITIVE);

    static boolean passBowing(String text) {
        return text != null && PASS_BOWING.matcher(text.strip()).matches();
    }

    static boolean isStringCaption(String text) {
        return text != null && (STRING_CAPTION.matcher(normalized(text)).matches() || passBowing(text));
    }

    static boolean ownsStringCaption(ScoreExpressiveEvent event) {
        return event.kind() == Kind.UNRESOLVED_DIRECTION
                && (event.qualifierText().equals("staff-text-below") || event.qualifierText().equals("staff-text-above"))
                && event.evidence().size() == 1
                && event.evidence().get(0).sourceId().equals("printed-expression-word")
                && event.evidence().get(0).staffIndex() == event.staffIndex()
                && event.evidence().get(0).staffCount() == event.staffCount()
                && (isStringCaption(event.evidence().get(0).printedText())
                    || abbreviatedExpression(event.evidence().get(0).printedText())
                    || pianoCaption(event.evidence().get(0).printedText())
                    || isVoiceTechniqueCaption(event.evidence().get(0).printedText()));
    }

    static boolean isVoiceTechniqueCaption(String text) {
        String caption = text.strip();
        return caption.equalsIgnoreCase("pizz") || caption.equalsIgnoreCase("pizz.")
                || caption.equalsIgnoreCase("arco");
    }

    static String stringCaptionText(String text) {
        var trimmed = text.strip();
        return normalized(trimmed).matches("jet[e�]") ? "jeté" : trimmed;
    }

    static String compoundStringCaption(String text) {
        var match = STRING_CAPTION_WITH_DYNAMICS.matcher(normalized(text));
        return match.matches() ? match.group(1) : null;
    }

    static boolean isBowCaption(String text) {
        return text != null && BOW_CAPTION_PATTERN.matcher(normalized(text)).matches();
    }

    static boolean isShortBowCaption(String text) {
        return text != null && SHORT_BOW_CAPTION_PATTERN.matcher(normalized(text)).matches();
    }

    static boolean pedalRingCaption(String printed) {
        return printed != null
                && PEDAL_RING.pattern().matcher(printed.toLowerCase(Locale.ROOT)).matches();
    }

    /** Cached positive kinds still need the original text's action-specific negation guard. */
    static boolean hasTempoNegation(ScoreExpressiveEvent event) {
        if (!changingTempo(event.kind())) return false;
        for (var evidence : event.evidence())
            if (negatesTempo(event.kind(), normalized(evidence.printedText()))) return true;
        String qualifier = normalized(event.qualifierText());
        return BARE_NEGATION_QUALIFIER.matcher(qualifier).matches()
                || negatesTempo(event.kind(), qualifier);
    }

    private static boolean negatesTempo(Kind kind, String text) {
        for (var rule : RULES) {
            if (rule.kind() != kind) continue;
            var match = rule.pattern().matcher(text);
            while (match.find())
                if (NEGATION_PREFIX.matcher(text.substring(0, match.start())).find()) return true;
        }
        return false;
    }

    private static String normalized(String printed) {
        return COMBINING_MARKS.matcher(Normalizer.normalize(printed, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    static boolean changingTempo(Kind kind) {
        return kind == Kind.RITARDANDO || kind == Kind.RALLENTANDO
                || kind == Kind.RITENUTO || kind == Kind.ACCELERANDO;
    }

    enum TempoCropContext { NONE, QUALIFIED, NEGATED }

    static String bareTempoAction(String text) {
        if (text == null || text.length() > 48) return "";
        String action = stripCaptionPunctuation(normalized(text).strip());
        for (var rule : RULES)
            if (changingTempo(rule.kind()) && rule.pattern().matcher(action).matches()) return action;
        return "";
    }

    /** Only a complete modifier and the same isolated action establish crop context. */
    static TempoCropContext tempoCropContext(String action, String line) {
        if (line == null || line.length() > 100) return TempoCropContext.NONE;
        String complete = stripCaptionPunctuation(normalized(line).strip());
        if (action.isEmpty() || !complete.endsWith(action)) return TempoCropContext.NONE;
        int actionStart = complete.length() - action.length();
        if (actionStart == 0 || complete.charAt(actionStart - 1) != ' ') return TempoCropContext.NONE;
        String prefix = complete.substring(0, actionStart);
        boolean negated = BARE_NEGATION_QUALIFIER.matcher(prefix).matches();
        boolean qualified = TEMPO_CROP_MODIFIER.matcher(prefix.strip()).matches();
        if (negated) return TempoCropContext.NEGATED;
        return qualified ? TempoCropContext.QUALIFIED : TempoCropContext.NONE;
    }

    public static List<Direction> parse(String printed) {
        if (printed == null || printed.isBlank()) return List.of();
        String normalized = normalized(printed);
        String caption = normalized.strip();
        if (PIANO_CAPTION.matcher(caption).matches())
            return List.of(new Direction(Kind.UNRESOLVED_DIRECTION, Strength.UNSPECIFIED, printed, ""));
        var restoration = restorationCaption(printed, caption);
        if (restoration != null) return List.of(restoration);
        var sectional = sectionalTempoCaption(printed, caption);
        if (sectional != null) return List.of(sectional);
        if (SuddenDynamicText.parse(printed).isPresent())
            return List.of(
                    new Direction(Kind.UNRESOLVED_DIRECTION, Strength.UNSPECIFIED, printed, ""));
        var result = new ArrayList<Direction>();
        int progression = -1;
        boolean hasPedal = normalized.contains("ped");
        for (var rule : RULES) {
            if (!hasPedal && (rule.kind() == Kind.PEDAL_DOWN || rule == PEDAL_RELEASE
                    || rule == OTHER_PEDAL || rule == PEDAL_RING)) continue;
            var match = rule.pattern().matcher(normalized);
            if (!match.find()) continue;
            if ((rule.kind() == Kind.PEDAL_DOWN || rule == PEDAL_RELEASE)
                    && OTHER_PEDAL.pattern().matcher(normalized).find()) continue;
            if (rule.kind() == Kind.PEDAL_DOWN
                    && PEDAL_RELEASE.pattern().matcher(normalized).find()) continue;
            String before = normalized.substring(0, match.start()),
                    after = normalized.substring(match.end());
            // a poco a poco describes progression; its raw phrase remains available to policy.
            Strength strength = Strength.UNSPECIFIED;
            if (progression < 0) progression = PROGRESSION.matcher(normalized).find() ? 1 : 0;
            if (progression == 0) {
                var leading = LEADING_STRENGTH.matcher(before);
                var trailing = TRAILING_STRENGTH.matcher(after);
                String modifier =
                        leading.find()
                                ? leading.group(1)
                                : trailing.find() ? trailing.group(1) : "";
                strength =
                        modifier.equals("poco")
                                ? Strength.POCO
                                : modifier.equals("molto") ? Strength.MOLTO : Strength.UNSPECIFIED;
            }
            // Keep the complete compound phrase rather than losing modifiers during tokenization.
            String qualifiers = (before + " " + after).trim();
            Kind kind = rule.kind();
            if (changingTempo(kind) && NEGATION_PREFIX.matcher(before).find()) {
                // Negation must govern this action, rather than an independent pedal or
                // articulation modifier elsewhere in the complete phrase.
                kind = Kind.UNRESOLVED_DIRECTION;
                strength = Strength.UNSPECIFIED;
            }
            if (kind != Kind.UNRESOLVED_DIRECTION
                    || result.stream().noneMatch(value -> value.kind() == Kind.UNRESOLVED_DIRECTION))
                result.add(new Direction(kind, strength, printed, qualifiers));
        }
        MetricModulationText.parse(printed)
                .ifPresent(
                        pulses ->
                                result.add(
                                        new Direction(
                                                Kind.METRIC_MODULATION,
                                                Strength.UNSPECIFIED,
                                                printed,
                                                pulses.encode())));
        return List.copyOf(result);
    }

    static Direction restorationCaption(String printed) {
        return printed == null ? null : restorationCaption(printed, normalized(printed).strip());
    }

    private static Direction restorationCaption(String printed, String caption) {
        var match = RESTORATION_CAPTION.matcher(caption);
        if (!match.matches()) return null;
        return new Direction(Kind.A_TEMPO, Strength.UNSPECIFIED, printed,
                match.group(1) == null ? "" : FASTER_RESTORATION);
    }

    static String rehearsalTempoLabel(String printed) {
        if (printed == null || printed.length() > 160) return null;
        var match = REHEARSAL_TEMPO_CAPTION.matcher(printed.strip());
        if (!match.matches()) return null;
        String tempo = normalized(match.group(1));
        return TEMPO_MARKINGS.contains(tempo) ? tempo : null;
    }

    static boolean tempoPartCaption(String printed) {
        return printed != null && TEMPO_PART_CAPTION
                .matcher(stripCaptionPunctuation(normalized(printed).strip())).matches();
    }

    static boolean relativeCaption(Direction direction) {
        return direction.kind() == Kind.TEMPO_MARKING
                && RELATIVE_CAPTION.matcher(direction.qualifierText()).matches();
    }

    static Direction sectionalTempoCaption(String printed) {
        return printed == null ? null : sectionalTempoCaption(printed, normalized(printed).strip());
    }

    private static String stripCaptionPunctuation(String caption) {
        return TRAILING_CAPTION_PUNCTUATION.matcher(caption).replaceFirst("");
    }

    private static Direction sectionalTempoCaption(String printed, String caption) {
        String label = stripCaptionPunctuation(caption);
        if (MODERATED_ALLEGRO.matcher(label).matches()) label = "allegro non molto";
        else {
            var part = TEMPO_PART_CAPTION.matcher(label);
            if (part.matches()) label = part.group(1);
        }
        if (TEMPO_MARKINGS.contains(label) || label.equals("allegro non molto")
                || RELATIVE_CAPTION.matcher(label).matches())
            return new Direction(Kind.TEMPO_MARKING, Strength.UNSPECIFIED, printed, label);
        if (label.equals(SECTION_QUICKLY))
            return new Direction(Kind.A_TEMPO, Strength.UNSPECIFIED, printed, SECTION_QUICKLY);
        if (label.equals("slightly slower"))
            return new Direction(Kind.RITENUTO, Strength.POCO, printed, SECTION_SLOWER);
        if (!label.equals("slower")) {
            String rehearsal = rehearsalTempoLabel(printed);
            return rehearsal == null ? null
                    : new Direction(Kind.TEMPO_MARKING, Strength.UNSPECIFIED, printed, rehearsal);
        }
        return new Direction(Kind.RITENUTO, Strength.UNSPECIFIED, printed, SECTION_SLOWER);
    }
}
