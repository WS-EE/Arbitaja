package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.pam.core.port.out.session.UserSessionsPort;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.UpdateUserUseCase;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort;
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

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Application service implementing user update use cases.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class UpdateUserService implements UpdateUserUseCase {

    private final UserRepositoryPort userRepository;
    private final SignupUserRepositoryPort signupUserRepository;
    private final SchoolRepositoryPort schoolRepository;
    private final PersonalDataRepositoryPort personalDataRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final UserRoleRepositoryPort userRoleRepository;
    private final ApiKeyRepositoryPort apiKeyRepository;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;
    private final CurrentActor currentActor;
    private final SessionPermissions sessionPermissions;
    private final UserSessionsPort userSessions;
    private final CompetitionScopePort competitionScope;
    private final DeletedDataRetention retention;
    private final Clock clock;

    /** Spec 0016; checked when a password is set, not on existing ones. */
    static final int MIN_PASSWORD_LENGTH = 8;

    @Override
    @Transactional
    public User updateUserProfile(@NonNull UpdateUserCommand command) {
        log.info("Updating user profile for user id: {}", command.getUserId());

        User user = userRepository.findById(command.getUserId())
            .orElseThrow(() -> EntityNotFoundException.user(command.getUserId()));
        CurrentActor.Actor actor = currentActor.require();
        boolean self = actor.id().equals(user.getId());
        if (!self) {
            assertMayManage(actor, user, "change");
        }
        String oldEmail = user.getPersonalData() != null ? user.getPersonalData().getEmail() : null;
        boolean emailChanged = !sameEmail(oldEmail, command.getEmail());
        if (self && emailChanged) {
            // Your email can make you a competitor (conflict of interest); you can't change your way out of it.
            competitionScope.findUnlinkedCompetitorWithEmailOf(user.getId()).ifPresent(competitor -> {
                throw EntityInUseException.ownEmailIsCompetitors(competitor.displayName(), competitor.competitionName());
            });
        }
        String oldUsername = user.getUsername();
        if (!oldUsername.equals(command.getUsername())) {
            userRepository.findAgentOfAccount(user.getId()).ifPresent(agent -> {
                throw EntityInUseException.agentAccountRename(oldUsername, agent.agentName(), agent.competitionName());
            });
            Usernames.assertFree(userRepository, signupUserRepository, command.getUsername(), null);
        }

        user.setUsername(command.getUsername());

        PersonalData personalData = user.getPersonalData();
        if (personalData == null) {
            personalData = new PersonalData();
        }

        personalData.setFullName(command.getFullName());
        personalData.setEmail(command.getEmail());

        if (command.getSchoolId() != null) {
            School school = schoolRepository.findById(command.getSchoolId())
                .orElseThrow(() -> EntityNotFoundException.school(command.getSchoolId()));
            personalData.setSchool(school);
        }

        if (personalData.getCreatedAt() == null) {
            personalData.setCreatedAt(Timestamp.from(clock.instant()));
        }

        PersonalData savedPersonalData = personalDataRepository.save(personalData);
        user.setPersonalData(savedPersonalData);

        boolean loginDisabled = false;
        if (command.getLoginEnabled() != null && command.getLoginEnabled() != user.isLoginEnabled()) {
            // Your own password login needs MANAGE_USERS too, and the lock-out rule below.
            if (self && !holdsManageUsers(actor)) {
                throw ForbiddenException.notAuthorizedToModifyUser();
            }
            user.setLoginEnabled(command.getLoginEnabled());
            loginDisabled = !command.getLoginEnabled();
            auditTrail.record(AuditEvent.builder()
                .action(command.getLoginEnabled() ? AuditAction.USER_LOGIN_ENABLED : AuditAction.USER_LOGIN_DISABLED)
                .targetUserId(user.getId())
                .details(AuditEvent.details("username", user.getUsername())));
        }

        if (emailChanged) {
            auditTrail.record(AuditEvent.builder()
                .action(AuditAction.USER_EMAIL_CHANGED)
                .targetUserId(user.getId())
                .details(AuditEvent.details("username", user.getUsername(), "old_email", oldEmail,
                    "email", command.getEmail())));
        }

        boolean renamed = !oldUsername.equals(user.getUsername());
        if (renamed) {
            auditTrail.record(AuditEvent.builder()
                .action(AuditAction.USER_RENAMED)
                .targetUserId(user.getId())
                .details(AuditEvent.details("old_username", oldUsername, "username", user.getUsername())));
        }

        User saved = userRepository.save(user);
        if (loginDisabled) {
            rules.assertNotLockedOut();
        }
        // Someone else's sessions still carry the old name or a login that is now off.
        // Your own session is kept: the web adapter refreshes it after a rename.
        if (!self && (renamed || loginDisabled)) {
            userSessions.endSessionsOf(oldUsername);
        }
        return saved;
    }

    @Override
    @Transactional
    public void changePassword(@NonNull ChangePasswordCommand command) {
        log.info("Changing password for user id: {}", command.getUserId());

        User user = userRepository.findById(command.getUserId())
            .orElseThrow(() -> EntityNotFoundException.user(command.getUserId()));
        CurrentActor.Actor actor = currentActor.require();
        boolean self = actor.id().equals(user.getId());

        if (self) {
            // Your own password always needs the old one, even with MANAGE_USERS: a stolen
            // session must not be enough to lock the owner out.
            if (command.getOldPassword() == null
                || !passwordEncoder.matches(command.getOldPassword(), user.getSaltedPassword())) {
                throw new IllegalArgumentException("Old password is incorrect");
            }
        } else {
            assertMayManage(actor, user, "reset the password of");
        }
        assertStrongEnough(command.getNewPassword());

        user.setSaltedPassword(passwordEncoder.encode(command.getNewPassword()));
        userRepository.save(user);
        auditTrail.record(AuditEvent.builder()
            .action(self ? AuditAction.USER_PASSWORD_CHANGED : AuditAction.USER_PASSWORD_RESET)
            .targetUserId(user.getId())
            .details(AuditEvent.details("username", user.getUsername())));
        if (!self) {
            userSessions.endSessionsOf(user.getUsername());
        }
        log.info("Password changed successfully for user: {}", user.getUsername());
    }

    /** Someone else's account: MANAGE_USERS, and every permission they hold (spec 0016). */
    private void assertMayManage(CurrentActor.Actor actor, User target, String what) {
        if (!holdsManageUsers(actor)) {
            throw ForbiddenException.notAuthorizedToModifyUser();
        }
        rules.assertActorOutranks(actor, target.getId(), target.getUsername(), what);
    }

    /** Compared as the conflict of interest compares them: trimmed, case ignored. */
    static boolean sameEmail(String a, String b) {
        return normalized(a).equals(normalized(b));
    }

    private static String normalized(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private boolean holdsManageUsers(CurrentActor.Actor actor) {
        return sessionPermissions.keysOf(actor.id(), null).contains(PermissionCode.MANAGE_USERS.name());
    }

    static void assertStrongEnough(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                "The new password must be at least " + MIN_PASSWORD_LENGTH + " characters long");
        }
    }

    @Override
    @Transactional
    public void deleteUser(@NonNull Integer userId) {
        log.info("Deleting user with id: {}", userId);

        User user = userRepository.findById(userId)
            .orElseThrow(() -> EntityNotFoundException.user(userId));
        CurrentActor.Actor actor = currentActor.require();
        if (!actor.id().equals(userId)) {
            assertMayManage(actor, user, "delete");
        } else if (!holdsManageUsers(actor)) {
            throw ForbiddenException.notAuthorizedToModifyUser();
        }

        Optional<UserRepositoryPort.AgentRef> agent = userRepository.findAgentOfAccount(userId);
        if (agent.isPresent()) {
            throw EntityInUseException.agentAccountDelete(user.getUsername(), agent.get().agentName(),
                agent.get().competitionName());
        }

        List<String> organized = userRepository.findOrganizedCompetitionNames(userId);
        if (!organized.isEmpty()) {
            throw EntityInUseException.userOrganizesCompetitions(user.getUsername(), organized);
        }
        List<UserRepositoryPort.DeletedCompetitionRef> organizedDeleted =
            userRepository.findOrganizedDeletedCompetitions(userId);
        if (!organizedDeleted.isEmpty()) {
            UserRepositoryPort.DeletedCompetitionRef first = organizedDeleted.getFirst();
            throw EntityInUseException.userOrganizesDeletedCompetition(
                user.getUsername(), first.name(), retention.purgeDayOf(first.deletedAt()));
        }
        if (userRepository.hasRecordedScores(userId)) {
            throw EntityInUseException.userRecordedScores(user.getUsername());
        }
        // Spec 0034: linked competitors keep showing what they showed, through a copy of the user's data.
        for (UserRepositoryPort.LinkedCompetitorRef competitor : userRepository.unlinkCompetitorsKeepingData(userId)) {
            auditTrail.record(AuditEvent.builder()
                .action(AuditAction.COMPETITOR_UNLINKED_FROM_USER)
                .targetUserId(userId)
                .details(AuditEvent.details("username", user.getUsername(), "competitor_id", competitor.id(),
                    "competitor_alias", competitor.alias(), "via", "user deleted")));
        }
        // Assignments this user granted stay; the audit trail keeps who granted them.
        userRoleRepository.clearGrantor(userId);
        apiKeyRepository.deleteKeysOfUser(userId);
        userRepository.delete(user);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.USER_DELETED)
            .targetUserId(userId)
            .details(AuditEvent.details("username", user.getUsername())));
        rules.assertNotLockedOut();
        userSessions.endSessionsOf(user.getUsername());
        log.info("User deleted successfully: {}", userId);
    }
}

