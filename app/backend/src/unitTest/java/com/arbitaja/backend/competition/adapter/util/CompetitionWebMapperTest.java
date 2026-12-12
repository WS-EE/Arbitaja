package com.arbitaja.backend.competition.adapter.util;

import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.CompetitionResponse;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitionOrganizer;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import com.arbitaja.backend.competition.core.port.in.competition.ManageCompetitionUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class CompetitionWebMapperTest {

    @InjectMocks
    private CompetitionWebMapper mapper;

    @Test
    void toCommandMapsRequestFieldsCorrectly() {
        Timestamp startTime = new Timestamp(System.currentTimeMillis() + 3600000);
        Timestamp endTime = new Timestamp(System.currentTimeMillis() + 7200000);
        Timestamp scoreShowtime = new Timestamp(System.currentTimeMillis() + 5400000);

        CompetitionUpsertRequest request = new CompetitionUpsertRequest(
            "Test Competition",
            startTime,
            endTime,
            scoreShowtime,
            true,
            42
        );

        ManageCompetitionUseCase.UpsertCompetitionCommand command = mapper.toCommand(request);

        assertEquals("Test Competition", command.getName());
        assertEquals(startTime, command.getStartTime());
        assertEquals(endTime, command.getEndTime());
        assertEquals(scoreShowtime, command.getScoreShowtime());
        assertTrue(command.getPublishScores());
        assertEquals(42, command.getOrganizerId());
    }

    @Test
    void toResponseMapsCompetitionWithNullOrganizer() {
        Competition competition = Competition.builder()
            .id(1)
            .name("No Organizer Competition")
            .startTime(new Timestamp(System.currentTimeMillis()))
            .endTime(new Timestamp(System.currentTimeMillis() + 3600000))
            .publishScores(false)
            .organizer(null)
            .competitors(new LinkedHashSet<>())
            .build();

        CompetitionResponse response = mapper.toResponse(competition, CompetitionWebMapper.Viewer.PUBLIC);

        assertEquals(1, response.id());
        assertEquals("No Organizer Competition", response.name());
        assertNull(response.organizer());
        assertNotNull(response.competitors());
        assertTrue(response.competitors().isEmpty());
    }

    @Test
    void toResponseMapsCompetitionWithOrganizer() {
        CompetitionOrganizer organizer = CompetitionOrganizer.builder()
            .id(100)
            .fullName("John Organizer")
            .username("john_org")
            .build();

        Competition competition = Competition.builder()
            .id(5)
            .name("Organized Competition")
            .startTime(new Timestamp(System.currentTimeMillis()))
            .endTime(new Timestamp(System.currentTimeMillis() + 3600000))
            .publishScores(true)
            .organizer(organizer)
            .competitors(new LinkedHashSet<>())
            .build();

        CompetitionResponse response = mapper.toResponse(competition, new CompetitionWebMapper.Viewer(true, true));

        assertEquals(5, response.id());
        assertEquals("Organized Competition", response.name());
        assertNotNull(response.organizer());
        assertEquals(100, response.organizer().id());
        assertEquals("John Organizer", response.organizer().fullName());
        assertEquals("john_org", response.organizer().username());
    }

    @Test
    void toResponseMapsCompetitionWithCompetitors() {
        CompetitionCompetitor competitor = CompetitionCompetitor.builder()
            .id(10)
            .fullName("Competitor Name")
            .alias("competitor_alias")
            .build();

        Set<CompetitionCompetitor> competitors = new LinkedHashSet<>();
        competitors.add(competitor);

        Competition competition = Competition.builder()
            .id(7)
            .name("Competition With Competitors")
            .startTime(new Timestamp(System.currentTimeMillis()))
            .endTime(new Timestamp(System.currentTimeMillis() + 3600000))
            .publishScores(false)
            .organizer(null)
            .competitors(competitors)
            .build();

        CompetitionResponse response = mapper.toResponse(competition, new CompetitionWebMapper.Viewer(true, true));

        assertNotNull(response.competitors());
        assertEquals(1, response.competitors().size());
        CompetitionResponse.CompetitorResponse compResponse = response.competitors().iterator().next();
        assertEquals(10, compResponse.id());
        assertEquals("Competitor Name", compResponse.fullName());
        assertEquals("competitor_alias", compResponse.alias());
    }

    @Test
    void toResponseMapsNullScoreShowtimeCorrectly() {
        Competition competition = Competition.builder()
            .id(1)
            .name("Test")
            .startTime(new Timestamp(System.currentTimeMillis()))
            .endTime(new Timestamp(System.currentTimeMillis() + 3600000))
            .scoreShowtime(null)
            .publishScores(false)
            .competitors(new LinkedHashSet<>())
            .build();

        CompetitionResponse response = mapper.toResponse(competition, CompetitionWebMapper.Viewer.PUBLIC);

        assertNull(response.scoreShowtime());
    }

    // Spec 0015: competitions are public, so the public view shows only what each competitor allows.

    private static CompetitionCompetitor competitor(int displayType) {
        return CompetitionCompetitor.builder()
            .id(10)
            .fullName("Mari Maasikas")
            .alias("berry")
            .publicDisplayNameType(displayType)
            .personalData(CompetitorPersonalData.builder()
                .fullName("Mari Maasikas")
                .school(School.builder().id(3).name("Tallinn School").build())
                .build())
            .build();
    }

    private CompetitionResponse.CompetitorResponse publicViewOf(CompetitionCompetitor competitor) {
        Competition competition = Competition.builder()
            .id(7).name("Public")
            .competitors(new LinkedHashSet<>(Set.of(competitor)))
            .build();
        return mapper.toResponse(competition, CompetitionWebMapper.Viewer.PUBLIC).competitors().iterator().next();
    }

    @Test
    void publicViewShowsAliasOnlyForAliasCompetitor() {
        CompetitionResponse.CompetitorResponse response = publicViewOf(competitor(3));

        assertEquals("berry", response.displayName());
        assertNull(response.fullName());
        assertNull(response.alias());
    }

    @Test
    void publicViewShowsSchoolOnlyForSchoolCompetitor() {
        CompetitionResponse.CompetitorResponse response = publicViewOf(competitor(2));

        assertEquals("Tallinn School", response.displayName());
        assertNull(response.fullName());
        assertNull(response.alias());
    }

    @Test
    void publicViewShowsFullNameAsDisplayNameForFullNameCompetitor() {
        CompetitionResponse.CompetitorResponse response = publicViewOf(competitor(1));

        assertEquals("Mari Maasikas", response.displayName());
        assertNull(response.fullName());
        assertNull(response.alias());
    }

    @Test
    void unknownDisplayTypeFallsBackToAlias() {
        assertEquals("berry", publicViewOf(competitor(99)).displayName());
        CompetitionCompetitor noType = competitor(1);
        noType.setPublicDisplayNameType(null);
        assertEquals("berry", publicViewOf(noType).displayName());
    }

    @Test
    void publicViewHidesOrganizerUsername() {
        Competition competition = Competition.builder()
            .id(5).name("Organized")
            .organizer(CompetitionOrganizer.builder().id(100).fullName("John Organizer").username("john_org").build())
            .competitors(new LinkedHashSet<>())
            .build();

        CompetitionResponse response = mapper.toResponse(competition, CompetitionWebMapper.Viewer.PUBLIC);

        assertEquals("John Organizer", response.organizer().fullName());
        assertNull(response.organizer().username());
    }

    @Test
    void competitorDetailsAndOrganizerUsernameAreSeparateRights() {
        Competition competition = Competition.builder()
            .id(5).name("Organized")
            .organizer(CompetitionOrganizer.builder().id(100).fullName("John Organizer").username("john_org").build())
            .competitors(new LinkedHashSet<>(Set.of(competitor(3))))
            .build();

        CompetitionResponse response = mapper.toResponse(competition, new CompetitionWebMapper.Viewer(true, false));

        assertEquals("Mari Maasikas", response.competitors().iterator().next().fullName());
        assertNull(response.organizer().username());
    }
}
