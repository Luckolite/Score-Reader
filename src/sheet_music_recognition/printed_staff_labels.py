# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Opening part names from staff-aligned printed instrument captions."""

_SOURCE = "printed-staff-label"


def owns(event):
    evidence = event.get("evidence", ())
    return (event.get("kind") == "UNRESOLVED_DIRECTION"
            and event.get("qualifierText") == _SOURCE and len(evidence) == 1
            and evidence[0].get("sourceId") == _SOURCE)


def opening_labels(events):
    labels = {}
    for event in events:
        if not owns(event) or event.get("startTick") != 0:
            continue
        name = event["evidence"][0]["printedText"]
        staff = event["staffIndex"]
        labels.setdefault((staff, event["staffCount"]), name)
        labels.setdefault(staff, name)
    return labels
