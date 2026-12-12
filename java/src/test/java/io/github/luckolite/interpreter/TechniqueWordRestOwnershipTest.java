package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TechniqueWordRestOwnershipTest {
    private static final int WIDTH = 200;
    private static final int HEIGHT = 140;
    private static final PlayingTechniqueDetector.Word CAPTION =
            new PlayingTechniqueDetector.Word("slap", .2f, .5f, .7f, .8f);

    @Test
    public void removesOnlyTheFullyContainedCaptionAlias() {
        byte[] ink = caption();
        var alias = eighthAt(104, 91, 20);
        var genuineRest = eighthAt(104, 61, 19);
        var input = score(alias, genuineRest);
        var result = TechniqueWordRestOwnership.remove(
                input, List.of(CAPTION), ink, ink.clone(), WIDTH, HEIGHT);
        assertEquals(List.of(genuineRest), result.rests());
    }

    @Test
    public void missingLetterAndSeparateOverlappingRestArePreserved() {
        byte[] ink = caption();
        byte[] partial = ink.clone();
        rectangle(partial, 49, 81, (byte) 255);
        var alias = eighthAt(104, 91, 20);
        var input = score(alias);
        assertSame(input, TechniqueWordRestOwnership.remove(
                input, List.of(CAPTION), ink, partial, WIDTH, HEIGHT));

        byte[] restBesidesWord = ink.clone();
        rectangle(restBesidesWord, 123, 81, (byte) 0);
        var separateRest = score(eighthAt(127, 91, 20));
        assertSame(separateRest, TechniqueWordRestOwnership.remove(
                separateRest, List.of(CAPTION), restBesidesWord, restBesidesWord.clone(), WIDTH, HEIGHT));
    }

    private static ScorePageInterpretation score(ScoreRestEvent... rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .2f, .65f)),
                List.of(), 1, List.of(), List.of(), List.of(), List.of(rests));
    }

    private static ScoreRestEvent eighthAt(int x, int y, int height) {
        return new ScoreRestEvent(0, (x / (float) WIDTH - .1f) / .8f, y / (float) HEIGHT,
                height / (float) HEIGHT, 0, 1, .5);
    }

    private static byte[] caption() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[] {49, 65, 82, 100}) rectangle(ink, x, 81, (byte) 0);
        return ink;
    }

    private static void rectangle(byte[] ink, int left, int top, byte value) {
        for (int y = top; y < top + 20; y++)
            Arrays.fill(ink, y * WIDTH + left, y * WIDTH + left + 8, value);
    }
}
