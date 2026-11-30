package com.rehome.rehome.dto.response;
import java.time.Instant;
import java.util.UUID;
public record BanSuggestionStateResponse(UUID accountId, boolean dismissed, Instant dismissedAt, UUID dismissedBy) {}
