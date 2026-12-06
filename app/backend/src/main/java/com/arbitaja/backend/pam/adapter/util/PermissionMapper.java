package com.arbitaja.backend.pam.adapter.util;

import com.arbitaja.backend.pam.adapter.in.web.permission.dto.request.CreatePermissionRequest;
import com.arbitaja.backend.pam.adapter.in.web.permission.dto.response.PermissionResponse;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.port.in.permission.CreatePermissionUseCase;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PermissionMapper {

    PermissionResponse toPermissionResponse(Permission permission);

    CreatePermissionUseCase.PermissionCommand toPermissionCommand(CreatePermissionRequest request);
}