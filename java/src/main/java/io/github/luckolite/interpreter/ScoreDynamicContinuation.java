// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Assemble proven lexical dynamics without treating a physical page edge as their arrival. */
public final class ScoreDynamicContinuation {
    private static final String WORD_SOURCE = "dynamic-word-ocr";
    private static final String WORD_ID = "lexical-dynamic:";
    private static final String NIENTE = "printed-hairpin-niente";

    private ScoreDynamicContinuation() {}

    private static String identity(ScoreDynamicChange change) {
        return WORD_ID
                + change.measureIndex()
                + ":"
                + Float.floatToIntBits(change.positionInMeasure())
                + ":"
                + change.staffIndex()
                + ":"
                + change.staffCount()
                + ":"
                + change.direction();
    }

    static ScoreExpressiveEvent evidence(ScoreDynamicChange change, String text, float visualX) {
        return evidence(change, text, visualX, -1);
    }

    static ScoreExpressiveEvent evidence(ScoreDynamicChange change, String text, float visualX, int pairUpper) {
        var word = new ScoreExpressiveEvent.Evidence(
                WORD_SOURCE, 0, visualX, change.staffIndex(), change.staffCount(), text);
        // Both playback lanes retain their own word. Only a detected brace pair
        // carries the common physical source, independent of their written clocks.
        var evidence = pairUpper < 0 ? List.of(word) : List.of(word,
                new ScoreExpressiveEvent.Evidence("dynamic-word-pair", 0, visualX, pairUpper, change.staffCount(), text));
        // OCR geometry cannot supply a quarter-beat anchor without the assembled meter/rhythm.
        // Preserve the printed word and its row identity; assembly resolves the dynamic range.
        return new ScoreExpressiveEvent(
                identity(change),
                change.direction() > 0
                        ? ScoreExpressiveEvent.Kind.CRESCENDO
                        : ScoreExpressiveEvent.Kind.DIMINUENDO,
                Optional.empty(),
                Optional.empty(),
                ScoreExpressiveEvent.Scope.UNRESOLVED,
                change.staffIndex(),
                change.staffCount(),
                Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED,
                text,
                evidence);
    }

    private record PairedWord(int measure, float position, int direction, ScoreExpressiveEvent.Evidence source) {}

    /** Only omit a projected lower caption when its actual upper owner is also printable. */
    static Set<Integer> repeatedCaptions(List<ScoreDynamicChange> changes, List<ScoreExpressiveEvent> events,
            Set<Integer> captions) {
        if (captions.size() < 2) return Set.of();
        var upper = new HashSet<PairedWord>();
        var lower = new HashMap<Integer, PairedWord>();
        for (var i : captions) {
            var c = changes.get(i);
            if (c.staffCount() <= 2 || c.sharedStaffs()) continue;
            for (var event : events) {
                if (event.evidence().size() != 2 || !lexicalBinding(c, event)) continue;
                var word = event.evidence().get(0);
                var pair = event.evidence().get(1);
                if (!pair.sourceId().equals("dynamic-word-pair") || pair.staffCount() != c.staffCount()
                        || pair.pageIndex() != word.pageIndex() || pair.visualX() != word.visualX()
                        || !pair.printedText().equals(word.printedText())
                        || !pair.printedText().equals(event.qualifierText())) continue;
                var key = new PairedWord(c.measureIndex(), c.positionInMeasure(), c.direction(), pair);
                if (pair.staffIndex() == c.staffIndex()) upper.add(key);
                else if (pair.staffIndex() + 1 == c.staffIndex()) lower.put(i, key);
            }
        }
        lower.values().retainAll(upper);
        return lower.keySet();
    }

    private static boolean lexicalBinding(ScoreDynamicChange change, ScoreExpressiveEvent event) {
        return event.eventId().replaceFirst("^page:[0-9]+/", "").equals(identity(change))
                && event.kind() == (change.direction() > 0
                        ? ScoreExpressiveEvent.Kind.CRESCENDO : ScoreExpressiveEvent.Kind.DIMINUENDO)
                && event.staffIndex() == change.staffIndex()
                && event.staffCount() == change.staffCount()
                && event.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED
                && event.start().isEmpty()
                && event.end().isEmpty()
                && event.targetEventId().isEmpty()
                && ScoreDynamicsDetector.textDirection(event.qualifierText()) == change.direction()
                && event.evidence().stream().anyMatch(e -> e.sourceId().equals(WORD_SOURCE)
                        && e.staffIndex() == change.staffIndex()
                        && e.staffCount() == change.staffCount()
                        && ScoreDynamicsDetector.textDirection(e.printedText()) == change.direction());
    }

    static Optional<String> lexicalCaption(ScoreDynamicChange change, List<ScoreExpressiveEvent> events) {
        if (change.direction() == 0) return Optional.empty();
        return events.stream().filter(event -> lexicalBinding(change, event))
                .map(event -> event.qualifierText().strip()).findFirst();
    }

    private static boolean lexical(ScoreDynamicChange change, List<ScoreExpressiveEvent> events) {
        return events.stream().anyMatch(event -> lexicalBinding(change, event));
    }

    static void addNiente(List<ScoreExpressiveEvent> events, ScoreDynamicChange change, float visualX) {
        events.add(new ScoreExpressiveEvent(NIENTE + ":" + identity(change), wedgeKind(change),
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                change.staffIndex(), change.staffCount(), Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, "",
                List.of(new ScoreExpressiveEvent.Evidence(
                        NIENTE, 0, visualX, change.staffIndex(), change.staffCount(), ""))));
    }

    static boolean niente(ScoreDynamicChange change, List<ScoreExpressiveEvent> events) {
        return change.direction() != 0 && events.stream().anyMatch(e -> nienteBinding(change, e));
    }

    private static boolean nienteBinding(ScoreDynamicChange change, ScoreExpressiveEvent e) {
        return e.eventId().replaceFirst("^page:[0-9]+/", "").equals(NIENTE + ":" + identity(change))
                && e.kind() == wedgeKind(change) && e.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED
                && e.staffIndex() == change.staffIndex() && e.staffCount() == change.staffCount()
                && e.evidence().stream().anyMatch(v -> NIENTE.equals(v.sourceId())
                        && v.staffIndex() == change.staffIndex() && v.staffCount() == change.staffCount());
    }

    private static ScoreExpressiveEvent.Kind wedgeKind(ScoreDynamicChange change) {
        return change.direction() > 0 ? ScoreExpressiveEvent.Kind.CRESCENDO
                : ScoreExpressiveEvent.Kind.DIMINUENDO;
    }

    static String remapLexicalId(ScoreExpressiveEvent event, List<ScoreDynamicChange> before,
            List<ScoreDynamicChange> after) {
        if (event.eventId().startsWith(NIENTE + ":")) {
            for (int i = 0; i < before.size(); i++)
                if (nienteBinding(before.get(i), event)) return NIENTE + ":" + identity(after.get(i));
            return event.eventId();
        }
        if (!event.eventId().startsWith(WORD_ID)) return event.eventId();
        for (int i = 0; i < before.size(); i++)
            if (lexicalBinding(before.get(i), event)) return identity(after.get(i));
        return event.eventId();
    }

    private static final String ABSOLUTE_LEVEL_SOURCE = "printed-absolute-dynamic";

    private static final String SHARED_LEVEL_SOURCE = "printed-shared-absolute-dynamic";

    private static boolean floatingLevel(ScoreExpressiveEvent event) {
        String id = event.eventId();
        if (!id.startsWith(ABSOLUTE_LEVEL_SOURCE + ":")
                && !id.startsWith(SHARED_LEVEL_SOURCE + ":")) return false;
        return event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && event.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED
                && event.start().isEmpty() && event.end().isEmpty()
                && event.targetEventId().filter(id::equals).isPresent()
                && event.evidence().stream().anyMatch(e -> id.startsWith(e.sourceId() + ":")
                        && e.staffIndex() == event.staffIndex() && e.staffCount() == event.staffCount()
                        && e.printedText().equals(event.qualifierText()));
    }

    static ScoreExpressiveEvent floatingLevelEvidence(PlayingTechniqueDetector.Word word,
            PlayingTechniqueDetector.Staff staff, int measure, float position) {
        return floatingLevelEvidence(word, staff, measure, position, false);
    }

    static ScoreExpressiveEvent floatingLevelEvidence(PlayingTechniqueDetector.Word word,
            PlayingTechniqueDetector.Staff staff, int measure, float position, boolean shared) {
        String source = shared ? SHARED_LEVEL_SOURCE : ABSOLUTE_LEVEL_SOURCE;
        String text = word.text().strip().toLowerCase(Locale.ROOT);
        String id = source + ":" + measure + ":" + Float.floatToIntBits(position)
                + ":" + staff.index() + ":" + staff.count();
        return new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                staff.index(), staff.count(), Optional.of(id), ScoreExpressiveEvent.Strength.UNSPECIFIED,
                text, List.of(new ScoreExpressiveEvent.Evidence(source, 0,
                        (word.left() + word.right()) * .5f, staff.index(), staff.count(), text)));
    }

    private static final String COMPOUND_SOURCE = "printed-fortepiano";

    private static String compoundIdentity(ScoreDynamicChange change) {
        return COMPOUND_SOURCE + ":" + change.measureIndex() + ":"
                + Float.floatToIntBits(change.positionInMeasure()) + ":"
                + change.staffIndex() + ":" + change.staffCount();
    }

    static ScoreExpressiveEvent compoundEvidence(ScoreDynamicChange change, float visualX) {
        String target = compoundIdentity(change);
        return new ScoreExpressiveEvent(
                target, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                change.staffIndex(), change.staffCount(), Optional.of(target),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, "fp",
                List.of(new ScoreExpressiveEvent.Evidence(
                        COMPOUND_SOURCE, 0, visualX, change.staffIndex(), change.staffCount(), "fp")));
    }

    static boolean ownsCompound(ScoreExpressiveEvent event) {
        return event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && event.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED
                && event.start().isEmpty() && event.end().isEmpty()
                && event.qualifierText().equals("fp")
                && event.targetEventId().filter(id -> id.startsWith(COMPOUND_SOURCE + ":")).isPresent()
                && event.evidence().stream().anyMatch(e -> e.sourceId().equals(COMPOUND_SOURCE)
                        && e.printedText().equals("fp") && e.staffIndex() == event.staffIndex()
                        && e.staffCount() == event.staffCount());
    }

    static Optional<String> remapCompound(
            ScoreExpressiveEvent event, java.util.function.IntUnaryOperator measures) {
        if (!ownsCompound(event)) return event.targetEventId();
        return remapLevelTarget(event, measures);
    }

    static Optional<String> remapFloatingLevel(
            ScoreExpressiveEvent event, java.util.function.IntUnaryOperator measures) {
        return floatingLevel(event) ? remapLevelTarget(event, measures) : Optional.empty();
    }

    private static Optional<String> remapLevelTarget(
            ScoreExpressiveEvent event, java.util.function.IntUnaryOperator measures) {
        String target = event.targetEventId().orElseThrow();
        String[] fields = target.split(":", -1);
        if (fields.length != 5) return event.targetEventId();
        try {
            fields[1] = Integer.toString(measures.applyAsInt(Integer.parseInt(fields[1])));
            return Optional.of(String.join(":", fields));
        } catch (NumberFormatException invalid) {
            return event.targetEventId();
        }
    }

    static boolean compoundPair(
            ScoreDynamicChange attack, ScoreDynamicChange sustain, Set<String> bindings) {
        return attack.direction() == 0 && attack.decibels() == 3
                && sustain.direction() == 0 && sustain.decibels() == -8
                && attack.measureIndex() == sustain.measureIndex()
                && attack.positionInMeasure() == sustain.positionInMeasure()
                && attack.endMeasureIndex() == attack.measureIndex()
                && sustain.endMeasureIndex() == attack.measureIndex()
                && attack.endPosition() == attack.positionInMeasure()
                && sustain.endPosition() == attack.positionInMeasure()
                && attack.staffIndex() == sustain.staffIndex() && attack.staffCount() == sustain.staffCount()
                && attack.sharedStaffs() == sustain.sharedStaffs()
                && attack.sharedTiming() == sustain.sharedTiming()
                && attack.fixedTarget() == sustain.fixedTarget()
                && bindings.contains(compoundIdentity(attack));
    }

    private static final String HAIRPIN_EDGE = "printed-hairpin-edge";

    static void addHairpinEdge(
            List<ScoreExpressiveEvent> events, ScoreDynamicChange change, boolean incoming,
            double opening, float visualX) {
        if (!Double.isFinite(opening) || opening < .4 || opening > 2) return;
        String source = HAIRPIN_EDGE + (incoming ? ":in" : ":out");
        events.add(new ScoreExpressiveEvent(
                source + ":" + identity(change),
                change.direction() > 0 ? ScoreExpressiveEvent.Kind.CRESCENDO
                        : ScoreExpressiveEvent.Kind.DIMINUENDO,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                change.staffIndex(), change.staffCount(), Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, Double.toString(opening),
                List.of(new ScoreExpressiveEvent.Evidence(
                        source, 0, visualX, change.staffIndex(), change.staffCount(), ""))));
    }

    private static double opening(
            ScorePageInterpretation page, ScoreDynamicChange change, boolean incoming) {
        String source = HAIRPIN_EDGE + (incoming ? ":in" : ":out");
        String id = source + ":" + identity(change);
        for (var e : page.expressiveEvents()) {
            if (!id.equals(e.eventId()) || e.scope() != ScoreExpressiveEvent.Scope.UNRESOLVED
                    || e.staffIndex() != change.staffIndex() || e.staffCount() != change.staffCount()
                    || e.evidence().stream().noneMatch(v -> source.equals(v.sourceId()))) continue;
            try {
                double aperture = Double.parseDouble(e.qualifierText());
                if (aperture >= .4 && aperture <= 2) return aperture;
            } catch (NumberFormatException ignored) {
                // A missing or malformed aperture cannot prove a link.
            }
        }
        return Double.NaN;
    }

    private static ScoreDynamicChange incoming(
            ScorePageInterpretation previous, ScorePageInterpretation page, ScoreDynamicChange from,
            ScoreDynamicChange owner) {
        if (page.measures().isEmpty() || !topology(page, owner)
                || !ScorePageTimeline.writtenSuccessor(previous, page, false))
            return null;
        double aperture = opening(previous, from, false);
        if (!Double.isFinite(aperture)) return null;
        ScoreDynamicChange match = null;
        for (var candidate : page.dynamicChanges()) {
            if (candidate.measureIndex() != 0 || candidate.positionInMeasure() > .05f
                    || candidate.direction() != from.direction() || !samePart(candidate, owner)
                    || candidate.fixedTarget()) continue;
            double start = opening(page, candidate, true);
            if (!Double.isFinite(start) || Math.abs(start - aperture) > .4) continue;
            if (match != null) return null;
            match = candidate;
        }
        if (match == null) return null;
        for (var level : page.dynamicChanges())
            if (level.direction() == 0 && level.staffCount() == match.staffCount()
                    && level.staffIndex() == match.staffIndex() && !after(level, match))
                return null;
        return match;
    }

    /** Sequential page assembly; printed movement restarts remain separate continuation scopes. */
    public static List<ScoreDynamicChange> join(List<ScorePageInterpretation> pages) {
        return join(pages, ScorePageTimeline.physicalAdjacency(pages, null));
    }

    static List<ScoreDynamicChange> join(
            List<ScorePageInterpretation> pages, java.util.function.IntPredicate adjacent) {
        return join(pages, adjacent, Set.of());
    }

    static List<ScoreDynamicChange> join(List<ScorePageInterpretation> pages,
            java.util.function.IntPredicate adjacent, Set<Integer> compactBars) {
        int[] offsets = new int[pages.size()];
        for (int p = 1; p < pages.size(); p++)
            offsets[p] = offsets[p - 1] + pages.get(p - 1).measures().size();
        return join(pages, offsets, adjacent, compactBars);
    }

    /** Offsets belong to the caller's selected arrangement and may retain an excerpt's origin. */
    public static List<ScoreDynamicChange> join(
            List<ScorePageInterpretation> pages, int[] offsets) {
        return join(pages, offsets, ScorePageTimeline.physicalAdjacency(pages, null), Set.of());
    }

    /** Playback does not inherit a settled dynamic from a disconnected source.
     * Written conversion continues to use join(), without synthetic levels. */
    public static List<ScoreDynamicChange> forPlayback(List<ScorePageInterpretation> pages, int[] offsets,
            java.util.function.IntPredicate adjacent) {
        return forPlayback(pages, offsets, adjacent, Set.of());
    }

    static List<ScoreDynamicChange> forPlayback(List<ScorePageInterpretation> pages, int[] offsets,
            java.util.function.IntPredicate adjacent, Set<Integer> compactBars) {
        java.util.function.IntPredicate connected = i -> !pages.get(i).measures().isEmpty()
                && !pages.get(i - 1).measures().isEmpty() && adjacent.test(i);
        var joined = join(pages, offsets, connected, compactBars);
        if (joined.isEmpty() || pages.size() < 2) return joined;
        List<ScoreDynamicChange> result = null;
        boolean hasLevel = false;
        int origin = -1;
        var reset = new BitSet();
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.get(i);
            if (i > 0 && hasLevel && !connected.test(i)) {
                origin = offsets[i];
                hasLevel = false;
                reset.clear();
            }
            if (origin >= 0) {
                for (var note : page.notes()) {
                    int count = note.staffCount();
                    if (reset.get(count)) continue;
                    reset.set(count);
                    if (result == null) result = new ArrayList<>();
                    result.add(new ScoreDynamicChange(origin, 0, 0, count, origin, 0, 0, 0, true, true, true, true));
                }
            }
            hasLevel |= !page.dynamicChanges().isEmpty();
        }
        if (result == null) return joined;
        result.addAll(joined);
        result.sort(Comparator.comparingInt(ScoreDynamicChange::measureIndex)
                .thenComparingDouble(ScoreDynamicChange::positionInMeasure));
        return List.copyOf(result);
    }

    private static List<ScoreDynamicChange> join(
            List<ScorePageInterpretation> pages, int[] offsets,
            java.util.function.IntPredicate adjacent, Set<Integer> compactBars) {
        Objects.requireNonNull(pages);
        if (offsets.length != pages.size())
            throw new IllegalArgumentException("Page offset count differs");
        var result = new ArrayList<ScoreDynamicChange>();
        // A joined fragment may itself own a proved exit on the next edge.
        // Carry the output index so only the original entrance survives in the result.
        var resumed = new HashMap<ScoreDynamicChange, Integer>();
        final int disputed = -1;
        for (int p = 0; p < pages.size(); p++) {
            var page = pages.get(p);
            if (offsets[p] < 0) throw new IllegalArgumentException("Negative page offset");
            for (var change : page.dynamicChanges()) {
                var global = change.offset(offsets[p]);
                if (!compactBars.isEmpty() && change.staffCount() !=
                        (compactBars.contains(global.measureIndex()) ? 2 : 3)) continue;
                Integer slot = resumed.remove(global);
                if (slot != null && slot == disputed) continue;
                if (change.direction() != 0 && !change.fixedTarget()
                        && change.endMeasureIndex() == page.measures().size() - 1
                        && change.endPosition() >= .95f && p + 1 < pages.size()
                        && adjacent.test(p + 1)
                        && offsets[p + 1] == offsets[p] + page.measures().size()
                        && !interruptedOnPage(change, page)) {
                    var owner = atMeasure(change, offsets[p + 1], compactBars);
                    var next = owner == null ? null : incoming(page, pages.get(p + 1), change, owner);
                    if (next != null) {
                        var arrival = next.offset(offsets[p + 1]);
                        int index = slot == null ? result.size() : slot;
                        if (resumed.putIfAbsent(arrival, index) == null) {
                            var first = slot == null ? global : result.get(index);
                            var joined = new ScoreDynamicChange(
                                    first.measureIndex(), first.positionInMeasure(),
                                    first.staffIndex(), first.staffCount(),
                                    arrival.endMeasureIndex(), arrival.endPosition(),
                                    first.decibels(), first.direction(), first.sharedStaffs(),
                                    first.fixedTarget(), first.sharedTiming());
                            if (slot == null) result.add(joined);
                            else result.set(index, joined);
                            continue;
                        }
                        // Keep the existing two-fragment link, but competing entrances
                        // cannot prove a longer chain through that arrival.
                        resumed.put(arrival, disputed);
                    }
                }
                if (slot != null) continue;
                if (change.direction() != 0
                        && !change.fixedTarget()
                        && change.endMeasureIndex() == page.measures().size() - 1
                        && change.endPosition() == 1
                        && lexical(change, page.expressiveEvents())
                        && !interruptedOnPage(change, page)) {
                    var arrival = arrival(pages, offsets, adjacent, p, change, compactBars);
                    if (arrival != null)
                        global =
                                new ScoreDynamicChange(
                                        global.measureIndex(),
                                        global.positionInMeasure(),
                                        global.staffIndex(),
                                        global.staffCount(),
                                        arrival.measureIndex(),
                                        arrival.positionInMeasure(),
                                        global.decibels(),
                                        global.direction(),
                                        global.sharedStaffs(),
                                        global.fixedTarget(),
                                        global.sharedTiming());
                }
                result.add(global);
            }
        }
        return List.copyOf(result);
    }

    /** Only a private piano hand survives a proved change of physical roster. */
    static ScoreDynamicChange atMeasure(ScoreDynamicChange d, int bar, Set<Integer> compactBars) {
        if (compactBars.isEmpty()) return d;
        int count = compactBars.contains(bar) ? 2 : 3;
        if (count == d.staffCount()) return d;
        int hand = d.staffCount() - d.staffIndex();
        if (d.sharedStaffs() || hand > 2 || d.staffCount() < 2 || d.staffCount() > 3) return null;
        return new ScoreDynamicChange(d.measureIndex(), d.positionInMeasure(), count - hand, count,
                d.endMeasureIndex(), d.endPosition(), d.decibels(), d.direction(), false,
                d.fixedTarget(), d.sharedTiming(), d.sectionReset());
    }

    private static boolean samePart(ScoreDynamicChange a, ScoreDynamicChange b) {
        return a.staffCount() == b.staffCount()
                && a.staffIndex() == b.staffIndex()
                && a.sharedStaffs() == b.sharedStaffs();
    }

    private static boolean after(ScoreDynamicChange a, ScoreDynamicChange b) {
        return a.measureIndex() > b.measureIndex()
                || a.measureIndex() == b.measureIndex()
                        && a.positionInMeasure() > b.positionInMeasure();
    }

    private static boolean interruptedOnPage(
            ScoreDynamicChange change, ScorePageInterpretation page) {
        return page.dynamicChanges().stream()
                .anyMatch(c -> samePart(change, c) && after(c, change));
    }

    private static boolean topology(ScorePageInterpretation page, ScoreDynamicChange change) {
        // Require observed ownership on each intervening page, never borrow another arrangement.
        boolean found = false, paired = !change.sharedStaffs();
        for (var note : page.notes()) {
            if (note.staffCount() != change.staffCount()) return false;
            if (note.staffIndex() == change.staffIndex()) found = true;
            if (note.staffIndex() == change.staffIndex() + 1) paired = true;
        }
        for (var rest : page.rests()) {
            if (rest.staffCount() != change.staffCount()) return false;
            if (rest.staffIndex() == change.staffIndex()) found = true;
            if (rest.staffIndex() == change.staffIndex() + 1) paired = true;
        }
        return found && paired;
    }

    private static ScoreDynamicChange arrival(
            List<ScorePageInterpretation> pages,
            int[] offsets,
            java.util.function.IntPredicate adjacent,
            int from,
            ScoreDynamicChange start, Set<Integer> compactBars) {
        for (int p = from + 1; p < pages.size(); p++) {
            var change = atMeasure(start, offsets[p], compactBars);
            if (change == null) return null;
            var previous = pages.get(p - 1);
            var page = pages.get(p);
            if (!adjacent.test(p) || page.measures().isEmpty()
                    || offsets[p] != offsets[p - 1] + previous.measures().size()
                    || !ScorePageTimeline.writtenSuccessor(previous, page, false)
                    || !topology(page, change)) return null;
            // A private level in one hand makes a shared keyboard arrival ambiguous.
            if (change.sharedStaffs()
                    && page.dynamicChanges().stream()
                            .anyMatch(
                                    c ->
                                            c.staffCount() == change.staffCount()
                                                    && !c.sharedStaffs()
                                                    && c.staffIndex() >= change.staffIndex()
                                                    && c.staffIndex() <= change.staffIndex() + 1))
                return null;
            var next =
                    page.dynamicChanges().stream()
                            .filter(
                                    c ->
                                            samePart(change, c)
                                                    && c.measureIndex() < page.measures().size())
                            .min(
                                    Comparator.comparingInt(ScoreDynamicChange::measureIndex)
                                            .thenComparingDouble(
                                                    ScoreDynamicChange::positionInMeasure)
                                            .thenComparingInt(c -> c.direction() == 0 ? 0 : 1));
            if (next.isPresent()) return next.get().offset(offsets[p]);
        }
        return null;
    }

    /** Namespace generated page-local evidence while preserving independently authored semantics. */
    private static String offsetLexicalId(ScoreExpressiveEvent event, int offset) {
        String id = event.eventId();
        boolean niente = id.startsWith(NIENTE + ":");
        if (!niente && (!id.startsWith(WORD_ID)
                || event.evidence().stream().noneMatch(e -> e.sourceId().equals(WORD_SOURCE))))
            return id;
        String[] fields = (niente ? id.substring(NIENTE.length() + 1) : id).split(":", -1);
        if (fields.length != 6) return id;
        try {
            fields[1] = Integer.toString(Math.addExact(Integer.parseInt(fields[1]), offset));
            return (niente ? NIENTE + ":" : "") + String.join(":", fields);
        } catch (NumberFormatException invalid) {
            return id;
        }
    }

    // These non-column captions have page-local IDs. Keep their semantic prefix (in
    // particular the opening cue range) so later playback can still identify the mark.
    private static boolean pageCaption(ScoreExpressiveEvent event) {
        if (event.kind() != ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                || event.targetEventId().isPresent() || event.evidence().isEmpty()) return false;
        String id = event.eventId();
        String source = event.evidence().get(0).sourceId();
        return PrintedStaffLabels.owns(event)
                || (source.equals(ScoreExpressionDetector.SOURCE)
                        && (id.startsWith("printed-dance-tempo:") || id.startsWith("printed-espressivo:")))
                || (source.equals("printed-movement-ordinal") && id.startsWith("printed-movement-heading:"))
                || (source.equals("printed-opening-cue:v1") && id.startsWith("printed-opening-cue:v1:"));
    }

    public static ScoreExpressiveEvent offsetEvidence(
            ScoreExpressiveEvent event, int offset, int page) {
        boolean caption = pageCaption(event);
        if (caption || ScoreLeftHandPizzicato.isMark(event) || ScoreSharedUnison.isMark(event)
                || ScoreOpposedStem.isMark(event)
                || (event.kind() == ScoreExpressiveEvent.Kind.FALL_OFF
                        && event.evidence().stream()
                                .anyMatch(e -> e.sourceId().equals(ScoreFallOffNotation.SOURCE)))
                || (event.kind() == ScoreExpressiveEvent.Kind.NATURAL_HARMONIC
                        && event.evidence().stream()
                                .anyMatch(
                                        e ->
                                                e.sourceId()
                                                        .equals(
                                                                ScoreNaturalHarmonicNotation
                                                                        .SOURCE)))) {
            var shifted = event.offset(offset);
            String scopedId = caption
                    ? shifted.eventId() + "/page:" + page
                    : "page:" + page + "/" + shifted.eventId().replaceFirst("^page:[0-9]+/", "");
            return new ScoreExpressiveEvent(
                    scopedId,
                    shifted.kind(),
                    shifted.start(),
                    shifted.end(),
                    shifted.scope(),
                    shifted.staffIndex(),
                    shifted.staffCount(),
                    shifted.targetEventId(),
                    shifted.strength(),
                    shifted.qualifierText(),
                    shifted.evidence().stream()
                            .map(
                                    e ->
                                            new ScoreExpressiveEvent.Evidence(
                                                    e.sourceId(),
                                                    page,
                                                    e.visualX(),
                                                    e.staffIndex(),
                                                    e.staffCount(),
                                                    e.printedText()))
                            .toList());
        }
        if (ArpeggioEvidence.owns(event))
            return ArpeggioEvidence.offsetEvidence(event, offset, page);
        if (ScorePedalDetector.owns(event))
            return ScorePedalDetector.offsetEvidence(event, offset, page);
        if (ScoreRestFermataDetector.owns(event))
            return ScoreRestFermataDetector.offsetEvidence(event, offset, page);
        if (ExpressionColumns.owns(event) || ScoreExpressionDetector.directBarlineDirection(event))
            return ExpressionColumns.offsetEvidence(event, offset, page);
        if (ScoreFermataDetector.owns(event))
            return ScoreFermataDetector.offsetEvidence(event, offset, page);
        boolean floating = floatingLevel(event);
        boolean compound = ownsCompound(event);
        if (!floating && !compound && !event.eventId().startsWith(HAIRPIN_EDGE)
                && !event.eventId().startsWith(NIENTE + ":")
                && (!event.eventId().startsWith(WORD_ID)
                || event.evidence().stream().noneMatch(e -> e.sourceId().equals(WORD_SOURCE))))
            return event.offset(offset);
        var target = floating || compound
                ? remapLevelTarget(event, m -> Math.addExact(m, offset)) : event.targetEventId();
        // A floating level binds by exact equality of its event and target IDs.
        return new ScoreExpressiveEvent(
                floating ? target.orElseThrow() : "page:" + page + "/" + offsetLexicalId(event, offset),
                event.kind(),
                event.start().map(a -> a.offset(offset)),
                event.end().map(a -> a.offset(offset)),
                event.scope(),
                event.staffIndex(),
                event.staffCount(),
                target,
                event.strength(),
                event.qualifierText(),
                event.evidence().stream()
                        .map(
                                e ->
                                        new ScoreExpressiveEvent.Evidence(
                                                e.sourceId(),
                                                page,
                                                e.visualX(),
                                                e.staffIndex(),
                                                e.staffCount(),
                                                e.printedText()))
                        .toList());
    }
}
