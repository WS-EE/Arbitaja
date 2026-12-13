package com.arbitaja.backend.competition.core.application.competitor;

import com.arbitaja.backend.competition.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.competition.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.domain.exception.StateConflictException;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import com.arbitaja.backend.competition.core.port.in.competitor.ManageCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort.UserIdentity;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Application service for competitor create/update flows.
 */
@Service
@RequiredArgsConstructor
public class ManageCompetitorService implements ManageCompetitorUseCase {

    private final CompetitorRepositoryPort competitorRepository;
    private final CompetitionMembershipPort competitionMembershipPort;
    private final CompetitorUserLinkGatewayPort userLink;
    private final CompetitionRepositoryPort competitionRepository;
    private final DeletedDataRetention retention;

    /**
     * Creates a competitor. A competitor who is also a user shares the user's personal data, so the
     * conflict-of-interest rule applies to them (spec 0020): an email that belongs to a user is
     * refused (409) unless the request links to that user, and linking is checked and audited.
     */
    @Override
    @Transactional
    public Competitor createCompetitor(@NonNull UpsertCompetitorCommand command) {
        if (competitorRepository.existsByAlias(command.getAlias())) {
            throw DuplicateEntityException.competitorByAlias(command.getAlias());
        }
        if (command.getCompetitionId() != null) {
            competitionRepository.findById(command.getCompetitionId())
                .orElseThrow(() -> EntityNotFoundException.competition(command.getCompetitionId()))
                .assertNotArchived();
        }

        Optional<UserIdentity> linkedUser;
        CompetitorPersonalData personalData;
        if (command.isLinkToUser()) {
            UserIdentity user = userWithEmail(command.getEmail());
            assertMayLink(user);
            linkedUser = Optional.of(user);
            personalData = CompetitorPersonalData.builder().id(user.personalDataId()).build();
        } else if (command.getPersonalDataId() != null) {
            linkedUser = userLink.findUserByPersonalData(command.getPersonalDataId());
            linkedUser.ifPresent(this::assertMayLink);
            personalData = CompetitorPersonalData.builder().id(command.getPersonalDataId()).build();
        } else {
            assertEmailIsNotAUsers(command.getEmail(), null);
            linkedUser = Optional.empty();
            personalData = newPersonalData(command);
        }

        Competitor competitor = competitorRepository.save(toDomain(null, command, personalData));
        linkedUser.ifPresent(user -> userLink.recordLink(user, competitor.getId(), competitor.getAlias()));

        if (command.getCompetitionId() != null) {
            competitionMembershipPort.addCompetitorToCompetition(command.getCompetitionId(), competitor.getId());
        }

        return competitor;
    }

    /**
     * Changes alias, display type, and name, email and school (spec 0020). Name, email and school of
     * personal data shared with a user need the right to change that user; switching to another
     * user's personal data is a link, checked and audited like on create.
     */
    @Override
    @Transactional
    public Competitor updateCompetitor(@NonNull Integer id, @NonNull UpsertCompetitorCommand command) {
        Competitor existing = competitorRepository.findById(id)
            .orElseThrow(() -> EntityNotFoundException.competitor(id));
        if (competitorRepository.existsByAliasAndIdNot(command.getAlias(), id)) {
            throw DuplicateEntityException.competitorByAlias(command.getAlias());
        }
        Integer currentPersonalDataId = existing.getPersonalData() == null ? null : existing.getPersonalData().getId();

        Optional<UserIdentity> newLink = Optional.empty();
        CompetitorPersonalData personalData;
        if (command.isLinkToUser()) {
            String email = hasText(command.getEmail()) ? command.getEmail() : existing.getPersonalData().getEmail();
            UserIdentity user = userWithEmail(email);
            if (!user.personalDataId().equals(currentPersonalDataId)) {
                assertMayLink(user);
                newLink = Optional.of(user);
            }
            personalData = CompetitorPersonalData.builder().id(user.personalDataId()).build();
        } else if (command.getPersonalDataId() != null && !command.getPersonalDataId().equals(currentPersonalDataId)) {
            newLink = userLink.findUserByPersonalData(command.getPersonalDataId());
            newLink.ifPresent(this::assertMayLink);
            personalData = CompetitorPersonalData.builder().id(command.getPersonalDataId()).build();
        } else {
            personalData = editedPersonalData(existing.getPersonalData(), command);
        }

        Competitor saved = competitorRepository.save(toDomain(id, command, personalData));
        newLink.ifPresent(user -> userLink.recordLink(user, saved.getId(), saved.getAlias()));
        return saved;
    }

    /** Only the fields that change; a change to a user's personal data needs the right to change the user. */
    private CompetitorPersonalData editedPersonalData(CompetitorPersonalData current, UpsertCompetitorCommand command) {
        String fullName = changed(command.getFullName(), current.getFullName()) ? command.getFullName() : null;
        String email = hasText(command.getEmail()) && !command.getEmail().trim().equalsIgnoreCase(nullToEmpty(current.getEmail()))
            ? command.getEmail().trim() : null;
        Integer currentSchoolId = current.getSchool() == null ? null : current.getSchool().getId();
        Integer schoolId = command.getSchoolId() != null && !command.getSchoolId().equals(currentSchoolId)
            ? command.getSchoolId() : null;

        if (fullName != null || email != null || schoolId != null) {
            Optional<UserIdentity> owner = userLink.findUserByPersonalData(current.getId());
            owner.ifPresent(user -> userLink.refusalToEditPersonalData(user).ifPresent(reason -> {
                throw new ForbiddenException(reason);
            }));
            if (email != null) {
                assertEmailIsNotAUsers(email, owner.map(UserIdentity::userId).orElse(null));
            }
        }
        return CompetitorPersonalData.builder()
            .id(current.getId())
            .fullName(fullName)
            .email(email)
            .school(schoolId == null ? null : School.builder().id(schoolId).build())
            .build();
    }

    private UserIdentity userWithEmail(String email) {
        if (!hasText(email)) {
            throw new IllegalArgumentException("An email is needed to link the competitor to a user");
        }
        return userLink.findUserByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("No user has the email '" + email.trim() + "'"));
    }

    private void assertMayLink(UserIdentity user) {
        userLink.refusalToLink(user).ifPresent(reason -> {
            throw new ForbiddenException(reason);
        });
    }

    /** A new or changed email may not be a user's, apart from the user who already shares this personal data. */
    private void assertEmailIsNotAUsers(String email, Integer allowedUserId) {
        if (!hasText(email)) {
            return;
        }
        userLink.findUserByEmail(email)
            .filter(user -> !user.userId().equals(allowedUserId))
            .ifPresent(user -> {
                throw DuplicateEntityException.emailBelongsToUser(user.username());
            });
    }

    private static CompetitorPersonalData newPersonalData(UpsertCompetitorCommand command) {
        return CompetitorPersonalData.builder()
            .fullName(command.getFullName())
            .email(command.getEmail())
            .school(School.builder().id(command.getSchoolId()).build())
            .build();
    }

    private static boolean changed(String requested, String current) {
        return hasText(requested) && !requested.equals(current);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    @Override
    @Transactional
    public void deleteCompetitor(@NonNull Integer id) {
        if (competitorRepository.findById(id).isEmpty()) {
            throw EntityNotFoundException.competitor(id);
        }
        if (competitorRepository.hasScoringHistory(id)) {
            throw EntityInUseException.competitorHasScores(id);
        }
        // Spec 0024: an archived competition's competitors can't change; a deleted one keeps them until the purge.
        competitionRepository.findArchivedOrDeletedOfCompetitor(id).stream().findFirst().ifPresent(use -> {
            if (use.isDeleted()) {
                throw EntityInUseException.competitorInDeletedCompetition(id, use.competitionName(),
                    retention.purgeDateOf(use.deletedAt()));
            }
            throw StateConflictException.archived(use.competitionName());
        });
        competitorRepository.deleteById(id);
    }

    private static Competitor toDomain(Integer id, UpsertCompetitorCommand command, CompetitorPersonalData personalData) {
        return Competitor.builder()
            .id(id)
            .alias(command.getAlias())
            .publicDisplayNameType(command.getPublicDisplayNameType())
            .personalData(personalData)
            .build();
    }
}

