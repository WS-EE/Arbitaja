package com.arbitaja.backend.pam.adapter.util;

import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PermissionMapperTest {

    private final PermissionMapper mapper = Mappers.getMapper(PermissionMapper.class);

    @Test
    void toPermissionResponseMapsAllFields() {
        Permission permission = Permission.builder().id(9).name("View users").key("VIEW_USERS")
            .operation("view").objectType("user").scopable(false).description("List users").build();

        PermissionResponse response = mapper.toPermissionResponse(permission);

        assertEquals(9, response.id());
        assertEquals("View users", response.name());
        assertEquals("VIEW_USERS", response.key());
        assertEquals("view", response.operation());
        assertEquals("user", response.objectType());
        assertFalse(response.scopable());
        assertEquals("List users", response.description());
    }
}
