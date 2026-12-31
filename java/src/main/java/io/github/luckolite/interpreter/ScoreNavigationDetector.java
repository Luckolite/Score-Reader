// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Anchors explicit navigation words and already-verified glyphs to printed bar boundaries. */
final class ScoreNavigationDetector {
    private static final Pattern NAVIGATION_SEPARATORS = Pattern.compile("[\\s.,:;]");
    private static final Pattern PUNCTUATED_DA_CAPO = Pattern.compile("(?i)d\\s*\\.\\s*c\\s*\\.?");
    private static final Pattern TRAILING_CODA_ARTIFACT = Pattern.compile("\\s*(?:[1-9][0-9]*\\.|[-–—φΦ𝄌])$");

    private static final Pattern NUMBERED_CODA =
            Pattern.compile("^(.*\\bcoda)\\s+([1-9][0-9]?)(?:\\s*𝄌){0,2}$",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern RETURN_REPEAT_INSTRUCTION =
            Pattern.compile("\\(\\s*(with|without)\\s+repeats?\\s*\\)");

    record Glyph(ScorePlaybackDirection.Kind kind, float centerX, float top, float bottom) {}

    private record Phrase(
            ScorePlaybackDirection.Kind kind, float left, float right, float top, float bottom,
            String codaNumber, String printedText) {
        Phrase(ScorePlaybackDirection.Kind kind, float left, float right, float top, float bottom) {
            this(kind, left, right, top, bottom, "", "");
        }

        boolean numbered() {
            return !codaNumber.isEmpty();
        }

        ScorePlaybackDirection direction(int boundary, int width, int height) {
            if (!numbered()) return new ScorePlaybackDirection(boundary, kind);
            String destination = "printed-coda:" + codaNumber;
            String id = kind == ScorePlaybackDirection.Kind.CODA ? destination
                    : "printed-coda-command:" + kind.wireId() + ":" + codaNumber + ":" + boundary
                            + ":" + Math.round(left * width) + ":" + Math.round(top * height);
            return new ScorePlaybackDirection(boundary, kind, new ScorePlaybackDirection.Details(
                    0, id, kind == ScorePlaybackDirection.Kind.TO_CODA ? destination : "",
                    kind.jump() ? destination : "", "", 2, List.of(), java.util.Optional.empty(),
                    ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, printedText, List.of()));
        }

        Glyph glyph() {
            return new Glyph(kind, (left + right) * .5f, top, bottom);
        }
    }


    private static ScorePlaybackDirection withReturnRepeatInstruction(
            ScorePlaybackDirection direction, Phrase phrase, List<PlayingTechniqueDetector.Word> words,
            PlayingTechniqueDetector.Staff staff, int width, int height) {
        if (phrase == null || !direction.kind().jump()) return direction;
        float lineHeight = (phrase.bottom() - phrase.top()) * height;
        float phraseWidth = (phrase.right() - phrase.left()) * width;
        if (lineHeight <= 0 || phraseWidth <= 0) return direction;
        PlayingTechniqueDetector.Word qualifier = null;
        ScorePlaybackDirection.AfterJumpRepeats policy = ScorePlaybackDirection.AfterJumpRepeats.DEFAULT;
        for (var word : words) {
            var text = word.text().strip().toLowerCase(Locale.ROOT);
            var match = RETURN_REPEAT_INSTRUCTION.matcher(text);
            if (!match.matches()) continue;
            float wordHeight = (word.bottom() - word.top()) * height;
            float wordWidth = (word.right() - word.left()) * width;
            float lineGap = (word.top() - phrase.bottom()) * height;
            float horizontalOverlap = (Math.min(phrase.right(), word.right())
                    - Math.max(phrase.left(), word.left())) * width;
            if (lineGap < -.30f * lineHeight || lineGap > .75f * lineHeight
                    || wordHeight < .55f * lineHeight || wordHeight > 1.6f * lineHeight
                    || horizontalOverlap < .72f * Math.min(phraseWidth, wordWidth)
                    || word.bottom() * height > staff.top() + .25f * staff.gap()) continue;
            if (qualifier != null && !qualifier.equals(word)) return direction;
            qualifier = word;
            policy = match.group(1).equals("with") ? ScorePlaybackDirection.AfterJumpRepeats.PLAY
                    : ScorePlaybackDirection.AfterJumpRepeats.SKIP;
        }
        if (qualifier == null) return direction;
        var details = direction.details();
        String id = details.eventId().isEmpty()
                ? "printed-return-repeat:" + direction.kind().wireId() + ":" + direction.measureBoundary()
                        + ":" + Math.round(phrase.left() * width) + ":" + Math.round(phrase.top() * height)
                : details.eventId();
        return new ScorePlaybackDirection(direction.measureBoundary(), direction.kind(),
                new ScorePlaybackDirection.Details(details.quarterBeatOffset(), id,
                        details.targetId(), details.codaTargetId(), details.repeatGroupId(),
                        details.totalPlays(), details.passes(), details.end(), policy,
                        phrase.printedText().strip() + " " + qualifier.text().strip(), details.evidence()));
    }

    private record PairedCoda(Glyph glyph, int boundary, PlayingTechniqueDetector.Staff staff) {}

    private ScoreNavigationDetector() {}

    // NUMBERED_CODA always requires a nonzero ASCII digit. Most OCR labels
    // and candidate substrings can bypass the full pattern.
    private static boolean possibleNumberedCoda(String text) {
        if (!NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS) return false;
        for (int i = text.length() - 1; i >= 5; i--) {
            char c = text.charAt(i);
            if (c >= '1' && c <= '9') return true;
        }
        return false;
    }

    static ScorePlaybackDirection.Kind kind(String text) {
        if (text == null) return null;
        if (possibleNumberedCoda(text)) {
            var matcher = NUMBERED_CODA.matcher(text.strip());
            if (matcher.matches()) return numberedCodaKind(matcher.group(1));
        }
        return plainKind(text);
    }

    private static ScorePlaybackDirection.Kind plainKind(String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.equals("𝄋")) return ScorePlaybackDirection.Kind.SEGNO;
        if (trimmed.equals("𝄌")) return ScorePlaybackDirection.Kind.CODA;
        String clean = navigationText(text.toLowerCase(Locale.ROOT));
        return switch (clean) {
            case "dsalcoda", "dalsegnoalcoda" -> ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA;
            case "dc", "dacapo" -> ScorePlaybackDirection.Kind.DA_CAPO;
            case "ds", "dalsegno" -> ScorePlaybackDirection.Kind.DAL_SEGNO;
            case "dcalfine", "dacapoalfine" -> ScorePlaybackDirection.Kind.DA_CAPO_AL_FINE;
            case "dsalfine", "dalsegnoalfine" -> ScorePlaybackDirection.Kind.DAL_SEGNO_AL_FINE;
            case "dcalcoda", "dacapoalcoda" -> ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA;
            case "fine" -> ScorePlaybackDirection.Kind.FINE;
            case "tocoda" -> ScorePlaybackDirection.Kind.TO_CODA;
            case "coda" -> ScorePlaybackDirection.Kind.CODA;
            case "segno" -> ScorePlaybackDirection.Kind.SEGNO;
            default -> null;
        };
    }

    private static String navigationText(String text) {
        int first = 0;
        while (first < text.length()) {
            char c = text.charAt(first);
            // Keep the runtime's existing regex rules for Unicode whitespace.
            if (c > 127) return NAVIGATION_SEPARATORS.matcher(text).replaceAll("");
            if (navigationSeparator(c)) break;
            first++;
        }
        if (first == text.length()) return text;
        var clean = new StringBuilder(text.length()).append(text, 0, first);
        for (int i = first + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > 127) return NAVIGATION_SEPARATORS.matcher(text).replaceAll("");
            if (!navigationSeparator(c)) clean.append(c);
        }
        return clean.toString();
    }

    private static boolean navigationSeparator(char c) {
        return c == ' ' || c >= '\t' && c <= '\r' || c == '.' || c == ',' || c == ':' || c == ';';
    }

    // Skip a candidate line when its first word cannot begin any spelling in
    // plainKind. Keep partial initials, separators and non-ASCII glyphs.
    private static boolean possiblePrefix(String text) {
        char first = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > 127) return true;
            if (navigationSeparator(c)) continue;
            c = Character.toLowerCase(c);
            if (first == 0) {
                if ("cdfst".indexOf(c) < 0) return false;
                first = c;
            } else {
                return switch (first) {
                    case 'c', 't' -> c == 'o';
                    case 'd' -> c == 'a' || c == 'c' || c == 's';
                    case 'f' -> c == 'i';
                    default -> c == 'e';
                };
            }
        }
        return true;
    }

    private static Phrase phrase(String text, float left, float right, float top, float bottom) {
        if (possibleNumberedCoda(text)) {
            var matcher = NUMBERED_CODA.matcher(text.strip());
            if (matcher.matches()) {
                var named = numberedCodaKind(matcher.group(1));
                if (named != null)
                    return new Phrase(named, left, right, top, bottom, matcher.group(2), text.strip());
            }
        }
        var plain = plainKind(text);
        return plain == null ? null : new Phrase(plain, left, right, top, bottom, "",
                NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS ? text.strip() : "");
    }

    private static ScorePlaybackDirection.Kind numberedCodaKind(String prefix) {
        var kind = plainKind(prefix.replace("𝄋", ""));
        return kind == ScorePlaybackDirection.Kind.TO_CODA || kind == ScorePlaybackDirection.Kind.CODA
                || kind == ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA
                || kind == ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA ? kind : null;
    }

    private static boolean embeddedNumberedSegno(Glyph mark, Phrase phrase, int width, int height) {
        if (!phrase.numbered() || phrase.kind() != ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA)
            return false;
        float lineHeight = Math.max(phrase.bottom() - phrase.top(), mark.bottom() - mark.top()) * height;
        float vertical = Math.abs(phrase.top() + phrase.bottom() - mark.top() - mark.bottom()) * height * .5f;
        float fromStart = (mark.centerX() - phrase.left()) * width;
        return fromStart >= lineHeight * .2f && mark.centerX() < (phrase.left() + phrase.right()) * .5f
                && vertical <= lineHeight * .4f;
    }

    private static boolean attachedCodaSymbol(
            Glyph mark, Phrase phrase, List<MeasureRegion> measures, int width, int height) {
        if (phrase.kind() != ScorePlaybackDirection.Kind.CODA
                && phrase.kind() != ScorePlaybackDirection.Kind.TO_CODA
                && phrase.kind() != ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA
                && phrase.kind() != ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA) return false;
        float lineHeight =
                Math.max(phrase.bottom() - phrase.top(), mark.bottom() - mark.top()) * height;
        if (lineHeight <= 0) return false;
        float vertical =
                Math.abs((phrase.top() + phrase.bottom() - mark.top() - mark.bottom()) * .5f)
                        * height;
        float following = (mark.centerX() - phrase.right()) * width;
        if (phrase.kind() == ScorePlaybackDirection.Kind.CODA)
            return codaGlyphBefore(mark, phrase, width, height);
        // Closely aligned text and symbol form one instruction even when the
        // symbol sits on the outgoing side of a visually nearby boundary.
        if (phrase.kind() == ScorePlaybackDirection.Kind.TO_CODA
                && vertical <= .25f * lineHeight
                && following >= 0
                && following <= .8f * lineHeight) return true;
        // A coda centred on the following barline has independent destination ownership.
        for (int i = 1; i < measures.size(); i++) {
            var before = measures.get(i - 1);
            var after = measures.get(i);
            if (before.top() >= after.bottom() || after.top() >= before.bottom()) continue;
            if (mark.bottom() + lineHeight / height >= after.top()
                    && mark.bottom() < after.bottom()
                    && phrase.right() <= before.right()
                    && phrase.left() >= before.left() - lineHeight / width
                    && before.right() < mark.centerX()
                    && after.left() >= before.right()
                    && Math.abs(after.left() - mark.centerX()) * width <= lineHeight * .25f)
                return false;
        }
        return vertical <= lineHeight * .6f
                && following >= -lineHeight * .5f
                && following <= lineHeight * 1.3f;
    }

    /** Tall passages and section headings can raise a Coda phrase over its terminal bar. */
    private static boolean rightAlignedSystemCodaPhrase(
            Phrase phrase, PlayingTechniqueDetector.Staff staff, List<MeasureRegion> measures,
            int width, int height) {
        if (phrase == null || staff.index() != 0) return false;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        float slack = staff.gap() / height;
        MeasureRegion last = null;
        for (var bar : measures)
            if (center >= bar.top() - slack && center <= bar.bottom() + slack
                    && (last == null || bar.right() > last.right())) last = bar;
        if (last == null) return false;
        float x = (phrase.left() + phrase.right()) * .5f;
        return x >= last.left() && x <= last.right()
                && Math.abs(phrase.right() - last.right()) * width <= 2 * staff.gap();
    }

    /** An elevated sign above a complete jump can own the immediately following bar. */
    private static PairedCoda pairedRaisedCoda(
            Phrase phrase, List<Glyph> marks, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height) {
        if (phrase.kind() != ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA
                && phrase.kind() != ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA) return null;
        PairedCoda result = null;
        for (var staff : staffs) {
            if (staff.index() != 0 || staff.gap() <= 0) continue;
            float gap = staff.gap();
            float commandDistance = (staff.top() - phrase.bottom() * height) / gap;
            if (commandDistance <= 6 || commandDistance > 8) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            for (var glyph : marks) {
                if (glyph.kind() != ScorePlaybackDirection.Kind.CODA) continue;
                float signDistance = (staff.top() - glyph.bottom() * height) / gap;
                float separation = (phrase.top() - glyph.bottom()) * height / gap;
                if (signDistance > NavigationCodaGlyphs.MAX_PAIRED_STAFF_DISTANCE
                        || separation < -.25f || separation > 1
                        || Math.abs(glyph.centerX() - phrase.right()) * width > gap * .75f)
                    continue;
                for (int boundary = 1; boundary < measures.size(); boundary++) {
                    var before = measures.get(boundary - 1);
                    var after = measures.get(boundary);
                    float boundaryWidth = (after.left() - before.right()) * width;
                    if (center < Math.max(before.top(), after.top())
                            || center > Math.min(before.bottom(), after.bottom())
                            || boundaryWidth < 0 || boundaryWidth > 2 * gap
                            || phrase.left() < before.left() || phrase.left() >= before.right()
                            || glyph.centerX() < before.right() - gap * .25f / width
                            || glyph.centerX() > after.left() + gap * .25f / width)
                        continue;
                    if (result != null) return null;
                    result = new PairedCoda(glyph, boundary, staff);
                }
            }
        }
        return result;
    }

    private static boolean codaGlyphBefore(Glyph mark, Phrase phrase, int width, int height) {
        float lineHeight = Math.max(phrase.bottom() - phrase.top(), mark.bottom() - mark.top()) * height;
        float vertical = Math.abs((phrase.top() + phrase.bottom() - mark.top() - mark.bottom()) * .5f)
                * height;
        float before = (phrase.left() - mark.centerX()) * width;
        return mark.kind() == ScorePlaybackDirection.Kind.CODA
                && lineHeight > 0 && vertical <= .25f * lineHeight
                && before >= 0 && before <= .7f * lineHeight;
    }

    /** A right-aligned word just below a system closes its final written bar. */
    private static int trailingBelowBoundary(Phrase phrase, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height) {
        int boundary = -1;
        float x = (phrase.left() + phrase.right()) * .5f;
        for (var staff : staffs) {
            float gap = staff.gap();
            float distance = phrase.top() * height - staff.bottom();
            if (staff.index() + 1 != staff.count() || !(gap >= 5)
                    || distance < 0 || distance > 2.25f * gap) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            int last = -1;
            for (int i = 0; i < measures.size(); i++) {
                var bar = measures.get(i);
                if (center >= bar.top() && center <= bar.bottom()
                        && (last < 0 || bar.right() >= measures.get(last).right())) last = i;
            }
            if (last < 0) continue;
            var bar = measures.get(last);
            if (x < bar.left() || x > bar.right()
                    || Math.abs(phrase.right() - bar.right()) * width > 2 * gap) continue;
            if (boundary != -1 && boundary != last + 1) return -1;
            boundary = last + 1;
        }
        return boundary;
    }

    private record InlineCodaJump(ScorePlaybackDirection.Kind kind, Glyph suffix, int boundary) {}

    private static InlineCodaJump inlineBelowCodaJump(PlayingTechniqueDetector.Word word,
            List<Glyph> glyphs, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height, byte[] gray, byte[] source) {
        String text = navigationText(word.text().toLowerCase(Locale.ROOT));
        boolean fused = text.length() == 5 && (text.startsWith("dsal") || text.startsWith("dcal"))
                && Character.isLetter(text.charAt(4));
        ScorePlaybackDirection.Kind kind = switch (fused ? text.substring(0, 4) : text) {
            case "dsal", "dalsegnoal" -> ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA;
            case "dcal", "dacapoal" -> ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA;
            default -> null;
        };
        if (kind == null) return null;
        var direct = NavigationCodaGlyphs.suffix(gray, source, width, height, word);
        int local = direct == null && gray != null && source != null
                ? localBoundary(word, staffs, measures, width, height, gray, source) : -1;
        var suffix = local >= 0 ? NavigationCodaGlyphs.tiltedSuffix(gray, source, width, height, word, measures, local) : direct;
        if (fused && (suffix == null || suffix.centerX() < word.left() * .2f + word.right() * .8f)) return null;
        if (suffix != null && glyphs.stream().noneMatch(mark -> mark.kind() == ScorePlaybackDirection.Kind.CODA
                && Math.abs(mark.centerX() - suffix.centerX()) * width < (suffix.bottom() - suffix.top()) * height * .5f
                && mark.top() < suffix.bottom() && mark.bottom() > suffix.top())) {
            glyphs = new ArrayList<>(glyphs);
            glyphs.add(suffix);
        }
        InlineCodaJump result = null;
        for (var glyph : glyphs) {
            if (glyph.kind() != ScorePlaybackDirection.Kind.CODA) continue;
            float signHeight = (glyph.bottom() - glyph.top()) * height;
            float vertical = Math.abs(word.top() + word.bottom() - glyph.top() - glyph.bottom()) * .5f * height;
            if (signHeight <= 0 || vertical > signHeight * (glyph == suffix && local >= 0 ? .85f : .5f)
                    || glyph.centerX() < word.left() + (word.right() - word.left()) * .6f
                    || glyph.centerX() > word.right() + signHeight * .4f / width) continue;
            // The last part of the OCR box includes the sign. Bind the text to the bar it closes.
            float end = glyph.centerX() - signHeight * .5f / width;
            if (end <= word.left()) continue;
            var phrase = new Phrase(kind, word.left(), end, word.top(), word.bottom());
            int boundary = trailingBelowBoundary(phrase, staffs, measures, width, height);
            if (boundary < 0 && suffix == glyph) boundary = local >= 0 ? local
                    : localBoundary(word, staffs, measures, width, height, gray, source, suffix);
            if (boundary < 0) continue;
            if (result != null) return null;
            result = new InlineCodaJump(kind, glyph, boundary);
        }
        return result;
    }

    private static void addInlineCodaTraversal(InlineCodaJump jump, List<ScorePlaybackDirection> directions,
            Set<Integer> explicitCodaDestinations,
            Map<ScorePlaybackDirection, Integer> opticalCodaAnchors,
            Set<ScorePlaybackDirection> closingSegnos, int width, int height,
            byte[] gray, byte[] source, List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures) {
        if (directions.stream().anyMatch(direction -> direction.kind().jump())) return;
        int boundary = jump.boundary();
        ScorePlaybackDirection originMark = null;
        int origin = 0;
        if (jump.kind() == ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA) {
            var segnos = directions.stream().filter(direction -> direction.kind() == ScorePlaybackDirection.Kind.SEGNO
                    && direction.measureBoundary() < boundary && !closingSegnos.contains(direction)).toList();
            if (segnos.size() != 1) return;
            originMark = segnos.get(0);
            origin = originMark.measureBoundary();
        }
        final int start = origin;
        // Only an unlabelled optical sign at a preceding shared barline can be the return trigger.
        var triggers = directions.stream().filter(direction -> {
            int anchor = opticalCodaAnchors.getOrDefault(direction, -1);
            return direction.kind() == ScorePlaybackDirection.Kind.CODA
                    && !explicitCodaDestinations.contains(direction.measureBoundary())
                    && anchor > start && anchor < boundary;
        }).toList();
        var destinations = directions.stream().filter(direction ->
                direction.kind() == ScorePlaybackDirection.Kind.CODA
                        && direction.measureBoundary() >= boundary).toList();
        if (triggers.size() > 1 || destinations.size() != 1
                || !explicitCodaDestinations.contains(destinations.get(0).measureBoundary())) return;
        if (triggers.isEmpty()) {
            if (directions.stream().anyMatch(mark -> mark.measureBoundary() >= start && mark.measureBoundary() < boundary
                    && (mark.kind() == ScorePlaybackDirection.Kind.CODA
                            || mark.kind() == ScorePlaybackDirection.Kind.TO_CODA))) return;
            int local = NavigationCodaGlyphs.barlineTrigger(gray, source, width, height, staffs, measures, start, boundary);
            if (local < 0) return;
            directions.add(new ScorePlaybackDirection(local, ScorePlaybackDirection.Kind.TO_CODA));
        } else {
            var trigger = triggers.get(0);
            directions.set(directions.indexOf(trigger),
                    new ScorePlaybackDirection(opticalCodaAnchors.get(trigger), ScorePlaybackDirection.Kind.TO_CODA));
        }
        boolean closing = !closingSegnos.isEmpty();
        if (originMark != null && !closing && boundary >= 2 && boundary <= measures.size()
                && origin < boundary - 1 && (boundary == measures.size()
                        || measures.get(boundary).left() < measures.get(boundary - 1).left())
                && NavigationSegnoGlyphs.atClosingBar(gray, source, width, height,
                        measures.get(boundary - 2), measures.get(boundary - 1))) {
            directions.add(new ScorePlaybackDirection(boundary - 1, ScorePlaybackDirection.Kind.SEGNO));
            closing = true;
        }
        if (originMark != null && closing) {
            // The second printed Segno is at the very barline carrying this jump.
            // Preserve the printed sign and explicitly link the earlier destination.
            String id = "printed-coda-return:" + boundary + ":" + Math.round(jump.suffix().centerX() * width)
                    + ":" + Math.round(jump.suffix().top() * height);
            String target = originMark.details().eventId();
            if (target.isEmpty()) {
                target = id + ":segno";
                directions.set(directions.indexOf(originMark), identifiedNavigation(origin, ScorePlaybackDirection.Kind.SEGNO,
                        target, ""));
            }
            directions.add(identifiedNavigation(boundary, jump.kind(), id, target));
        } else {
            directions.add(new ScorePlaybackDirection(boundary, jump.kind()));
        }
    }

    private static ScorePlaybackDirection identifiedNavigation(
            int boundary, ScorePlaybackDirection.Kind kind, String id, String target) {
        return new ScorePlaybackDirection(boundary, kind, new ScorePlaybackDirection.Details(
                0, id, target, "", "", 2, List.of(), Optional.empty(),
                ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, "", List.of()));
    }

    private static boolean leadingCodaCaption(List<PlayingTechniqueDetector.Word> words,
            PlayingTechniqueDetector.Staff staff, MeasureRegion bar, int width, int height, Set<Glyph> boundCaptions) {
        for (var word : words) {
            if (kind(word.text()) != ScorePlaybackDirection.Kind.CODA) continue;
            float center = (word.top() + word.bottom()) * .5f * height;
            float distance = (bar.left() - word.right()) * width;
            if (center >= staff.top() && center <= staff.bottom()
                    && distance >= 0 && distance <= staff.gap() * 10) {
                boundCaptions.add(new Glyph(ScorePlaybackDirection.Kind.CODA,
                        (word.left() + word.right()) * .5f, word.top(), word.bottom()));
                return true;
            }
        }
        return false;
    }

    private static int codaBarline(Glyph mark, PlayingTechniqueDetector.Staff staff,
            List<MeasureRegion> measures, int width, int height) {
        int found = -1;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        for (int i = 1; i < measures.size(); i++) {
            var before = measures.get(i - 1);
            var after = measures.get(i);
            float gap = (after.left() - before.right()) * width;
            if (center < Math.max(before.top(), after.top()) || center > Math.min(before.bottom(), after.bottom())
                    || gap < 0 || gap > staff.gap() * 2 + .5f
                    || mark.centerX() < before.right() || mark.centerX() > after.left()) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    private static Phrase mergedCodaTrigger(PlayingTechniqueDetector.Word word, List<Glyph> glyphs) {
        String text = word.text().strip();
        var suffix = TRAILING_CODA_ARTIFACT.matcher(text);
        if (!suffix.find() || kind(text.substring(0, suffix.start())) != ScorePlaybackDirection.Kind.TO_CODA)
            return null;
        for (Glyph glyph : glyphs) {
            if (glyph.kind() == ScorePlaybackDirection.Kind.CODA
                    && glyph.centerX() >= (word.left() + word.right()) * .5f
                    && glyph.centerX() < word.right()
                    && glyph.top() >= word.top() && glyph.bottom() <= word.bottom())
                return new Phrase(ScorePlaybackDirection.Kind.TO_CODA, word.left(), glyph.centerX(),
                        word.top(), word.bottom());
        }
        return null;
    }

    private static boolean splitChordNames(
            PlayingTechniqueDetector.Word left, PlayingTechniqueDetector.Word right,
            List<MeasureRegion> measures) {
        if (!left.text().strip().equalsIgnoreCase("D")
                || !right.text().strip().equalsIgnoreCase("C")) return false;
        float centerY = (left.top() + left.bottom() + right.top() + right.bottom()) * .25f;
        float leftX = (left.left() + left.right()) * .5f;
        float rightX = (right.left() + right.right()) * .5f;
        for (int i = 1; i < measures.size(); i++) {
            var before = measures.get(i - 1);
            var after = measures.get(i);
            if (centerY >= Math.max(before.top(), after.top())
                    && centerY <= Math.min(before.bottom(), after.bottom())
                    && leftX >= before.left() && leftX <= before.right()
                    && before.right() <= after.left()
                    && rightX >= after.left() && rightX <= after.right()) return true;
        }
        return false;
    }

    static List<PlayingTechniqueDetector.Word> withPdfDestinations(
            List<PlayingTechniqueDetector.Word> words, List<TablatureDecoder.Word> nativeWords) {
        var result = new ArrayList<>(words);
        for (var word : nativeWords) {
            if (word.text().equals("𝄋") || word.text().equals("𝄌"))
                result.add(new PlayingTechniqueDetector.Word(
                        word.text(), word.left(), word.top(), word.right(), word.bottom()));
        }
        return result;
    }

    // Verified sign components expose a center and height, not their full horizontal
    // bounds. Only reject a contrary OCR label tightly confined to a single sign.
    private static boolean signOwnsInk(PlayingTechniqueDetector.Word word, List<Glyph> signs,
            int width, int height) {
        float w = (word.right() - word.left()) * width;
        float h = (word.bottom() - word.top()) * height;
        if (!(h > 0 && w >= .45f * h && w <= 1.25f * h)) return false;
        for (var sign : signs) {
            if (sign.kind() != ScorePlaybackDirection.Kind.SEGNO
                    && sign.kind() != ScorePlaybackDirection.Kind.CODA) continue;
            float size = (sign.bottom() - sign.top()) * height;
            if (!(size > 0 && Math.abs((word.left() + word.right()) * .5f - sign.centerX())
                            * width <= .12f * size
                    && Math.abs(word.top() - sign.top()) * height <= .14f * size
                    && Math.abs(word.bottom() - sign.bottom()) * height <= .14f * size)) continue;
            var reading = phrase(word.text(), word.left(), word.right(), word.top(), word.bottom());
            return reading != null && !reading.numbered() && reading.kind() != sign.kind();
        }
        return false;
    }

    private static boolean sameSuffix(
            PlayingTechniqueDetector.Word a, PlayingTechniqueDetector.Word b) {
        return sameExtent(a.left(), a.right(), b.left(), b.right())
                && sameExtent(a.top(), a.bottom(), b.top(), b.bottom());
    }

    private static boolean sameExtent(float a, float b, float c, float d) {
        float extent = Math.max(b - a, d - c);
        return extent > 0 && Math.min(b, d) - Math.max(a, c) >= .85f * extent;
    }

    // A complete OCR box and its individually recognized words may describe
    // one numbered instruction. Conflicting numbers have no unique owner.
    private static boolean superseded(Phrase phrase, Phrase other, List<Phrase> disputed) {
        if (other == phrase) return false;
        if (phrase.numbered() && other.numbered() && phrase.kind() == other.kind()
                && sameExtent(phrase.left(), phrase.right(), other.left(), other.right())
                && sameExtent(phrase.top(), phrase.bottom(), other.top(), other.bottom())) {
            if (disputed.contains(other)) return true;
            // Retain two complete rival returns so traversal can flag their conflict.
            if (!phrase.codaNumber().equals(other.codaNumber())) return !phrase.kind().jump();
            if (phrase.left() != other.left()) return other.left() < phrase.left();
            if (phrase.right() != other.right()) return other.right() > phrase.right();
            if (phrase.top() != other.top()) return other.top() < phrase.top();
            if (phrase.bottom() != other.bottom()) return other.bottom() > phrase.bottom();
            return other.printedText().compareTo(phrase.printedText()) < 0;
        }
        return other.left() <= phrase.left()
                && other.right() >= phrase.right()
                && (other.left() < phrase.left() || other.right() > phrase.right())
                && Math.abs(other.bottom() - phrase.bottom()) <= .5f * Math.max(
                        other.bottom() - other.top(), phrase.bottom() - phrase.top());
    }

    // Rival interpretations of one suffix must not turn into a jump by input order.
    // Preserve the entire envelope even on abstention so individual words cannot
    // act as a bare jump, an independent Fine or an extra Coda destination.
    private static Phrase suffixOwner(List<PlayingTechniqueDetector.Word> line, int index,
            String prefix, Phrase joined, List<Phrase> disputed) {
        var next = line.get(index);
        var owner = joined;
        float right = joined.right(), bottom = joined.bottom();
        boolean conflict = false;
        for (int j = index + 1; j < line.size() && line.get(j).left() < next.right(); j++) {
            var other = line.get(j);
            boolean same = sameSuffix(next, other);
            if (!same && (other.left() != next.left() || other.top() != next.top()
                    || other.bottom() != next.bottom())) continue;
            var rival = phrase(prefix + " " + other.text(), joined.left(), other.right(),
                    joined.top(), other.bottom());
            if (rival == null) continue;
            if (same) {
                conflict |= joined.kind() != rival.kind()
                        || !joined.codaNumber().equals(rival.codaNumber());
            } else {
                // At the same origin a wider box may include a trailing destination number.
                if (joined.kind() != rival.kind() || joined.numbered() == rival.numbered()
                        || rival.numbered() != (other.right() > next.right())) continue;
                if (rival.numbered()) {
                    conflict |= owner.numbered() && !owner.codaNumber().equals(rival.codaNumber());
                    owner = rival;
                }
            }
            // Only this local candidate line is mutable. A duplicate token must
            // not consume a following standalone digit.
            line.remove(j--);
            right = Math.max(right, other.right());
            bottom = Math.max(bottom, other.bottom());
        }
        if (right != owner.right() || bottom != owner.bottom())
            owner = new Phrase(owner.kind(), owner.left(), right, owner.top(), bottom,
                    owner.codaNumber(), owner.printedText());
        if (conflict) disputed.add(owner);
        return owner;
    }

    static List<ScorePlaybackDirection> detect(
            List<PlayingTechniqueDetector.Word> input,
            List<Glyph> glyphs,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures,
            int width,
            int height) {
        return detect(input, glyphs, staffs, measures, width, height, null, null);
    }

    static List<ScorePlaybackDirection> detect(
            List<PlayingTechniqueDetector.Word> input,
            List<Glyph> glyphs,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures,
            int width,
            int height, byte[] gray, byte[] source) {
        if (width <= 0 || height <= 0 || staffs == null || measures == null) return List.of();
        var marks = new ArrayList<Glyph>();
        if (glyphs != null) {
            for (var glyph : glyphs) {
                // The five rules at a shared barline can enclose four apparent counters.
                // A sign above a system cannot also span another staff's full barline.
                if (glyph.kind() == ScorePlaybackDirection.Kind.CODA && staffs.stream().anyMatch(staff ->
                        Math.abs(glyph.top() * height - staff.top()) < staff.gap() * .4f
                        && Math.abs(glyph.bottom() * height - staff.bottom()) < staff.gap() * .4f
                        && codaBarline(glyph, staff, measures, width, height) >= 0)) continue;
                marks.add(glyph);
            }
        }
        var phrases = new ArrayList<Phrase>();
        var punctuatedDaCapo = NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS ? new java.util.HashSet<Phrase>() : null;
        var words = new ArrayList<PlayingTechniqueDetector.Word>();
        if (input != null) words.addAll(input);
        if (!marks.isEmpty()) words.removeIf(word -> signOwnsInk(word, marks, width, height));
        var inlineCodaJumps = new ArrayList<InlineCodaJump>();
        for (var word : words) {
            var jump = inlineBelowCodaJump(word, marks, staffs, measures, width, height, gray, source);
            if (jump != null) inlineCodaJumps.add(jump);
        }
        for (var jump : inlineCodaJumps) marks.remove(jump.suffix());
        var disputed = new ArrayList<Phrase>();
        words.sort(
                Comparator.comparingDouble(PlayingTechniqueDetector.Word::top)
                        .thenComparingDouble(PlayingTechniqueDetector.Word::left)
                        .thenComparing(PlayingTechniqueDetector.Word::text));
        for (var word : words) {
            Phrase longest = phrase(word.text(), word.left(), word.right(), word.top(), word.bottom());
            if (longest == null) longest = mergedCodaTrigger(word, marks);
            // OCR can merge a complete jump and the following tempo/style text
            // into one box, with the intervening symbol read as a wider space.
            int separator = word.text().indexOf("  ");
            if (longest == null && separator > 0) {
                var prefix = kind(word.text().substring(0, separator));
                if (prefix == ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA
                        || prefix == ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA) {
                    float edge = word.left()
                            + (word.right() - word.left()) * separator / word.text().length();
                    longest = new Phrase(prefix, word.left(), edge, word.top(), word.bottom());
                }
            }
            if (longest == null && !possiblePrefix(word.text())) continue;
            // OCR may split D.C./D.S., al, and Fine/Coda. Prefer the complete
            // phrase over its plain-jump prefix; join immediate same-line words only.
            var line = new ArrayList<PlayingTechniqueDetector.Word>();
            line.add(word);
            for (var next : words)
                if (next != word
                        && next.left() >= word.right()
                        && Math.abs((next.top() + next.bottom() - word.top() - word.bottom()) * .5f)
                                <= Math.max(next.bottom() - next.top(), word.bottom() - word.top())
                                        * .5f) line.add(next);
            line.sort(Comparator.comparingDouble(PlayingTechniqueDetector.Word::left));
            String text = word.text();
            float right = word.right(), bottom = word.bottom();
            for (int i = 1; i < Math.min(5, line.size()); i++) {
                var next = line.get(i);
                float h = Math.max(bottom - word.top(), next.bottom() - next.top());
                if ((next.left() - right) * width > h * height * 1.3f) break;
                String prefix = text;
                text += " " + next.text();
                right = next.right();
                bottom = Math.max(bottom, next.bottom());
                var joined = phrase(text, word.left(), right, word.top(), bottom);
                if (joined == null) {
                    // Repeated OCR of an interior token such as "al" must not
                    // consume a word slot and strand a plain D.S. prefix.
                    for (int j = i + 1; j < line.size() && line.get(j).left() < next.right(); j++) {
                        var other = line.get(j);
                        if (sameSuffix(next, other) && next.text().equalsIgnoreCase(other.text()))
                            line.remove(j--);
                    }
                    continue;
                }
                // Bare chord names can straddle a barline. Keep complete instructions.
                if (!(NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS && i == 1 && joined.kind() == ScorePlaybackDirection.Kind.DA_CAPO
                        && splitChordNames(word, next, measures))) {
                    longest = joined;
                    if (i + 1 == line.size() || line.get(i + 1).left() >= right) continue;
                    longest = suffixOwner(line, i, prefix, joined, disputed);
                    if (disputed.contains(longest)) break;
                    right = longest.right();
                    bottom = longest.bottom();
                    if (!longest.printedText().isEmpty()) text = longest.printedText();
                }
            }
            if (longest != null) {
                phrases.add(longest);
                if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS && longest.kind() == ScorePlaybackDirection.Kind.DA_CAPO
                        && PUNCTUATED_DA_CAPO.matcher(word.text().strip()).matches())
                    punctuatedDaCapo.add(longest);
            }
        }
        // Use the complete printed phrase to assign any adjacent Coda symbol.
        var completePhrases = phrases.stream()
                .filter(phrase -> !disputed.contains(phrase)
                        && phrases.stream().noneMatch(other -> superseded(phrase, other, disputed)))
                .toList();
        var result = new ArrayList<ScorePlaybackDirection>();
        var pairedPhrases = new java.util.HashSet<Phrase>();
        var pairedGlyphs = new java.util.HashSet<Glyph>();
        for (var phrase : completePhrases) {
            if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS && phrase.numbered()) continue;
            var pair = pairedRaisedCoda(phrase, marks, staffs, measures, width, height);
            if (pair == null || !pairedGlyphs.add(pair.glyph())) continue;
            pairedPhrases.add(phrase);
            var direction = new ScorePlaybackDirection(pair.boundary(), phrase.kind());
            result.add(NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS
                    ? withReturnRepeatInstruction(direction, phrase, words, pair.staff(), width, height)
                    : direction);
            result.add(new ScorePlaybackDirection(pair.boundary(), ScorePlaybackDirection.Kind.CODA));
        }
        marks.removeAll(pairedGlyphs);
        var codaGlyphsByPhrase = new java.util.HashMap<Phrase, Glyph>();
        for (var phrase : completePhrases) {
            if (phrase.kind() != ScorePlaybackDirection.Kind.TO_CODA
                    && phrase.kind() != ScorePlaybackDirection.Kind.CODA) continue;
            var matches = marks.stream().filter(mark -> codaGlyphBefore(mark, phrase, width, height)).toList();
            if (matches.size() == 1) codaGlyphsByPhrase.put(phrase, matches.get(0));
        }
        marks.removeIf(mark -> mark.kind() == ScorePlaybackDirection.Kind.CODA
                && (codaGlyphsByPhrase.containsValue(mark) || completePhrases.stream().anyMatch(phrase ->
                        attachedCodaSymbol(mark, phrase, measures, width, height))));
        if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS)
            marks.removeIf(mark -> mark.kind() == ScorePlaybackDirection.Kind.SEGNO
                && completePhrases.stream().anyMatch(phrase -> embeddedNumberedSegno(mark, phrase, width, height)));
        var phrasesByGlyph = NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS ? new java.util.IdentityHashMap<Glyph, Phrase>() : null;
        var leadingTriggers = new java.util.HashSet<Glyph>();
        var raisedCodaPhrases = new java.util.HashMap<Glyph, Phrase>();
        var belowSystemPhrases = NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS ? new java.util.HashMap<Glyph, Phrase>() : null;
        var labelledDestinations = new java.util.HashSet<Glyph>();
        var explicitCodaDestinations = new HashSet<Integer>();
        var boundCaptions = new HashSet<Glyph>();
        var opticalCodaAnchors = new HashMap<ScorePlaybackDirection, Integer>();
        var closingSegnos = new HashSet<ScorePlaybackDirection>();
        for (var phrase : completePhrases) {
            if (pairedPhrases.contains(phrase)) continue;
            var symbol = codaGlyphsByPhrase.get(phrase);
            if (symbol == null && phrase.kind() == ScorePlaybackDirection.Kind.CODA && !phrase.numbered()) {
                int start = NavigationCodaGlyphs.captionedStart(gray, source, width, height, measures,
                        phrase.right(), phrase.top(), phrase.bottom(), marks);
                if (start == NavigationCodaGlyphs.UNBOUND_OPENING) continue;
                if (start >= 0) {
                    if (explicitCodaDestinations.add(start)) result.add(new ScorePlaybackDirection(start, phrase.kind()));
                    continue;
                }
            }
            boolean leadingTrigger = symbol != null && phrase.kind() == ScorePlaybackDirection.Kind.TO_CODA;
            var mark = leadingTrigger
                    ? new Glyph(phrase.kind(), symbol.centerX(), phrase.top(), phrase.bottom())
                    : phrase.glyph();
            marks.add(mark);
            if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS) {
                phrasesByGlyph.put(mark, phrase);
                if (phrase.kind() == ScorePlaybackDirection.Kind.FINE || punctuatedDaCapo.contains(phrase))
                    belowSystemPhrases.put(mark, phrase);
            }
            if (phrase.kind() == ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA
                    || phrase.kind() == ScorePlaybackDirection.Kind.DA_CAPO_AL_CODA
                    || phrase.kind() == ScorePlaybackDirection.Kind.TO_CODA)
                raisedCodaPhrases.put(mark, phrase);
            if (leadingTrigger) leadingTriggers.add(mark);
            else if (symbol != null) labelledDestinations.add(mark);
        }
        ScorePlaybackDirection terminalDaCapo = null;
        for (var mark : marks) {
            // Optical signs precede OCR marks. A label beside the opening clef
            // belongs to that sign, even if it also lies above the following row.
            if (boundCaptions.contains(mark) && (glyphs == null || !glyphs.contains(mark))) continue;
            var below = NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS ? belowSystemPhrases.get(mark) : null;
            if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS && below != null) {
                int boundary = trailingBelowBoundary(below, staffs, measures, width, height);
                boolean dc = mark.kind() == ScorePlaybackDirection.Kind.DA_CAPO;
                if (boundary >= 0 && (!dc || boundary == measures.size())) {
                    var direction = new ScorePlaybackDirection(boundary, mark.kind());
                    if (!result.contains(direction)) result.add(direction);
                    if (dc) terminalDaCapo = direction;
                    continue;
                }
            }
            PlayingTechniqueDetector.Staff owner = null;
            float best = Float.MAX_VALUE;
            boolean labelledDestination = labelledDestinations.contains(mark);
            for (var staff : staffs) {
                float distance = (staff.top() - mark.bottom() * height) / staff.gap();
                float limit =
                        mark.kind() == ScorePlaybackDirection.Kind.SEGNO
                                ? NavigationSegnoGlyphs.MAX_STAFF_DISTANCE
                                : labelledDestination ? NavigationCodaGlyphs.MAX_LABELLED_STAFF_DISTANCE : 6f;
                // Glyph boxes and staff rules round independently on the raster.
                if (distance < -1.2f) continue;
                if (distance > limit + 1f / staff.gap()
                        && (distance > 8 || !rightAlignedSystemCodaPhrase(
                                raisedCodaPhrases.get(mark), staff, measures, width, height))) continue;
                if (Math.abs(distance) < best) {
                    best = Math.abs(distance);
                    owner = staff;
                }
            }
            if (owner == null) continue;
            int picked = -1, firstOnStaff = -1, previousOnStaff = -1;
            boolean segno = mark.kind() == ScorePlaybackDirection.Kind.SEGNO;
            boolean leadingTrigger = leadingTriggers.contains(mark);
            float nearest = Float.MAX_VALUE;
            float center = (owner.top() + owner.bottom()) * .5f / height;
            for (int m = 0; m < measures.size(); m++) {
                var bar = measures.get(m);
                if (center < bar.top() - owner.gap() / height
                        || center > bar.bottom() + owner.gap() / height) continue;
                if (firstOnStaff < 0) firstOnStaff = m;
                if ((segno || leadingTrigger) && previousOnStaff == m - 1 && previousOnStaff >= 0) {
                    var previous = measures.get(previousOnStaff);
                    // The gap between regions is the shared barline. Segno opens its next measure.
                    // A Coda trigger placed in that gap closes its previous measure.
                    float gap = bar.left() - previous.right();
                    // A proved raster Segno may overhang the final edge of the preceding bar.
                    float leftSlack = segno && glyphs != null && glyphs.contains(mark)
                            ? .35f * owner.gap() / width : 0;
                    if (gap >= 0 && gap * width <= owner.gap() * 2
                            && mark.centerX() >= previous.right() - leftSlack
                            && mark.centerX() <= bar.left()) {
                        picked = leadingTrigger ? previousOnStaff : m;
                        nearest = 0;
                        break;
                    }
                }
                previousOnStaff = m;
                float distance =
                        mark.centerX() < bar.left()
                                ? bar.left() - mark.centerX()
                                : mark.centerX() > bar.right() ? mark.centerX() - bar.right() : 0;
                if (distance < nearest) {
                    nearest = distance;
                    picked = m;
                }
            }
            boolean outgoing = mark.kind().outgoing();
            // A destination may precede the clef and a full seven-accidental signature.
            float headerAllowance = !outgoing && picked == firstOnStaff ? 16 : 8;
            if (picked < 0 || nearest * width > owner.gap() * headerAllowance) continue;
            if (labelledDestination && best > 6 + 1f / owner.gap() && picked != firstOnStaff) continue;
            // Expanded multi-rests share a printed rectangle. Outgoing directions
            // occur after its final logical bar, not after its first repetition.
            if (outgoing)
                while (picked + 1 < measures.size()
                        && measures.get(picked).equals(measures.get(picked + 1))) picked++;
            int boundary = picked + (outgoing ? 1 : 0);
            if (mark.kind() == ScorePlaybackDirection.Kind.CODA && phrasesByGlyph != null
                    && phrasesByGlyph.get(mark) != null) explicitCodaDestinations.add(boundary);
            ScorePlaybackDirection direction;
            if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS) {
                var sourcePhrase = phrasesByGlyph.get(mark);
                direction = sourcePhrase == null ? new ScorePlaybackDirection(boundary, mark.kind())
                        : sourcePhrase.direction(boundary, width, height);
                direction = withReturnRepeatInstruction(direction, sourcePhrase, words, owner, width, height);
            } else direction = new ScorePlaybackDirection(boundary, mark.kind());
            if (!result.contains(direction)) result.add(direction);
            if (segno && glyphs != null && glyphs.contains(mark) && inlineCodaJumps.size() == 1
                    && inlineCodaJumps.get(0).boundary() == picked + 1 && previousOnStaff == picked
                    && (Math.abs(mark.centerX() - measures.get(picked).right()) * width <= owner.gap() * .7f
                            || picked > 0 && CourtesyCancellationClosing.atClosingSign(gray, source, width, height,
                                    measures.get(picked - 1), measures.get(picked), mark.centerX() * width, owner.gap())))
                closingSegnos.add(direction);
            if (mark.kind() == ScorePlaybackDirection.Kind.CODA && glyphs != null && glyphs.contains(mark)) {
                if (firstOnStaff == picked && leadingCodaCaption(words, owner, measures.get(picked), width, height, boundCaptions))
                    explicitCodaDestinations.add(boundary);
                int opticalBoundary = codaBarline(mark, owner, measures, width, height);
                if (opticalBoundary >= 0) opticalCodaAnchors.put(direction, opticalBoundary);
            }
        }
        // A final D.C. paired with a unique earlier Fine stops at that printed cue.
        if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS && terminalDaCapo != null
                && result.stream().filter(d -> d.kind().jump()).count() == 1
                && result.stream().filter(d -> d.kind() == ScorePlaybackDirection.Kind.FINE
                                && d.measureBoundary() > 0 && d.measureBoundary() < measures.size()).count() == 1) {
            result.set(result.indexOf(terminalDaCapo),
                    new ScorePlaybackDirection(measures.size(), ScorePlaybackDirection.Kind.DA_CAPO_AL_FINE));
        }
        // An unlabelled coda at a To Coda trigger is the sign in that instruction.
        // A coda at the D.S./D.C. jump boundary can still be its separate destination.
        if (NavigationEvidencePolicy.EXTENDED_PRINTED_DIRECTIONS) {
            result.removeIf(direction -> direction.kind() == ScorePlaybackDirection.Kind.CODA
                    && direction.details().eventId().isEmpty()
                    && result.stream().anyMatch(other -> other.measureBoundary() == direction.measureBoundary()
                            && (other.kind() == ScorePlaybackDirection.Kind.TO_CODA
                                    || other.kind() == ScorePlaybackDirection.Kind.CODA
                                            && !other.details().eventId().isEmpty())));
        } else {
            result.removeIf(direction -> direction.kind() == ScorePlaybackDirection.Kind.CODA
                    && result.contains(new ScorePlaybackDirection(
                            direction.measureBoundary(), ScorePlaybackDirection.Kind.TO_CODA)));
        }
        if (inlineCodaJumps.size() == 1)
            addInlineCodaTraversal(inlineCodaJumps.get(0), result, explicitCodaDestinations, opticalCodaAnchors,
                    closingSegnos, width, height, gray, source, staffs, measures);
        result.sort(
                Comparator.comparingInt(ScorePlaybackDirection::measureBoundary)
                        .thenComparingInt(d -> d.kind().wireId()));
        return List.copyOf(result);
    }
    private static int localBoundary(PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height, byte[] gray, byte[] source) {
        return localBoundary(word, staffs, measures, width, height, gray, source, null);
    }

    private static int localBoundary(PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height, byte[] gray, byte[] source, Glyph suffix) {
        float x = (word.left() + word.right()) * .5f * width;
        float y = (word.top() + word.bottom()) * .5f * height;
        int found = -1;
        for (int i = 1; i < measures.size(); i++) {
            var bar = measures.get(i);
            if (i + 1 < measures.size() && measures.get(i + 1).left() >= bar.left()) continue;
            float mid = (bar.top() + bar.bottom()) * .5f * height;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() + 1 != staff.count() || !(gap >= 6)
                        // A long return caption can end under the final barline while its center
                        // lies farther left. Sample the rules over the text, away from the barline.
                        || Math.abs(x - bar.right() * width) > 2.5f * gap
                                && (suffix == null || x < bar.left() * width || x > bar.right() * width
                                        || Math.abs(suffix.centerX() - bar.right()) * width > gap)
                        || Math.abs(y - staff.bottom()) > 9 * gap
                        || Math.abs(mid - (staff.top() + staff.bottom()) * .5f) > 6 * gap
                        || y < mid || y > bar.bottom() * height + 3 * gap) continue;
                var frame = LocalDirectionRails.at(gray, source, width, height, measures.get(i - 1), bar, x, gap);
                if (frame == null) continue;
                float clearance = (y - frame.bottom()) / frame.gap();
                if (clearance < 1 || clearance > 3.5f) continue;
                if (found >= 0 && found != i + 1) return -1;
                found = i + 1;
            }
        }
        return found;
    }
}
