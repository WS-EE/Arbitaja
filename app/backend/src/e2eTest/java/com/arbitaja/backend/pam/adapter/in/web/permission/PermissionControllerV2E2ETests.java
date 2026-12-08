package com.arbitaja.backend.pam.adapter.in.web.permission;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class PermissionControllerV2E2ETests extends PamWebE2EBase {

    @Test
    @WithMockUser(username = "admin")
    void getAllPermissionsEndpointSuccess() throws Exception {
        mockMvc.perform(get("/v2/permissions"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.key=='VIEW_USERS')]").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "admin")
    void getPermissionByIdEndpointSuccess() throws Exception {
        Integer permissionId = permissionIdByKey("VIEW_USERS");

        mockMvc.perform(get("/v2/permissions/{id}", permissionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(permissionId))
            .andExpect(jsonPath("$.key").value("VIEW_USERS"));
    }

    @Test
    @WithMockUser(username = "admin")
    void getEffectivePermissionsOfAdminIncludesViewUsers() throws Exception {
        Integer adminId = userJpaRepository.findByUsername("admin").orElseThrow().getId();

        mockMvc.perform(get("/v2/user/{userId}/permissions", adminId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.key=='VIEW_USERS')]").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "admin")
    void permissionsCannotBeCreatedOrChangedThroughTheApi() throws Exception {
        mockMvc.perform(post("/v2/permissions/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"x\",\"key\":\"X\"}"))
            .andExpect(status().is4xxClientError());
        mockMvc.perform(put("/v2/permissions/update/{id}", permissionIdByKey("VIEW_USERS"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"x\",\"key\":\"X\"}"))
            .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "admin")
    void everyPermissionIsOneOperationOnOneObjectType() throws Exception {
        mockMvc.perform(get("/v2/permissions"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.key=='MANAGE_USERS')].operation").value("manage"))
            .andExpect(jsonPath("$[?(@.key=='MANAGE_USERS')].object_type").value("user"))
            .andExpect(jsonPath("$[?(@.key=='RECORD_SCORING_RESULTS')].scopable").value(true))
            .andExpect(jsonPath("$[?(@.key=='ACCESS_ADMIN_PANEL')]").isNotEmpty())
            .andExpect(jsonPath("$[?(@.key=='VIEW_UNPUBLISHED_RESULTS')]").isNotEmpty())
            .andExpect(jsonPath("$[?(@.key=='ADMIN')]").isEmpty())
            .andExpect(jsonPath("$[?(@.key=='BASIC')]").isEmpty())
            .andExpect(jsonPath("$[?(@.key=='EDIT_USERS')]").isEmpty());
    }
}
