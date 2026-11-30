package com.rehome.rehome.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record UpdateProductRequest(@NotBlank @Size(max = 255) String name,
        @NotNull List<@NotBlank @Size(max = 2048) String> photoUrls,
        UUID categoryId,
        @Size(max = 100) String color,
        @Size(max = 10000) String description) {
    public UpdateProductRequest(String name, List<String> photoUrls, UUID categoryId) {
        this(name, photoUrls, categoryId, null, null);
    }
    public UpdateProductRequest(String name, List<String> photoUrls) {
        this(name, photoUrls, null, null, null);
    }
}
