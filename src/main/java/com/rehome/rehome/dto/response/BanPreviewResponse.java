package com.rehome.rehome.dto.response;

import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.entity.enums.Role;
import java.util.List;
import java.util.UUID;

public record BanPreviewResponse(UUID accountId, Role role, AccountStatus status,
        boolean canBan, String message, List<String> effects) { }
