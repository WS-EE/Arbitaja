package com.arbitaja.backend.pam.adapter.in.web.user;

import java.util.Set;

import java.util.Map;

import org.springframework.data.domain.Page;

import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.pam.adapter.in.web.signup.dto.request.SignupRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.ChangePasswordRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.OverwriteUserRolesRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.RoleAssignmentRequest;
import com.arbitaja.backend.common.web.ErrorResponse;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.UpdateUserRequest;
import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.RoleAssignmentResponse;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.UserProfileResponse;
import com.arbitaja.backend.pam.adapter.util.PermissionMapper;
import com.arbitaja.backend.pam.adapter.util.DtoMapper;
import com.arbitaja.backend.pam.adapter.util.SignupUserMapper;
import com.arbitaja.backend.pam.adapter.util.UserMapper;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.permission.CheckAccessUseCase;
import com.arbitaja.backend.pam.core.port.in.review.ReviewAccessUseCase;
import com.arbitaja.backend.pam.core.port.in.user.CreateUserUseCase;
import com.arbitaja.backend.pam.core.port.in.user.GetUserUseCase;
import com.arbitaja.backend.pam.core.port.in.user.ManageUserRolesUseCase;
import com.arbitaja.backend.pam.core.port.in.user.UpdateUserUseCase;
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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.*;

/**
 * Web adapter (REST Controller) for User operations.
 * This is the inbound adapter in Hexagonal Architecture.
 */
@RestController
@RequestMapping("/v2/user")
@RequiredArgsConstructor
@Log4j2
@Tag(name = "User Management v2", description = "User management operations (Hexagonal Architecture)")
public class UserControllerV2 {

    private final GetUserUseCase getUserUseCase;
    private final UpdateUserUseCase updateUserUseCase;
    private final CreateUserUseCase createUserUseCase;
    private final ManageUserRolesUseCase manageUserRolesUseCase;
    private final SignupUserMapper signupUserMapper;
    private final UserMapper userMapper;
    private final CheckAccessUseCase checkAccessUseCase;
    private final ReviewAccessUseCase reviewAccessUseCase;
    private final PermissionMapper permissionMapper;

    @Operation(summary = "Create user", description = "Create a new user")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "User created"),
        @ApiResponse(responseCode = "409", description = "User with username already exists", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = DuplicateEntityException.class))})
    })
    @PostMapping("/create")
    @SecurityRequirement(name = "basicAuth")
    @RequiresPermission(APPROVE_SIGNUPS)
    public ResponseEntity<UserProfileResponse> createUser(@RequestBody @Valid SignupRequest request) {
        log.info("Creating user: {}", request);

        return ResponseEntity.ok(profile(createUserUseCase.createUser(signupUserMapper.toSignupCommand(request))));
    }

    @Operation(summary = "Admin direct user creation", description = "Create a new user directly as an admin")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "User created"),
        @ApiResponse(responseCode = "409", description = "User with username already exists", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = DuplicateEntityException.class))})
    })
    @PostMapping("/admin-create")
    @SecurityRequirement(name = "basicAuth")
    @RequiresPermission(MANAGE_USERS)
    public ResponseEntity<UserProfileResponse> adminCreateUser(@RequestBody @Valid SignupRequest request) {
        log.info("Admin creating user: {}", request);

        return ResponseEntity.ok(profile(createUserUseCase.createUser(signupUserMapper.toSignupCommand(request))));
    }

    @Operation(summary = "Get all users", description = "Retrieve all users in the system")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved users"),
        @ApiResponse(responseCode = "403", description = "Forbidden", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @GetMapping
    @RequiresPermission(VIEW_USERS)
    public ResponseEntity<PagedResponse<UserProfileResponse>> getAllUsers(
        @RequestParam(required = false, defaultValue = "") String search,
        @PageableDefault(size = 20, sort = "username", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        log.info("Getting users paged, search={}", search);
        Page<User> users = getUserUseCase.getUsersPaged(search, pageable);
        Map<Integer, Set<String>> keys = getUserUseCase.globalPermissionKeys(
            users.getContent().stream().map(User::getId).toList());
        return ResponseEntity.ok(PagedResponse.from(
            users.map(user -> DtoMapper.toUserProfileResponse(user, keys.getOrDefault(user.getId(), Set.of())))));
    }

    @Operation(summary = "Get user by ID", description = "Retrieve a specific user by their ID")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved user"),
        @ApiResponse(responseCode = "404", description = "User not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW_USERS)
    public ResponseEntity<UserProfileResponse> getUserById(@PathVariable Integer id) {
        log.info("Getting user by id: {}", id);
        User user = getUserUseCase.getUserProfile(id);

        return ResponseEntity.ok(profile(user));
    }

    @Operation(summary = "Update user profile", description = "Update user profile information")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Profile updated successfully"),
        @ApiResponse(responseCode = "403", description = "Not authorized to update this user", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))}),
        @ApiResponse(responseCode = "404", description = "User not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{id}")
    public ResponseEntity<UserProfileResponse> updateUser(
        @PathVariable Integer id,
        @RequestBody @Valid UpdateUserRequest request,
        Authentication authentication) {

        log.info("Updating user: {}", id);


        boolean canEditOthers = checkAccessUseCase.checkAccess(
            authentication.getName(),
            new PermissionCode[]{MANAGE_USERS},
            null
        );

        User user = updateUserUseCase.updateUserProfile(
            userMapper.toUpdateUserCommand(id, request),
            authentication.getName(),
            canEditOthers
        );

        return ResponseEntity.ok(profile(user));
    }

    @Operation(summary = "Roles assigned to the user",
        description = "AssignedRoles: the user's roles, and who granted them; with inherited=true, AuthorizedRoles: also "
            + "every role they inherit, in the same scope, with inherited_from naming the assigned role")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}/roles")
    @RequiresPermission(VIEW_USERS)
    public ResponseEntity<List<RoleAssignmentResponse>> getAssignedRoles(
        @PathVariable Integer id,
        @RequestParam(required = false, defaultValue = "false") boolean inherited) {
        return ResponseEntity.ok(reviewAccessUseCase.assignedRoles(id, inherited).stream()
            .map(DtoMapper::toRoleAssignmentResponse)
            .toList());
    }

    @Operation(summary = "Effective permissions of the user",
        description = "UserPermissions: every permission the user's roles give them, globally or, with "
            + "competition_id, in that competition (global roles count there too, and so does the conflict-of-interest rule)")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/{id}/permissions")
    @RequiresPermission({VIEW_USERS, VIEW_PERMISSIONS})
    public ResponseEntity<List<PermissionResponse>> getUserPermissions(
        @PathVariable Integer id,
        @RequestParam(name = "competition_id", required = false) Integer competitionId) {
        return ResponseEntity.ok(reviewAccessUseCase.userPermissions(id, competitionId).stream()
            .map(permissionMapper::toPermissionResponse)
            .toList());
    }

    @Operation(summary = "Overwrite user roles",
        description = "AssignUser and DeassignUser: sets all roles of a user. You can only assign roles whose "
            + "permissions you hold yourself, not to yourself, and not so that nobody can assign and manage roles any more.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully updated user roles"),
        @ApiResponse(responseCode = "403", description = "The role gives permissions you don't hold, or you assigned yourself", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))}),
        @ApiResponse(responseCode = "409", description = "Nobody could assign and manage roles any more", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityInUseException.class))}),
        @ApiResponse(responseCode = "404", description = "User or role not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/{id}/roles")
    @RequiresPermission(ASSIGN_ROLES)
    public ResponseEntity<UserProfileResponse> overwriteUserRoles(
        @PathVariable Integer id,
        @RequestBody @Valid OverwriteUserRolesRequest request) {
        List<ManageUserRolesUseCase.Assignment> assignments = request.assignments() != null
            ? request.assignments().stream().map(UserControllerV2::toAssignment).toList()
            : (request.roleIds() == null ? List.<Integer>of() : request.roleIds()).stream()
                .map(ManageUserRolesUseCase.Assignment::global).toList();
        User user = manageUserRolesUseCase.overwriteUserRoles(id, assignments);
        return ResponseEntity.ok(profile(user));
    }

    @Operation(summary = "Add one role assignment",
        description = "AssignUser for one role, globally or in one competition, keeping the user's other roles "
            + "(for example: make this person the organiser of a competition). Same rules as overwriting.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Assigned, or the user already had it"),
        @ApiResponse(responseCode = "400", description = "The role can't be assigned in that scope", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ErrorResponse.class))}),
        @ApiResponse(responseCode = "403", description = "The role gives permissions you don't hold there, or you assigned yourself", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ErrorResponse.class))}),
        @ApiResponse(responseCode = "409", description = "The user competes in that competition", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ErrorResponse.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @PostMapping("/{id}/roles")
    @RequiresPermission(ASSIGN_ROLES)
    public ResponseEntity<UserProfileResponse> addRoleAssignment(
        @PathVariable Integer id,
        @RequestBody @Valid RoleAssignmentRequest request) {
        User user = manageUserRolesUseCase.addAssignment(id, toAssignment(request));
        return ResponseEntity.ok(profile(user));
    }

    private static ManageUserRolesUseCase.Assignment toAssignment(RoleAssignmentRequest request) {
        return new ManageUserRolesUseCase.Assignment(request.roleId(), request.competitionId());
    }

    @Operation(summary = "Delete user", description = "Delete a user from the system")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "User deleted successfully"),
        @ApiResponse(responseCode = "404", description = "User not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    @DeleteMapping("/{id}")
    @RequiresPermission(MANAGE_USERS)
    public ResponseEntity<GeneralMessageResponse> deleteUser(@PathVariable Integer id) {
        log.info("Deleting user: {}", id);
        updateUserUseCase.deleteUser(id);
        return ResponseEntity.ok(new GeneralMessageResponse("User deleted successfully"));
    }

    @GetMapping("/auth")
    @Operation(summary = "Get authenticated user profile", description = "Retrieve the profile of the currently authenticated user")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Successfully retrieved user profile"),
        @ApiResponse(responseCode = "403", description = "Forbidden", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    ResponseEntity<UserProfileResponse> getUserAuth() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication.getName();
        log.info("Getting authenticated user profile: {}", username);
        User user = getUserUseCase.getUserByUsername(username)
            .orElseThrow(() -> new EntityNotFoundException("User not found"));
        UserProfileResponse response = profile(user);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/change-password/{id}")
    @Operation(summary = "Change user password", description = "Change the password of a user")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Password changed successfully"),
        @ApiResponse(responseCode = "403", description = "Not authorized to change this user's password", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = ForbiddenException.class))}),
        @ApiResponse(responseCode = "404", description = "User not found", content = {@Content(mediaType = "application/json", schema =
        @Schema(implementation = EntityNotFoundException.class))})
    })
    @SecurityRequirement(name = "basicAuth")
    ResponseEntity<GeneralMessageResponse> changePassword(
        @PathVariable Integer id,
        @RequestBody @Valid ChangePasswordRequest request,
        Authentication authentication) {

        log.info("Changing password for user: {}", id);

        boolean canEditOthers = checkAccessUseCase.checkAccess(
            authentication.getName(),
            new PermissionCode[]{MANAGE_USERS},
            null
        );

        if (!canEditOthers && !authentication.getName().equals(getUserUseCase.getUserProfile(id).getUsername())) {
            throw new ForbiddenException("Not authorized to change this user's password");
        }

        updateUserUseCase.changePassword(
            userMapper.toChangePasswordCommand(id, canEditOthers, request.oldPassword(), request.newPassword()),
            authentication.getName()
        );

        return ResponseEntity.ok(new GeneralMessageResponse("Password changed successfully"));
    }

    /** The profile with the user's global effective keys; see UserProfileResponse.permissions. */
    private UserProfileResponse profile(User user) {
        return DtoMapper.toUserProfileResponse(user,
            getUserUseCase.globalPermissionKeys(List.of(user.getId())).getOrDefault(user.getId(), Set.of()));
    }
}
