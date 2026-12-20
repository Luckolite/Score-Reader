// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.w3c.dom.Element;

/** Explicit visual directions. A broken line or a sostenuto sign is not a damper control. */
public record PrintedPedalDirection(String type, int number, boolean line, boolean sign, boolean abbreviated) {
    private static final String SOURCE = "printed-pedal-direction-v1";
    private static final Set<String> TYPES = Set.of(
            "start", "sostenuto", "change", "continue", "discontinue", "resume", "stop");

    public PrintedPedalDirection {
        boolean opening = "start".equals(type) || "sostenuto".equals(type);
        if (!TYPES.contains(type) || number < 1 || number > 16
                || (!line && !sign) || (!opening && !type.equals("stop") && !line)
                || (abbreviated && !(opening && sign)))
            throw new IllegalArgumentException("Invalid printed pedal direction");
    }

    private static boolean flag(Element element, String name, boolean fallback) {
        if (!element.hasAttribute(name)) return fallback;
        return switch (element.getAttribute(name)) {
            case "yes" -> true;
            case "no" -> false;
            default -> throw new IllegalArgumentException("Invalid pedal " + name);
        };
    }

    /** The caller supplies the source direction's resolved musical clock and staff separately. */
    public static PrintedPedalDirection fromMusicXml(Element pedal) {
        if (!"pedal".equals(pedal.getTagName())) throw new IllegalArgumentException("Expected pedal");
        boolean line = flag(pedal, "line", false);
        return new PrintedPedalDirection(pedal.getAttribute("type"),
                pedal.hasAttribute("number") ? Integer.parseInt(pedal.getAttribute("number")) : 1,
                line, flag(pedal, "sign", !line), flag(pedal, "abbreviated", false));
    }

    /** Import a single aligned page. Each cursor is local to its measure, never proportional to x. */
    public static List<ScoreExpressiveEvent> fromPart(Element part, List<Double> measureBeats,
            int page, int staffCount) {
        var bars = part.getElementsByTagName("measure");
        if (!part.getTagName().equals("part") || bars.getLength() != measureBeats.size()
                || page < 0 || staffCount < 1)
            throw new IllegalArgumentException("Pedal source must match the page");
        var result = new ArrayList<ScoreExpressiveEvent>();
        double divisions = 0;
        for (int m = 0; m < bars.getLength(); m++) {
            double cursor = 0;
            for (var node = bars.item(m).getFirstChild(); node != null; node = node.getNextSibling()) {
                if (!(node instanceof Element item)) continue;
                switch (item.getTagName()) {
                    case "attributes" -> {
                        divisions = value(item, "divisions", divisions);
                        if (value(item, "staves", staffCount) != staffCount)
                            throw new IllegalArgumentException("Pedal source staff count mismatch");
                    }
                    case "note", "backup", "forward" -> {
                        if (direct(item, "chord") != null || direct(item, "grace") != null) continue;
                        double length = value(item, "duration", 0) / divisions;
                        if (!Double.isFinite(length) || length <= 0)
                            throw new IllegalArgumentException("Invalid duration or divisions");
                        cursor += item.getTagName().equals("backup") ? -length : length;
                    }
                    case "direction" -> {
                        for (var child = item.getFirstChild(); child != null; child = child.getNextSibling()) {
                            if (!(child instanceof Element group) || !group.getTagName().equals("direction-type"))
                                continue;
                            var pedal = direct(group, "pedal");
                            if (pedal == null) continue;
                            double at = cursor + value(item, "offset", 0) / divisions;
                            double staff = value(item, "staff", 1);
                            double beats = measureBeats.get(m);
                            if (divisions <= 0 || staff != (int) staff || staff < 1 || staff > staffCount
                                    || !Double.isFinite(beats) || beats <= 0 || at > beats + 1e-9 || at < -1e-9)
                                throw new IllegalArgumentException("Pedal outside source staff or measure");
                            var anchor = new ScoreAnchor(m, Math.max(0, Math.min(at, beats)));
                            result.add(fromMusicXml(pedal).event(SOURCE + ":" + page + ":" + result.size(),
                                    anchor, (int) staff - 1, staffCount, page, 0));
                        }
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    private static Element direct(Element item, String name) {
        for (var child = item.getFirstChild(); child != null; child = child.getNextSibling())
            if (child instanceof Element element && name.equals(element.getTagName())) return element;
        return null;
    }

    private static double value(Element item, String name, double fallback) {
        var element = direct(item, name);
        if (element == null) return fallback;
        double result = Double.parseDouble(element.getTextContent().trim());
        if (!Double.isFinite(result)) throw new IllegalArgumentException("Invalid " + name);
        return result;
    }

    private String encode() {
        return type + ":" + number + ":" + (line ? "1" : "0") + (sign ? "1" : "0")
                + (abbreviated ? "1" : "0");
    }

    public ScoreExpressiveEvent event(String id, ScoreAnchor at, int staff, int count, int page, float x) {
        var proof = new ScoreExpressiveEvent.Evidence(SOURCE, page, x, staff, count, "");
        return new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(at), Optional.empty(), ScoreExpressiveEvent.Scope.PART, staff, count,
                Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, encode(), List.of(proof));
    }

    public static Optional<PrintedPedalDirection> read(ScoreExpressiveEvent event) {
        if (event.evidence().size() != 1)
            return Optional.empty();
        var proof = event.evidence().get(0);
        if (!SOURCE.equals(proof.sourceId())) return Optional.empty();
        var parts = event.qualifierText().split(":", -1);
        if (event.kind() != ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                || event.scope() != ScoreExpressiveEvent.Scope.PART || event.start().isEmpty()
                || event.end().isPresent() || event.targetEventId().isPresent()
                || proof.staffIndex() != event.staffIndex() || proof.staffCount() != event.staffCount()
                || parts.length != 3 || !parts[2].matches("[01]{3}"))
            throw new IllegalArgumentException("Invalid pedal direction evidence");
        return Optional.of(new PrintedPedalDirection(parts[0], Integer.parseInt(parts[1]),
                parts[2].charAt(0) == '1', parts[2].charAt(1) == '1', parts[2].charAt(2) == '1'));
    }

    public void write(Element pedal) {
        pedal.setAttribute("type", type);
        pedal.setAttribute("number", Integer.toString(number));
        pedal.setAttribute("line", line ? "yes" : "no");
        pedal.setAttribute("sign", sign ? "yes" : "no");
        if (abbreviated) pedal.setAttribute("abbreviated", "yes");
    }
}
