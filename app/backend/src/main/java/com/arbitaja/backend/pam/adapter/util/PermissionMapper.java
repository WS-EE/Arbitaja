package com.arbitaja.backend.pam.adapter.util;

import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PermissionMapper {

    PermissionResponse toPermissionResponse(Permission permission);
}
