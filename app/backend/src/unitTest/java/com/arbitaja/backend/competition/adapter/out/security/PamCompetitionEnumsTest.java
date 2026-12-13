package com.arbitaja.backend.competition.adapter.out.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** The PAM gateway adapters map these enums by name, so a typo must fail the build, not a request. */
class PamCompetitionEnumsTest {

    @Test
    void everyPermissionCodeExistsInPam() {
        Arrays.stream(CompetitionPermissionCode.values()).forEach(code ->
            assertDoesNotThrow(() -> PermissionCode.valueOf(code.name()), code.name() + " is not a PAM PermissionCode"));
    }

    @Test
    void everyAuditActionExistsInPam() {
        Arrays.stream(CompetitionAuditAction.values()).forEach(action ->
            assertDoesNotThrow(() -> AuditAction.valueOf(action.name()), action.name() + " is not a PAM AuditAction"));
    }
}
