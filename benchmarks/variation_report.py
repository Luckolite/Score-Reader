# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Compare exports from several raster views of each reference work.

Run with a reference directory and two or more same-layout prediction directories.
Each directory contains one uncompressed MusicXML export per work. A missing
or invalid export remains in the denominator. Different crops must contain the
same music. A trimmed passage requires its own reference.
"""
import argparse
from collections import Counter
import json
from pathlib import Path
from xml.etree.ElementTree import ParseError, parse

from scoring import compare, summarize, written_notes

IDENTITY = ('part', 'staff', 'measure', 'onset', 'pitch', 'duration')


def tokens(notes):
    return Counter(tuple(note[field] for field in IDENTITY) for note in notes)


def assess(reference, views):
    """Count stable errors separately from lost or gained correct readings."""
    if not reference or len(views) < 2:
        raise ValueError('Expected a pitched reference and at least two views')
    expected = tokens(reference)
    common = expected.copy()
    recovered, shared_extras = Counter(), None
    results, anchor = {}, None
    failures = []
    for label, notes in views.items():
        if notes is None:
            failures.append(label)
            results[label] = dict(compare(reference, []), failed=True)
            common.clear()
            continue
        seen = tokens(notes)
        correct = expected & seen
        extra = seen - expected
        common &= correct
        recovered |= correct
        shared_extras = extra if shared_extras is None else shared_extras & extra
        row = compare(reference, notes)
        if anchor is not None:
            # Keep repeated attacks and simultaneous unisons as multisets.
            row['lostCorrect'] = sum(((anchor & expected) - correct).values())
            row['gainedCorrect'] = sum((correct - (anchor & expected)).values())
            row['unchanged'] = anchor == seen
        results[label] = row
        if anchor is None and not failures:
            anchor = seen
    return dict(views=results, failedViews=failures,
                referenceNotes=sum(expected.values()),
                correctEveryView=sum(common.values()),
                missedEveryView=None if failures else sum((expected - recovered).values()),
                extraEveryView=None if failures else sum(shared_extras.values()),
                exactEveryView=not failures and all(
                    not (v['exact']['missed'] or v['exact']['extra']) for v in results.values()))


def meter_changes(path):
    """Compare written changes per part, ignoring repeated system reminders."""
    root = parse(path).getroot()
    if root.tag.rsplit('}', 1)[-1] != 'score-partwise':
        raise ValueError('Expected partwise MusicXML')
    changes = []
    for part, item in enumerate(root.findall('{*}part'), 1):
        state = {}
        for bar, measure in enumerate(item.findall('{*}measure'), 1):
            for time in measure.findall('{*}attributes/{*}time'):
                staff = time.get('number')
                ratio = tuple((child.tag.rsplit('}', 1)[-1], (child.text or '').strip())
                              for child in time if child.tag.rsplit('}', 1)[-1] in
                              ('beats', 'beat-type', 'senza-misura'))
                if state.get(staff) != ratio:
                    changes.append((part, bar, staff, ratio))
                    state[staff] = ratio
    return changes


def report(reference, folders):
    labels = [path.name for path in folders]
    if len(labels) != len(set(labels)) or len(labels) < 2:
        raise ValueError('Give each view a distinct directory name')
    works = {}
    for source in sorted(reference.rglob('*.musicxml')):
        relative = source.relative_to(reference)
        views, meters = {}, {}
        expected = meter_changes(source)
        for label, path in zip(labels, folders):
            try:
                meters[label] = meter_changes(path / relative)
                views[label] = list(written_notes(path / relative))
            except (OSError, ParseError, ValueError, TypeError, ZeroDivisionError):
                views[label] = None
        work = assess(list(written_notes(source)), views)
        for label, result in work['views'].items():
            result['meterMatched'] = views[label] is not None and meters[label] == expected
        work['exactEveryView'] &= all(v['meterMatched'] for v in work['views'].values())
        works[relative.as_posix()] = work
    if not works:
        raise ValueError('No references found')
    by_view = {label: summarize([row['views'][label] for row in works.values()]) for label in labels}
    return dict(anchor=labels[0], workCount=len(works), views=by_view,
                exactWorks=sum(row['exactEveryView'] for row in works.values()),
                failedExports=sum(len(row['failedViews']) for row in works.values()),
                works=works)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('reference', type=Path)
    parser.add_argument('views', type=Path, nargs='+', help='Give the original view first')
    args = parser.parse_args()
    result = report(args.reference, args.views)
    print(json.dumps(result, indent=2))
    if result['failedExports']:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
