package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StemSlashOwnershipTest {
    private static final int WIDTH = 140;
    private static final int HEIGHT = 126;
    private static final float GAP = 17.25f;

    @Test
    public void takesTheThickSlantedWingsOffTheNoteRosterOnlyWithBothInkPlanes() throws Exception {
        byte[] prepared = page(246, true, true, false);
        byte[] original = page(164, true, true, false);
        assertTrue(owns(prepared, original));

        byte[] removedWings = page(164, false, true, false);
        assertFalse(owns(prepared, removedWings));
        assertFalse(owns(page(246, false, true, false), original));
        assertFalse(owns(prepared, page(164, true, false, false)));
    }

    @Test
    public void leavesTheSideAttachedChordHeadAlone() throws Exception {
        byte[] prepared = page(246, false, true, true);
        byte[] original = page(164, false, true, true);
        assertFalse(owns(prepared, original));
    }

    @Test
    public void recoversTheExposedEdgeWhenAStaffLineMergesWithTheOtherEdge() throws Exception {
        byte[] prepared = ruled(246), original = ruled(219);
        assertTrue(owns(prepared, original));
        assertFalse(owns(prepared, page(219, false, true, false)));

        byte[] continuedBeam = original.clone();
        for (int y = 49; y < 57; y++)
            Arrays.fill(continuedBeam, y * WIDTH + 88, y * WIDTH + 120, (byte) 25);
        assertFalse(owns(prepared, continuedBeam));

        byte[] filled = prepared.clone();
        for (int y = 92; y < 105; y++)
            Arrays.fill(filled, y * WIDTH + 59, y * WIDTH + 76, (byte) 25);
        assertFalse(owns(filled, original));
    }

    @Test
    public void largerHalfNoteDoesNotStrandAMaskTooLargeForTheCompactFilter() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object slash = constructor.newInstance(202, 67, 88, 45, 60, 77.45f, 52.64f);
        Object owner = constructor.newInstance(355, 56, 78, 90, 107, 67.15f, 98.55f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(14, 83, GAP);
        var result = (List<?>) method.invoke(null, page(246, true, true, false),
                page(219, true, true, false), WIDTH, HEIGHT, List.of(owner, slash), List.of(staff));
        org.junit.Assert.assertEquals(List.of(slash), result);
    }

    private static byte[] ruled(int paper) {
        return page(paper, true, true, false, true);
    }

    private static boolean owns(byte[] prepared, byte[] original) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object possibleSlash = constructor.newInstance(202, 67, 88, 45, 60, 77.45f, 52.64f);
        Object halfNote = constructor.newInstance(317, 56, 78, 90, 107, 67.15f, 98.55f);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("broadStemSlash",
                byte[].class, byte[].class, int.class, int.class, component, component, float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, prepared, original, WIDTH, HEIGHT,
                possibleSlash, halfNote, GAP);
    }

    private static byte[] page(int paper, boolean slash, boolean cap, boolean chord) {
        return page(paper, slash, cap, chord, false);
    }

    private static byte[] page(int paper, boolean slash, boolean cap, boolean chord, boolean lowerRule) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) paper);
        int first = lowerRule ? 3 : 14;
        for (int line = first; line <= first + 68; line += 17) {
            int thickness = lowerRule ? 5 : 2;
            Arrays.fill(ink, line * WIDTH, (line + thickness) * WIDTH, (byte) 25);
        }
        for (int y = 90; y <= 107; y++) {
            for (int x = 56; x <= 78; x++) {
                double across = (x - 67) / 11f;
                double down = (y - 98.5 + (x - 67) * .22) / 8f;
                double ellipse = across * across + down * down;
                if (ellipse <= 1 && ellipse >= .39) ink[y * WIDTH + x] = 25;
            }
        }
        Arrays.fill(ink, 98 * WIDTH + 50, 98 * WIDTH + 85, (byte) 25);
        for (int y = cap ? 40 : 47; y <= 98; y++) {
            Arrays.fill(ink, y * WIDTH + 76, y * WIDTH + 79, (byte) 25);
        }
        if (slash) {
            for (int x = 67; x <= 88; x++) {
                int bottom = 60 - Math.round((x - 67) * .35f);
                for (int y = bottom - 9; y <= bottom; y++) ink[y * WIDTH + x] = 25;
            }
        }
        if (chord) {
            for (int y = 46; y <= 59; y++) {
                for (int x = 57; x <= 77; x++) {
                    double across = (x - 67) / 10f;
                    double down = (y - 52 + (x - 67) * .2) / 7f;
                    if (across * across + down * down <= 1) ink[y * WIDTH + x] = 25;
                }
            }
        }
        return ink;
    }
}
