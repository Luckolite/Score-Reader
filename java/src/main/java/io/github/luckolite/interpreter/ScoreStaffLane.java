// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A staff's index and topology are separate values, even beyond the 16-lane playback encoding. */
record ScoreStaffLane(int staffCount, int staffIndex) {
    static final int LEGACY_GUIDE_STAFF_COUNT = 8;
    static final int MAX_PACKED_STAFF_COUNT = 16;
    static final int EXTENDED_STAFF_GUIDE_VERSION = 321;

    static int guideStaffLimit(int formatVersion) {
        return formatVersion >= EXTENDED_STAFF_GUIDE_VERSION ? MAX_PACKED_STAFF_COUNT : LEGACY_GUIDE_STAFF_COUNT;
    }

    static int guideDynamicLimit(int formatVersion, int measures) {
        return Math.multiplyExact(measures, guideStaffLimit(formatVersion) * 4);
    }

    @Override public int hashCode() {
        return staffCount * 16 + staffIndex;
    }
}
