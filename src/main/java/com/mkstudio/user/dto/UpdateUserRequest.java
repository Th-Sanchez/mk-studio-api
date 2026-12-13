package com.mkstudio.user.dto;

import com.mkstudio.user.UserRole;

public record UpdateUserRequest(
        UserRole role,
        Boolean active
) {
}
