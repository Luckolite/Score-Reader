// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class PairedSharpHeaderTest {
    private static final int WIDTH = 860, HEIGHT = 420;
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final byte[] labels = new byte[gray.length];

    private void mark(int x, int y) {
        for (int j = y - 3; j <= y + 3; j++)
            for (int i = x - 7; i <= x + 7; i++) {
                labels[j * WIDTH + i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                gray[j * WIDTH + i] = 65;
            }
    }

    private void print(int count, boolean tail) {
        Arrays.fill(gray, (byte) 235);
        Arrays.fill(labels, (byte) 0);
        mark(110, 68);
        mark(89, 113);
        mark(104, 126);
        if (tail) mark(90, 179);
        int[] centers = {80, 110, 70, 100, 130, 90, 120};
        for (int i = 0; i < count; i++) {
            mark(140 + i * 20, centers[i] - 7);
            mark(140 + i * 20, centers[i] + 7);
        }
    }

    private PairedSharpHeader.Run read() {
        return PairedSharpHeader.read(labels, gray, WIDTH, HEIGHT, 80, 20);
    }

    @Test
    public void confirmsSeparatedCrossbarsInWrittenOrder() {
        for (int n = 4; n <= 7; n++) {
            print(n, true);
            assertEquals(n, read().fifths());
        }
    }

    @Test
    public void rejectsMissingTailOrMissingEvidencePlane() {
        print(5, false);
        assertNull(read());
        print(5, true);
        Arrays.fill(labels, (byte) 0);
        assertNull(read());
        print(5, true);
        Arrays.fill(gray, (byte) 255);
        assertNull(read());
    }

    @Test
    public void rejectsShortRunAndDamagedInterior() {
        print(2, true);
        assertNull(read());
        print(3, true);
        assertNull(read());
        print(5, true);
        for (int y = 50; y <= 100; y++)
            Arrays.fill(gray, WIDTH * y + 168, WIDTH * y + 192, (byte) 255);
        assertNull(read());
    }

    @Test
    public void requiresBothOrderedSignsOnEachHandAndVetoesALongerKey() {
        print(2, true);
        assertNull(pair());
        mark(140, 288);
        mark(140, 302);
        mark(160, 318);
        mark(160, 332);
        assertEquals(2, pair().fifths());
        mark(180, 63);
        mark(180, 77);
        assertNull(pair());
    }

    @Test
    public void rejectsMissingOrReversedBassSignature() {
        print(2, true);
        mark(140, 318);
        mark(140, 332);
        mark(160, 288);
        mark(160, 302);
        assertNull(pair());
        print(1, true);
        mark(140, 288);
        mark(140, 302);
        assertNull(pair());
    }

    @Test
    public void smallClefDisplacementNeedsStrongSignsAndNoSuffix() {
        print(2, false);
        mark(90, 170);
        mark(140, 288);
        mark(140, 302);
        mark(160, 318);
        mark(160, 332);
        assertEquals(2, pair().fifths());
        // Preserve the full mask but remove half the ink from the second bass sign.
        for (int y = 312; y <= 340; y++)
            Arrays.fill(gray, WIDTH * y + 158, WIDTH * y + 170, (byte) 255);
        assertNull(pair());
        mark(160, 318);
        mark(160, 332);
        mark(180, 63);
        mark(180, 77);
        assertNull(pair());
    }

    private PairedSharpHeader.Run pair() {
        return PairedSharpHeader.pair(labels, gray, WIDTH, HEIGHT, 80, 20, 275, 20);
    }
    @Test public void isolatedEnsembleSharpRequiresStackedMeterAndClearSuffix() {
        byte[] image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image,(byte)255);
        for (int y=75; y<=125; y++) {
            Arrays.fill(image,y*WIDTH+123,y*WIDTH+127,(byte)0);
            Arrays.fill(image,y*WIDTH+135,y*WIDTH+139,(byte)0);
        }
        for (int j:new int[]{90,110}) for (int y=j-4; y<=j+4; y++)
            Arrays.fill(image,y*WIDTH+119,y*WIDTH+143,(byte)0);
        assertEquals(-1,PairedSharpHeader.ensembleSingle(image,WIDTH,HEIGHT,200,100,20,0));
        for (int j:new int[]{110,130,150,170}) for (int y=j-6;y<=j+6;y++) {
            Arrays.fill(image,y*WIDTH+177,y*WIDTH+186,(byte)0);
            Arrays.fill(image,y*WIDTH+195,y*WIDTH+204,(byte)0);
        }
        assertTrue(PairedSharpHeader.ensembleSingle(image,WIDTH,HEIGHT,200,100,20,0)>0);
        assertEquals(-1,PairedSharpHeader.ensembleSingle(image,WIDTH,HEIGHT,200,100,20,2));
        for (int y=100;y<=150;y++) Arrays.fill(image,y*WIDTH+147,y*WIDTH+164,(byte)0);
        assertEquals(-1,PairedSharpHeader.ensembleSingle(image,WIDTH,HEIGHT,200,100,20,0));
    }
    @Test public void shiftedLowerStaffRequiresCompleteRulesAndMeter() {
        byte[] image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image, (byte) 255);
        for (int y = 95; y <= 145; y++) {
            Arrays.fill(image, y * WIDTH + 123, y * WIDTH + 127, (byte) 0);
            Arrays.fill(image, y * WIDTH + 135, y * WIDTH + 139, (byte) 0);
        }
        for (int j : new int[]{110, 130}) for (int y = j - 4; y <= j + 4; y++)
            Arrays.fill(image, y * WIDTH + 119, y * WIDTH + 143, (byte) 0);
        for (int j : new int[]{110, 130, 150, 170}) for (int y = j - 6; y <= j + 6; y++) {
            Arrays.fill(image, y * WIDTH + 177, y * WIDTH + 186, (byte) 0);
            Arrays.fill(image, y * WIDTH + 195, y * WIDTH + 204, (byte) 0);
        }
        assertEquals(-1, PairedSharpHeader.ensembleSingle(image, WIDTH, HEIGHT, 200, 90, 20, 1));
        for (int y = 100; y <= 180; y += 20)
            Arrays.fill(image, y * WIDTH + 100, y * WIDTH + 400, (byte) 0);
        assertTrue(PairedSharpHeader.ensembleSingle(image, WIDTH, HEIGHT, 200, 90, 20, 1) > 0);
        for (int y = 162; y < 179; ++y)
            Arrays.fill(image, y * WIDTH + 176, y * WIDTH + 205, (byte) 255);
        assertEquals(-1, PairedSharpHeader.ensembleSingle(image, WIDTH, HEIGHT, 200, 90, 20, 1));
    }


}
