// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

public final class SingleRowBeamRuleOriginalsTest {
    @org.junit.Test
    public void actualBilateralRuleCoresAndRivals() {
        SingleRowRuleOriginals.main(new String[0]);
    }

    @org.junit.Test
    public void revisitingAColumnKeepsItsOwnProofAndCharge() {
        var field = new SingleRowRuleOriginals.Field(16, 0);
        field.removeFlank(-1, 1);
        var paid = new SingleRowRuleOriginals.Paid(100000);
        var ink = field.helper(paid);
        int broken = field.x, clean = field.x + 32;
        org.junit.Assert.assertFalse(ink.provedAt(clean, field.top));
        org.junit.Assert.assertEquals(0, paid.used);
        org.junit.Assert.assertTrue(ink.carrier(clean, field.top));
        org.junit.Assert.assertFalse(ink.carrier(broken, field.top));
        long charge = paid.used;
        org.junit.Assert.assertTrue(charge > 0);
        for (int i = 0; i < 2; i++) {
            org.junit.Assert.assertFalse(ink.carrier(clean, field.top - 3));
            org.junit.Assert.assertTrue(ink.provedAt(clean, field.top - 3));
            org.junit.Assert.assertFalse(ink.carrier(broken, field.top));
            org.junit.Assert.assertFalse(ink.provedAt(broken, field.top));
        }
        org.junit.Assert.assertEquals(charge, paid.used);
    }
}
