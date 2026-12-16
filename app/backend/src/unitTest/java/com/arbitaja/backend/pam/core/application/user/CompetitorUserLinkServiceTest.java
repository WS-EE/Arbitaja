package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.CompetitorUserLinkUseCase.LinkedUser;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompetitorUserLinkServiceTest {

    @Mock private UserRepositoryPort userRepository;
    @Mock private CurrentActor currentActor;
    @Mock private SessionPermissions sessionPermissions;
    @Mock private AccessAdministrationRules rules;
    @Mock private AuditTrail auditTrail;

    @InjectMocks
    private CompetitorUserLinkService service;

    private static final CurrentActor.Actor ACTOR = new CurrentActor.Actor(1, "clerk");
    private static final LinkedUser JUDGE = new LinkedUser(50, "judge", "Judge Kask", "judge@example.com", null);

    @BeforeEach
    void actor() {
        org.mockito.Mockito.lenient().when(currentActor.require()).thenReturn(ACTOR);
    }

    @Test
    void possibleUsersMatchByEmailOrNameOnce() {
        User user = User.builder().id(50).username("judge").saltedPassword("x")
            .personalData(PersonalData.builder().id(500).fullName("Judge Kask").email("judge@example.com").build()).build();
        when(userRepository.findByEmailIgnoreCase("judge@example.com")).thenReturn(List.of(user));
        when(userRepository.findByFullNameIgnoreCase("Judge Kask")).thenReturn(List.of(user));

        assertEquals(List.of(JUDGE), service.findPossibleUsers(" judge@example.com ", "Judge Kask"));
    }

    @Test
    void agentAccountsAreNoPossibleUsers() {
        User agent = User.builder().id(60).username("agent-1-builtin").saltedPassword("x")
            .personalData(PersonalData.builder().id(600).fullName("Server Built-in Agent (Final)").email("").build()).build();
        when(userRepository.findByFullNameIgnoreCase("Server Built-in Agent (Final)")).thenReturn(List.of(agent));
        when(userRepository.findAgentOfAccount(60))
            .thenReturn(Optional.of(new UserRepositoryPort.AgentRef("Server Built-in Agent", "Final")));

        assertEquals(List.of(), service.findPossibleUsers(null, "Server Built-in Agent (Final)"));
    }

    @Test
    void linkingAnAgentsAccountIsRefused() {
        LinkedUser agent = new LinkedUser(60, "agent-1-builtin", null, null, null);
        when(userRepository.findAgentOfAccount(60))
            .thenReturn(Optional.of(new UserRepositoryPort.AgentRef("Server Built-in Agent", "Final")));

        assertEquals(Optional.of("User 'agent-1-builtin' is the account of scoring agent 'Server Built-in Agent' in "
            + "'Final': a competitor can't be linked to an agent"), service.refusalToLink(agent));
        verify(rules, never()).assertActorOutranks(ACTOR, 60, "agent-1-builtin", "link a competitor to");
    }

    @Test
    void linkingNeedsAssignRoles() {
        when(sessionPermissions.keysOf(1, null)).thenReturn(Set.of("MANAGE_COMPETITORS"));

        Optional<String> refusal = service.refusalToLink(JUDGE);

        assertEquals(Optional.of("You can't link a competitor to user 'judge': you need ASSIGN_ROLES"), refusal);
        verify(rules, never()).assertActorOutranks(ACTOR, 50, "judge", "link a competitor to");
    }

    @Test
    void linkingAStrongerUserIsRefused() {
        when(sessionPermissions.keysOf(1, null)).thenReturn(Set.of("ASSIGN_ROLES"));
        doThrow(ForbiddenException.outranked("link a competitor to", "judge", List.of("MANAGE_ROLES")))
            .when(rules).assertActorOutranks(ACTOR, 50, "judge", "link a competitor to");

        assertTrue(service.refusalToLink(JUDGE).orElseThrow().contains("MANAGE_ROLES"));
    }

    @Test
    void linkIsAudited() {
        service.recordLink(JUDGE, 9, "runner");

        ArgumentCaptor<AuditEvent.AuditEventBuilder> event = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(event.capture());
        AuditEvent built = event.getValue().build();
        assertEquals(AuditAction.COMPETITOR_LINKED_TO_USER, built.getAction());
        assertEquals(50, built.getTargetUserId());
        assertEquals("judge", built.getDetails().get("username"));
    }

    @Test
    void unlinkIsAudited() {
        service.recordUnlink(JUDGE, 9, "runner");

        ArgumentCaptor<AuditEvent.AuditEventBuilder> event = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(event.capture());
        assertEquals(AuditAction.COMPETITOR_UNLINKED_FROM_USER, event.getValue().build().getAction());
    }
}
