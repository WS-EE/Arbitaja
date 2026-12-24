package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.*;
import com.arbitaja.backend.pam.core.port.in.user.CreateUserUseCase;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.school.SchoolRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.security.PasswordEncoderPort;
import com.arbitaja.backend.pam.core.port.out.user.SignupUserRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

/**
 * Application service implementing user creation use cases.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class CreateUserService implements CreateUserUseCase {

    private static final String DEFAULT_USER_ROLE = Role.DEFAULT_ROLE_NAME;

    private final UserRepositoryPort userRepository;
    private final SignupUserRepositoryPort signupUserRepository;
    private final RoleRepositoryPort roleRepository;
    private final SchoolRepositoryPort schoolRepository;
    private final PersonalDataRepositoryPort personalDataRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final AuditTrail auditTrail;
    private final SeparationOfDuties separationOfDuties;
    private final Clock clock;

    @Override
    @Transactional
    public SignupUser signupUser(@NonNull SignupCommand command) {
        log.info("Processing signup for username: {}", command.getUsername());
        Passwords.checkNewPassword(command.getPassword());
        Usernames.assertFree(userRepository, signupUserRepository, command.getUsername(), null);

        PersonalData personalData = newPersonalData(command.getFullName(), command.getEmail(),
            schoolOrNull(command.getSchoolId()));
        SignupUser signupUser = SignupUser.builder()
            .username(command.getUsername())
            .saltedPassword(passwordEncoder.encode(command.getPassword()))
            .personalData(personalData)
            .createdAt(clock.instant())
            .build();

        log.info("Creating signup user: {}", command.getUsername());
        return signupUserRepository.save(signupUser);
    }

    @Override
    @Transactional
    public User approveSignupUser(@NonNull ApproveSignupCommand command) {
        log.info("Approving signup user with id: {}", command.getSignupUserId());

        SignupUser signupUser = signupUserRepository.findById(command.getSignupUserId())
            .orElseThrow(() -> EntityNotFoundException.signupUser(command.getSignupUserId()));
        if (command.getUsername() != null) {
            signupUser.setUsername(command.getUsername());
        }
        // Also with the name unchanged: a user may have been created with it directly before spec 0036.
        Usernames.assertFree(userRepository, signupUserRepository, signupUser.getUsername(), signupUser.getId());

        PersonalData personalData = signupUser.getPersonalData();
        if (command.getFullName() != null) {
            personalData.setFullName(command.getFullName());
        }
        if (command.getEmail() != null) {
            personalData.setEmail(command.getEmail());
        }
        if (command.getSchoolId() != null) {
            personalData.setSchool(schoolOrNull(command.getSchoolId()));
        }
        personalData.setCreatedAt(Timestamp.from(clock.instant()));
        PersonalData savedPersonalData = personalDataRepository.save(personalData);

        User savedUser = saveWithDefaultRole(
            User.createNew(signupUser.getUsername(), signupUser.getSaltedPassword(), savedPersonalData));
        signupUserRepository.delete(signupUser);
        recordCreated(savedUser, "signup");

        log.info("Successfully approved and created user: {}", savedUser.getUsername());
        return savedUser;
    }

    @Override
    @Transactional
    public void declineSignupUser(@NonNull Integer signupUserId) {
        log.info("Declining signup user with id: {}", signupUserId);

        SignupUser signupUser = signupUserRepository.findById(signupUserId)
            .orElseThrow(() -> EntityNotFoundException.signupUser(signupUserId));

        signupUserRepository.delete(signupUser);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.SIGNUP_DECLINED)
            .details(AuditEvent.details("username", signupUser.getUsername(),
                "email", signupUser.getPersonalData().getEmail())));
        log.info("Successfully declined signup user: {}", signupUserId);
    }

    @Transactional
    @Override
    public User createUser(@NonNull SignupCommand command) {
        log.info("Creating user with username: {}", command.getUsername());
        Passwords.checkNewPassword(command.getPassword());
        Usernames.assertFree(userRepository, signupUserRepository, command.getUsername(), null);

        PersonalData personalData = personalDataRepository.save(newPersonalData(command.getFullName(),
            command.getEmail(), schoolOrNull(command.getSchoolId())));
        User savedUser = saveWithDefaultRole(User.builder()
            .username(command.getUsername())
            .saltedPassword(passwordEncoder.encode(command.getPassword()))
            .personalData(personalData)
            .build());
        recordCreated(savedUser, "direct");
        log.info("User created with id: {}", savedUser.getId());
        return savedUser;
    }

    @Override
    public List<SignupUser> getAllSignupUsers() {
        return signupUserRepository.findAll();
    }

    @Override
    public Page<SignupUser> getAllSignupUsersPaged(String search, Pageable pageable) {
        return signupUserRepository.findPaged(search, pageable);
    }


    /** 404 for an unknown school, the same on signup, direct creation and approval. */
    private School schoolOrNull(Integer schoolId) {
        return schoolId == null ? null : schoolRepository.findById(schoolId)
            .orElseThrow(() -> EntityNotFoundException.school(schoolId));
    }

    private PersonalData newPersonalData(String fullName, String email, School school) {
        return PersonalData.builder()
            .fullName(fullName)
            .email(email)
            .school(school)
            .createdAt(Timestamp.from(clock.instant()))
            .build();
    }

    private User saveWithDefaultRole(User user) {
        User savedUser = userRepository.save(user);
        separationOfDuties.lockForAssignment();
        Role userRole = roleRepository.findDefaultRole()
            .orElseThrow(() -> EntityNotFoundException.roleByName(DEFAULT_USER_ROLE));
        UserRole assignment = userRoleRepository.saveUserRole(UserRole.createNew(savedUser, userRole, clock.instant()));
        separationOfDuties.assertAssignmentsAllowed(savedUser.getId());
        savedUser.addRole(assignment);
        return userRepository.save(savedUser);
    }

    private void recordCreated(User user, String how) {
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.USER_CREATED)
            .targetUserId(user.getId())
            .details(AuditEvent.details("username", user.getUsername(), "via", how,
                "default_role", Role.DEFAULT_ROLE_NAME)));
    }
}
