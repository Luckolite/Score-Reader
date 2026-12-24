// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedSignatureTest {
    @Test public void requireAdjacentSymbolsAtTheWrittenPitch() {
        for (float gap : new float[]{9, 18, 32}) {
            assertTrue(OmrScoreInterpreter.sharpSlot(4 * gap, 5 * gap, .2f * gap, gap));
            assertFalse(OmrScoreInterpreter.sharpSlot(4 * gap, 5 * gap, -.6f * gap, gap));
            assertFalse(OmrScoreInterpreter.sharpSlot(4 * gap, 4.3f * gap, 0, gap));
            assertFalse(OmrScoreInterpreter.sharpSlot(4 * gap, 6 * gap, 0, gap));
        }
    }
}
