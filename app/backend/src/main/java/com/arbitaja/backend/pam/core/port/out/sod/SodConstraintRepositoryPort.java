package com.arbitaja.backend.pam.core.port.out.sod;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import lombok.NonNull;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface SodConstraintRepositoryPort {

    List<SodConstraint> findAll();

    List<SodConstraint> findByKind(@NonNull SodKind kind);

    Optional<SodConstraint> findById(@NonNull Integer id);

    boolean existsByName(@NonNull String name, Integer excludingId);

    /** Inserts (id null) or updates the set and replaces its roles; returns the id. */
    Integer save(Integer id, @NonNull String name, @NonNull SodKind kind, int cardinality, @NonNull Set<Integer> roleIds);

    void delete(@NonNull Integer id);

    /** Names of the sets a role belongs to, for refusing to delete it. */
    List<String> findNamesContainingRole(@NonNull Integer roleId);
}
