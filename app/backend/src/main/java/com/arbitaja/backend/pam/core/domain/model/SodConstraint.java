package com.arbitaja.backend.pam.core.domain.model;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.exception.SodException;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A separation-of-duties set (SSD or DSD): no user may be authorized for (static), or have active
 * in one session (dynamic), {@code cardinality} or more of the roles, in any one scope.
 */
public record SodConstraint(Integer id, String name, SodKind kind, int cardinality, List<RoleRef> roles,
                            Instant createdAt, Instant changedAt) {

    public Set<Integer> roleIds() {
        return roles.stream().map(RoleRef::id).collect(Collectors.toSet());
    }

    /** A dynamic set cannot contain two roles if one inherits the other. */
    public void assertNoInheritance(Set<Integer> seniors, Set<Integer> juniors) {
        for (RoleRef senior : roles) {
            if (!seniors.contains(senior.id())) {
                continue;
            }
            for (RoleRef junior : roles) {
                if (juniors.contains(junior.id()) && !senior.id().equals(junior.id())) {
                    throw SodException.seniorAndJuniorInDynamicSet(senior.name(), junior.name());
                }
            }
        }
    }

    /** The members among {@code roleIds}, when there are {@code cardinality} or more of them; else empty. */
    public List<RoleRef> breachedBy(Set<Integer> roleIds) {
        List<RoleRef> hits = roles.stream().filter(role -> roleIds.contains(role.id())).toList();
        return hits.size() >= cardinality ? hits : List.of();
    }
}
