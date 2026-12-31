// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatShaftRiseTest {
    @Test public void marginalStemNeedsFullOriginalHeight() {
        assertTrue(OmrScoreInterpreter.repeatShaftRise(70.75f,44,43,10));
        assertFalse(OmrScoreInterpreter.repeatShaftRise(70.75f,44,44,10));
        assertFalse(OmrScoreInterpreter.repeatShaftRise(70.25f,44,43,10));
        assertFalse(OmrScoreInterpreter.repeatShaftRise(90,44,43,10));
        assertTrue(OmrScoreInterpreter.repeatShaftRise(71,44,45,10));
    }
}
