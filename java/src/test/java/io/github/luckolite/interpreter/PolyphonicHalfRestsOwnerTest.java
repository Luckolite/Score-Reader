// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class PolyphonicHalfRestsOwnerTest {
    @Test public void plateInsideHeadOnSupportLineIsNotIndependent() {
        assertTrue(PolyphonicHalfRests.sharesHeadCore(44.4f, 42.2f, 7, 41, 48, 38, 40, 41));
        assertTrue(PolyphonicHalfRests.sharesHeadCore(44, 41, 8, 40, 48, 38, 40, 41));
        assertFalse(PolyphonicHalfRests.sharesHeadCore(44, 35, 8, 40, 48, 38, 40, 41));
        assertFalse(PolyphonicHalfRests.sharesHeadCore(35, 41, 8, 40, 48, 38, 40, 41));
    }
}
