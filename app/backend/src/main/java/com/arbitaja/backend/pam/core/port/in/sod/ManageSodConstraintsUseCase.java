package com.arbitaja.backend.pam.core.port.in.sod;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import lombok.NonNull;

import java.util.List;

/** CreateSsdSet, CreateDsdSet and their changes (NIST RBAC separation of duties). */
public interface ManageSodConstraintsUseCase {

    record SodCommand(@NonNull String name, @NonNull SodKind kind, int cardinality, @NonNull List<Integer> roleIds) {
    }

    List<SodConstraint> list();

    SodConstraint get(Integer id);

    SodConstraint create(SodCommand command);

    SodConstraint update(Integer id, SodCommand command);

    void delete(Integer id);
}
