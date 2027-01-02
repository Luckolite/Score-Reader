// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.Arrays;

/** Limits a parameterized regression to the analysis stages it exercises. */
final class ScoreMethodLookup {
    private final Class<?>[] stages;

    static ScoreMethodLookup in(Class<?>... stages) {
        return new ScoreMethodLookup(stages);
    }

    private ScoreMethodLookup(Class<?>[] stages) {
        this.stages = stages;
    }

    Method[] getDeclaredMethods() {
        return Arrays.stream(stages)
                .flatMap(stage -> Arrays.stream(stage.getDeclaredMethods()))
                .toArray(Method[]::new);
    }

    Method getDeclaredMethod(String name, Class<?>... parameters) throws NoSuchMethodException {
        for (Class<?> stage : stages) {
            try {
                return stage.getDeclaredMethod(name, parameters);
            } catch (NoSuchMethodException missing) {
                // Only one stage owns the requested overload.
            }
        }
        throw new NoSuchMethodException(name + Arrays.toString(parameters));
    }
}
