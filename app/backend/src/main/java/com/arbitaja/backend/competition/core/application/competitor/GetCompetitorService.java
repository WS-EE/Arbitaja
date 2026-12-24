package com.arbitaja.backend.competition.core.application.competitor;

import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.port.in.competitor.GetCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetCompetitorService implements GetCompetitorUseCase {

    private final CompetitorRepositoryPort competitorRepositoryPort;
    private final CompetitorUserLinkGatewayPort userLink;
    private final CompetitionRepositoryPort competitions;

    @Override
    public Competitor getCompetitorById(@NonNull Integer id) {
        return competitorRepositoryPort.findById(id).orElseThrow(() -> EntityNotFoundException.competitor(id));
    }

    @Override
    public Set<Competitor> getCompetitorsByCompetitionId(@NonNull Integer id) {
        if (competitions.findById(id).isEmpty()) {
            throw EntityNotFoundException.competition(id);
        }
        return competitorRepositoryPort.findByCompetitionId(id);
    }

    @Override
    public Set<Competitor> getAllCompetitors() {
        return competitorRepositoryPort.getAllCompetitors()
            .stream()
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    }

    @Override
    public Page<Competitor> getCompetitorsPaged(String search, Integer userId, Pageable pageable) {
        return competitorRepositoryPort.findPaged(search, userId, pageable);
    }

    @Override
    public java.util.List<PossibleUser> findPossibleUsers(String email, String fullName) {
        return userLink.findPossibleUsers(email, fullName).stream()
            .map(user -> new PossibleUser(user.userId(), user.username(), user.fullName(), user.email()))
            .toList();
    }
}
