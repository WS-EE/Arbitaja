package com.arbitaja.backend.pam.adapter.in.web.sod;

import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleRefResponse;
import com.arbitaja.backend.pam.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.pam.adapter.in.web.sod.dto.request.SodConstraintRequest;
import com.arbitaja.backend.pam.adapter.in.web.sod.dto.response.SodConstraintResponse;
import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.in.sod.ManageSodConstraintsUseCase;
import com.arbitaja.backend.pam.core.port.in.sod.ManageSodConstraintsUseCase.SodCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.MANAGE_SOD_CONSTRAINTS;
import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.VIEW_ROLES;

@RestController
@RequestMapping("/v2/sod-constraints")
@RequiredArgsConstructor
@Tag(name = "Separation of duties", description = "Static and dynamic separation-of-duties sets (NIST RBAC SSD and DSD)")
public class SodConstraintControllerV2 {

    private final ManageSodConstraintsUseCase useCase;

    @Operation(summary = "List separation-of-duties sets")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<List<SodConstraintResponse>> list() {
        return ResponseEntity.ok(useCase.list().stream().map(SodConstraintControllerV2::toResponse).toList());
    }

    @Operation(summary = "Get a separation-of-duties set")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<SodConstraintResponse> get(@PathVariable Integer id) {
        return ResponseEntity.ok(toResponse(useCase.get(id)));
    }

    @Operation(summary = "Create a separation-of-duties set",
        description = "CreateSsdSet or CreateDsdSet. 400 for a cardinality below 2 or above the number of roles, or a "
            + "dynamic set holding a role and one it inherits; 409 for a duplicate name or a static set that users already break.")
    @SecurityRequirement(name = "basicAuth")
    @PostMapping
    @RequiresPermission(MANAGE_SOD_CONSTRAINTS)
    public ResponseEntity<SodConstraintResponse> create(@RequestBody @Valid SodConstraintRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(useCase.create(toCommand(request))));
    }

    @Operation(summary = "Change a separation-of-duties set", description = "The same rules as creating one")
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{id}")
    @RequiresPermission(MANAGE_SOD_CONSTRAINTS)
    public ResponseEntity<SodConstraintResponse> update(@PathVariable Integer id, @RequestBody @Valid SodConstraintRequest request) {
        return ResponseEntity.ok(toResponse(useCase.update(id, toCommand(request))));
    }

    @Operation(summary = "Delete a separation-of-duties set")
    @SecurityRequirement(name = "basicAuth")
    @DeleteMapping("/{id}")
    @RequiresPermission(MANAGE_SOD_CONSTRAINTS)
    public ResponseEntity<GeneralMessageResponse> delete(@PathVariable Integer id) {
        useCase.delete(id);
        return ResponseEntity.ok(new GeneralMessageResponse("Separation-of-duties set deleted"));
    }

    private static SodCommand toCommand(SodConstraintRequest request) {
        if (request.name() == null || request.kind() == null || request.cardinality() == null || request.roleIds() == null) {
            throw new IllegalArgumentException("name, kind, cardinality and role_ids are required");
        }
        return new SodCommand(request.name(), SodKind.fromDbValue(request.kind()), request.cardinality(), request.roleIds());
    }

    private static SodConstraintResponse toResponse(SodConstraint constraint) {
        return new SodConstraintResponse(constraint.id(), constraint.name(), constraint.kind().dbValue(),
            constraint.cardinality(), constraint.roles().stream().map(r -> new RoleRefResponse(r.id(), r.name())).toList(),
            constraint.createdAt(), constraint.changedAt());
    }
}
