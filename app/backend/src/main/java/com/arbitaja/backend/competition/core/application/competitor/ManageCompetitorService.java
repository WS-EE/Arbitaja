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
import com.arbitaja.backend.competition.core.port.out.school.SchoolRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort.UserIdentity;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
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
    private final SchoolRepositoryPort schoolRepository;

    /**
     * Creates a competitor (spec 0034). With {@code userId} it is linked at once and its own data is a copy of the
     * user's; linking is checked and audited. An email that belongs to a user is fine without linking.
     */
    @Override
    @Transactional
    public Competitor createCompetitor(@NonNull UpsertCompetitorCommand command) {
        if (competitorRepository.existsByAlias(command.getAlias())) {
            throw DuplicateEntityException.competitorByAlias(command.getAlias());
        }
        if (command.getCompetitionId() != null) {
            competitionRepository.findForUpdate(command.getCompetitionId())
                .orElseThrow(() -> EntityNotFoundException.competition(command.getCompetitionId()))
                .assertNotArchived();
        }

        Optional<UserIdentity> linkedUser = Optional.empty();
        CompetitorPersonalData personalData;
        if (command.getUserId() != null) {
            UserIdentity user = user(command.getUserId());
            assertMayLink(user);
            linkedUser = Optional.of(user);
            personalData = CompetitorPersonalData.builder()
                .fullName(user.fullName())
                .email(user.email())
                .school(user.schoolId() == null ? null : School.builder().id(user.schoolId()).build())
                .build();
        } else {
            personalData = CompetitorPersonalData.builder()
                .fullName(command.getFullName())
                .email(command.getEmail())
                .school(School.builder().id(command.getSchoolId()).build())
                .build();
        }

        Competitor competitor = competitorRepository.save(
            toDomain(null, command, personalData, linkedUser.map(UserIdentity::userId).orElse(null)));
        linkedUser.ifPresent(user -> userLink.recordLink(user, competitor.getId(), competitor.getAlias()));

        if (command.getCompetitionId() != null) {
            competitionMembershipPort.addCompetitorToCompetition(command.getCompetitionId(), competitor.getId());
        }
        return competitor;
    }

    /**
     * Changes alias and display type, and an unlinked competitor's own name, email and school. A linked competitor's
     * name, email and school are the user's (spec 0034): a request that changes them is refused (409).
     */
    @Override
    @Transactional
    public Competitor updateCompetitor(@NonNull Integer id, @NonNull UpsertCompetitorCommand command) {
        Competitor existing = competitorRepository.findById(id)
            .orElseThrow(() -> EntityNotFoundException.competitor(id));
        if (competitorRepository.existsByAliasAndIdNot(command.getAlias(), id)) {
            throw DuplicateEntityException.competitorByAlias(command.getAlias());
        }
        CompetitorPersonalData current = existing.getPersonalData();
        CompetitorPersonalData personalData;
        if (existing.isLinked()) {
            if (changesPersonData(current, command)) {
                throw StateConflictException.competitorLinked(existing.getAlias(), existing.getUsername());
            }
            personalData = CompetitorPersonalData.builder().id(current.getId()).build();
        } else {
            personalData = editedPersonalData(current, command);
        }
        return competitorRepository.save(toDomain(id, command, personalData, existing.getUserId()));
    }

    @Override
    @Transactional
    public Competitor linkToUser(@NonNull Integer competitorId, @NonNull Integer userId) {
        Competitor competitor = competitorRepository.findById(competitorId)
            .orElseThrow(() -> EntityNotFoundException.competitor(competitorId));
        if (competitor.isLinked()) {
            if (competitor.getUserId().equals(userId)) {
                return competitor;
            }
            throw StateConflictException.competitorAlreadyLinked(competitor.getAlias(), competitor.getUsername());
        }
        UserIdentity user = user(userId);
        assertMayLink(user);
        if (!differingFields(competitor.getPersonalData(), user).isEmpty()) {
            competitorRepository.keepOwnDataInPublishedCompetitions(competitorId);
        }
        competitorRepository.setLinkedUser(competitorId, userId);
        userLink.recordLink(user, competitorId, competitor.getAlias());
        return competitorRepository.findById(competitorId).orElseThrow();
    }

    @Override
    @Transactional
    public Competitor unlinkFromUser(@NonNull Integer competitorId) {
        Competitor competitor = competitorRepository.findById(competitorId)
            .orElseThrow(() -> EntityNotFoundException.competitor(competitorId));
        if (!competitor.isLinked()) {
            throw StateConflictException.competitorNotLinked(competitor.getAlias());
        }
        UserIdentity user = user(competitor.getUserId());
        assertMayLink(user);
        competitorRepository.clearKeptData(competitorId);
        competitorRepository.setLinkedUser(competitorId, null);
        userLink.recordUnlink(user, competitorId, competitor.getAlias());
        return competitorRepository.findById(competitorId).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public LinkPreview previewLink(@NonNull Integer competitorId, @NonNull Integer userId) {
        Competitor competitor = competitorRepository.findById(competitorId)
            .orElseThrow(() -> EntityNotFoundException.competitor(competitorId));
        UserIdentity user = user(userId);
        assertMayLink(user);
        CompetitorPersonalData own = competitor.getPersonalData();
        List<String> differing = differingFields(own, user);
        Integer ownSchoolId = own.getSchool() == null ? null : own.getSchool().getId();
        return new LinkPreview(competitorId, competitor.getAlias(),
            new PersonData(own.getFullName(), own.getEmail(), ownSchoolId,
                own.getSchool() == null ? null : own.getSchool().getName()),
            user.userId(), user.username(),
            new PersonData(user.fullName(), user.email(), user.schoolId(), schoolName(user.schoolId())),
            differing,
            differing.isEmpty() ? List.of() : competitorRepository.publishedCompetitionsWithoutKeptData(competitorId));
    }

    /** Names compared trimmed, emails trimmed and case ignored, schools by id (spec 0034). */
    static List<String> differingFields(CompetitorPersonalData own, UserIdentity user) {
        List<String> fields = new ArrayList<>();
        if (!trimmed(own.getFullName()).equals(trimmed(user.fullName()))) {
            fields.add("full_name");
        }
        if (!trimmed(own.getEmail()).equalsIgnoreCase(trimmed(user.email()))) {
            fields.add("email");
        }
        Integer ownSchoolId = own.getSchool() == null ? null : own.getSchool().getId();
        if (!Objects.equals(ownSchoolId, user.schoolId())) {
            fields.add("school");
        }
        return fields;
    }

    /** Whether the request changes a field it sends: blank fields mean "unchanged". */
    private static boolean changesPersonData(CompetitorPersonalData current, UpsertCompetitorCommand command) {
        Integer currentSchoolId = current.getSchool() == null ? null : current.getSchool().getId();
        return (hasText(command.getFullName()) && !command.getFullName().trim().equals(trimmed(current.getFullName())))
            || (hasText(command.getEmail()) && !command.getEmail().trim().equalsIgnoreCase(trimmed(current.getEmail())))
            || (command.getSchoolId() != null && !command.getSchoolId().equals(currentSchoolId));
    }

    /** Only the fields that change. */
    private static CompetitorPersonalData editedPersonalData(CompetitorPersonalData current, UpsertCompetitorCommand command) {
        String fullName = hasText(command.getFullName()) && !command.getFullName().equals(current.getFullName())
            ? command.getFullName() : null;
        String email = hasText(command.getEmail()) && !command.getEmail().trim().equalsIgnoreCase(trimmed(current.getEmail()))
            ? command.getEmail().trim() : null;
        Integer currentSchoolId = current.getSchool() == null ? null : current.getSchool().getId();
        Integer schoolId = command.getSchoolId() != null && !command.getSchoolId().equals(currentSchoolId)
            ? command.getSchoolId() : null;
        return CompetitorPersonalData.builder()
            .id(current.getId())
            .fullName(fullName)
            .email(email)
            .school(schoolId == null ? null : School.builder().id(schoolId).build())
            .build();
    }

    private UserIdentity user(Integer userId) {
        return userLink.findUser(userId).orElseThrow(() -> EntityNotFoundException.user(userId));
    }

    private String schoolName(Integer schoolId) {
        return schoolId == null ? null : schoolRepository.findById(schoolId).map(School::getName).orElse(null);
    }

    private void assertMayLink(UserIdentity user) {
        userLink.refusalToLink(user).ifPresent(reason -> {
            throw new ForbiddenException(reason);
        });
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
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

    private static Competitor toDomain(Integer id, UpsertCompetitorCommand command, CompetitorPersonalData personalData,
                                       Integer userId) {
        return Competitor.builder()
            .id(id)
            .alias(command.getAlias())
            .publicDisplayNameType(command.getPublicDisplayNameType())
            .personalData(personalData)
            .userId(userId)
            .build();
    }
}

