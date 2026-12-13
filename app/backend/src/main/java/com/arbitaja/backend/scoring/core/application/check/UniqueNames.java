package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.domain.exception.DuplicateEntityException;

import java.util.Collection;
import java.util.Objects;
import java.util.function.Function;

/**
 * Target hosts, scripts and agents are unique by name in their competition (spec 0023): one check for all
 * three (spec 0032). 409 {@code This competition already has a <kind> called '<name>'}.
 */
public final class UniqueNames {

    private UniqueNames() {
    }

    /** Refuses {@code name} if another of {@code existing} (not the one with {@code ownId}) has it. */
    public static <T> void assertFree(Collection<T> existing, Function<T, String> nameOf, Function<T, Integer> idOf,
                                      String kind, String name, Integer ownId) {
        boolean taken = existing.stream()
            .anyMatch(other -> Objects.equals(nameOf.apply(other), name) && !Objects.equals(idOf.apply(other), ownId));
        if (taken) {
            throw DuplicateEntityException.named(kind, name);
        }
    }
}
