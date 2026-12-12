package com.arbitaja.backend.pam.adapter.in.web.permission;

import com.arbitaja.backend.pam.adapter.in.web.PamExceptionHandler;
import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.adapter.util.PermissionMapper;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.port.in.permission.GetPermissionUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PermissionControllerV2IT {

    @Mock
    private GetPermissionUseCase getPermissionUseCase;

    @Mock
    private PermissionMapper permissionMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PermissionControllerV2 controller = new PermissionControllerV2(
            getPermissionUseCase,
            permissionMapper
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new PamExceptionHandler())
            .build();

    }

    @Test
    void permissionsCannotBeCreatedOrChangedThroughTheApi() throws Exception {
        // No handler accepts these any more: GET-only mappings answer 405 or 404.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v2/permissions/create"))
            .andExpect(status().is4xxClientError());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/v2/permissions/update/1"))
            .andExpect(status().is4xxClientError());
    }

    @Test
    void getAllPermissionsReturnsMappedCollection() throws Exception {
        Permission permission1 = Permission.builder().id(1).name("View users").key("VIEW_USERS").build();
        Permission permission2 = Permission.builder().id(2).name("Manage users").key("MANAGE_USERS").build();

        when(getPermissionUseCase.getAllPermissions()).thenReturn(List.of(permission1, permission2));
        when(permissionMapper.toPermissionResponse(permission1)).thenReturn(new PermissionResponse(1, "View users", "VIEW_USERS", "view", "user", false, null));
        when(permissionMapper.toPermissionResponse(permission2)).thenReturn(new PermissionResponse(2, "Manage users", "MANAGE_USERS", "view", "user", false, null));

        mockMvc.perform(get("/v2/permissions"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(1))
            .andExpect(jsonPath("$[1].id").value(2));
    }

    @Test
    void getPermissionByIdReturnsMappedResponseWhenFound() throws Exception {
        Permission permission = Permission.builder().id(12).name("View permissions").key("VIEW_PERMISSIONS").build();
        when(getPermissionUseCase.getPermissionById(12)).thenReturn(Optional.of(permission));
        when(permissionMapper.toPermissionResponse(permission)).thenReturn(
            new PermissionResponse(12, "View permissions", "VIEW_PERMISSIONS", "view", "user", false, null)
        );

        mockMvc.perform(get("/v2/permissions/12"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(12))
            .andExpect(jsonPath("$.key").value("VIEW_PERMISSIONS"));
    }


    @Test
    void getPermissionByIdReturns404WhenPermissionMissing() throws Exception {
        when(getPermissionUseCase.getPermissionById(12)).thenReturn(Optional.empty());

        mockMvc.perform(get("/v2/permissions/12"))
            .andExpect(status().isNotFound());
    }

}
