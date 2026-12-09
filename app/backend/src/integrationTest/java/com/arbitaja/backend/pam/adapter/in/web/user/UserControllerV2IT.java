package com.arbitaja.backend.pam.adapter.in.web.user;

import com.arbitaja.backend.pam.adapter.in.web.PamExceptionHandler;
import com.arbitaja.backend.pam.adapter.in.web.signup.dto.request.SignupRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.OverwriteUserRolesRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.UpdateUserRequest;
import com.arbitaja.backend.pam.adapter.util.SignupUserMapper;
import com.arbitaja.backend.pam.adapter.util.UserMapper;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.adapter.util.PermissionMapper;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.adapter.in.security.SessionLoginRefresher;
import com.arbitaja.backend.pam.core.port.in.review.ReviewAccessUseCase;
import com.arbitaja.backend.pam.core.port.in.user.CreateUserUseCase;
import com.arbitaja.backend.pam.core.port.in.user.GetUserUseCase;
import com.arbitaja.backend.pam.core.port.in.user.ManageUserRolesUseCase;
import com.arbitaja.backend.pam.core.port.in.user.UpdateUserUseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerV2IT {

    @Mock
    private GetUserUseCase getUserUseCase;

    @Mock
    private UpdateUserUseCase updateUserUseCase;

    @Mock
    private CreateUserUseCase createUserUseCase;

    @Mock
    private ManageUserRolesUseCase manageUserRolesUseCase;

    @Mock
    private SignupUserMapper signupUserMapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private SessionLoginRefresher sessionLoginRefresher;

    @Mock
    private ReviewAccessUseCase reviewAccessUseCase;

    @Mock
    private PermissionMapper permissionMapper;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        UserControllerV2 controller = new UserControllerV2(
            getUserUseCase,
            updateUserUseCase,
            createUserUseCase,
            manageUserRolesUseCase,
            signupUserMapper,
            userMapper,
            reviewAccessUseCase,
            permissionMapper,
            sessionLoginRefresher
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
            .setControllerAdvice(new PamExceptionHandler())
            .build();
        objectMapper = new ObjectMapper();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getAssignedRolesListsAssignments() throws Exception {
        when(reviewAccessUseCase.assignedRoles(3, false)).thenReturn(List.of(
            new RoleAssignment(7, 3, "alice", 4, "judge", null, null, null, 12, "Final")));

        mockMvc.perform(get("/v2/user/3/roles"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].role_id").value(4))
            .andExpect(jsonPath("$[0].competition_id").value(12))
            .andExpect(jsonPath("$[0].competition_name").value("Final"))
            .andExpect(jsonPath("$[0].granted_by_user_id").doesNotExist());
    }

    @Test
    void getUserPermissionsReturnsEffectivePermissions() throws Exception {
        Permission permission = Permission.builder().id(21).name("View roles").key("VIEW_ROLES").build();
        when(reviewAccessUseCase.userPermissions(99, null)).thenReturn(List.of(permission));
        when(permissionMapper.toPermissionResponse(permission)).thenReturn(
            new PermissionResponse(21, "View roles", "VIEW_ROLES", "view", "role", false, null));

        mockMvc.perform(get("/v2/user/99/permissions"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(21));
    }

    @Test
    void createUserReturnsMappedProfile() throws Exception {
        SignupRequest request = SignupRequest.builder()
            .username("alice")
            .password("pass")
            .fullName("Alice")
            .email("alice@example.com")
            .schoolId(1)
            .build();
        CreateUserUseCase.SignupCommand command = CreateUserUseCase.SignupCommand.builder()
            .username("alice")
            .password("pass")
            .fullName("Alice")
            .email("alice@example.com")
            .schoolId(1)
            .build();

        when(signupUserMapper.toSignupCommand(any(SignupRequest.class))).thenReturn(command);
        when(createUserUseCase.createUser(command)).thenReturn(user(5, "alice"));

        mockMvc.perform(post("/v2/user/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content(((com.fasterxml.jackson.databind.node.ObjectNode) objectMapper.valueToTree(request)).put("password", request.getPassword()).toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(5))
            .andExpect(jsonPath("$.username").value("alice"));
    }

    @Test
    void getAllUsersReturnsPagedContent() throws Exception {
        Pageable pageable = PageRequest.of(0, 20);
        when(getUserUseCase.getUsersPaged(eq(""), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(user(1, "a"), user(2, "b")), pageable, 2));

        mockMvc.perform(get("/v2/user"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].id").value(1))
            .andExpect(jsonPath("$.content[1].username").value("b"))
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void getAllUsersPagedWithSearchFiltersResults() throws Exception {
        Pageable pageable = PageRequest.of(0, 20);
        when(getUserUseCase.getUsersPaged(eq("alice"), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(user(5, "alice")), pageable, 1));

        mockMvc.perform(get("/v2/user").param("search", "alice"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].username").value("alice"))
            .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void getUserByIdReturnsMappedUser() throws Exception {
        when(getUserUseCase.getUserProfile(8)).thenReturn(user(8, "lookup"));

        mockMvc.perform(get("/v2/user/8"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(8))
            .andExpect(jsonPath("$.personal_data.full_name").value("lookup name"));
    }

    @Test
    void updateUserReturnsUpdatedProfile() throws Exception {
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username("edited")
            .fullName("Edited Name")
            .email("edited@example.com")
            .schoolId(3)
            .build();
        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(6)
            .username("edited")
            .fullName("Edited Name")
            .email("edited@example.com")
            .schoolId(3)
            .build();
        Authentication authentication = new UsernamePasswordAuthenticationToken("admin", "n/a");

        when(userMapper.toUpdateUserCommand(eq(6), any(UpdateUserRequest.class))).thenReturn(command);
        when(updateUserUseCase.updateUserProfile(command)).thenReturn(user(6, "edited"));

        mockMvc.perform(put("/v2/user/6")
                .principal(authentication)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(6))
            .andExpect(jsonPath("$.username").value("edited"));
    }

    @Test
    void updateUserMapsForbiddenTo403() throws Exception {
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username("blocked")
            .fullName("Blocked")
            .email("blocked@example.com")
            .build();
        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(3)
            .username("blocked")
            .fullName("Blocked")
            .email("blocked@example.com")
            .build();
        Authentication authentication = new UsernamePasswordAuthenticationToken("viewer", "n/a");

        when(userMapper.toUpdateUserCommand(eq(3), any(UpdateUserRequest.class))).thenReturn(command);
        when(updateUserUseCase.updateUserProfile(command))
            .thenThrow(ForbiddenException.notAuthorizedToModifyUser());

        mockMvc.perform(put("/v2/user/3")
                .principal(authentication)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    void renamingYourselfMovesTheSessionToTheNewName() throws Exception {
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username("newname").fullName("Me").email("me@example.com").build();
        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(4).username("newname").fullName("Me").email("me@example.com").build();
        Authentication authentication = new UsernamePasswordAuthenticationToken("oldname", "n/a");

        when(getUserUseCase.getUserByUsername("oldname")).thenReturn(java.util.Optional.of(user(4, "oldname")));
        when(userMapper.toUpdateUserCommand(eq(4), any(UpdateUserRequest.class))).thenReturn(command);
        when(updateUserUseCase.updateUserProfile(command)).thenReturn(user(4, "newname"));

        mockMvc.perform(put("/v2/user/4")
                .principal(authentication)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk());

        org.mockito.Mockito.verify(sessionLoginRefresher).switchTo(eq("newname"), any(), any());
    }

    @Test
    void renamingSomeoneElseLeavesYourSessionAlone() throws Exception {
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username("renamed").fullName("Other").email("o@example.com").build();
        UpdateUserUseCase.UpdateUserCommand command = UpdateUserUseCase.UpdateUserCommand.builder()
            .userId(8).username("renamed").fullName("Other").email("o@example.com").build();
        Authentication authentication = new UsernamePasswordAuthenticationToken("admin", "n/a");

        when(getUserUseCase.getUserByUsername("admin")).thenReturn(java.util.Optional.of(user(1, "admin")));
        when(userMapper.toUpdateUserCommand(eq(8), any(UpdateUserRequest.class))).thenReturn(command);
        when(updateUserUseCase.updateUserProfile(command)).thenReturn(user(8, "renamed"));

        mockMvc.perform(put("/v2/user/8")
                .principal(authentication)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk());

        org.mockito.Mockito.verifyNoInteractions(sessionLoginRefresher);
    }

    @Test
    void overwriteUserRolesReturnsUpdatedUser() throws Exception {
        when(manageUserRolesUseCase.overwriteUserRoles(9, List.of(
            ManageUserRolesUseCase.Assignment.global(1), ManageUserRolesUseCase.Assignment.global(2))))
            .thenReturn(user(9, "roles-user"));

        mockMvc.perform(put("/v2/user/9/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new OverwriteUserRolesRequest(List.of(1, 2)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(9));
    }

    @Test
    void overwriteUserRolesAcceptsCompetitionAssignments() throws Exception {
        when(manageUserRolesUseCase.overwriteUserRoles(9, List.of(
            ManageUserRolesUseCase.Assignment.global(1), new ManageUserRolesUseCase.Assignment(5, 12))))
            .thenReturn(user(9, "roles-user"));

        mockMvc.perform(put("/v2/user/9/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assignments\":[{\"role_id\":1},{\"role_id\":5,\"competition_id\":12}]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(9));
    }

    @Test
    void addRoleAssignmentAddsOne() throws Exception {
        when(manageUserRolesUseCase.addAssignment(9, new ManageUserRolesUseCase.Assignment(5, 12)))
            .thenReturn(user(9, "roles-user"));

        mockMvc.perform(post("/v2/user/9/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role_id\":5,\"competition_id\":12}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(9));
    }

    @Test
    void deleteUserReturnsSuccessMessage() throws Exception {
        mockMvc.perform(delete("/v2/user/10"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("User deleted successfully"));

        verify(updateUserUseCase).deleteUser(10);
    }

    @Test
    void getUserAuthReturnsAuthenticatedUserProfile() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("active", "n/a"));
        when(getUserUseCase.getUserByUsername("active")).thenReturn(Optional.of(user(12, "active")));

        mockMvc.perform(get("/v2/user/auth"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(12))
            .andExpect(jsonPath("$.username").value("active"));
    }

    private User user(int id, String username) {
        return User.builder()
            .id(id)
            .username(username)
            .saltedPassword("hash")
            .personalData(PersonalData.builder()
                .id(id)
                .fullName(username + " name")
                .email(username + "@example.com")
                .school(School.builder().id(1).name("School").build())
                .build())
            .build();
    }
}


