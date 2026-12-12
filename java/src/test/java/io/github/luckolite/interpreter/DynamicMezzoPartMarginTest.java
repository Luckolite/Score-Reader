// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class DynamicMezzoPartMarginTest {
    @Test
    public void aStronglySeparatedMezzoMRetainsItsIndependentPartProof() {
        assertTrue(DynamicGlyphEvidence.mezzoPart("m", "m", .552f, .26f));
        assertFalse(DynamicGlyphEvidence.mezzoPart("m", "m", .552f, .24f));
        assertFalse(DynamicGlyphEvidence.mezzoPart("m", "m", .548f, .29f));
        assertFalse(DynamicGlyphEvidence.mezzoPart("f", "f", .552f, .26f));
        assertFalse(DynamicGlyphEvidence.mezzoPart("m", "p", .60f, .30f));
        assertTrue(DynamicGlyphEvidence.mezzoPart("f", "f", .60f, .14f));
    }
}
