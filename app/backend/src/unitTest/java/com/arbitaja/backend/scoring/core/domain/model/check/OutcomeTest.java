package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OutcomeTest {

    @Test
    void passGivesTheTotalFailZeroAndErrorNothing() {
        assertEquals(2.5, Outcome.PASS.points(2.5));
        assertEquals(0.0, Outcome.FAIL.points(2.5));
        assertNull(Outcome.ERROR.points(2.5));
    }

    @Test
    void unknownOutcomesAreRefused() {
        assertThrows(ValidationException.class, () -> Outcome.of("partial"));
        assertEquals(Outcome.ERROR, Outcome.of("error"));
    }

    @Test
    void outputIsCutTo4KbWithoutBreakingACharacter() {
        String text = "ä".repeat(3000); // 6000 bytes
        String cut = CheckRun.cut(text);
        assertEquals(2048, cut.length());
        assertEquals("short", CheckRun.cut("short"));
    }

    @Test
    void outputReplacesNulBeforeEnforcingTheUtf8Limit() {
        assertNull(CheckRun.cut(null));
        assertEquals("a\uFFFDb\uFFFD", CheckRun.cut("a\0b\0"));
        String prefix = "x".repeat(4093);
        assertEquals(prefix + "\uFFFD", CheckRun.cut(prefix + "\0y"));
        assertEquals(prefix + "y", CheckRun.cut(prefix + "y\0"));
    }
}
