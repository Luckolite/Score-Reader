# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Wire versions and compatibility rules for this guide distribution."""

printed_expression_wire = None

RECOGNITION_REVISION = 292
NATURAL_FLAT_WIRE_VERSION = 319
PAIRED_ROMAN_PLACEMENTS_WIRE_VERSION = 320
SAME_HEAD_OPEN_STRING_TOUCH_GUIDE_VERSION = 320
GUIDE_VERSION = 302
SUPPORTED_GUIDE_VERSIONS = tuple(range(260, 309))
LIMITED_CADENCE_VERSIONS = (303,)
HAS_OCTUPLETS = False
EXPLICIT_NORMAL_DIVISORS = (2, 4)
DEFAULT_NORMAL_COUNTS = {3: 2, 5: 4, 6: 4, 7: 4}
TUPLET_DIVISORS = (1, 2, 3, 4, 5, 6, 7)
LOWER_LEGACY_TEMPO = True
VALIDATE_LEGACY_EXTENSIONS = False
NATURAL_PREFIX_SIGNS = (-1, 1)
NATURAL_PREFIX_ERROR = "Natural prefix requires a printed flat or sharp"
HAS_LAYOUT_TAIL = False

# These fields have no dedicated representation in this distribution.
# Preserve its legacy lowering and bounds independently of the host version.
CHORAL_TREBLE_VERSION = None
GRACE_SLASH_VERSION = None
CROSS_STAFF_GRACE_VERSION = None
EXTENDED_STAFF_VERSION = None
MOVABLE_C_VERSION = 322
