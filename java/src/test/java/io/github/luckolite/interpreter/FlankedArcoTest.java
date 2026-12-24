// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlankedArcoTest {
    private static final int WIDTH = 520, HEIGHT = 400;

    @Test public void clippedReadingNeedsBothPeersAndOpenC() {
        byte[] gray = paper();
        rectangle(gray,160,125,172,143);
        rectangle(gray,180,125,194,143);
        rectangle(gray,202,125,205,143);
        rectangle(gray,202,125,218,127);
        rectangle(gray,202,141,218,143);
        rectangle(gray,226,125,243,127);
        rectangle(gray,226,141,243,143);
        rectangle(gray,226,125,229,143);
        rectangle(gray,240,125,243,143);
        rectangle(gray,150,118,152,149);
        var above = new PlayingTechniqueDetector.Word("arco",150f/WIDTH,28f/HEIGHT,257f/WIDTH,60f/HEIGHT);
        var below = new PlayingTechniqueDetector.Word("arco",150f/WIDTH,228f/HEIGHT,257f/WIDTH,260f/HEIGHT);
        var clipped = new PlayingTechniqueDetector.Word("ar\u00e7o",150f/WIDTH,118f/HEIGHT,257f/WIDTH,150f/HEIGHT);
        var column = List.of(above,clipped,below);
        assertEquals("arco", PrintedArcoWord.recover(column,gray,WIDTH,HEIGHT).get(1).text());
        for (var oneSide : List.of(List.of(above,clipped),List.of(clipped,below)))
            assertSame(oneSide, PrintedArcoWord.recover(oneSide,gray,WIDTH,HEIGHT));
        rectangle(gray,215,125,218,143);
        assertSame(column, PrintedArcoWord.recover(column,gray,WIDTH,HEIGHT));
        gray = paper();
        assertSame(column, PrintedArcoWord.recover(column,gray,WIDTH,HEIGHT));
    }

    private static byte[] paper() {
        byte[] gray = new byte[WIDTH*HEIGHT];
        Arrays.fill(gray,(byte)255);
        return gray;
    }

    private static void rectangle(byte[] gray,int left,int top,int right,int bottom) {
        for (int y=top; y<=bottom; y++)
            Arrays.fill(gray,y*WIDTH+left,y*WIDTH+right+1,(byte)0);
    }
}
