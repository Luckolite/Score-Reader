// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Converts proved local optical marks only when repeat ownership and pass coverage agree. */
final class PrintedRepeatNavigation {
    record Result(List<ScorePlaybackDirection> directions, List<String> unresolved) {}
    record WrittenBarlines(Set<Integer> forward, Map<Integer, Integer> backward) {}

    private record Region(int start, int end, String id) {}

    private PrintedRepeatNavigation() {}

    static final String CAPTION_ID = "unresolved-repeat-caption:";
    static final String CAPTION_SOURCE = "printed-repeat-caption:v1:";
    static final String UNCLOSED_VOLTA_REPEAT_SOURCE = "printed-repeat-end-unclosed-volta:v1:";
    private static final String UNCLOSED_VOLTA_START_SOURCE = "printed-repeat-start-unclosed-volta:v1:";
    private static final java.util.regex.Pattern CAPTION_SPACES = java.util.regex.Pattern.compile("\\s+");
    private static final java.util.regex.Pattern PLAY_COUNT = java.util.regex.Pattern.compile(
            "play\\s*([1-9][0-9]{0,2})\\s*(?:x|times)", java.util.regex.Pattern.CASE_INSENSITIVE);

    // Match ScoreAnchor.canonical before converting to ticks. Never move an
    // opening sign onto a different physical page or snap an interior repeat.
    static int writtenBoundary(int bar, double offset, double[] beats, List<Integer> pages, boolean opening) {
        if (offset == 0) return bar;
        if (bar < 0 || bar >= beats.length || offset != beats[bar]) return -1;
        if (opening && bar + 1 < beats.length && !pages.isEmpty()
                && (pages.size() != beats.length || !pages.get(bar).equals(pages.get(bar + 1)))) return -1;
        return bar + 1;
    }

    /** A repeat glyph is part of the written score even when its traversal is unresolved. */
    static WrittenBarlines writtenBarlines(
            ScorePageInterpretation score, double[] beats, List<Integer> pages) {
        Set<Integer> forward = new HashSet<>();
        Map<Integer, Integer> backward = new HashMap<>();
        Set<String> endingGroups = new HashSet<>();
        for (var direction : score.playbackDirections())
            if (direction.kind() == ScorePlaybackDirection.Kind.ENDING)
                endingGroups.add(direction.details().repeatGroupId());
        int count = score.measures().size();
        for (var direction : score.playbackDirections()) {
            var details = direction.details();
            boolean opening = direction.kind() == ScorePlaybackDirection.Kind.REPEAT_START;
            if ((!opening && direction.kind() != ScorePlaybackDirection.Kind.REPEAT_END)
                    || !hasWrittenRepeatEvidence(details, opening)) continue;
            int boundary = writtenBoundary(direction.measureBoundary(), details.quarterBeatOffset(),
                    beats, pages, opening);
            if (opening && boundary >= 0 && boundary < count)
                forward.add(boundary);
            if (!opening && boundary > 0 && boundary <= count)
                // Keep the glyph but omit disputed explicit play counts.
                backward.merge(boundary, endingGroups.contains(details.repeatGroupId()) ? 2 : details.totalPlays(),
                        (left, right) -> left.equals(right) ? left : 2);
        }
        for (var event : score.expressiveEvents()) {
            String id = event.eventId();
            if (!isRepeatBarlineWitness(event)) continue;
            int boundary = event.start().orElseThrow().measureIndex();
            for (var evidence : event.evidence()) {
                if (boundary < count && evidence.sourceId().equals("printed-repeat-start:v1:" + id))
                    forward.add(boundary);
                if (boundary > 0 && boundary <= count && evidence.sourceId().equals("printed-repeat-end:v1:" + id))
                    backward.putIfAbsent(boundary, 2);
            }
        }
        return new WrittenBarlines(Set.copyOf(forward), Map.copyOf(backward));
    }

    static boolean isRepeatBarlineWitness(ScoreExpressiveEvent event) {
        String id = event.eventId();
        return id.startsWith("unresolved-printed-repeat:")
                && event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && event.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED && event.end().isEmpty()
                && event.start().filter(a -> a.quarterBeatOffset() == 0).isPresent()
                && event.evidence().stream().anyMatch(e -> e.sourceId().equals("printed-repeat-start:v1:" + id)
                        || e.sourceId().equals("printed-repeat-end:v1:" + id));
    }

    private static boolean hasWrittenRepeatEvidence(ScorePlaybackDirection.Details details, boolean opening) {
        String id = details.eventId();
        if (id.startsWith("printed-repeat:"))
            return details.evidence().stream().anyMatch(e -> e.sourceId().equals(id));
        if (!id.startsWith("document:printed-repeat:")) return false;
        String witness = opening ? "printed-repeat-start:v1:" : "printed-repeat-end:v1:";
        return details.evidence().stream().anyMatch(e -> e.sourceId().startsWith(witness));
    }

    static ScorePlaybackDirection.Kind captionKind(String text) {
        if (text == null) return null;
        return switch (CAPTION_SPACES.matcher(text.strip()).replaceAll(" ").toUpperCase(Locale.ROOT)) {
            case "REPEAT START" -> ScorePlaybackDirection.Kind.REPEAT_START;
            case "REPEAT END" -> ScorePlaybackDirection.Kind.REPEAT_END;
            case "ENDING" -> ScorePlaybackDirection.Kind.ENDING;
            default -> null;
        };
    }

    private record Caption(int measure,
            PlayingTechniqueDetector.Word word, PlayingTechniqueDetector.Staff staff, float inset) {}

    private static List<ScoreExpressiveEvent> captions(
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height, int page) {
        if (words == null || staffs == null || width <= 0 || height <= 0) return List.of();
        var captions = new LinkedHashMap<String, Caption>();
        for (var word : words) {
            var kind = captionKind(word.text());
            if (kind == null || word.left() < 0 || word.right() > 1 || word.top() < 0
                    || word.bottom() > 1 || word.left() >= word.right() || word.top() >= word.bottom())
                continue;
            PlayingTechniqueDetector.Staff owner = null;
            float distance = Float.POSITIVE_INFINITY;
            for (var staff : staffs) {
                float relative = (staff.top() - word.bottom() * height) / staff.gap();
                if (relative >= -.2f && relative <= 6 && Math.abs(relative) < distance) {
                    owner = staff;
                    distance = Math.abs(relative);
                }
            }
            if (owner == null || owner.index() != 0) continue;
            for (int bar = 0; bar < measures.size(); bar++) {
                var region = measures.get(bar);
                float inset = Math.abs(word.left() - region.left()) * width / owner.gap();
                if (owner.top() < region.top() * height - owner.gap() * .5f
                        || owner.top() >= region.bottom() * height || inset > 1.35f
                        || word.right() > region.right() + .25f * owner.gap() / width) continue;
                var caption = new Caption(bar, word, owner, inset);
                String key = kind.name() + ":" + bar;
                var existing = captions.get(key);
                if (existing == null || inset < existing.inset()) captions.put(key, caption);
            }
        }
        var result = new ArrayList<ScoreExpressiveEvent>();
        for (var entry : captions.entrySet()) {
            var caption = entry.getValue();
            var staff = caption.staff();
            var word = caption.word();
            String id = CAPTION_ID + page + ":" + entry.getKey();
            result.add(unresolved(id, word.text(), caption.measure(), -1, CAPTION_SOURCE,
                    evidence(id, page, word.left(), staff.index(), staff.count(), word.text())));
        }
        return List.copyOf(result);
    }

    /** A printed vamp above an interior bar contradicts an implicit repeat to score start. */
    static int resolveVampOpenings(List<PrintedRepeatGlyphs.Mark> repeats,
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, byte[] ink, int width, int height) {
        int limit = Integer.MAX_VALUE;
        if (words == null || width <= 0 || height <= 0) return limit;
        var openings = new LinkedHashMap<Integer, PrintedRepeatGlyphs.Mark>();
        var captions = new HashMap<Integer, Integer>();
        var conflicts = new HashSet<Integer>();
        for (var word : words) {
            if (!OpeningPartTempo.valid(word)) continue;
            String cue = word.text().strip();
            if (!"Vamp".equalsIgnoreCase(cue) && !"Vamp.".equalsIgnoreCase(cue)) continue;
            for (var staff : staffs) {
                float gap = staff.gap(), middle = (staff.top() + staff.bottom()) * .5f;
                float clearance = staff.top() - word.bottom() * height;
                if (staff.index() != 0 || gap < 6 || clearance < -.2f * gap || clearance > 3.5f * gap)
                    continue;
                for (int bar = 1; bar < measures.size(); bar++) {
                    var opening = measures.get(bar);
                    float x = opening.left() * width;
                    if (middle < opening.top() * height || middle > opening.bottom() * height
                            || Math.abs(word.left() * width - x) > 1.7f * gap
                            || word.right() > opening.right()) continue;
                    int first = bar;
                    // A system break moves the closing sign vertically, not in reading order.
                    // The first close owns this cue even if the visible roster changes.
                    int end = repeats.stream().filter(mark -> mark.outgoing() && mark.boundary() > first
                            && mark.boundary() <= measures.size())
                            .mapToInt(PrintedRepeatGlyphs.Mark::boundary).min().orElse(Integer.MAX_VALUE);
                    if (end == Integer.MAX_VALUE || repeats.stream().anyMatch(mark -> !mark.outgoing()
                            && mark.boundary() >= first && mark.boundary() < end)) continue;
                    limit = Math.min(limit, end);
                    Integer prior = captions.putIfAbsent(end, first);
                    if (prior != null && prior != first) conflicts.add(end);
                    if (repeats.stream().noneMatch(mark -> mark.outgoing() && mark.boundary() == end
                            && mark.staffCount() == staff.count())) continue;
                    var before = measures.get(bar - 1);
                    float rail = before.right() <= opening.left() && middle >= before.top() * height
                            && middle <= before.bottom() * height
                            ? (before.right() * width + x) * .5f : x;
                    var proof = CaptionedRepeatEdge.find(ink, width, height, rail, middle, gap, false);
                    if (proof == null) continue;
                    boolean corroborated = staff.count() == 1 || staffs.stream().anyMatch(other -> {
                        float center = (other.top() + other.bottom()) * .5f;
                        if (other.index() == staff.index() || other.count() != staff.count()
                                || center < opening.top() * height || center > opening.bottom() * height)
                            return false;
                        var copy = CaptionedRepeatEdge.find(ink, width, height, rail, center, other.gap(), false);
                        return copy != null && Math.abs(copy.x() - proof.x()) * width < .45f * gap;
                    });
                    if (corroborated) openings.putIfAbsent(end, new PrintedRepeatGlyphs.Mark(
                            first, false, proof.x(), staff.index(), staff.count()));
                }
            }
        }
        for (var opening : openings.entrySet())
            if (!conflicts.contains(opening.getKey())) repeats.add(opening.getValue());
        return limit;
    }

    private static Map<Integer, List<ScoreExpressiveEvent.Evidence>> afterDsCaptions(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs, List<PrintedRepeatGlyphs.Mark> repeats,
            int width, int height, int page) {
        if (words == null || repeats.isEmpty()) return Map.of();
        var proof = new HashMap<Integer, List<ScoreExpressiveEvent.Evidence>>();
        for (var word : words) {
            if (!OpeningPartTempo.valid(word) || !ScoreNavigationTraversal.afterDsCaption(word.text())) continue;
            int boundary = -1;
            PlayingTechniqueDetector.Staff owner = null;
            for (var mark : repeats) {
                if (!mark.outgoing() || mark.boundary() <= 0 || mark.boundary() > score.measures().size()
                        || score.playbackDirections().stream().noneMatch(d -> d.kind() == ScorePlaybackDirection.Kind.FINE
                            && d.measureBoundary() == mark.boundary() && d.details().quarterBeatOffset() == 0))
                    continue;
                var last = score.measures().get(mark.boundary() - 1);
                if (word.right() < last.left() || word.left() >= last.right()) continue;
                for (var staff : staffs) {
                    float gap = staff.gap();
                    float distance = staff.top() - word.bottom() * height;
                    float center = (staff.top() + staff.bottom()) * .5f / height;
                    if (staff.index() != mark.staffIndex() || staff.count() != mark.staffCount()
                            || center < last.top() || center > last.bottom() || !(gap >= 5)
                            || distance < -.35f * gap || distance > 7 * gap
                            || (word.right() - mark.x()) * width > 2 * gap) continue;
                    if (boundary != -1 && boundary != mark.boundary()) {
                        owner = null;
                        break;
                    }
                    boundary = mark.boundary();
                    owner = staff;
                }
                if (boundary != -1 && owner == null) break;
            }
            if (owner != null) {
                var item = evidence(ScoreNavigationTraversal.AFTER_DS_PROOF + page + ":" + boundary, page, word.left(),
                        owner.index(), owner.count(), word.text());
                var items = proof.computeIfAbsent(boundary, ignored -> new ArrayList<>());
                if (!items.contains(item)) items.add(item);
            }
        }
        return proof;
    }

    private static ScorePlaybackDirection withCaptionEvidence(
            ScorePlaybackDirection direction, List<ScoreExpressiveEvent.Evidence> captions) {
        var d = direction.details();
        var proof = new ArrayList<>(d.evidence());
        proof.addAll(captions);
        return new ScorePlaybackDirection(direction.measureBoundary(), direction.kind(),
                new ScorePlaybackDirection.Details(d.quarterBeatOffset(), d.eventId(), d.targetId(),
                        d.codaTargetId(), d.repeatGroupId(), d.totalPlays(), d.passes(), d.end(),
                        d.afterJumpRepeats(), d.printedText(), proof));
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            int width,
            int height,
            int physicalPage) {
        return apply(score, words, staffs, gray, gray, width, height, physicalPage);
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            byte[] annotationGray,
            int width,
            int height,
            int physicalPage) {
        return apply(score, words, staffs, gray, annotationGray, null, width, height, physicalPage, null, null);
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            byte[] annotationGray,
            byte[] labels,
            int width,
            int height,
            int physicalPage) {
        return apply(score, words, staffs, gray, annotationGray, labels, width, height, physicalPage, null, null);
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            byte[] annotationGray,
            byte[] labels,
            int width,
            int height,
            int physicalPage,
            CaptionedRepeatRecovery.Ocr repeatOcr,
            TieShoulder tieShoulder) {
        score = RepeatBarlineNoteAliases.remove(score, staffs, gray, annotationGray, width, height);
        var repeats = new ArrayList<>(PrintedRepeatGlyphs.detect(gray, annotationGray, width, height, staffs, score.measures()));
        recoverFramedEdges(repeats, score.measures(), score.meterChanges(), staffs, gray, annotationGray, width, height);
        if (score.firstMeasureNumber() <= 1 && score.playbackDirections().isEmpty()) {
            var loops = PrintedNumberedRowLoops.resolve(repeats, words, staffs, score.measures(),
                    annotationGray, width, height, Math.max(0, physicalPage));
            if (!loops.isEmpty() && (score.firstMeasureNumber() == 1 || physicalPage == 0
                    || PrintedNumberedRowLoops.openingHeading(score, words, annotationGray, width, height)))
                return score.withPlaybackDirections(loops);
        }
        var endings = new ArrayList<>(PrintedEndingBrackets.detect(
                gray, annotationGray, width, height, staffs, score.measures(), words, repeats));
        recoverFaintPairs(score.measures(), staffs, words, gray, annotationGray, width, height, repeats, endings);
        var pendingEndings = new ArrayList<PrintedRepeatGlyphs.Mark>();
        recoverAfterSecondEndings(score.measures(), staffs, gray, annotationGray, width, height,
                repeats, endings, pendingEndings);
        recoverCoveredEndings(score.measures(), staffs, gray, annotationGray, width, height, repeats, endings);
        recoverTurnedEndings(score.measures(), staffs, gray, annotationGray, width, height, repeats, endings, pendingEndings);
        recoverInlineEndings(score.measures(), staffs, gray, annotationGray, width, height, repeats, endings, pendingEndings);
        recoverCurvedEndings(score.measures(), staffs, gray, annotationGray, width, height, repeats, endings, pendingEndings);
        var recovered = RepeatBarlineNoteAliases.recoverOutgoing(
                score.measures(), staffs, repeats, gray, annotationGray, width, height);
        for (var closure : recovered) {
            var mark = closure.mark();
            if (!closure.endingRoof() || mark.staffIndex() != 0 || endsAtBoundary(endings, mark)) continue;
            var first = ClosedVoltaFirstEnding.recover(mark, score.measures(), staffs,
                    gray, annotationGray, width, height);
            if (first != null) endings.add(first);
        }
        for (var closure : recovered) {
            var mark = closure.mark();
            if (closure.endingRoof() && !endsAtBoundary(endings, mark)) pendingEndings.add(mark);
            else repeats.add(mark);
        }
        int pageIndex = Math.max(0, physicalPage);
        boolean scoreBeginning = provesImplicitBeginning(score, words, annotationGray, width, height, physicalPage);
        // A held close may be the first edge after a local Vamp. Wait for its
        // bracket evidence before attributing captions or inferring a score-start repeat.
        int before = endings.size();
        byte[] repeatInk = annotationGray == null ? gray : annotationGray;
        int implicitLimit = pendingEndings.isEmpty()
                ? resolveVampOpenings(repeats, words, staffs, score.measures(), repeatInk, width, height)
                : Integer.MAX_VALUE;
        var found = pendingEndings.isEmpty()
                ? assemble(repeats, endings, pageIndex, scoreBeginning, implicitLimit) : null;
        // Normalization can interrupt a thin roof. Use the source raster to fill gaps in the
        // evidence while keeping already proved selector positions and their span.
        if (annotationGray != null && annotationGray != gray
                && (found == null || !found.unresolved().isEmpty())) {
            for (var alternate : PrintedEndingBrackets.detect(
                    annotationGray, width, height, staffs, score.measures(), words, repeats))
                if (endings.stream().noneMatch(e -> e.start() < alternate.end() && alternate.start() < e.end()
                        && e.staffIndex() == alternate.staffIndex()
                        && e.staffCount() == alternate.staffCount())) endings.add(alternate);
            if (found != null && endings.size() != before)
                found = assemble(repeats, endings, pageIndex, scoreBeginning, implicitLimit);
        }
        if (found == null)
            found = recoverPending(repeats, endings, before, pendingEndings, words, staffs, score.measures(),
                    repeatInk, width, height, pageIndex, scoreBeginning);
        score = captionedOpening(score, words, staffs, repeats, endings, annotationGray,
                width, height, pageIndex, repeatOcr);
        var captions = captions(words, staffs, score.measures(), width, height, pageIndex);
        if (found.directions().isEmpty() && found.unresolved().isEmpty() && captions.isEmpty()
                && pendingEndings.isEmpty()) return score;
        var postReturn = afterDsCaptions(score, words, staffs, repeats, width, height, pageIndex);
        var directions = new ArrayList<>(score.playbackDirections());
        for (var direction : withPrintedPlayCounts(
                found.directions(), words, staffs, score.measures(), width, height)) {
            var proof = postReturn.get(direction.measureBoundary());
            directions.add(proof != null && direction.kind() == ScorePlaybackDirection.Kind.REPEAT_END
                    ? withCaptionEvidence(direction, proof) : direction);
        }
        var expressions = new ArrayList<>(score.expressiveEvents());
        for (var caption : captions) addUnresolved(expressions, caption);
        for (var mark : pendingEndings) {
            String old = "unresolved-printed-repeat:" + physicalPage + ":" + mark.boundary() + ":" + mark.outgoing();
            expressions.removeIf(event -> event.eventId().equals(old));
            String id = "observed-repeat-unclosed-volta:" + pageIndex + ":" + mark.boundary() + ":" + mark.outgoing();
            // Document assembly must not pair an observed repeat until the missing volta is resolved.
            String source = mark.outgoing() ? UNCLOSED_VOLTA_REPEAT_SOURCE : UNCLOSED_VOLTA_START_SOURCE;
            addUnresolved(expressions, unresolved(id, "Printed repeat needs verified ending coverage",
                    mark.boundary(), -1, source,
                    evidence(id, pageIndex, mark.x(), mark.staffIndex(), mark.staffCount(), "")));
        }
        for (var mark : repeats) {
            var kind =
                    mark.outgoing()
                            ? ScorePlaybackDirection.Kind.REPEAT_END
                            : ScorePlaybackDirection.Kind.REPEAT_START;
            if (found.directions().stream()
                    .anyMatch(d -> d.kind() == kind && d.measureBoundary() == mark.boundary()))
                continue;
            String id =
                    "unresolved-printed-repeat:"
                            + physicalPage
                            + ":"
                            + mark.boundary()
                            + ":"
                            + mark.outgoing();
            var witness = unresolved(id, "Printed repeat needs document-level ownership",
                    mark.boundary(), -1,
                    mark.outgoing() ? "printed-repeat-end:v1:" : "printed-repeat-start:v1:",
                    evidence(id, physicalPage, mark.x(), mark.staffIndex(), mark.staffCount(), ""));
            if (mark.outgoing() && postReturn.containsKey(mark.boundary())) {
                var proof = new ArrayList<>(witness.evidence());
                proof.addAll(postReturn.get(mark.boundary()));
                witness = new ScoreExpressiveEvent(witness.eventId(), witness.kind(), witness.start(),
                        witness.end(), witness.scope(), witness.staffIndex(), witness.staffCount(),
                        witness.targetEventId(), witness.strength(), witness.qualifierText(), proof);
            }
            addUnresolved(expressions, witness);
        }
        for (var mark : endings) {
            if (found.directions().stream()
                    .anyMatch(
                            d ->
                                    d.kind() == ScorePlaybackDirection.Kind.ENDING
                                            && d.measureBoundary() == mark.start())) continue;
            String id =
                    "unresolved-printed-ending:"
                            + physicalPage
                            + ":"
                            + mark.start()
                            + ":"
                            + mark.text();
            addUnresolved(
                    expressions,
                    unresolved(
                            id,
                            "Printed ending needs unambiguous repeat ownership: " + mark.text(),
                            mark.start(),
                            mark.end(),
                            "printed-ending-span:v1:"
                                    + mark.openRight()
                                    + ":"
                                    + mark.precedingRoof()
                                    + ":",
                            evidence(
                                    id,
                                    physicalPage,
                                    mark.x(),
                                    mark.staffIndex(),
                                    mark.staffCount(),
                                    mark.text())));
        }
        if (tieShoulder != null)
            retainEndingTies(expressions, score, endings, repeats, staffs, labels, annotationGray,
                    width, height, pageIndex, tieShoulder);
        return score.withPlaybackDirections(directions).withExpressiveEvents(expressions);
    }

    @FunctionalInterface
    interface TieShoulder {
        int read(byte[] labels, byte[] gray, int width, int height,
                ScoreNoteEvent note, MeasureRegion region, float gap, boolean outgoing);
    }

    /** Preserve branch-specific shoulders only at a printed pair of alternative endings. */
    private static void retainEndingTies(List<ScoreExpressiveEvent> expressions,
            ScorePageInterpretation score, List<PrintedEndingBrackets.Mark> endings,
            List<PrintedRepeatGlyphs.Mark> repeats, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] labels, byte[] gray, int width, int height, int page, TieShoulder tieShoulder) {
        if (labels == null || endings.size() < 2 || repeats.isEmpty()) return;
        var notes = score.notes();
        for (var first : endings) {
            if (first.start() <= 0 || first.end() >= score.measures().size()
                    || !first.passes().equals(List.of(1))
                    || repeats.stream().noneMatch(r -> r.boundary() == first.end() && r.outgoing()
                        && r.staffIndex() == first.staffIndex() && r.staffCount() == first.staffCount()))
                continue;
            for (var second : endings) {
                if (second.start() != first.end() || !second.passes().equals(List.of(2))
                        || second.staffIndex() != first.staffIndex() || second.staffCount() != first.staffCount())
                    continue;
                var body = score.measures().get(first.start() - 1);
                var opening = score.measures().get(second.start());
                if (body.bottom() >= opening.top()) continue;
                float outGap = endingStaffGap(body, first, staffs, height);
                float inGap = endingStaffGap(opening, second, staffs, height);
                if (!(outGap >= 5 && inGap >= 5)) continue;
                for (int i = 0; i < notes.size(); i++) {
                    var target = notes.get(i);
                    if (target.measureIndex() != second.start() || target.tiedFromPrevious()
                            || target.kind() != ScoreNoteEvent.Kind.PITCHED
                            || target.staffIndex() != second.staffIndex() || target.staffCount() != second.staffCount()
                            || target.leadingRestBeats() > 0 || !atTieEdge(notes, target, false)) continue;
                    int previous = uniqueEndingTieNote(notes, target, first.start() - 1, true);
                    int firstEnding = uniqueEndingTieNote(notes, target, first.start(), false);
                    if (previous < 0 || firstEnding < 0 || !notes.get(firstEnding).tiedFromPrevious()) continue;
                    var source = notes.get(previous);
                    if (source.followingRestBeats() > 0 || notes.get(firstEnding).leadingRestBeats() > 0)
                        continue;
                    int outgoing = tieShoulder.read(
                            labels, gray, width, height, source, body, outGap, true);
                    if (outgoing == 0) continue;
                    int side = outgoing & tieShoulder.read(
                            labels, gray, width, height, target, opening, inGap, false);
                    if (Integer.bitCount(side) != 1) continue;
                    var proof = PrintedEndingTie.proof(source, target, page,
                            body.left() + source.positionInMeasure() * (body.right() - body.left()),
                            opening.left() + target.positionInMeasure() * (opening.right() - opening.left()));
                    if (!expressions.contains(proof)) expressions.add(proof);
                }
            }
        }
    }

    private static float endingStaffGap(MeasureRegion measure, PrintedEndingBrackets.Mark ending,
            List<PlayingTechniqueDetector.Staff> staffs, int height) {
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) * .5f / height;
            if (staff.index() == ending.staffIndex() && staff.count() == ending.staffCount()
                    && center >= measure.top() && center <= measure.bottom()) return staff.gap();
        }
        return 0;
    }

    private static int uniqueEndingTieNote(List<ScoreNoteEvent> notes, ScoreNoteEvent target,
            int measure, boolean outgoing) {
        int found = -1;
        for (int i = 0; i < notes.size(); i++) {
            var candidate = notes.get(i);
            if (candidate.measureIndex() != measure || candidate.kind() != ScoreNoteEvent.Kind.PITCHED
                    || candidate.staffIndex() != target.staffIndex() || candidate.staffCount() != target.staffCount()
                    || candidate.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                    || target.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                    || candidate.diatonicPitchIdentity() != target.diatonicPitchIdentity()
                    || candidate.writtenAccidental() != target.writtenAccidental()
                    || candidate.octaveShift() != target.octaveShift()
                    || !atTieEdge(notes, candidate, outgoing)) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    private static boolean atTieEdge(List<ScoreNoteEvent> notes, ScoreNoteEvent target, boolean outgoing) {
        for (var other : notes)
            if (other.measureIndex() == target.measureIndex()
                    && other.staffIndex() == target.staffIndex() && other.staffCount() == target.staffCount()
                    && (other.positionInMeasure() - target.positionInMeasure()) * (outgoing ? 1 : -1) > .018f)
                return false;
        return true;
    }

    private record PlayCount(int plays, PlayingTechniqueDetector.Word word) {}

    static int playCount(String text) {
        if (text == null) return 0;
        var match = PLAY_COUNT.matcher(text.strip());
        if (!match.matches()) return 0;
        int plays = Integer.parseInt(match.group(1));
        return plays >= 2 && plays <= 128 ? plays : 0;
    }

    private static ScorePageInterpretation captionedOpening(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs, List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, byte[] original, int width, int height, int page,
            CaptionedRepeatRecovery.Ocr ocr) {
        CaptionedRepeatRecovery.Opening opening;
        try {
            opening = CaptionedRepeatRecovery.prove(score, words, staffs, repeats, original, width, height, ocr);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return score;
        } catch (Exception unavailable) {
            return score;
        }
        if (opening == null) return score;
        var proof = opening.repeat();
        var pair = assemble(List.of(proof.start(), proof.end()), List.of(), page);
        if (pair.directions().size() != 2 || !pair.unresolved().isEmpty()
                || endings.stream().anyMatch(e -> e.start() < proof.end().boundary()
                        && e.end() > proof.start().boundary())) return score;
        int plays = playCount(opening.caption().text());
        if (plays == 0) return score;
        var count = new PlayCount(plays, opening.caption());
        var directions = new ArrayList<>(score.playbackDirections());
        for (var direction : pair.directions()) directions.add(withPlayCount(direction, count));
        var meters = new ArrayList<>(score.meterChanges());
        if (!meters.contains(opening.meter())) meters.add(opening.meter());
        meters.sort(Comparator.comparingInt(ScoreMeterChange::measureIndex));
        return score.withMeterChanges(meters).withPlaybackDirections(directions);
    }

    static List<ScorePlaybackDirection> withPrintedPlayCounts(
            List<ScorePlaybackDirection> directions,
            List<PlayingTechniqueDetector.Word> words,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, int width, int height) {
        if (directions.isEmpty() || words == null || staffs == null || width <= 0 || height <= 0)
            return directions;
        var counts = new ArrayList<PlayCount>();
        for (var word : words) {
            int plays = playCount(word.text());
            if (plays != 0) counts.add(new PlayCount(plays, word));
        }
        if (counts.isEmpty()) return directions;
        var owned = new HashMap<String, PlayCount>();
        for (var direction : directions) {
            String group = direction.details().repeatGroupId();
            if (direction.kind() != ScorePlaybackDirection.Kind.REPEAT_END || group.isEmpty()
                    || group.contains(":implicit:") || direction.details().evidence().isEmpty()
                    || direction.measureBoundary() <= 0 || direction.measureBoundary() > measures.size()
                    || directions.stream().anyMatch(d -> d.kind() == ScorePlaybackDirection.Kind.ENDING
                            && d.details().repeatGroupId().equals(group))) continue;
            var bar = measures.get(direction.measureBoundary() - 1);
            var proof = direction.details().evidence().get(0);
            PlayCount accepted = null;
            for (var count : counts) {
                if (!ownsClosingCaption(count.word(), proof, bar, staffs, width, height)) continue;
                if (accepted != null && accepted.plays() != count.plays()) {
                    accepted = null;
                    break;
                }
                accepted = count;
            }
            if (accepted != null) owned.put(group, accepted);
        }
        return owned.isEmpty() ? directions : directions.stream()
                .map(d -> withPlayCount(d, owned.get(d.details().repeatGroupId()))).toList();
    }

    private static boolean ownsClosingCaption(
            PlayingTechniqueDetector.Word word, ScoreExpressiveEvent.Evidence proof,
            MeasureRegion bar, List<PlayingTechniqueDetector.Staff> staffs, int width, int height) {
        if (word.left() < bar.left() || word.left() >= word.right() || word.top() >= word.bottom())
            return false;
        for (var staff : staffs) {
            if (staff.index() != proof.staffIndex() || staff.count() != proof.staffCount()) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            float above = (staff.top() - word.bottom() * height) / staff.gap();
            if (center >= bar.top() && center <= bar.bottom() && above >= 0 && above <= 4.5f
                    && Math.abs(word.right() - proof.visualX()) * width <= 2 * staff.gap())
                return true;
        }
        return false;
    }

    private static ScorePlaybackDirection withPlayCount(ScorePlaybackDirection direction, PlayCount count) {
        if (count == null) return direction;
        var details = direction.details();
        String printedText = details.printedText();
        var proofs = new ArrayList<>(details.evidence());
        if (direction.kind() == ScorePlaybackDirection.Kind.REPEAT_END) {
            var end = proofs.get(0);
            var word = count.word();
            printedText = word.text();
            proofs.add(evidence(details.eventId() + ":play-count", end.pageIndex(),
                    (word.left() + word.right()) * .5f, end.staffIndex(), end.staffCount(), printedText));
        }
        return new ScorePlaybackDirection(direction.measureBoundary(), direction.kind(),
                new ScorePlaybackDirection.Details(details.quarterBeatOffset(), details.eventId(),
                        details.targetId(), details.codaTargetId(), details.repeatGroupId(),
                        count.plays(), details.passes(), details.end(), details.afterJumpRepeats(),
                        printedText, proofs));
    }

    /** An isolated pair of endings can turn onto a new line, where the second
     * roof no longer shares a hook with the first. Prove the whole route before
     * admitting any extra edge. An unpaired outgoing sign stays unresolved. */
    static void recoverTurnedEndings(List<MeasureRegion> bars, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] prepared, byte[] source, int width, int height, List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, List<PrintedRepeatGlyphs.Mark> pending) {
        if (prepared == null || source == null || prepared == source || staffs == null || bars == null
                || width <= 0 || height <= 0 || prepared.length != (long) width * height
                || source.length != prepared.length) return;
        for (int i = 2; i < bars.size(); i++) {
            var last = bars.get(i - 1);
            var next = bars.get(i);
            if (!(next.left() < last.left() && next.top() > last.top())) continue;
            var high = uniqueSolo(staffs, last, height);
            var low = uniqueSolo(staffs, next, height);
            if (high == null || low == null || !(low.top() > high.bottom())
                    || Math.abs(low.gap() - high.gap()) > high.gap() * .15f) continue;
            var close = turnedEdge(bars, i, high, prepared, source, width, height, true);
            if (close == null) continue;
            var pair = ClosedVoltaFirstEnding.acrossBreak(bars, i, high, low, prepared, source, width, height);
            if (pair == null || endings.stream().anyMatch(e -> e.start() < pair.second().end()
                    && e.end() > pair.first().start())) continue;
            var open = uniqueOpening(bars, staffs, i, prepared, source, width, height);
            if (open != null) admitPair(repeats, endings, pending, open, close, pair);
        }
    }

    private static void admitPair(List<PrintedRepeatGlyphs.Mark> repeats, List<PrintedEndingBrackets.Mark> endings,
            List<PrintedRepeatGlyphs.Mark> pending, PrintedRepeatGlyphs.Mark open,
            PrintedRepeatGlyphs.Mark close, ClosedVoltaFirstEnding.EndingPair pair) {
        int i = close.boundary();
        if (pending.stream().anyMatch(q -> q.boundary() >= open.boundary()
                && q.boundary() <= pair.second().end())) return;
        boolean hasStart = false, hasEnd = false, conflict = false;
        for (var mark : repeats) {
            if (mark.boundary() < open.boundary() || mark.boundary() >= pair.second().end()) continue;
            if (mark.staffCount() != 1 || mark.staffIndex() != 0) conflict = true;
            else if (mark.boundary() == open.boundary() && !mark.outgoing()) hasStart = true;
            else if (mark.boundary() == i && mark.outgoing()) hasEnd = true;
            else conflict = true;
        }
        if (conflict) return;
        if (!hasStart) repeats.add(open);
        if (!hasEnd) repeats.add(close);
        endings.add(pair.first());
        endings.add(pair.second());
    }

    // Content crops can stop inside the last bar or start beyond the repeat dots.
    // Check both planes at the system edge, or after a new meter between repeats.
    static void recoverFramedEdges(List<PrintedRepeatGlyphs.Mark> marks, List<MeasureRegion> bars,
            List<ScoreMeterChange> meters, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] ink, byte[] source, int width, int height) {
        if (staffs == null || source == null || source == ink || marks.isEmpty() || bars.isEmpty()) return;
        var opened = new BitSet();
        var closed = new BitSet();
        for (var mark : marks)
            if (mark.boundary() >= 0 && mark.boundary() <= bars.size())
                (mark.outgoing() ? closed : opened).set(mark.boundary());
        var changes = new BitSet();
        for (var meter : meters)
            if (meter.measureIndex() > 0 && meter.measureIndex() < bars.size())
                changes.set(meter.measureIndex());
        for (int i = 0; i < bars.size(); i++) {
            var bar = bars.get(i);
            boolean newRow = i == 0 || bar.startsSystemAfter(bars.get(i - 1));
            boolean afterMeter = !newRow && closed.get(i) && changes.get(i);
            boolean start = !opened.get(i) && (newRow || afterMeter);
            boolean close = !closed.get(i + 1) && (i + 1 == bars.size() || bars.get(i + 1).startsSystemAfter(bar));
            if (!start && !close) continue;
            var staff = uniqueSolo(staffs, bar, height);
            if (staff == null) continue;
            float y = (staff.top() + staff.bottom()) * .5f;
            if (start) framedEdge(marks, i, false, bar.left() * width, afterMeter ? 3 : -2,
                    y, staff.gap(), ink, source, width, height);
            if (close) framedEdge(marks, i + 1, true, bar.right() * width, 2,
                    y, staff.gap(), ink, source, width, height);
        }
    }

    private static void framedEdge(List<PrintedRepeatGlyphs.Mark> marks, int boundary, boolean closing,
            float edge, int shift, float y, float gap, byte[] ink, byte[] source, int width, int height) {
        float anchor = edge + shift * gap;
        var a = CaptionedRepeatEdge.find(ink, width, height, anchor, y, gap, closing);
        if (a == null || Math.abs(a.x() * width - anchor) > gap
                || Math.abs(a.staffCenter() - y) > .5f * gap) return;
        var b = CaptionedRepeatEdge.find(source, width, height, anchor, y, gap, closing);
        // Allow one pixel of staff-space quantization on the unnormalized scan.
        if (b == null) b = CaptionedRepeatEdge.find(source, width, height, anchor, y, gap - 1, closing);
        if (b == null || Math.abs(a.x() - b.x()) * width > .25f * gap
                || Math.abs(a.dots().x() - b.dots().x()) > .25f * gap
                || Math.abs(a.staffCenter() - b.staffCenter()) > .25f * gap) return;
        marks.add(new PrintedRepeatGlyphs.Mark(boundary, closing, a.x(), 0, 1));
    }

    // At low resolution a pale roof can disappear from the component walk,
    // or a note stem can become an extra hook. Only inspect an established
    // closing repeat and require both numbered spans, including across rows.
    static void recoverFaintPairs(List<MeasureRegion> bars, List<PlayingTechniqueDetector.Staff> staffs,
            List<PlayingTechniqueDetector.Word> words, byte[] ink, byte[] source, int w, int h,
            List<PrintedRepeatGlyphs.Mark> repeats, List<PrintedEndingBrackets.Mark> endings) {
        if (ink == null || source == null || ink == source || ink.length != (long) w * h
                || source.length != ink.length || staffs == null || words == null) return;
        for (var edge : repeats) {
            int end = edge.boundary();
            if (!edge.outgoing() || edge.staffCount() != 1 || end < 2 || end >= bars.size()
                    || endings.stream().anyMatch(m -> m.end() >= end && m.start() <= end)) continue;
            var hi = uniqueSolo(staffs, bars.get(end - 1), h);
            var lo = uniqueSolo(staffs, bars.get(end), h);
            if (hi == null || lo == null) continue;
            int first = end - 1;
            while (first > 0 && uniqueSolo(staffs, bars.get(first - 1), h) == hi) first--;
            PrintedEndingBrackets.Mark continued = null;
            for (var m : endings)
                if (m.end() == first && m.openRight() && m.passes().equals(List.of(1))
                        && m.staffCount() == 1) continued = m;
            int start = continued == null ? end - 1 : continued.start();
            int prior = -1;
            boolean opened = false;
            for (var mark : repeats) {
                if (mark.boundary() < prior || mark.boundary() >= end) continue;
                if (prior != mark.boundary()) opened = false;
                prior = mark.boundary();
                if (!mark.outgoing() && mark.staffCount() == 1) opened = true;
            }
            if (!opened || prior >= start) continue;
            boolean conflict = false;
            for (var m : endings)
                if (m != continued && m.start() < end && m.end() > start) conflict = true;
            if (conflict) continue;
            var one = ClosedVoltaFirstEnding.faintRoof(ink, source, w, h, hi,
                    bars.get(continued == null ? start : first).left(), bars.get(end - 1).right(),
                    continued == null ? 1 : 0, words);
            if (one < 0) continue;
            var two = ClosedVoltaFirstEnding.faintRoof(ink, source, w, h, lo,
                    bars.get(end).left(), bars.get(end).right(), 2, words);
            if (two < 0) continue;
            if (continued != null) endings.remove(continued);
            endings.add(new PrintedEndingBrackets.Mark(start, end, List.of(1), "1.",
                    continued == null ? one : continued.x(), 0, 1));
            endings.add(new PrintedEndingBrackets.Mark(end, end + 1, List.of(2), "2.", two, 0, 1));
        }
    }

    static void recoverInlineEndings(List<MeasureRegion> bars, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] prepared, byte[] source, int width, int height, List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, List<PrintedRepeatGlyphs.Mark> pending) {
        if (prepared == null || source == null || prepared == source || staffs == null || bars == null
                || width <= 0 || height <= 0 || prepared.length != (long) width * height
                || source.length != prepared.length) return;
        for (int i = 2; i < bars.size(); i++) {
            var last = bars.get(i - 1);
            var staff = uniqueSolo(staffs, last, height);
            if (staff == null || bars.get(i).left() < last.right()) continue;
            int end = i;
            while (end < bars.size() && bars.get(end).left() >= bars.get(end - 1).right()
                    && uniqueSolo(staffs, bars.get(end), height) == staff && end - i <= 2) end++;
            if (end <= i || end - i > 2) continue;
            float center = (last.top() + last.bottom()) * .5f * height, gap = staff.gap();
            var local = new PlayingTechniqueDetector.Staff(center - 2 * gap, center + 2 * gap, gap, 0, 1);
            var close = inlineClosing(bars, i, local, prepared, source, width, height);
            // A beam beside the repeat can shift the distant staff estimate.
            // Recheck the paired slit and dots against the local closing rules.
            if (close == null) close = turnedEdge(bars, i, local, prepared, source, width, height, true);
            if (close == null) continue;
            var pair = ClosedVoltaFirstEnding.inlinePair(bars, i, end, local, prepared, source, width, height);
            if (pair == null || endings.stream().anyMatch(e -> e.start() < pair.second().end()
                    && e.end() > pair.first().start())) continue;
            var open = uniqueOpening(bars, staffs, i, prepared, source, width, height, repeats);
            if (open == null || open.boundary() >= pair.first().start()) continue;
            admitPair(repeats, endings, pending, open, close, pair);
        }
    }

    private static PrintedRepeatGlyphs.Mark inlineClosing(List<MeasureRegion> bars, int boundary,
            PlayingTechniqueDetector.Staff staff, byte[] prepared, byte[] source, int w, int h) {
        float center = (staff.top() + staff.bottom()) * .5f, gap = staff.gap();
        float x = w * bars.get(boundary - 1).right();
        var a = CaptionedRepeatEdge.find(prepared, w, h, x, center, gap, true);
        if (a == null) return null;
        var b = CaptionedRepeatEdge.find(source, w, h, x, center, gap, true);
        return matchedEdge(bars, boundary, staff, a, b, w, h, true);
    }


    private static PlayingTechniqueDetector.Staff uniqueSolo(List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion bar, int height) {
        PlayingTechniqueDetector.Staff found = null;
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) / (2 * height);
            if (center < bar.top() || center > bar.bottom()) continue;
            if (found != null || staff.index() != 0 || staff.count() != 1
                    || !(staff.gap() >= 8 && staff.gap() <= 30)) return null;
            found = staff;
        }
        return found;
    }

    private static PrintedRepeatGlyphs.Mark uniqueOpening(List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> staffs, int end, byte[] prepared, byte[] source, int w, int h) {
        return uniqueOpening(bars, staffs, end, prepared, source, w, h, List.of());
    }

    private static PrintedRepeatGlyphs.Mark uniqueOpening(List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> staffs, int end, byte[] prepared, byte[] source, int w, int h,
            List<PrintedRepeatGlyphs.Mark> detected) {
        PrintedRepeatGlyphs.Mark opening = null;
        int turns = 0;
        for (int i = end - 2; i >= 0; i--) {
            var bar = bars.get(i);
            if (bar.left() > bars.get(i + 1).left() && ++turns > 1) break;
            var staff = uniqueSolo(staffs, bar, h);
            if (staff == null) break;
            var mark = turnedEdge(bars, i, staff, prepared, source, w, h, false);
            if (mark == null)
                for (var prior : detected)
                    if (!prior.outgoing() && prior.staffCount() == 1 && prior.boundary() == i) mark = prior;
            if (mark == null) continue;
            if (opening != null) return null;
            opening = mark;
        }
        return opening;
    }

    private static PrintedRepeatGlyphs.Mark turnedEdge(List<MeasureRegion> bars, int boundary,
            PlayingTechniqueDetector.Staff staff, byte[] prepared, byte[] source, int w, int h, boolean out) {
        float center = (staff.top() + staff.bottom()) * .5f, gap = staff.gap();
        float x = w * (out ? bars.get(boundary - 1).right() : bars.get(boundary).left());
        var a = out ? CaptionedRepeatEdge.closingAtRoof(prepared, w, h, x, center, gap)
                : CaptionedRepeatEdge.find(prepared, w, h, x, center, gap, false);
        if (a == null) return null;
        var b = out ? CaptionedRepeatEdge.closingAtRoof(source, w, h, x, center, gap)
                : CaptionedRepeatEdge.find(source, w, h, x, center, gap, false);
        return matchedEdge(bars, boundary, staff, a, b, w, h, out);
    }

    private static PrintedRepeatGlyphs.Mark matchedEdge(List<MeasureRegion> bars, int boundary,
            PlayingTechniqueDetector.Staff staff, CaptionedRepeatEdge.Witness a, CaptionedRepeatEdge.Witness b,
            int w, int h, boolean out) {
        float gap = staff.gap();
        if (b == null || Math.abs(a.x() - b.x()) * w > .25f * gap
                || Math.abs(a.staffCenter() - b.staffCenter()) > .25f * gap
                || Math.abs(a.dots().x() - b.dots().x()) > .25f * gap
                || Math.abs(a.dots().upper() - b.dots().upper()) > .25f * gap
                || Math.abs(a.dots().lower() - b.dots().lower()) > .25f * gap
                || PrintedRepeatGlyphs.boundary(bars, staff, b.x() * w, out, w, h) != boundary) return null;
        return new PrintedRepeatGlyphs.Mark(boundary, out, b.x(), 0, 1);
    }

    private static void recoverAfterSecondEndings(List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] prepared, byte[] source, int width, int height,
            List<PrintedRepeatGlyphs.Mark> repeats, List<PrintedEndingBrackets.Mark> endings,
            List<PrintedRepeatGlyphs.Mark> pending) {
        if (prepared == null || source == null || source == prepared) return;
        for (var second : List.copyOf(endings)) {
            int boundary = second.start();
            if (!second.passes().equals(List.of(2)) || second.staffCount() != 1
                    || boundary <= 0 || boundary >= measures.size()
                    || endings.stream().anyMatch(first -> first.end() == boundary && first.passes().contains(1))) continue;
            var last = measures.get(boundary - 1);
            var row = staffs.stream().filter(staff -> staff.count() == 1 && staff.index() == second.staffIndex()
                    && (staff.top() + staff.bottom()) * .5f >= last.top() * height
                    && (staff.top() + staff.bottom()) * .5f <= last.bottom() * height).toList();
            if (row.size() != 1) continue;
            var staff = row.get(0);
            var close = repeats.stream().filter(mark -> mark.outgoing() && mark.boundary() == boundary
                    && mark.staffCount() == 1 && mark.staffIndex() == staff.index()).findFirst().orElse(null);
            boolean inferredClose = close == null;
            if (close == null) {
                float x = last.right() * width, center = (staff.top() + staff.bottom()) * .5f, gap = staff.gap();
                var a = CaptionedRepeatEdge.find(prepared, width, height, x, center, gap, true);
                var b = CaptionedRepeatEdge.find(source, width, height, x, center, gap, true);
                if (a == null || b == null || Math.abs(a.x() - b.x()) * width > gap * .25f
                        || Math.abs(a.staffCenter() - b.staffCenter()) > gap * .25f
                        || PrintedRepeatGlyphs.boundary(measures, staff, b.x() * width, true, width, height) != boundary) continue;
                close = new PrintedRepeatGlyphs.Mark(boundary, true, b.x(), staff.index(), staff.count());
            }
            var first = ClosedVoltaFirstEnding.recoverPaired(close, measures, staff, prepared, source, width, height);
            if (first == null) {
                if (inferredClose) pending.add(close);
                continue;
            }
            endings.add(first);
            if (!inferredClose) continue;
            // A recovered closing under a volta cannot establish the beginning
            // of the repeat. Keep the mark as evidence until an opening owns it.
            var previous = repeats.stream().filter(mark -> mark.staffIndex() == staff.index()
                            && mark.staffCount() == staff.count() && mark.boundary() < boundary)
                    .max(Comparator.comparingInt(PrintedRepeatGlyphs.Mark::boundary)
                            .thenComparing(PrintedRepeatGlyphs.Mark::outgoing)).orElse(null);
            if (previous != null && !previous.outgoing() && previous.boundary() <= first.start())
                repeats.add(close);
            else pending.add(close);
        }
    }

    private static void recoverCoveredEndings(List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] prepared, byte[] source, int width, int height,
            List<PrintedRepeatGlyphs.Mark> repeats, List<PrintedEndingBrackets.Mark> endings) {
        if (prepared == null || source == null || source == prepared) return;
        for (var repeat : repeats) {
            int boundary = repeat.boundary();
            if (!repeat.outgoing() || repeat.staffCount() != 1 || boundary <= 0 || boundary >= measures.size()
                    || endsAtBoundary(endings, repeat)) continue;
            var last = measures.get(boundary);
            var matching = staffs.stream().filter(staff -> staff.index() == repeat.staffIndex() && staff.count() == 1
                    && (staff.top() + staff.bottom()) * .5f >= last.top() * height
                    && (staff.top() + staff.bottom()) * .5f <= last.bottom() * height).toList();
            if (matching.size() != 1) continue;
            var pair = ClosedVoltaFirstEnding.recoverCoveredPair(repeat, measures, matching.get(0),
                    prepared, source, width, height);
            if (pair == null) continue;
            // Existing spans may already prove the second ending. Never replace a conflicting span.
            PrintedEndingBrackets.Mark existingSecond = null;
            boolean conflict = false;
            for (var ending : endings) {
                if (ending.staffIndex() != repeat.staffIndex() || ending.staffCount() != repeat.staffCount()
                        || ending.start() >= pair.second().end() || ending.end() <= pair.first().start()) continue;
                if (existingSecond == null && ending.start() == boundary && ending.end() == pair.second().end()
                        && ending.passes().equals(pair.second().passes())) existingSecond = ending;
                else conflict = true;
            }
            if (!conflict) {
                endings.add(pair.first());
                if (existingSecond == null) endings.add(pair.second());
            }
        }
    }

    static Result recoverPending(List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, int before, List<PrintedRepeatGlyphs.Mark> pendingEndings,
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> bars, byte[] ink, int width, int height, int pageIndex, boolean scoreBeginning) {
        // A held close can already have an inferred first ending but lack a
        // matching start. An unrelated new roof must not release such a close.
        var recovered = endings.subList(before, endings.size());
        pendingEndings.removeIf(mark -> {
            if (!endsAtBoundary(recovered, mark)) return false;
            repeats.add(mark);
            return true;
        });
        int limit = resolveVampOpenings(repeats, words, staffs, bars, ink, width, height);
        if (!pendingEndings.isEmpty()) {
            int firstPending = pendingEndings.stream().mapToInt(PrintedRepeatGlyphs.Mark::boundary).min().orElseThrow();
            pendingEndings.addAll(isolatePendingRepeatStarts(repeats, pendingEndings));
            limit = Math.min(firstPending, limit);
        }
        return assemble(repeats, endings, pageIndex, scoreBeginning, limit);
    }

    private static boolean endsAtBoundary(List<PrintedEndingBrackets.Mark> endings, PrintedRepeatGlyphs.Mark repeat) {
        return endings.stream().anyMatch(ending -> ending.end() == repeat.boundary()
                && ending.staffCount() == repeat.staffCount() && ending.staffIndex() == 0);
    }

    private static List<PrintedRepeatGlyphs.Mark> isolatePendingRepeatStarts(
            List<PrintedRepeatGlyphs.Mark> repeatMarks, List<PrintedRepeatGlyphs.Mark> heldEnds) {
        var ordered = new ArrayList<>(repeatMarks);
        ordered.addAll(heldEnds);
        ordered.sort(Comparator.comparingInt(PrintedRepeatGlyphs.Mark::boundary).thenComparing(m -> !m.outgoing()));
        var heldBoundaries = new BitSet();
        heldEnds.forEach(mark -> heldBoundaries.set(mark.boundary()));
        var suspended = new BitSet();
        var starts = new ArrayDeque<Integer>();
        var seen = new HashSet<String>();
        for (var mark : ordered) {
            if (!seen.add(mark.boundary() + ":" + mark.outgoing())) continue;
            if (!mark.outgoing()) starts.push(mark.boundary());
            else if (!starts.isEmpty()) {
                int start = starts.pop();
                if (heldBoundaries.get(mark.boundary())) suspended.set(start);
            }
        }
        var result = repeatMarks.stream().filter(mark -> !mark.outgoing() && suspended.get(mark.boundary())).toList();
        repeatMarks.removeAll(result);
        return result;
    }

    /** Repeated staff witnesses describe one unresolved logical sign; retain every witness. */
    static void addUnresolved(List<ScoreExpressiveEvent> events, ScoreExpressiveEvent event) {
        for (int i = 0; i < events.size(); i++) {
            var old = events.get(i);
            if (!old.eventId().equals(event.eventId())) continue;
            if (old.kind() != ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                    || event.kind() != old.kind()
                    || event.scope() != old.scope()
                    || event.scope() != ScoreExpressiveEvent.Scope.UNRESOLVED
                    || !event.start().equals(old.start())
                    || !event.end().equals(old.end())
                    || !event.targetEventId().equals(old.targetEventId())
                    || event.strength() != old.strength()
                    || event.staffCount() != old.staffCount()
                    || !event.qualifierText().equals(old.qualifierText()))
                throw new IllegalArgumentException("Conflicting unresolved printed sign identity");
            var evidence = new ArrayList<>(old.evidence());
            for (var witness : event.evidence())
                if (!evidence.contains(witness)) evidence.add(witness);
            events.set(
                    i,
                    new ScoreExpressiveEvent(
                            old.eventId(),
                            old.kind(),
                            old.start(),
                            old.end(),
                            old.scope(),
                            old.staffIndex(),
                            old.staffCount(),
                            old.targetEventId(),
                            old.strength(),
                            old.qualifierText(),
                            evidence));
            return;
        }
        events.add(event);
    }

    private static ScoreExpressiveEvent unresolved(
            String id,
            String text,
            int start,
            int end,
            String sourceKind,
            ScoreExpressiveEvent.Evidence evidence) {
        return new ScoreExpressiveEvent(
                id,
                ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(start, 0)),
                end < 0 ? Optional.empty() : Optional.of(new ScoreAnchor(end, 0)),
                ScoreExpressiveEvent.Scope.UNRESOLVED,
                evidence.staffIndex(),
                evidence.staffCount(),
                Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED,
                text,
                List.of(
                        new ScoreExpressiveEvent.Evidence(
                                sourceKind + evidence.sourceId(),
                                evidence.pageIndex(),
                                evidence.visualX(),
                                evidence.staffIndex(),
                                evidence.staffCount(),
                                evidence.printedText())));
    }

    private static ScoreExpressiveEvent.Evidence evidence(
            String id, int page, float x, int staff, int count, String text) {
        return new ScoreExpressiveEvent.Evidence(id, Math.max(0, page), x, staff, count, text);
    }

    private static boolean completeInteriorEndings(
            List<PrintedEndingBrackets.Mark> interior, int plays) {
        var group = new HashSet<Integer>();
        int previousEnd = -1;
        int count = 0;
        for (var ending : interior) {
            if (ending.start() < previousEnd || !group.isEmpty() && ending.start() != previousEnd)
                return false;
            for (int pass : ending.passes())
                if (pass < 1 || pass > plays || !group.add(pass)) return false;
            previousEnd = ending.end();
            count++;
            if (group.size() == plays) {
                if (count < 2) return false;
                group.clear();
                count = 0;
            }
        }
        return group.isEmpty();
    }

    /** Image order is not score order: a separately scanned continuation can be source page zero. */
    static boolean provesImplicitBeginning(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words, byte[] ink, int width, int height, int sourcePage) {
        if (sourcePage != 0 || score.measures().isEmpty()) return false;
        int number = score.firstMeasureNumber();
        return number == 1 || number == 0 && words != null && ink != null && ink.length == (long) width * height
                && (PrintedNumberedRowLoops.openingHeading(score, words, ink, width, height)
                    || titleAndCredit(score, ink, width, height));
    }

    // OCR can omit a one-word heading completely. Require a printed opening meter,
    // an isolated large centered title and a smaller right-aligned credit below it.
    private static boolean titleAndCredit(ScorePageInterpretation score, byte[] ink, int width, int height) {
        if (width < 320 || score.measures().isEmpty() || score.meterChanges().isEmpty()
                || score.meterChanges().get(0).measureIndex() != 0) return false;
        int limit = Math.min(Math.round(score.measures().get(0).top() * height), height / 3);
        if (limit < height * .09f || limit < width * .08f) return false;
        int title = 0, last = -1, top = 0, left = width, right = -1;
        int tolerance = Math.max(1, width / 900);
        for (int y = 0; y < limit; y++) {
            int start = width, end = -1, pixels = 0;
            for (int x = 0; x < width; x++) {
                if ((ink[y * width + x] & 255) >= 145) continue;
                start = Math.min(start, x);
                end = x;
                pixels++;
            }
            if (pixels > width / 400) {
                if (last < 0) top = y;
                last = y;
                left = Math.min(left, start);
                right = Math.max(right, end);
            } else if (last >= 0 && y - last > tolerance) {
                int size = last - top + 1;
                if (title == 0) {
                    if (size >= width * .022f && size < width * .075f && top > size / 2
                            && Math.abs(left + right - width) < width * .075f
                            && right - left >= width * .18f && right - left < width * .8f) title = size;
                    else if (size >= width * .009f) return false;
                } else if (size > title * .28f && size < title * .8f && left > width * .52f
                        && right > width * .83f && right - left > width * .13f
                        && limit - last > size) return true;
                last = -1;
                left = width;
                right = -1;
            }
        }
        return false;
    }

    static Result assemble(
            List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings,
            int pageIndex) {
        return assemble(repeats, endings, pageIndex, false);
    }

    /** An implicit opening requires caller proof that boundary zero is the score beginning. */
    static Result assemble(
            List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings,
            int pageIndex,
            boolean scoreBeginning) {
        return assemble(repeats, endings, pageIndex, scoreBeginning, Integer.MAX_VALUE);
    }

    static Result assemble(
            List<PrintedRepeatGlyphs.Mark> repeats, List<PrintedEndingBrackets.Mark> endings,
            int pageIndex, boolean scoreBeginning, int implicitOpeningLimit) {
        var directions = new ArrayList<ScorePlaybackDirection>();
        var unresolved = new ArrayList<String>();
        var ordered = new ArrayList<>(repeats);
        ordered.sort(
                Comparator.comparingInt(PrintedRepeatGlyphs.Mark::boundary)
                        .thenComparing(m -> !m.outgoing()));
        var seen = new HashSet<String>();
        var starts = new ArrayDeque<PrintedRepeatGlyphs.Mark>();
        var regions = new ArrayList<Region>();
        var closingEdges = new HashMap<String, List<Integer>>();
        for (var mark : ordered) {
            if (!seen.add(mark.boundary() + ":" + mark.outgoing())) continue;
            if (!mark.outgoing()) {
                starts.push(mark);
                continue;
            }
            var continuation = new ArrayList<Region>();
            for (var region : regions) {
                var edges = closingEdges.get(region.id());
                int prior = edges.get(edges.size() - 1);
                boolean initialEnding =
                        endings.stream()
                                .anyMatch(
                                        e ->
                                                e.start() >= region.start()
                                                        && e.start() < region.end()
                                                        && e.end() == region.end());
                boolean linkedEnding =
                        endings.stream()
                                .anyMatch(e -> e.start() == prior && e.end() == mark.boundary());
                if (initialEnding
                        && linkedEnding
                        && (starts.isEmpty() || starts.peek().boundary() < region.start()))
                    continuation.add(region);
            }
            if (continuation.size() == 1) {
                closingEdges.get(continuation.get(0).id()).add(mark.boundary());
                continue;
            }
            if (continuation.size() > 1) {
                unresolved.add("Ambiguous alternate backward edge at " + mark.boundary());
                continue;
            }
            if (starts.isEmpty()) {
                if (scoreBeginning && regions.isEmpty() && mark.boundary() > 0
                        && mark.boundary() < implicitOpeningLimit) {
                    var region =
                            new Region(
                                    0,
                                    mark.boundary(),
                                    "printed-repeat:"
                                            + pageIndex
                                            + ":implicit:0:"
                                            + mark.boundary());
                    regions.add(region);
                    closingEdges.put(region.id(), new ArrayList<>(List.of(mark.boundary())));
                } else {
                    unresolved.add(
                            "Repeat end at " + mark.boundary() + " has no proved local start");
                }
                continue;
            }
            var start = starts.pop();
            if (start.boundary() >= mark.boundary()) {
                unresolved.add("Empty repeat at " + mark.boundary());
                continue;
            }
            var region =
                    new Region(
                            start.boundary(),
                            mark.boundary(),
                            "printed-repeat:"
                                    + pageIndex
                                    + ":"
                                    + start.boundary()
                                    + ":"
                                    + mark.boundary());
            regions.add(region);
            closingEdges.put(region.id(), new ArrayList<>(List.of(mark.boundary())));
        }
        for (var start : starts)
            unresolved.add(
                    "Repeat start at " + start.boundary() + " continues outside local proof");
        var uniqueEndings = new ArrayList<PrintedEndingBrackets.Mark>();
        for (var ending : endings)
            if (uniqueEndings.stream()
                    .noneMatch(
                            e ->
                                    e.start() == ending.start()
                                            && e.end() == ending.end()
                                            && e.passes().equals(ending.passes())))
                uniqueEndings.add(ending);
        var used = new HashSet<PrintedEndingBrackets.Mark>();
        regions.sort(Comparator.comparingInt(r -> r.end() - r.start()));
        for (var region : regions) {
            var owned = new ArrayList<PrintedEndingBrackets.Mark>();
            for (var ending : uniqueEndings)
                if (!used.contains(ending)
                        && ending.start() >= region.start()
                        && ending.start() < region.end()
                        && ending.end() == region.end()) owned.add(ending);
            if (owned.size() > 1) {
                unresolved.add("Conflicting closing endings for " + region.id());
                continue;
            }
            int plays = 2;
            if (!owned.isEmpty()) {
                int next = region.end();
                boolean conflict = false;
                while (true) {
                    final int boundary = next;
                    var following =
                            uniqueEndings.stream()
                                    .filter(e -> !used.contains(e) && e.start() == boundary)
                                    .collect(java.util.stream.Collectors.toList());
                    if (following.isEmpty()) break;
                    if (following.size() != 1) {
                        conflict = true;
                        break;
                    }
                    var ending = following.get(0);
                    owned.add(ending);
                    next = ending.end();
                }
                var passes = new HashSet<Integer>();
                for (var ending : owned)
                    for (int pass : ending.passes()) if (!passes.add(pass)) conflict = true;
                plays = passes.stream().mapToInt(Integer::intValue).max().orElse(0);
                for (int pass = 1; pass <= plays; pass++)
                    if (!passes.contains(pass)) conflict = true;
                var finalPasses = owned.get(owned.size() - 1).passes();
                if (plays < 2 || owned.size() < 2 || !finalPasses.contains(plays)
                        || Collections.min(finalPasses) != plays - finalPasses.size() + 1)
                    conflict = true;
                var edges = closingEdges.get(region.id());
                if (edges.size() != owned.size() - 1) conflict = true;
                for (int i = 0; i < owned.size(); i++) {
                    var ending = owned.get(i);
                    if (i == owned.size() - 1) {
                        if (edges.contains(ending.end()))
                            conflict = true;
                    } else if (!edges.contains(ending.end()) || ending.passes().contains(plays))
                        conflict = true;
                }
                if (conflict) {
                    unresolved.add("Incomplete or conflicting ending coverage for " + region.id());
                    continue;
                }
                // Adjacent interior alternatives must rejoin before the closing ending.
                int terminalStart = owned.get(0).start();
                var interior = uniqueEndings.stream()
                        .filter(e -> !used.contains(e) && e.start() > region.start()
                                && e.end() <= terminalStart)
                        .sorted(Comparator.comparingInt(PrintedEndingBrackets.Mark::start))
                        .toList();
                if (!completeInteriorEndings(interior, plays)) {
                    unresolved.add("Incomplete interior ending coverage for " + region.id());
                    continue;
                }
                owned.addAll(interior);
            } else if (uniqueEndings.stream()
                    .anyMatch(
                            e ->
                                    !used.contains(e)
                                            && e.start() >= region.start()
                                            && e.start() <= region.end())) {
                unresolved.add("Ending span has no proved closing edge for " + region.id());
                continue;
            }
            directions.add(
                    direction(
                            region.start(),
                            ScorePlaybackDirection.Kind.REPEAT_START,
                            region.id() + ":start",
                            region.id(),
                            plays,
                            List.of(),
                            Optional.empty(),
                            ""));
            for (int edge : closingEdges.get(region.id()))
                directions.add(
                        direction(
                                edge,
                                ScorePlaybackDirection.Kind.REPEAT_END,
                                region.id() + ":end" + (edge == region.end() ? "" : ":" + edge),
                                region.id(),
                                plays,
                                List.of(),
                                Optional.empty(),
                                ""));
            for (var ending : owned) {
                directions.add(
                        direction(
                                ending.start(),
                                ScorePlaybackDirection.Kind.ENDING,
                                region.id() + ":ending:" + ending.start(),
                                region.id(),
                                plays,
                                ending.passes(),
                                Optional.of(new ScoreAnchor(ending.end(), 0)),
                                ending.text()));
                used.add(ending);
            }
        }
        for (var ending : uniqueEndings)
            if (!used.contains(ending))
                unresolved.add(
                        "Unresolved printed ending at " + ending.start() + ": " + ending.text());
        for (int i = 0; i < directions.size(); i++) {
            var direction = directions.get(i);
            var details = direction.details();
            ScoreExpressiveEvent.Evidence proof;
            if (direction.kind() == ScorePlaybackDirection.Kind.ENDING) {
                var mark =
                        uniqueEndings.stream()
                                .filter(
                                        e ->
                                                e.start() == direction.measureBoundary()
                                                        && e.passes().equals(details.passes()))
                                .findFirst()
                                .orElseThrow();
                proof =
                        evidence(
                                details.eventId(),
                                pageIndex,
                                mark.x(),
                                mark.staffIndex(),
                                mark.staffCount(),
                                mark.text());
            } else {
                boolean outgoing = direction.kind() == ScorePlaybackDirection.Kind.REPEAT_END;
                boolean implicitStart = !outgoing && details.repeatGroupId().contains(":implicit:");
                var mark =
                        ordered.stream()
                                .filter(
                                        m ->
                                                implicitStart
                                                        ? m.outgoing()
                                                                && details.repeatGroupId()
                                                                        .endsWith(
                                                                                ":" + m.boundary())
                                                        : m.boundary()
                                                                        == direction
                                                                                .measureBoundary()
                                                                && m.outgoing() == outgoing)
                                .findFirst()
                                .orElseThrow();
                proof =
                        evidence(
                                (implicitStart ? "implicit-score-beginning:" : "")
                                        + details.eventId(),
                                pageIndex,
                                mark.x(),
                                mark.staffIndex(),
                                mark.staffCount(),
                                "");
            }
            directions.set(
                    i,
                    new ScorePlaybackDirection(
                            direction.measureBoundary(),
                            direction.kind(),
                            new ScorePlaybackDirection.Details(
                                    details.quarterBeatOffset(),
                                    details.eventId(),
                                    details.targetId(),
                                    details.codaTargetId(),
                                    details.repeatGroupId(),
                                    details.totalPlays(),
                                    details.passes(),
                                    details.end(),
                                    details.afterJumpRepeats(),
                                    details.printedText(),
                                    List.of(proof))));
        }
        directions.sort(
                Comparator.comparingInt(ScorePlaybackDirection::measureBoundary)
                        .thenComparingInt(d -> d.kind().wireId()));
        return new Result(List.copyOf(directions), List.copyOf(unresolved));
    }

    private static ScorePlaybackDirection direction(
            int boundary,
            ScorePlaybackDirection.Kind kind,
            String id,
            String group,
            int plays,
            List<Integer> passes,
            Optional<ScoreAnchor> end,
            String text) {
        return new ScorePlaybackDirection(
                boundary,
                kind,
                new ScorePlaybackDirection.Details(
                        0,
                        id,
                        "",
                        "",
                        group,
                        plays,
                        passes,
                        end,
                        ScorePlaybackDirection.AfterJumpRepeats.DEFAULT,
                        text,
                        List.of()));
    }

    // Fit the five printed rules across the line. Nominal box centers are
    // only a search guide. Reject unsupported bends instead of extrapolating.
    private record Bend(double[] a, double origin, double scale) {
        double y(double x) {
            double u = (x - origin) / scale;
            return a[0] + u * (a[1] + u * (a[2] + u * a[3]));
        }

        double slope(double x) {
            double u = (x - origin) / scale;
            return (a[1] + u * (2 * a[2] + 3 * u * a[3])) / scale;
        }
    }

    private static float midX(MeasureRegion bar, int width) {
        return width * (bar.left() + bar.right()) * .5f;
    }

    private static Bend bend(byte[] ink, int w, int h, List<MeasureRegion> bars, int begin, int end, float g) {
        int left = Math.round(midX(bars.get(begin), w) - 2 * g);
        int right = Math.round(midX(bars.get(end - 1), w) + 3 * g);
        int step = Math.round(2 * g), span = Math.round(1.2f * g);
        int n = (right - left) / step;
        if (n < 12 || n > 128 || left < span || right >= w - span) return null;
        int[] ys = new int[n];
        int b = begin;
        float low = h, high = 0;
        for (int i = begin; i < end; i++) {
            float mid = (bars.get(i).top() + bars.get(i).bottom()) * h * .5f;
            low = Math.min(low, mid);
            high = Math.max(high, mid);
        }
        if (high - low < g * 1.5f || low < 7 * g || high > h - 7 * g) return null;
        for (int i = 0; i < n; i++) {
            int x = left + i * step + step / 2;
            while (b + 1 < end && x >= midX(bars.get(b + 1), w)) b++;
            float y = (bars.get(b).top() + bars.get(b).bottom()) * h * .5f;
            if (b + 1 < end) {
                float xa = midX(bars.get(b), w), xb = midX(bars.get(b + 1), w);
                if (!(xb > xa)) return null;
                float next = (bars.get(b + 1).top() + bars.get(b + 1).bottom()) * h * .5f;
                y += Math.max(0, (x - xa) / (xb - xa)) * (next - y);
            }
            if (!(y >= 6 * g && y <= h - 6 * g)) return null;
            ys[i] = CaptionedRepeatEdge.rowCenter(ink, w, y, g, x - span, x + span);
        }
        double origin = left + n * step * .5, scale = n * step * .5;
        // Center and scale x before solving the cubic normal equations.
        // Two refits reject samples on adjacent rules or crossing notes.
        Bend fit = null;
        for (int pass = 0; pass < 3; pass++) {
            double[][] m = new double[4][5];
            int inliers = 0, first = n, last = 0;
            for (int i = 0; i < n; i++) {
                int x = left + i * step + step / 2;
                if (ys[i] < 0 || fit != null && Math.abs(ys[i] - fit.y(x)) > g * (pass == 1 ? .7 : .35)) continue;
                inliers++;
                first = Math.min(first, i);
                last = i;
                double u = (x - origin) / scale;
                for (int j = 0; j < 4; j++) {
                    double v = Math.pow(u, j);
                    m[j][4] += v * ys[i];
                    for (int k = 0; k < 4; k++, v *= u) m[j][k] += v;
                }
            }
            if (inliers < n * .55 || first > n * .25 || last < n * .75) return null;
            for (int j = 0; j < 4; j++) {
                double pivot = m[j][j];
                if (!(pivot > 1e-6)) return null;
                for (int k = j; k <= 4; k++) m[j][k] /= pivot;
                for (int i = 0; i < 4; i++) if (i != j) {
                    double c = m[i][j];
                    for (int k = j; k <= 4; k++) m[i][k] -= c * m[j][k];
                }
            }
            fit = new Bend(new double[]{m[0][4], m[1][4], m[2][4], m[3][4]}, origin, scale);
        }
        for (int i = begin; i < end; i++) {
            var bar = bars.get(i);
            double x = w * (bar.left() + bar.right()) * .5;
            double y = h * (bar.top() + bar.bottom()) * .5;
            if (Math.abs(fit.y(x) - y) > 4 * g || Math.abs(fit.slope(x)) > .35) return null;
        }
        return fit;
    }

    private record Strip(int from, List<MeasureRegion> bars, PlayingTechniqueDetector.Staff staff,
            byte[] prepared, byte[] source, int width, int height) {
        PrintedRepeatGlyphs.Mark edge(int i, boolean out) {
            float x = width * (out ? bars.get(i - 1).right() : bars.get(i).left());
            float center = (staff.top() + staff.bottom()) * .5f;
            var a = CaptionedRepeatEdge.onStrip(prepared, width, height, x, center, staff.gap(), out);
            if (a == null) return null;
            var b = CaptionedRepeatEdge.onStrip(source, width, height, x, center, staff.gap(), out);
            var hit = matchedEdge(bars, i, staff, a, b, width, height, out);
            return hit == null ? null : new PrintedRepeatGlyphs.Mark(from + i, out, hit.x(), 0, 1);
        }
    }

    private static byte interpolate(byte[] ink, int at, int width, float t, int paper) {
        float value = (1 - t) * (ink[at] & 255) + t * (ink[at + width] & 255);
        return (byte) Math.min(255, Math.round(value * 255 / paper));
    }

    // Above tilted staves, nearest-pixel translation can split thin strokes
    // across rows. Retry only where the paper approaches the ink threshold.
    private static int bracketPaper(Strip strip, float gap) {
        int left = Math.round(strip.bars().get(0).left() * strip.width());
        int right = Math.round(strip.bars().get(strip.bars().size() - 1).right() * strip.width());
        if (left < 0 || right > strip.width() || right <= left) return 0;
        int[] tones = new int[256];
        int samples = 0;
        for (int y = Math.round(2 * gap); y < 5 * gap; y += 2) {
            for (int x = left; x < right; x += 2) {
                tones[strip.source()[y * strip.width() + x] & 255]++;
                samples++;
            }
        }
        if (samples < 32) return 0;
        int sum = 0, dark = -1;
        for (int i = 0; i < 200; i++) {
            sum += tones[i];
            if (dark < 0 && sum >= Math.max(1, samples / 50)) dark = i;
            if (sum >= 3 * samples / 4) return i - dark >= 50 ? i : 0;
        }
        return 0;
    }

    private static Strip project(List<MeasureRegion> bars, int from, int to, Bend fit, float gap, byte[] p, byte[] s,
            int w, int h, boolean tangent) {
        return project(bars, from, to, fit, gap, p, s, w, h, tangent, 0);
    }

    private static Strip project(List<MeasureRegion> bars, int from, int to, Bend fit, float gap, byte[] p, byte[] s,
            int w, int h, boolean tangent, int paper) {
        int c = Math.round(8 * gap), rows = 2 * c;
        if (rows > h || (long) rows * w > 4_000_000) return null;
        byte[] prepared = new byte[rows * w], source = new byte[rows * w];
        int lo = Math.max(0, Math.round(bars.get(from).left() * w - 9 * gap));
        int hi = Math.min(w, Math.round(bars.get(to - 1).right() * w + 5 * gap));
        int above = Math.round(7 * gap), below = Math.round(3 * gap);
        for (int x = lo; x < hi; x++) {
            double slope = tangent ? fit.slope(x) : 0;
            double middle = fit.y(x);
            int center = (int) Math.round(middle);
            int floor = paper > 0 ? (int) Math.floor(middle) : center;
            float fraction = (float) (middle - floor);
            for (int dy = -above; dy <= below; dy++) {
                int xx = tangent ? x - (int) Math.round(dy * slope) : x;
                int y = (tangent ? (int) Math.round(fit.y(xx)) : center) + dy;
                if (xx < 0 || xx >= w || y < 0 || y >= h) continue;
                int pixel = y * w + xx, target = (c + dy) * w + x;
                if (paper > 0) {
                    int abovePixel = (floor + dy) * w + x;
                    if (abovePixel < 0 || abovePixel + w >= p.length) continue;
                    prepared[target] = interpolate(p, abovePixel, w, fraction, 255);
                    source[target] = interpolate(s, abovePixel, w, fraction, paper);
                    continue;
                }
                prepared[target] = p[pixel];
                source[target] = s[pixel];
            }
        }
        var local = new ArrayList<MeasureRegion>();
        for (int i = from; i < to; i++) {
            var q = bars.get(i);
            local.add(new MeasureRegion(q.left(), q.right(), (c - gap * 3) / rows, (c + gap * 3) / rows));
        }
        return new Strip(from, local, new PlayingTechniqueDetector.Staff(c - 2 * gap, c + 2 * gap, gap, 0, 1),
                prepared, source, w, rows);
    }

    private static PrintedEndingBrackets.Mark shifted(PrintedEndingBrackets.Mark m, int offset) {
        return new PrintedEndingBrackets.Mark(m.start() + offset, m.end() + offset, m.passes(), m.text(),
                m.x(), m.staffIndex(), m.staffCount(), m.openRight(), m.precedingRoof());
    }

    private static void projectedTurn(List<MeasureRegion> bars, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] prepared, byte[] source, int width, int height, int boundary, Strip strip,
            PlayingTechniqueDetector.Staff high, List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, List<PrintedRepeatGlyphs.Mark> pending) {
        if (boundary >= bars.size() || endings.stream().anyMatch(e -> e.start() < boundary && e.end() >= boundary))
            return;
        var last = bars.get(boundary - 1);
        var next = bars.get(boundary);
        if (!(next.left() < last.left() && next.top() > last.top()) || uniqueSolo(staffs, last, height) != high) return;
        var low = uniqueSolo(staffs, next, height);
        float gap = high.gap();
        if (low == null || low.top() <= high.bottom() || Math.abs(low.gap() - gap) > gap * .15f) return;
        float anchor = last.right() * width;
        float center = (strip.staff().top() + strip.staff().bottom()) * .5f;
        // A perspective crop can end at the last note instead of the double
        // rule. Still require both exposures to resolve the original bar.
        for (float x : new float[]{anchor, anchor + gap * 1.6f}) {
            var a = CaptionedRepeatEdge.closingAtRoof(strip.prepared(), width, strip.height(), x, center, gap);
            if (a == null) continue;
            var b = CaptionedRepeatEdge.closingAtRoof(strip.source(), width, strip.height(), x, center, gap);
            var edge = matchedEdge(bars, boundary, high, a, b, width, height, true);
            if (edge == null) continue;
            int corner = Math.round(edge.x() * width + .7f * gap);
            var pair = ClosedVoltaFirstEnding.projectedBreak(bars, boundary, strip.staff(), low, prepared, source,
                    width, height, strip.prepared(), strip.source(), strip.height(), corner);
            if (pair == null || endings.stream().anyMatch(e -> e.start() < pair.second().end()
                    && e.end() > pair.first().start())) return;
            var projected = new ArrayList<PrintedRepeatGlyphs.Mark>();
            for (int i = 0; i < strip.bars().size() - 1; i++) {
                var opening = strip.edge(i, false);
                if (opening != null) projected.add(opening);
            }
            var start = uniqueOpening(bars, staffs, boundary, prepared, source, width, height, projected);
            if (start != null) admitPair(repeats, endings, pending, start, edge, pair);
            return;
        }
    }

    static void recoverCurvedEndings(List<MeasureRegion> bars, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] prepared, byte[] source, int width, int height, List<PrintedRepeatGlyphs.Mark> repeats,
            List<PrintedEndingBrackets.Mark> endings, List<PrintedRepeatGlyphs.Mark> pending) {
        if (prepared == null || source == null || prepared == source || staffs == null || bars == null
                || width <= 0 || height <= 0 || prepared.length != (long) width * height
                || source.length != prepared.length) return;
        // Only standalone lines with stable ownership are eligible.
        for (var row : staffs) if (row.count() != 1 || row.index() != 0) return;
        Strip current = null;
        int prior = 0;
        for (int a = 0, b; a < bars.size(); a = b) {
            var previous = current;
            int start = prior;
            prior = a;
            current = null;
            b = a + 1;
            while (b < bars.size() && bars.get(b).left() >= bars.get(b - 1).right()) b++;
            if (b - a < 4 || b - a > 128) continue;
            var staff = uniqueSolo(staffs, bars.get((a + b) / 2), height);
            if (staff == null) continue;
            float g = staff.gap();
            // A displaced end box can reach the next system. Never merge
            // nearby simultaneous lanes into a single projected staff.
            boolean mixed = false;
            for (int j = a; j < b; j++) {
                var owner = uniqueSolo(staffs, bars.get(j), height);
                if (owner != null && owner != staff && Math.abs(owner.top() - staff.top()) < 8 * g) mixed = true;
            }
            if (mixed) continue;
            var fit = bend(source, width, height, bars, a, b, g);
            if (fit == null) continue;
            if (Math.abs(fit.y(fit.origin()) - (staff.top() + staff.bottom()) * .5) > 2 * g) continue;
            current = project(bars, a, b, fit, g, prepared, source, width, height, false);
            if (current == null) continue;
            projectedTurn(bars, staffs, prepared, source, width, height, b, current, staff, repeats, endings, pending);
            for (int i = b - 2; i < b; i++) {
                var close = current.edge(i - a, true);
                if (close == null) continue;
                var pair = ClosedVoltaFirstEnding.onStrip(current.bars(), i - a, b - a, current.staff(),
                        current.prepared(), current.source(), width, current.height());
                if (pair == null) {
                    // Vertical translation preserves stems. Also test the
                    // local normal when perspective tilts the common hook.
                    var tilted = project(bars, a, b, fit, g, prepared, source, width, height, true);
                    if (tilted == null) continue;
                    var confirmed = tilted.edge(i - a, true);
                    if (confirmed == null || Math.abs(confirmed.x() - close.x()) * width > .35f * g) continue;
                    pair = ClosedVoltaFirstEnding.onStrip(tilted.bars(), i - a, b - a, tilted.staff(),
                            tilted.prepared(), tilted.source(), width, tilted.height());
                }
                if (pair == null) {
                    int paper = bracketPaper(current, g);
                    if (paper == 0) continue;
                    var local = project(bars, a, b, fit, g, prepared, source, width, height, false, paper);
                    if (local == null) continue;
                    pair = ClosedVoltaFirstEnding.onStrip(local.bars(), i - a, b - a, local.staff(),
                            local.prepared(), local.source(), width, local.height());
                }
                if (pair == null) continue;
                var first = shifted(pair.first(), a);
                var second = shifted(pair.second(), a);
                if (endings.stream().anyMatch(e -> e.start() < second.end() && e.end() > first.start())) continue;
                PrintedRepeatGlyphs.Mark open = null;
                boolean ambiguous = false;
                for (int j = start; j < i - 1; j++) {
                    PrintedRepeatGlyphs.Mark mark;
                    if (j >= a) mark = current.edge(j - a, false);
                    else if (previous != null) mark = previous.edge(j - previous.from(), false);
                    else {
                        var row = uniqueSolo(staffs, bars.get(j), height);
                        if (row == null) continue;
                        mark = turnedEdge(bars, j, row, prepared, source, width, height, false);
                    }
                    if (mark == null) continue;
                    if (open != null) { ambiguous = true; break; }
                    open = mark;
                }
                if (!ambiguous && open != null && open.boundary() < first.start())
                    admitPair(repeats, endings, pending, open, close, new ClosedVoltaFirstEnding.EndingPair(first, second));
            }
        }
    }
}
