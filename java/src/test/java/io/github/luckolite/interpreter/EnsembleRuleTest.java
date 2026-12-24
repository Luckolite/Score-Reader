// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleRuleTest {
    @Test public void continuousSharedRuleSurvivesIsolatedPaperHoles() {
        byte[] gray = new byte[400], labels = new byte[400];
        Arrays.fill(labels, OmrMeasurePostProcessor.STEM_OR_REST);
        gray[152] = (byte)255;
        assertTrue(OmrMeasurePostProcessor.ensembleRule(labels, gray, 2, 0, 0, 199));
        Arrays.fill(gray, 150, 165, (byte)255);
        assertFalse(OmrMeasurePostProcessor.ensembleRule(labels, gray, 2, 0, 0, 199));
    }

    @Test public void paperFoldAndSeparateStemsAreInsufficient() {
        byte[] gray = new byte[400], labels = new byte[400];
        assertFalse(OmrMeasurePostProcessor.ensembleRule(labels, gray, 2, 1, 0, 199));
        Arrays.fill(labels, OmrMeasurePostProcessor.STEM_OR_REST);
        Arrays.fill(gray, 110, 220, (byte)255);
        assertFalse(OmrMeasurePostProcessor.ensembleRule(labels, gray, 2, 1, 0, 199));
        assertFalse(OmrMeasurePostProcessor.ensembleRule(labels, gray, 2, 1, -1, 199));
    }
}
