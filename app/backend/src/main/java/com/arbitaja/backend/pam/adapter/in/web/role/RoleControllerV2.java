package com.arbitaja.backend.pam.adapter.in.web.role;

import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.AddPermissionToRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.CreateRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleResponse;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.RoleAssignmentResponse;
import com.arbitaja.backend.pam.adapter.util.PermissionMapper;
import com.arbitaja.backend.pam.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.pam.adapter.util.DtoMapper;
import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.port.in.role.CreateRoleUseCase;
import com.arbitaja.backend.pam.core.port.in.role.GetRoleUseCase;
import com.arbitaja.backend.pam.core.port.in.role.ManageRolePermissionsUseCase;
import com.arbitaja.backend.pam.core.port.in.review.ReviewAccessUseCase;
import com.arbitaja.backend.pam.core.port.in.role.ManageRoleHierarchyUseCase;
import com.arbitaja.backend.pam.core.domain.model.RoleHierarchy;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.SetRoleJuniorsRequest;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleHierarchyResponse;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleRefResponse;
import com.arbitaja.backend.common.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.MANAGE_ROLES;
import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.VIEW_ROLES;
import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.VIEW_USERS;

/**
 * Web adapter (REST Controller) for Role operations.
 */
@RestController
@RequestMapping("/v2/roles")
@RequiredArgsConstructor
@Log4j2
@Tag(name = "Role Management v2", description = "Role management operations (Hexagonal Architecture)")
public class RoleControllerV2 {

    private final GetRoleUseCase getRoleUseCase;
    private final CreateRoleUseCase createRoleUseCase;
    private final ManageRolePermissionsUseCase manageRolePermissionsUseCase;
    private final ReviewAccessUseCase reviewAccessUseCase;
    private final ManageRoleHierarchyUseCase manageRoleHierarchyUseCase;
    private final PermissionMapper permissionMapper;

    @Operation(summary = "Get all roles", description = "Retrieve all roles in the system")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved roles"),
        @ApiResponse(responseCode = "403", description = "Forbidden", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @GetMapping
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<PagedResponse<RoleResponse>> getAllRoles(
        @RequestParam(required = false, defaultValue = "") String search,
        @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        log.info("Getting roles paged, search={}", search);
        return ResponseEntity.ok(PagedResponse.from(
            getRoleUseCase.getRolesPaged(search, pageable)
                .map(this::toRoleResponse)
        ));
    }

    @Operation(summary = "Get role by ID", description = "Retrieve a specific role by ID")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved role"),
        @ApiResponse(responseCode = "404", description = "Role not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<RoleResponse> getRoleById(@PathVariable Integer id) {
        log.info("Getting role by id: {}", id);
        return getRoleUseCase.getRoleById(id)
            .map(this::toRoleResponse)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    @Operation(summary = "Get role by name", description = "Retrieve a specific role by name")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved role"),
        @ApiResponse(responseCode = "404", description = "Role not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/name/{name}")
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<RoleResponse> getRoleByName(@PathVariable String name) {
        log.info("Getting role by name: {}", name);
        return getRoleUseCase.getRoleByName(name)
            .map(this::toRoleResponse)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    @Operation(summary = "Users assigned the role",
        description = "AssignedUsers: who has the role, and who granted it; with inherited=true, AuthorizedUsers: "
            + "also the assignments of every role that inherits it (each row names the assigned role)")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}/users")
    @RequiresPermission({VIEW_ROLES, VIEW_USERS})
    public ResponseEntity<List<RoleAssignmentResponse>> getAssignedUsers(
        @PathVariable Integer id,
        @RequestParam(required = false, defaultValue = "false") boolean inherited) {
        return ResponseEntity.ok(reviewAccessUseCase.assignedUsers(id, inherited).stream()
            .map(DtoMapper::toRoleAssignmentResponse)
            .toList());
    }

    @Operation(summary = "Permissions of the role",
        description = "RolePermissions; with object_type, only the operations on that object type; "
            + "with inherited=true, also the permissions of every role it inherits")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}/permissions")
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<List<PermissionResponse>> getRolePermissions(
        @PathVariable Integer id,
        @RequestParam(name = "object_type", required = false) String objectType,
        @RequestParam(required = false, defaultValue = "false") boolean inherited) {
        return ResponseEntity.ok(reviewAccessUseCase.rolePermissions(id, objectType, inherited).stream()
            .map(permissionMapper::toPermissionResponse)
            .toList());
    }

    @Operation(summary = "The role's place in the hierarchy", description = "The roles it inherits directly (juniors) and those that inherit it (seniors)")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}/hierarchy")
    @RequiresPermission(VIEW_ROLES)
    public ResponseEntity<RoleHierarchyResponse> getRoleHierarchy(@PathVariable Integer id) {
        return ResponseEntity.ok(toHierarchyResponse(manageRoleHierarchyUseCase.hierarchy(id)));
    }

    @Operation(summary = "Set the roles this role inherits",
        description = "AddInheritance and DeleteInheritance: the role gets every permission of its juniors, in the scope "
            + "of each assignment. Refused for a self-link (400), a cycle or a pair already implied (409), juniors whose "
            + "permissions you don't hold (403), and removals that would leave nobody able to assign and manage roles (409).")
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{id}/juniors")
    @RequiresPermission(MANAGE_ROLES)
    public ResponseEntity<RoleHierarchyResponse> setRoleJuniors(
        @PathVariable Integer id,
        @RequestBody @Valid SetRoleJuniorsRequest request) {
        return ResponseEntity.ok(toHierarchyResponse(
            manageRoleHierarchyUseCase.setJuniors(id, request.juniorRoleIds())));
    }

    private static RoleHierarchyResponse toHierarchyResponse(RoleHierarchy hierarchy) {
        return new RoleHierarchyResponse(hierarchy.roleId(), hierarchy.roleName(),
            hierarchy.juniors().stream().map(r -> new RoleRefResponse(r.id(), r.name())).toList(),
            hierarchy.seniors().stream().map(r -> new RoleRefResponse(r.id(), r.name())).toList());
    }

    @Operation(summary = "Create new role")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "201", description = "Successfully created role"),
        @ApiResponse(responseCode = "403", description = "Forbidden", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PostMapping("/create")
    @RequiresPermission(MANAGE_ROLES)
    public ResponseEntity<RoleResponse> createRole(@RequestBody @Valid CreateRoleRequest request) {
        log.info("Creating new role: {}", request.name());
        return ResponseEntity.status(201).body(
            toRoleResponse(
                createRoleUseCase.createRole(
                    toRoleCommand(request)
                )
            )
        );
    }

    @Operation(summary = "Update role")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully updated role"),
        @ApiResponse(responseCode = "404", description = "Role not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{id}")
    @RequiresPermission(MANAGE_ROLES)
    public ResponseEntity<RoleResponse> updateRole(@PathVariable Integer id, @RequestBody @Valid CreateRoleRequest request) {
        log.info("Updating role: {}", id);
        return ResponseEntity.ok(toRoleResponse(
            createRoleUseCase.updateRole(id, toRoleCommand(request))
        ));
    }

    private static CreateRoleUseCase.RoleCommand toRoleCommand(CreateRoleRequest request) {
        return new CreateRoleUseCase.RoleCommand(request.name(), request.description(), request.permissionIds(),
            request.assignableScope() == null ? null : RoleScope.fromDbValue(request.assignableScope()));
    }

    @Operation(summary = "Overwrite role permissions", description = "Overwrite all permissions for a specific role")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully updated role permissions"),
        @ApiResponse(responseCode = "404", description = "Role or permission not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{roleId}/permissions")
    @RequiresPermission({MANAGE_ROLES})
    public ResponseEntity<RoleResponse> overwriteRolePermissions(
        @PathVariable Integer roleId,
        @RequestBody @Valid AddPermissionToRoleRequest request) {
        log.info("Overwriting permissions {} for role {}", request.permissionIds(), roleId);
        return ResponseEntity.ok(toRoleResponse(
            manageRolePermissionsUseCase.overwriteRolePermissions(roleId, request.permissionIds())
        ));
    }


    @Operation(summary = "Delete role")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully deleted role"),
        @ApiResponse(responseCode = "404", description = "Role not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @DeleteMapping("/{id}")
    @RequiresPermission(MANAGE_ROLES)
    public ResponseEntity<GeneralMessageResponse> deleteRole(@PathVariable Integer id) {
        log.info("Deleting role: {}", id);
        createRoleUseCase.deleteRole(id);
        return ResponseEntity.ok(new GeneralMessageResponse("Role deleted successfully"));
    }

    private RoleResponse toRoleResponse(Role role) {
        return DtoMapper.toRoleResponse(role);
    }
}
