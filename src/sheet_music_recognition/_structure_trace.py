# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Optional structural decisions for one decoder call chain. No page content or filenames."""
import json
import re
import stat


def emit(observer, **entry):
    try:
        observer(entry)
    except Exception:
        # A diagnostic consumer must not invalidate an otherwise usable score.
        pass


def _decision(line):
    obj = json.loads(line)
    if not isinstance(obj, dict):
        return None
    row = {}
    for name in ("route", "disposition", "reason"):
        value = obj.get(name)
        if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,80}", value):
            return None
        row[name] = value
    for key in ("width", "height", "required", "matched"):
        if type(obj.get(key)) is int:
            row[key] = obj[key]
    for key in ("primary", "alternative"):
        grid = obj.get(key)
        if isinstance(grid, dict):
            row[key] = {field: grid[field] for field in
                        ("supported", "unsupported", "empty", "omitted", "hasMultiRest")
                        if type(grid.get(field)) in (int, bool)}
    return row


class StructureTrace:
    def __init__(self, observer, output, page):
        self.observer = observer
        self.marker = output.with_suffix(".structure.jsonl")
        self.page = page
        self.attempts = []

    def _begin(self):
        try:
            with self.marker.open("xb"):
                pass
            return True
        except OSError:
            return False

    def _drain(self, attempt):
        try:
            if not stat.S_ISREG(self.marker.lstat().st_mode):
                return
            with self.marker.open("rb") as stream:
                for line in stream.read(32768).splitlines()[:32]:
                    try:
                        decision = _decision(line)
                    except (ValueError, UnicodeError, RecursionError):
                        continue
                    if decision is not None:
                        emit(self.observer, page=self.page, attempt=attempt, **decision)
        except OSError:
            pass
        finally:
            try:
                self.marker.unlink()
            except OSError:
                pass

    def wrap(self, decoder):
        def traced(options, *args, **kwargs):
            attempt = len(self.attempts) + 1
            self.attempts.append(None)
            active = self._begin()
            try:
                result = decoder(options, *args, **kwargs)
            except Exception:
                emit(self.observer, page=self.page, attempt=attempt, route="decoder",
                     disposition="failed", reason="decode-failed")
                raise
            finally:
                if active:
                    self._drain(attempt)
            if "score" in result:
                self.attempts[-1] = id(result["score"])
            return result
        return traced

    def finish(self, result):
        # An inherited-meter correction can wrap a selected score in a new
        # page dict. Only the last matching live score can be the retained one.
        winner = next((i for i in reversed(range(len(self.attempts)))
                       if self.attempts[i] == id(result.get("score"))), None)
        for number, identity in enumerate(self.attempts, 1):
            if identity is None:
                continue
            selected = number - 1 == winner
            emit(self.observer, page=self.page, attempt=number, route="page",
                 disposition="selected" if selected else "superseded",
                 reason="returned-guide" if selected else "alternate-guide")
