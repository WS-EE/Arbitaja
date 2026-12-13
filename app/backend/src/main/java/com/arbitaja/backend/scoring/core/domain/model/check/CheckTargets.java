package com.arbitaja.backend.scoring.core.domain.model.check;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Fills one check's placeholders for one competitor (spec 0023): the target address, the jump host address
 * and the expected output, plus the pattern for {@code wildcard} and {@code regex}. A competitor whose
 * variables can't fill them gets no target; {@link #missing} names what is missing. A local check without a
 * target host ({@code host} null) gets no address.
 */
public final class CheckTargets {

    private CheckTargets() {
    }

    public static Optional<AgentAssignment.Target> fill(ScoringCheck check, TargetHost host, CompetitorVariables competitor) {
        var values = competitor.values();
        Optional<String> address = host == null ? Optional.of("") : Placeholders.fill(host.getAddress(), values);
        Optional<String> jump = host == null || host.getJumpAddress() == null ? Optional.of("")
            : Placeholders.fill(host.getJumpAddress(), values);
        Optional<String> expected = check.getMatchRule().needsExpectedOutput()
            ? Placeholders.fill(check.getExpectedOutput(), values) : Optional.of("");
        Optional<String> pattern = check.getMatchRule().usesPattern()
            ? check.getMatchRule().pattern(check.getExpectedOutput(), values) : Optional.of("");
        if (address.isEmpty() || jump.isEmpty() || expected.isEmpty() || pattern.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new AgentAssignment.Target(competitor.competitorId(), values, emptyToNull(address.get()),
            emptyToNull(jump.get()), emptyToNull(expected.get()), emptyToNull(pattern.get())));
    }

    /** The variables the competitor lacks for this check, in order of first use. */
    public static List<String> missing(ScoringCheck check, TargetHost host, CompetitorVariables competitor) {
        Set<String> missing = new LinkedHashSet<>();
        if (host != null) {
            missing.addAll(Placeholders.missing(host.getAddress(), competitor.values()));
            missing.addAll(Placeholders.missing(host.getJumpAddress(), competitor.values()));
        }
        if (check.getMatchRule().needsExpectedOutput()) {
            missing.addAll(Placeholders.missing(check.getExpectedOutput(), competitor.values()));
        }
        return new ArrayList<>(missing);
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
