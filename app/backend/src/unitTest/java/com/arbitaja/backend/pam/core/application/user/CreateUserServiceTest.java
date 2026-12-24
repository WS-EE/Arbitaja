package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.SignupUser;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.domain.model.UserRole;
import com.arbitaja.backend.pam.core.port.in.user.CreateUserUseCase;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.school.SchoolRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.security.PasswordEncoderPort;
import com.arbitaja.backend.pam.core.port.out.user.SignupUserRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateUserServiceTest {

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private SignupUserRepositoryPort signupUserRepository;

    @Mock
    private RoleRepositoryPort roleRepository;

    @Mock
    private SchoolRepositoryPort schoolRepository;

    @Mock
    private PersonalDataRepositoryPort personalDataRepository;

    @Mock
    private UserRoleRepositoryPort userRoleRepository;

    @Mock
    private SeparationOfDuties separationOfDuties;

    @Mock
    private PasswordEncoderPort passwordEncoder;

    @Mock
    private com.arbitaja.backend.pam.core.application.audit.AuditTrail auditTrail;

    @org.mockito.Spy
    private java.time.Clock clock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-13T10:00:00Z"), java.time.ZoneOffset.UTC);

    @InjectMocks
    private CreateUserService createUserService;

    @Test
    void signupUserCreatesSignupEntryWithEncodedPassword() {
        CreateUserUseCase.SignupCommand command = CreateUserUseCase.SignupCommand.builder()
            .username("alice")
            .password("password")
            .fullName("Alice")
            .email("alice@example.com")
            .schoolId(3)
            .build();

        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(schoolRepository.findById(3)).thenReturn(Optional.of(School.builder().id(3).name("School").build()));
        when(passwordEncoder.encode("password")).thenReturn("encoded");
        when(signupUserRepository.save(any(SignupUser.class))).thenAnswer(inv -> inv.getArgument(0));

        SignupUser result = createUserService.signupUser(command);

        assertEquals("alice", result.getUsername());
        assertEquals("encoded", result.getSaltedPassword());
        assertEquals("alice@example.com", result.getPersonalData().getEmail());
        verify(signupUserRepository).save(any(SignupUser.class));
    }

    @Test
    void signupUserThrowsWhenUsernameAlreadyTaken() {
        CreateUserUseCase.SignupCommand command = CreateUserUseCase.SignupCommand.builder()
            .username("taken")
            .password("password")
            .fullName("Taken")
            .email("taken@example.com")
            .build();

        when(userRepository.existsByUsername("taken")).thenReturn(true);

        assertThrows(DuplicateEntityException.class, () -> createUserService.signupUser(command));
    }

    @Test
    void approveSignupUserCreatesRealUserAssignsDefaultRoleAndDeletesSignup() {
        SignupUser signupUser = SignupUser.builder()
            .id(10)
            .username("pending")
            .saltedPassword("hashed")
            .personalData(PersonalData.builder().fullName("Pending").email("pending@example.com").build())
            .build();

        Role userRole = Role.builder().id(2).name("user").build();
        PersonalData savedPersonal = PersonalData.builder().id(5).fullName("Approved").email("approved@example.com").build();
        User firstSave = User.builder().id(20).username("approved").saltedPassword("hashed").personalData(savedPersonal).build();
        User secondSave = User.builder().id(20).username("approved").saltedPassword("hashed").personalData(savedPersonal).build();

        CreateUserUseCase.ApproveSignupCommand command = CreateUserUseCase.ApproveSignupCommand.builder()
            .signupUserId(10)
            .username("approved")
            .fullName("Approved")
            .email("approved@example.com")
            .build();

        when(signupUserRepository.findById(10)).thenReturn(Optional.of(signupUser));
        when(personalDataRepository.save(any(PersonalData.class))).thenReturn(savedPersonal);
        when(userRepository.save(any(User.class))).thenReturn(firstSave, secondSave);
        when(roleRepository.findDefaultRole()).thenReturn(Optional.of(userRole));
        when(userRoleRepository.saveUserRole(any(UserRole.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User result = createUserService.approveSignupUser(command);

        assertEquals(20, result.getId());
        assertEquals("approved", result.getUsername());
        verify(userRepository, times(2)).save(any(User.class));
        verify(userRoleRepository).saveUserRole(any(UserRole.class));
        verify(separationOfDuties).assertAssignmentsAllowed(20);
        verify(signupUserRepository).delete(signupUser);
    }

    @Test
    void approveSignupUserThrowsWhenSignupMissing() {
        when(signupUserRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () ->
            createUserService.approveSignupUser(CreateUserUseCase.ApproveSignupCommand.builder().signupUserId(404).build())
        );
    }

    private static SignupUser pending(int id) {
        return SignupUser.builder().id(id).username("pending").saltedPassword("hashed")
            .personalData(PersonalData.builder().fullName("Pending").email("p@example.com").build()).build();
    }

    private static CreateUserUseCase.SignupCommand newUser(String username, Integer schoolId) {
        return CreateUserUseCase.SignupCommand.builder().username(username).password("password1")
            .fullName("New").email("new@example.com").schoolId(schoolId).build();
    }

    @Test
    void aNameOnlyAPendingSignupHasIsTakenForADirectlyCreatedUser() {
        when(signupUserRepository.findByUsername("pending"))
            .thenReturn(Optional.of(pending(10)));

        var ex = assertThrows(DuplicateEntityException.class, () -> createUserService.createUser(
            newUser("pending", null)));

        assertEquals("User with username already exists: pending", ex.getMessage());
        verify(userRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void approvingUnderANameAUserHasIsRefused() {
        SignupUser signupUser = pending(10);
        when(signupUserRepository.findById(10)).thenReturn(Optional.of(signupUser));
        when(userRepository.existsByUsername("taken")).thenReturn(true);

        assertThrows(DuplicateEntityException.class, () -> createUserService.approveSignupUser(
            CreateUserUseCase.ApproveSignupCommand.builder().signupUserId(10).username("taken").build()));
        verify(signupUserRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void approvingUnderItsOwnNameIgnoresTheSignupItself() {
        SignupUser signupUser = pending(10);
        when(signupUserRepository.findById(10)).thenReturn(Optional.of(signupUser));
        when(signupUserRepository.findByUsername("pending")).thenReturn(Optional.of(signupUser));
        when(personalDataRepository.save(any(PersonalData.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roleRepository.findDefaultRole()).thenReturn(Optional.of(Role.builder().id(2).name("user").build()));
        when(userRoleRepository.saveUserRole(any(UserRole.class))).thenAnswer(inv -> inv.getArgument(0));

        assertEquals("pending", createUserService.approveSignupUser(
            CreateUserUseCase.ApproveSignupCommand.builder().signupUserId(10).build()).getUsername());
    }

    @Test
    void creatingAUserWithAnUnknownSchoolIs404() {
        when(schoolRepository.findById(99)).thenReturn(Optional.empty());

        var ex = assertThrows(EntityNotFoundException.class, () -> createUserService.createUser(
            newUser("new", 99)));

        assertEquals("School not found with id: 99", ex.getMessage());
    }

    @Test
    void decliningASignupIsAudited() {
        SignupUser signupUser = pending(10);
        when(signupUserRepository.findById(10)).thenReturn(Optional.of(signupUser));

        createUserService.declineSignupUser(10);

        var captor = org.mockito.ArgumentCaptor.forClass(
            com.arbitaja.backend.pam.core.domain.model.AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(captor.capture());
        var event = captor.getValue().build();
        assertEquals(com.arbitaja.backend.pam.core.domain.enums.AuditAction.SIGNUP_DECLINED, event.getAction());
        assertEquals(java.util.Map.of("username", "pending", "email", "p@example.com"), event.getDetails());
        verify(signupUserRepository).delete(signupUser);
    }
}
