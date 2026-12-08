package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.UpdateUserUseCase;
import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.school.SchoolRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.security.PasswordEncoderPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UpdateUserServiceTest {

    @Mock
    private UserRepositoryPort userRepository;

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

    @InjectMocks
    private UpdateUserService updateUserService;

    @Test
    void updateUserProfileUpdatesFieldsAndPersists() {
        User user = User.builder()
            .id(6)
            .username("old")
            .saltedPassword("hash")
            .personalData(PersonalData.builder().fullName("Old Name").email("old@example.com").build())
            .build();

        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(6)
            .username("new")
            .fullName("New Name")
            .email("new@example.com")
            .schoolId(4)
            .build();

        when(userRepository.findById(6)).thenReturn(Optional.of(user));
        when(schoolRepository.findById(4)).thenReturn(Optional.of(School.builder().id(4).name("School").build()));
        when(personalDataRepository.save(any(PersonalData.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(user)).thenReturn(user);

        User result = updateUserService.updateUserProfile(command, "old", false);

        assertEquals("new", result.getUsername());
        assertEquals("New Name", result.getPersonalData().getFullName());
        assertEquals(4, result.getPersonalData().getSchool().getId());
        assertNotNull(result.getPersonalData().getCreatedAt());
    }

    @Test
    void updateUserProfileThrowsWhenNotAuthorized() {
        User user = User.builder().id(1).username("owner").saltedPassword("h").build();
        when(userRepository.findById(1)).thenReturn(Optional.of(user));

        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(1)
            .username("owner")
            .fullName("Owner")
            .email("owner@example.com")
            .build();

        assertThrows(ForbiddenException.class, () -> updateUserService.updateUserProfile(command, "other", false));
    }

    @Test
    void changePasswordVerifiesOldPasswordAndSavesEncodedNewPassword() {
        User user = User.builder().id(2).username("alice").saltedPassword("old-hash").build();
        UpdateUserUseCase.ChangePasswordCommand command = UpdateUserUseCase.ChangePasswordCommand.builder()
            .userId(2)
            .oldPassword("old")
            .newPassword("new")
            .build();

        when(userRepository.findById(2)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("old", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("new")).thenReturn("new-hash");

        boolean changed = updateUserService.changePassword(command, "alice");

        assertTrue(changed);
        assertEquals("new-hash", user.getSaltedPassword());
        verify(userRepository).save(user);
    }

    @Test
    void changePasswordThrowsWhenOldPasswordInvalid() {
        User user = User.builder().id(3).username("alice").saltedPassword("old-hash").build();
        UpdateUserUseCase.ChangePasswordCommand command = UpdateUserUseCase.ChangePasswordCommand.builder()
            .userId(3)
            .oldPassword("wrong")
            .newPassword("new")
            .build();

        when(userRepository.findById(3)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "old-hash")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> updateUserService.changePassword(command, "alice"));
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
}
