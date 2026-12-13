package com.arbitaja.backend.scoring.core.domain.model.check;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceholdersTest {

    @Test
    void fillsEveryPlaceholderAndKeepsTheRest() {
        assertEquals(Optional.of("10.0.7.10"), Placeholders.fill("10.0.{{team}}.10", Map.of("team", "7")));
        assertEquals(Optional.of("jump-7.ws.ee:team7"),
            Placeholders.fill("jump-{{ team }}.ws.ee:team{{team}}", Map.of("team", "7")));
        assertEquals(Optional.of("no placeholders"), Placeholders.fill("no placeholders", Map.of()));
    }

    @Test
    void aMissingVariableFillsNothingAndIsNamed() {
        assertTrue(Placeholders.fill("www.{{domain}}", Map.of("team", "7")).isEmpty());
        assertEquals(List.of("domain", "zone"),
            List.copyOf(Placeholders.missing("{{domain}}.{{zone}}.{{team}}", Map.of("team", "7"))));
    }

    @Test
    void onlyPlainNamesArePlaceholders() {
        // Expressions and capitals aren't placeholders, so they stay as written.
        assertEquals(Optional.of("{{team + 1}} {{Team}}"), Placeholders.fill("{{team + 1}} {{Team}}", Map.of("team", "7")));
    }

    @Test
    void valuesAreNotReadAsReplacementSyntax() {
        assertEquals(Optional.of("a$1\\b"), Placeholders.fill("{{v}}", Map.of("v", "a$1\\b")));
    }
}
