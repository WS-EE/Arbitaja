package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.UpdateUserUseCase;
import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.out.session.UserSessionsPort;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.school.SchoolRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.security.PasswordEncoderPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UpdateUserServiceTest {

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private com.arbitaja.backend.pam.core.port.out.user.SignupUserRepositoryPort signupUserRepository;

    @Mock
    private SchoolRepositoryPort schoolRepository;

    @Mock
    private PersonalDataRepositoryPort personalDataRepository;

    @Mock
    private PasswordEncoderPort passwordEncoder;

    @Mock
    private UserRoleRepositoryPort userRoleRepository;

    @Mock
    private com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort apiKeyRepository;

    @Mock
    private AccessAdministrationRules rules;

    @Mock
    private AuditTrail auditTrail;

    @Mock
    private CurrentActor currentActor;

    @Mock
    private SessionPermissions sessionPermissions;

    @Mock
    private UserSessionsPort userSessions;

    @Mock
    private CompetitionScopePort competitionScope;

    @org.mockito.Spy
    private java.time.Clock clock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-13T10:00:00Z"), java.time.ZoneOffset.UTC);

    @InjectMocks
    private UpdateUserService updateUserService;

    private static final CurrentActor.Actor ADMIN = new CurrentActor.Actor(1, "admin");
    private static final CurrentActor.Actor ALICE = new CurrentActor.Actor(2, "alice");

    @BeforeEach
    void actorIsAdminUnlessSaidOtherwise() {
        lenient().when(currentActor.require()).thenReturn(ADMIN);
        lenient().when(sessionPermissions.keysOf(ADMIN.id(), null)).thenReturn(Set.of("MANAGE_USERS"));
    }

    private void actingAs(CurrentActor.Actor actor, boolean manageUsers) {
        when(currentActor.require()).thenReturn(actor);
        lenient().when(sessionPermissions.keysOf(actor.id(), null))
            .thenReturn(manageUsers ? Set.of("MANAGE_USERS") : Set.of());
    }

    private static UpdateUserUseCase.UpdateUserCommand profile(int userId, String username) {
        return UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(userId).username(username).fullName("Name").email("x@example.com").build();
    }

    private static User user(int id, String username) {
        return User.builder().id(id).username(username).saltedPassword("old-hash")
            .personalData(PersonalData.builder().fullName("Old").email("old@example.com").build())
            .build();
    }

    private void savesPassThrough(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        lenient().when(personalDataRepository.save(any(PersonalData.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(userRepository.save(user)).thenReturn(user);
    }

    private List<AuditAction> auditedActions() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<AuditEvent.AuditEventBuilder> captor = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail, atLeastOnce()).record(captor.capture());
        return captor.getAllValues().stream().map(b -> b.build().getAction()).toList();
    }

    // --- Profile ---

    @Test
    void updateUserProfileUpdatesFieldsAndPersists() {
        User user = user(2, "alice");
        actingAs(ALICE, false);
        savesPassThrough(user);
        when(schoolRepository.findById(4)).thenReturn(Optional.of(School.builder().id(4).name("School").build()));
        UpdateUserUseCase.UpdateUserCommand command = profile(2, "alice");
        command.setFullName("New Name");
        command.setSchoolId(4);

        User result = updateUserService.updateUserProfile(command);

        assertEquals("New Name", result.getPersonalData().getFullName());
        assertEquals(4, result.getPersonalData().getSchool().getId());
        assertNotNull(result.getPersonalData().getCreatedAt());
        verify(userSessions, never()).endSessionsOf(anyString());
    }

    @Test
    void updateUserProfileThrowsWhenNotAuthorized() {
        actingAs(ALICE, false);
        when(userRepository.findById(5)).thenReturn(Optional.of(user(5, "owner")));

        assertThrows(ForbiddenException.class, () -> updateUserService.updateUserProfile(profile(5, "owner")));
        verify(userRepository, never()).save(any());
    }

    @Test
    void changingSomeoneStrongerIsRefusedEvenWithManageUsers() {
        actingAs(ALICE, true);
        when(userRepository.findById(1)).thenReturn(Optional.of(user(1, "admin")));
        doThrow(ForbiddenException.outranked("change", "admin", List.of("ASSIGN_ROLES")))
            .when(rules).assertActorOutranks(ALICE, 1, "admin", "change");

        assertThrows(ForbiddenException.class, () -> updateUserService.updateUserProfile(profile(1, "hijacked")));
        verify(userRepository, never()).save(any());
    }

    @Test
    void renamingSomeoneElseIsAuditedAndEndsTheirSessions() {
        actingAs(ADMIN, true);
        User bob = user(7, "bob");
        savesPassThrough(bob);

        updateUserService.updateUserProfile(profile(7, "robert"));

        verify(rules).assertActorOutranks(ADMIN, 7, "bob", "change");
        assertTrue(auditedActions().contains(AuditAction.USER_RENAMED));
        verify(userSessions).endSessionsOf("bob");
    }

    @Test
    void renamingYourselfKeepsYourSession() {
        actingAs(ALICE, false);
        savesPassThrough(user(2, "alice"));

        updateUserService.updateUserProfile(profile(2, "alicia"));

        assertTrue(auditedActions().contains(AuditAction.USER_RENAMED));
        verify(userSessions, never()).endSessionsOf(anyString());
        verify(rules, never()).assertActorOutranks(any(), any(), any(), any());
    }

    @Test
    void turningOffSomeonesLoginEndsTheirSessions() {
        actingAs(ADMIN, true);
        User bob = user(7, "bob");
        savesPassThrough(bob);
        UpdateUserUseCase.UpdateUserCommand command = profile(7, "bob");
        command.setLoginEnabled(false);

        updateUserService.updateUserProfile(command);

        assertTrue(auditedActions().contains(AuditAction.USER_LOGIN_DISABLED));
        verify(rules).assertNotLockedOut();
        verify(userSessions).endSessionsOf("bob");
    }

    @Test
    void turningOffYourOwnLoginNeedsManageUsers() {
        actingAs(ALICE, false);
        savesPassThrough(user(2, "alice"));
        UpdateUserUseCase.UpdateUserCommand command = profile(2, "alice");
        command.setLoginEnabled(false);

        assertThrows(ForbiddenException.class, () -> updateUserService.updateUserProfile(command));
    }

    // --- Email (spec 0038) ---

    private static UpdateUserUseCase.UpdateUserCommand withEmail(int userId, String username, String email) {
        UpdateUserUseCase.UpdateUserCommand command = profile(userId, username);
        command.setEmail(email);
        return command;
    }

    @Test
    void yourOwnEmailCantChangeWhileItIsAnUnlinkedCompetitors() {
        actingAs(ALICE, true);
        when(userRepository.findById(2)).thenReturn(Optional.of(user(2, "alice")));
        when(competitionScope.findUnlinkedCompetitorWithEmailOf(2))
            .thenReturn(Optional.of(new CompetitionScopePort.UnlinkedCompetitor("Alice A", "Cooking 2026")));

        EntityInUseException refused = assertThrows(EntityInUseException.class,
            () -> updateUserService.updateUserProfile(withEmail(2, "alice", "new@example.com")));

        assertEquals("Your email is the email of competitor 'Alice A' in 'Cooking 2026'. Ask someone who manages"
            + " competitors to link you to the competitor, or someone who manages users to change your email.",
            refused.getMessage());
        verify(personalDataRepository, never()).save(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void yourOwnEmailChangesAndIsAuditedWhenNoCompetitorHasIt() {
        actingAs(ALICE, false);
        savesPassThrough(user(2, "alice"));

        User result = updateUserService.updateUserProfile(withEmail(2, "alice", "new@example.com"));

        assertEquals("new@example.com", result.getPersonalData().getEmail());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<AuditEvent.AuditEventBuilder> captor = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(captor.capture());
        AuditEvent event = captor.getValue().build();
        assertEquals(AuditAction.USER_EMAIL_CHANGED, event.getAction());
        assertEquals("old@example.com", event.getDetails().get("old_email"));
        assertEquals("new@example.com", event.getDetails().get("email"));
        assertEquals("alice", event.getDetails().get("username"));
    }

    @Test
    void keepingYourEmailSavesTheOtherFieldsWithoutTheCompetitorLookup() {
        actingAs(ALICE, false);
        savesPassThrough(user(2, "alice"));
        UpdateUserUseCase.UpdateUserCommand command = withEmail(2, "alice", " OLD@example.com ");
        command.setFullName("New Name");

        User result = updateUserService.updateUserProfile(command);

        assertEquals("New Name", result.getPersonalData().getFullName());
        verify(competitionScope, never()).findUnlinkedCompetitorWithEmailOf(any());
        verify(auditTrail, never()).record(any());
    }

    @Test
    void someoneWhoOutranksYouCanChangeYourEmail() {
        actingAs(ADMIN, true);
        savesPassThrough(user(7, "bob"));

        updateUserService.updateUserProfile(withEmail(7, "bob", "bob@example.com"));

        verify(rules).assertActorOutranks(ADMIN, 7, "bob", "change");
        verify(competitionScope, never()).findUnlinkedCompetitorWithEmailOf(any());
        assertEquals(List.of(AuditAction.USER_EMAIL_CHANGED), auditedActions());
    }

    // --- Password ---

    private static UpdateUserUseCase.ChangePasswordCommand password(int userId, String oldPassword, String newPassword) {
        return UpdateUserUseCase.ChangePasswordCommand.builder()
            .userId(userId).oldPassword(oldPassword).newPassword(newPassword).build();
    }

    @Test
    void changePasswordVerifiesOldPasswordAndSavesEncodedNewPassword() {
        actingAs(ALICE, false);
        User alice = user(2, "alice");
        when(userRepository.findById(2)).thenReturn(Optional.of(alice));
        when(passwordEncoder.matches("old", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        updateUserService.changePassword(password(2, "old", "new-password"));

        assertEquals("new-hash", alice.getSaltedPassword());
        verify(userRepository).save(alice);
        assertEquals(List.of(AuditAction.USER_PASSWORD_CHANGED), auditedActions());
        verify(userSessions, never()).endSessionsOf(anyString());
    }

    @Test
    void changePasswordThrowsWhenOldPasswordInvalid() {
        actingAs(ALICE, false);
        when(userRepository.findById(2)).thenReturn(Optional.of(user(2, "alice")));
        when(passwordEncoder.matches("wrong", "old-hash")).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
            () -> updateUserService.changePassword(password(2, "wrong", "new-password")));
    }

    @Test
    void yourOwnPasswordNeedsTheOldOneEvenWithManageUsers() {
        actingAs(ADMIN, true);
        when(userRepository.findById(1)).thenReturn(Optional.of(user(1, "admin")));

        assertThrows(IllegalArgumentException.class,
            () -> updateUserService.changePassword(password(1, null, "new-password")));
        verify(userRepository, never()).save(any());
    }

    @Test
    void shortNewPasswordIsRefused() {
        actingAs(ALICE, false);
        when(userRepository.findById(2)).thenReturn(Optional.of(user(2, "alice")));
        when(passwordEncoder.matches("old", "old-hash")).thenReturn(true);

        var ex = assertThrows(IllegalArgumentException.class,
            () -> updateUserService.changePassword(password(2, "old", "1234567")));
        assertTrue(ex.getMessage().contains("at least 8"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void resettingSomeoneElsesPasswordIsCheckedAuditedAndEndsTheirSessions() {
        actingAs(ADMIN, true);
        User bob = user(7, "bob");
        when(userRepository.findById(7)).thenReturn(Optional.of(bob));
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        updateUserService.changePassword(password(7, null, "new-password"));

        verify(rules).assertActorOutranks(ADMIN, 7, "bob", "reset the password of");
        assertEquals(List.of(AuditAction.USER_PASSWORD_RESET), auditedActions());
        verify(userSessions).endSessionsOf("bob");
    }

    @Test
    void resettingAStrongerUsersPasswordIsRefused() {
        actingAs(ALICE, true);
        when(userRepository.findById(1)).thenReturn(Optional.of(user(1, "admin")));
        doThrow(ForbiddenException.outranked("reset the password of", "admin", List.of("ASSIGN_ROLES")))
            .when(rules).assertActorOutranks(eq(ALICE), eq(1), eq("admin"), anyString());

        assertThrows(ForbiddenException.class,
            () -> updateUserService.changePassword(password(1, null, "new-password")));
        verify(userRepository, never()).save(any());
        verify(userSessions, never()).endSessionsOf(anyString());
    }

    @Test
    void resettingWithoutManageUsersIsRefused() {
        actingAs(ALICE, false);
        when(userRepository.findById(7)).thenReturn(Optional.of(user(7, "bob")));

        assertThrows(ForbiddenException.class,
            () -> updateUserService.changePassword(password(7, null, "new-password")));
    }

    // --- Delete ---

    @Test
    void deletingAStrongerUserIsRefused() {
        actingAs(ALICE, true);
        when(userRepository.findById(1)).thenReturn(Optional.of(user(1, "admin")));
        doThrow(ForbiddenException.outranked("delete", "admin", List.of("ASSIGN_ROLES")))
            .when(rules).assertActorOutranks(ALICE, 1, "admin", "delete");

        assertThrows(ForbiddenException.class, () -> updateUserService.deleteUser(1));
        verify(userRepository, never()).delete(any());
    }

    @Test
    void deleteUserThrowsWhenMissing() {
        when(userRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> updateUserService.deleteUser(99));
    }

    @Test
    void deleteUserDeletesUserWithNoDependents() {
        User user = User.builder().id(7).username("bob").saltedPassword("hash").build();
        when(userRepository.findById(7)).thenReturn(Optional.of(user));
        when(userRepository.findOrganizedCompetitionNames(7)).thenReturn(java.util.List.of());
        when(userRepository.hasRecordedScores(7)).thenReturn(false);

        updateUserService.deleteUser(7);

        verify(userRoleRepository).clearGrantor(7);
        verify(apiKeyRepository).deleteKeysOfUser(7);
        verify(userRepository).delete(user);
        verify(rules).assertNotLockedOut();
        verify(rules).assertActorOutranks(ADMIN, 7, "bob", "delete");
        verify(userSessions).endSessionsOf("bob");
    }

    @Test
    void deleteUserRefusesWhenNobodyCouldAssignAndManageRolesAfterwards() {
        User user = User.builder().id(7).username("bob").saltedPassword("hash").build();
        when(userRepository.findById(7)).thenReturn(Optional.of(user));
        when(userRepository.findOrganizedCompetitionNames(7)).thenReturn(java.util.List.of());
        when(userRepository.hasRecordedScores(7)).thenReturn(false);
        org.mockito.Mockito.doThrow(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.lockOut())
            .when(rules).assertNotLockedOut();

        assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> updateUserService.deleteUser(7));
    }

    @Test
    void deleteUserRefusesWhenUserOrganizesCompetitions() {
        when(userRepository.findById(7)).thenReturn(Optional.of(User.builder().id(7).username("bob").saltedPassword("hash").build()));
        when(userRepository.findOrganizedCompetitionNames(7)).thenReturn(java.util.List.of("Spring Cup", "Autumn Cup"));

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> updateUserService.deleteUser(7));

        assertTrue(ex.getMessage().contains("Spring Cup, Autumn Cup"));
        verify(userRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void deleteUserRefusesWhenUserRecordedScores() {
        when(userRepository.findById(7)).thenReturn(Optional.of(User.builder().id(7).username("bob").saltedPassword("hash").build()));
        when(userRepository.findOrganizedCompetitionNames(7)).thenReturn(java.util.List.of());
        when(userRepository.hasRecordedScores(7)).thenReturn(true);

        assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> updateUserService.deleteUser(7));
        verify(userRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void deletingSomeoneElseNeedsManageUsersInTheService() {
        actingAs(ALICE, false);
        when(userRepository.findById(7)).thenReturn(Optional.of(user(7, "bob")));

        assertThrows(ForbiddenException.class, () -> updateUserService.deleteUser(7));
        verify(userRepository, never()).delete(any());
    }

    @Test
    void deletingYourselfNeedsManageUsersToo() {
        actingAs(ALICE, false);
        when(userRepository.findById(2)).thenReturn(Optional.of(user(2, "alice")));

        assertThrows(ForbiddenException.class, () -> updateUserService.deleteUser(2));
        verify(userRepository, never()).delete(any());
    }

    @Test
    void anAgentsAccountIsNotDeletedFromTheUsersPage() {
        when(userRepository.findById(7)).thenReturn(Optional.of(user(7, "agent-3-lab")));
        when(userRepository.findAgentOfAccount(7))
            .thenReturn(Optional.of(new UserRepositoryPort.AgentRef("lab", "Spring Cup")));

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> updateUserService.deleteUser(7));

        assertEquals("User 'agent-3-lab' is the account of scoring agent 'lab' in competition 'Spring Cup'. "
            + "Delete the agent on the competition admin page instead.", ex.getMessage());
        verify(apiKeyRepository, never()).deleteKeysOfUser(any());
        verify(userRepository, never()).delete(any());
    }

    @Test
    void anAgentsAccountIsNotRenamedFromTheUsersPage() {
        savesPassThrough(user(7, "agent-3-lab"));
        when(userRepository.findAgentOfAccount(7))
            .thenReturn(Optional.of(new UserRepositoryPort.AgentRef("lab", "Spring Cup")));

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> updateUserService.updateUserProfile(profile(7, "renamed")));

        assertTrue(ex.getMessage().endsWith("Rename the agent instead."));
        verify(userRepository, never()).save(any());
    }

    @Test
    void anAgentsAccountKeepsOtherFieldsEditable() {
        savesPassThrough(user(7, "agent-3-lab"));

        updateUserService.updateUserProfile(profile(7, "agent-3-lab"));

        verify(userRepository, never()).findAgentOfAccount(any());
        verify(userRepository).save(any());
    }

    @Test
    void renamingToANamePendingSignupHasIsRefused() {
        savesPassThrough(user(7, "bob"));
        when(signupUserRepository.findByUsername("pending"))
            .thenReturn(Optional.of(com.arbitaja.backend.pam.core.domain.model.SignupUser.builder().id(3)
                .username("pending").saltedPassword("hash")
                .personalData(PersonalData.builder().fullName("P").email("p@example.com").build()).build()));

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException.class,
            () -> updateUserService.updateUserProfile(profile(7, "pending")));

        assertEquals("User with username already exists: pending", ex.getMessage());
        verify(userRepository, never()).save(any());
    }
}
